#requires -Version 7.4
param([Parameter(Mandatory)][ValidateSet('Legacy','Page')][string]$Mode)
$ErrorActionPreference='Stop'
$script:Business=$false
$OutputEncoding=[Console]::OutputEncoding=[Text.UTF8Encoding]::new($false)
foreach($lib in 'Environment','Api'){. (Join-Path $PSScriptRoot "$lib.ps1")}
Initialize-Acceptance
if($env:COMPOSE_PROJECT_NAME -ne 'storytelling-acceptance'){throw 'Acceptance only'}
$key=[guid]::NewGuid().ToString('N')
$tag="P45-$key"
$run="$Mode-$(Get-Date -Format 'yyyyMMdd-HHmmss')-$($key.Substring(0,6))"
$dir=Join-Path $script:ProjectRoot ".local/p41-50/$run"
[void][IO.Directory]::CreateDirectory($dir)
$center=[guid]::NewGuid().ToString()
$bom=[guid]::NewGuid().ToString()
$employee=[guid]::NewGuid().ToString()
$prefix=[guid]::NewGuid().ToString().Substring(0,24)
$endpoint="$script:ApiBaseURL/erp/mfg/work-orders"
function Read-SqlStats {
    $stats=@'
SELECT DIGEST,COUNT_STAR,SUM_ROWS_SENT FROM performance_schema.events_statements_summary_by_digest
WHERE SCHEMA_NAME='storytelling' AND DIGEST_TEXT REGEXP '^(SELECT|WITH) '
AND DIGEST_TEXT REGEXP 'erp_ops_|erp_warehouse|erp_stock_detail';
'@ | docker exec -i storytelling-acceptance-mysql-1 sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -u root --default-character-set=utf8mb4 --batch --skip-column-names'
    if($LASTEXITCODE -or !$stats){throw 'Missing statement statistics'}
    $map=@{}
    foreach($line in $stats){
        $digest,$queries,$rows=$line -split "`t"
        $map[$digest]=@{count=[long]$queries;rows=[long]$rows}
    }
    return $map
}
function Measure-Listing([int]$Size,[string]$Search){
    $url=if($Mode -eq 'Legacy'){$endpoint}else{"${endpoint}?page=1&size=15&keyword=$Search"}
    $elapsed=@()
    for($i=-3;$i -lt 20;$i++){
        if($i -eq 0){$before=Read-SqlStats}
        $timer=[Diagnostics.Stopwatch]::StartNew()
        $response=Invoke-WebRequest -Uri $url -Headers $headers -TimeoutSec 90 -SkipHttpErrorCheck
        $timer.Stop()
        if($response.StatusCode -ne 200){throw "HTTP $($response.StatusCode)"}
        if($i -ge 0){$elapsed+=$timer.Elapsed.TotalMilliseconds}
    }
    $after=Read-SqlStats
    $sql=0;$sent=0
    foreach($digest in $after.Keys){
        $sql+=$after[$digest].count-$before[$digest].count
        $sent+=$after[$digest].rows-$before[$digest].rows
    }
    $reply=$response.Content | ConvertFrom-Json -Depth 32
    if($reply.code -ne 200){throw 'Work order query failed'}
    $data=$reply.data
    if($Search -and @($data.rows | Where-Object id -eq $Search).Count -ne 1){throw 'Exact search missed the order'}
    if($Mode -eq 'Page' -and ($data.rows.Count -gt 15 -or $data.moves -or $data.reports)){throw 'Page carries history'}
    $sorted=$elapsed | Sort-Object
    [pscustomobject]@{size=$Size;case=if($Search){'id'}else{'first'};sql=$sql/20;sqlRows=$sent/20;orders=$data.rows.Count
        bytes=$response.RawContentLength;p50=[math]::Round(($sorted[9]+$sorted[10])/2,2);p95=[math]::Round($sorted[18],2)
        samplesMs=$elapsed}
}
$session=Get-AcceptanceToken
$headers=@{token=$session}
$measurements=@()
try{
    Invoke-DevSql @"
START TRANSACTION;
INSERT INTO erp_product(product_code,product_name,unit) VALUES('$tag','$tag','件'),('$tag-M','$tag-M','件');
INSERT INTO erp_ops_center(id,name,capacity) VALUES('$center','$tag',480);
INSERT INTO erp_ops_employee(id,code,name,dept_id,title,skills,rate,hired) VALUES('$employee','$tag','$tag',100,'验收','装配',20,CURRENT_DATE);
INSERT INTO erp_ops_bom(id,product_id,revision,active) SELECT '$bom',product_id,1,1 FROM erp_product WHERE product_code='$tag';
INSERT INTO erp_ops_route(bom_id,seq,title,center_id,minutes) VALUES('$bom',1,'验收','$center',10);
COMMIT;
"@ | Out-Null
    $start=1
    foreach($n in 100,1000){
        Invoke-DevSql @"
START TRANSACTION;
SET @wh=(SELECT id FROM erp_warehouse WHERE warehouse_code='A');
SET @part=(SELECT product_id FROM erp_product WHERE product_code='$tag-M');
INSERT INTO erp_ops_job(id,bom_id,warehouse_id,qty,due,state,created_at,passed)
WITH RECURSIVE nums AS (SELECT $start AS n UNION ALL SELECT n+1 FROM nums WHERE n<$n)
SELECT CONCAT('$prefix',LPAD(n,12,'0')),'$bom',@wh,5,CURRENT_DATE+INTERVAL MOD(n,7) DAY,
 IF(MOD(n,5)=0,'PLAN','DONE'),NOW(3)-INTERVAL FLOOR(n/3) SECOND,IF(MOD(n,5)=0,0,5) FROM nums;
INSERT INTO erp_ops_need(job_id,product_id,qty,issued,price)
SELECT id,@part,5,passed,10 FROM erp_ops_job WHERE bom_id='$bom' AND RIGHT(id,12)+0>=$start;
INSERT INTO erp_ops_report(id,job_id,seq,employee_id,qty,minutes)
SELECT id,id,1,'$employee',5,50 FROM erp_ops_job WHERE bom_id='$bom' AND state='DONE' AND RIGHT(id,12)+0>=$start;
INSERT INTO erp_inventory_operation(business_no,request_body,operator_id)
SELECT CONCAT('P45:',id),'{}',1 FROM erp_ops_job WHERE bom_id='$bom' AND state='DONE' AND RIGHT(id,12)+0>=$start;
INSERT INTO erp_ops_stock(business_no,job_id,action,product_id,qty,amount,lot)
SELECT CONCAT('P45:',id),id,'I',@part,5,50,'P45' FROM erp_ops_job WHERE bom_id='$bom' AND state='DONE' AND RIGHT(id,12)+0>=$start;
COMMIT;
"@ | Out-Null
        $start=$n+1
        $measurements+=Measure-Listing $n ''
        $measurements+=Measure-Listing $n ($prefix+'000000000005')
        $measurements | ConvertTo-Json -Depth 4 | Set-Content -Path "$dir/results.json" -Encoding UTF8
        $measurements | Select-Object -Last 2 -Property size,case,sql,sqlRows,orders,bytes,p50,p95 | Format-Table
    }
    $limit=if($Mode -eq 'Page'){' LIMIT 15'}else{''}
    $selector=if($Mode -eq 'Page'){" AND n.job_id IN ('$($prefix)000000000005')"}else{''}
    Invoke-DevSql @"
EXPLAIN SELECT j.*,p.product_name FROM erp_ops_job j JOIN erp_ops_bom b ON j.bom_id=b.id
 JOIN erp_product p ON p.product_id=b.product_id ORDER BY j.created_at DESC,j.id DESC$limit;
EXPLAIN SELECT n.*,(SELECT SUM(GREATEST(x.qty-x.issued,0)) FROM erp_ops_need x JOIN erp_ops_job earlier ON x.job_id=earlier.id
 WHERE x.product_id=n.product_id AND earlier.warehouse_id=j.warehouse_id AND earlier.state IN ('PLAN','READY','RUNNING')
 AND (earlier.due,earlier.created_at,earlier.id)<(j.due,j.created_at,j.id)) prior_need
 FROM erp_ops_need n JOIN erp_ops_job j ON j.id=n.job_id WHERE 1=1$selector;
"@ | Set-Content -Path "$dir/explain.txt" -Encoding UTF8
    if($Mode -eq 'Page'){
        $legacy=(Invoke-Api '/erp/mfg/work-orders' GET $session).data
        $all=@{}
        foreach($p in 1..10){
            $part=(Invoke-Api "/erp/mfg/work-orders?page=$p&size=100&keyword=$tag" GET $session).data
            if($part.total -ne 1000){throw 'Incorrect page count'}
            foreach($row in $part.rows){$all.Add($row.id,$row)}
        }
        if($all.Count -ne 1000){throw 'Page omission'}
        foreach($row in $legacy.rows | Where-Object bom_id -eq $bom){
            $pageRow=$all[$row.id]
            foreach($property in $row.psobject.Properties){
                if($pageRow.($property.Name) -ne $property.Value){throw "Field mismatch: $($property.Name)"}
            }
        }
        $needs=$legacy.needs | Where-Object {$all.ContainsKey($_.job_id)}
        if($needs.Count -ne 1000){throw 'Missing legacy material rows'}
        foreach($need in $needs){
            if($all[$need.job_id].gaps -ne [int]($need.shortage -gt 0)){throw 'Different shortage count'}
        }
        'PASS 1000 unique orders, all legacy fields and material gap counts' | Set-Content -Path "$dir/parity.txt" -Encoding UTF8
    }
    Write-Host "Measurement: $run"
}finally{
    Invoke-DevSql @"
START TRANSACTION;
DELETE m FROM erp_ops_stock m JOIN erp_ops_job j ON j.id=m.job_id WHERE j.bom_id='$bom';
DELETE i FROM erp_inventory_operation i JOIN erp_ops_job j ON i.business_no=CONCAT('P45:',j.id) WHERE j.bom_id='$bom';
DELETE FROM erp_ops_report WHERE employee_id='$employee';
DELETE n FROM erp_ops_need n JOIN erp_ops_job j ON j.id=n.job_id WHERE j.bom_id='$bom';
DELETE FROM erp_ops_job WHERE bom_id='$bom';
DELETE FROM erp_ops_route WHERE bom_id='$bom';
DELETE FROM erp_ops_bom WHERE id='$bom';
DELETE FROM erp_ops_center WHERE id='$center';
DELETE FROM erp_ops_employee WHERE id='$employee';
DELETE FROM erp_product WHERE product_code IN ('$tag','$tag-M');
COMMIT;
"@ | Out-Null
    Invoke-Api /sys/login/logout POST $session | Out-Null
    $script:RunLock.Dispose()
}
