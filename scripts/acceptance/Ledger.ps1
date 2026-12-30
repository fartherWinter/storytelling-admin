function Add-LedgerReceipts($Fixture, [int]$First, [int]$Last) {
    $product = $Fixture.product
    $a = $Fixture.a
    $code = $Fixture.code
    # Replay-only data: no synthetic messages. V256 is reserved for a real approved transfer.
    $offset = if ($First -gt 256) { 2 } else { 0 }
    Invoke-DevSql @"
START TRANSACTION;
INSERT INTO erp_inventory_operation(business_no,request_body,operator_id,affected_rows)
WITH RECURSIVE digits(n) AS (SELECT 0 UNION ALL SELECT n+1 FROM digits WHERE n<9),
numbers(v) AS (SELECT a.n+10*b.n+100*c.n+1000*d.n+10000*e.n+1
 FROM digits a CROSS JOIN digits b CROSS JOIN digits c CROSS JOIN digits d CROSS JOIN digits e)
SELECT CONCAT('$code-',v),'{"fixture":"replay"}',0,1 FROM numbers WHERE v BETWEEN $First AND $Last;
INSERT INTO erp_inventory_event(product_id,revision,business_no)
SELECT $product,CAST(SUBSTRING_INDEX(business_no,'-',-1) AS UNSIGNED),business_no
FROM erp_inventory_operation WHERE business_no LIKE '$code-%' AND operator_id=0
AND CAST(SUBSTRING_INDEX(business_no,'-',-1) AS UNSIGNED) BETWEEN $First AND $Last;
INSERT INTO erp_inventory_log(product_id,product_code,product_name,warehouse_id,warehouse_name,operation_type,
before_quantity,after_quantity,change_quantity,document_number,operator_id,operator_name,reason)
SELECT $product,'$code','$code',$a,'A 仓',1,revision-$offset-1,revision-$offset,1,business_no,0,'fixture','回放样本'
FROM erp_inventory_event WHERE product_id=$product AND revision BETWEEN $First AND $Last ORDER BY revision;
INSERT INTO erp_inventory(product_id,warehouse_id,quantity,available_quantity,unit)
VALUES($product,$a,$Last-$offset,$Last-$offset,'pcs')
ON DUPLICATE KEY UPDATE quantity=$Last-$offset,available_quantity=$Last-$offset;
UPDATE erp_product SET inventory_revision=$Last WHERE product_id=$product AND product_code='$code';
COMMIT;
"@ | Out-Null
}

function New-LedgerFixture($Token, $Code) {
    $created = Invoke-Api '/erp/product/add' POST $Token @{productCode=$Code;productName=$Code;status=1;unit='pcs';purchasePrice=1}
    $product = [long](Invoke-DevSql "SELECT product_id FROM erp_product WHERE product_code='$Code';")
    Assert-Check ($created.data -eq 1 -and $product -gt 0) 'Created isolated replay product'
    $warehouses = (Invoke-Api '/erp/inventory/warehouses' GET $Token).data
    $a = [long]($warehouses | Where-Object warehouseCode -eq 'A').id
    $b = [long]($warehouses | Where-Object warehouseCode -eq 'B').id
    $fixture = @{product=$product;code=$Code;a=$a;b=$b}
    Add-LedgerReceipts $fixture 1 255
    $plan = (Invoke-Api '/erp/transfer-plans' POST $Token @{productId=$product;revision=255;warehouseId=$a;
        targetWarehouseId=$b;quantity=1;businessNo="$Code-transfer";reason='回放边界测试'}).data
    $path = "/erp/transfer-plans/$($plan.id)"
    Assert-Check ((Invoke-Api "$path/submit" POST $Token @{}).data.state -eq 'PENDING') 'V255 submitted for approval'
    $reviewer = Get-AcceptanceToken 'approver' $script:DevCredentials.ApproverPassword
    try {
        $decision = Invoke-Api "/workflow/transfer-approvals/$($plan.id)/decision" POST $reviewer @{approved=$true}
        Assert-Check ($decision.data.state -eq 'APPROVED') 'Independent approval for cross-boundary transfer'
    } finally { Invoke-Api /sys/login/logout POST $reviewer | Out-Null }
    Assert-Check ((Invoke-Api "$path/execute" POST $Token @{}).data.state -eq 'EXECUTED') 'Transfer posted at V256'
    Add-LedgerReceipts $fixture 257 1000
    return $fixture
}

function Invoke-LedgerChecks($Token) {
    $code = 'INV-' + [guid]::NewGuid().ToString('N')
    $results = @()
    try {
        $fixture = New-LedgerFixture $Token $code
        $a = $fixture.a
        $b = $fixture.b
        $random = [Random]::new(256)
        $last = 1000
        foreach ($size in 1000,10000,100000) {
            if ($size -gt $last) { Add-LedgerReceipts $fixture ($last+1) $size }
            $last = $size
            $url = "/erp/inventory/replay?productId=$($fixture.product)&revision="
            $expected = @()
            $versions = @(0,1,255,256,257,$size) + @(1..4 | ForEach-Object { $random.Next(1,$size) })
            foreach ($version in $versions) {
                $state = (Invoke-Api "$url$version" GET $Token).data
                $sent = [int]($version -ge 256)
                if ($state.latest -ne $size -or $state.revision -ne $version -or
                    [int]$state.positions."$a".quantity -ne ($version-2*$sent) -or
                    [int]$state.positions."$b".quantity -ne $sent) { throw "Incorrect replay at V$version" }
                $expected += @{revision=$version;a=[int]$state.positions."$a".quantity;b=[int]$state.positions."$b".quantity}
            }
            Assert-Check $true "V$size replay matches first, last, transfer and seeded random versions"
            $samples = @(1..20 | ForEach-Object {
                $timer = [Diagnostics.Stopwatch]::StartNew()
                $state = (Invoke-Api "$url$size" GET $Token).data
                if ($state.revision -ne $size -or $state.positions."$a".quantity -ne ($size-2) -or
                    $state.positions."$b".quantity -ne 1) { throw 'Incorrect measured replay' }
                [math]::Round($timer.Elapsed.TotalMilliseconds,2)
            })
            $p95 = ($samples | Sort-Object)[18]
            Write-Host "V$size replay P95 $p95 ms"
            Invoke-BrowserChecks $script:Run.id @('ledger') @{product=$fixture.product;size=$size;expected=$expected}
            $web = Get-Content -Path "$script:ReportDir/ledger-$size.json" -Encoding UTF8 -Raw | ConvertFrom-Json
            $results += [ordered]@{size=$size;replayP95Ms=$p95;replayMs=$samples;browser=$web}
            ConvertTo-Json -InputObject $results -Depth 8 | Set-Content -Path "$script:ReportDir/ledger.json" -Encoding UTF8
        }
    } finally { Remove-ErpFixture $code }
}
