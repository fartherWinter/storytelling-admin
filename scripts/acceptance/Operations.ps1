function Test-Operations([Parameter(Mandatory)][string]$AdminToken) {
    if ($env:COMPOSE_PROJECT_NAME -ne 'storytelling-acceptance') { throw 'Isolated acceptance environment required' }
    $tag='OP-'+[guid]::NewGuid().ToString('N')
    $reviewer=$maker=$keeper=$planner=$null
    $account='plan'+$tag.Substring(3,12)
    $opIds=[Collections.Generic.HashSet[string]]::new()
    function New-OpKey { [guid]::NewGuid().ToString() }
    function Call-Op($Path,$Data=$null,[string]$Who=$AdminToken,[switch]$Deny) {
        $verb=if ($null -eq $Data) {'GET'} else {'POST'}
        if ($null -ne $Data -and $Path -notlike 'trade/*' -and $Path -notlike 'product/*') {
            if (!$Data.ContainsKey('id')) { $Data.id=New-OpKey }
            [void]$opIds.Add($Data.id)
        }
        $reply=Invoke-Api "/erp/$Path" $verb $Who $Data
        if ($Deny) {
            if ($reply.code -eq '200' -or $reply.HttpStatus -ge 500) { throw "Operations expected business rejection at $Path, got $($reply.code) $($reply.msg)" }
            return
        }
        if ($reply.code -ne '200') { throw "Operations $verb $Path failed ($($reply.code)): $($reply.msg)" }
        return $reply.data
    }
    function New-OpOrder($Kind,$Partner,$Product,$Quantity,$Price,$Request=$null) {
        $draft=@{id=New-OpKey; revision=0; partnerId=$Partner; deliveryOn=$today; dueOn=$today; reason=$tag; lines=@(
            @{productId=$Product;warehouseId=$warehouse;quantity=$Quantity;price=$Price}
        )}
        if ($Request) { $draft.requestId=$Request }
        $order=Call-Op "trade/$Kind/orders" $draft $maker
        $path="trade/$Kind/orders/$($order.id)"
        Call-Op "$path/1/submit" @{} $maker | Out-Null
        if($Request){
            $waiting=(Call-Op "mfg/work-orders/$job" -Who $planner).needs | Where-Object product_id -eq $Product
            Assert-Check ($waiting.inbound -eq 0 -and $waiting.shortage -eq 4) 'P47: pending purchase is not inbound'
        }
        Call-Op "$path/1/decision" @{approved=$true;comment='联调复核'} $reviewer | Out-Null
        return Call-Op $path -Who $keeper
    }
    try {
        $reviewer=Get-AcceptanceToken approver $script:DevCredentials.ApproverPassword
        $maker=Get-AcceptanceToken operator $script:DevCredentials.OperatorPassword
        $keeper=Get-AcceptanceToken keeper $script:DevCredentials.KeeperPassword
        $role=(Invoke-Api '/system/role/page?roleKey=planner' POST $AdminToken).data.records | Where-Object roleKey -eq planner
        $dept=(Invoke-Api '/system/user/deptTree' POST $AdminToken).data[0].id
        $temporary=[guid]::NewGuid().ToString('N').Substring(0,16)
        $created=Invoke-Api '/system/user/add' POST $AdminToken @{userName=$account;nickName='计划验收';password=$temporary;status=0;deptId=$dept;roleIds=@($role.roleId);postIds=@()}
        Assert-Check ($created.code -eq '200' -and $role.roleId -gt 1) 'P47: isolated planner with existing role'
        $planner=Get-AcceptanceToken $account $temporary
        $today=[string](Invoke-DevSql 'SELECT CURRENT_DATE;')
        $warehouse=[long](Invoke-DevSql "SELECT id FROM erp_warehouse WHERE warehouse_code='A';")
        Invoke-DevSql @"
INSERT INTO erp_supplier(supplier_code,supplier_name) VALUES('$tag','$tag');
INSERT INTO erp_customer(customer_code,customer_name) VALUES('$tag','$tag');
INSERT INTO erp_product(product_code,product_name,unit,purchase_price,sale_price) VALUES
('$tag-A','$tag-A','件',5,5),('$tag-B','$tag-B','件',8,8),('$tag-S','$tag-S','件',10,10),('$tag-F','$tag-F','件',24,50);
"@ | Out-Null
        $parts=@{}
        foreach ($suffix in 'A','B','S','F') { $parts[$suffix]=[long](Invoke-DevSql "SELECT product_id FROM erp_product WHERE product_code='$tag-$suffix';") }
        $supplier=[long](Invoke-DevSql "SELECT supplier_id FROM erp_supplier WHERE supplier_code='$tag';")
        $customer=[long](Invoke-DevSql "SELECT customer_id FROM erp_customer WHERE customer_code='$tag';")
        Call-Op "product/stock/$($parts.A)" @{type='in';warehouseId=$warehouse;quantity=16;businessNo="$tag-A";reason=$tag} | Out-Null
        Call-Op "product/stock/$($parts.B)" @{type='in';warehouseId=$warehouse;quantity=5;businessNo="$tag-B";reason=$tag} | Out-Null
        $employee=(Call-Op people/employees @{code=$tag;name=$tag;departmentId=100;title='学徒';skills='装配';rate=20;hired=$today}).id
        Call-Op people/employees/transfer @{employeeId=$employee;departmentId=100;title='技工';rate=30;skills='装配'} | Out-Null
        Call-Op people/employees/calendar @{employeeId=$employee;date=$today;hours=8} | Out-Null
        Call-Op people/employees/leave @{employeeId=$employee;note='越权'} $reviewer -Deny
        $staff=(Call-Op people/employees).rows | Where-Object id -eq $employee
        Assert-Check ($staff.rate -eq 30 -and $staff.title -eq '技工') 'P29 employee transfer, calendar and role boundary'
        $center=(Call-Op mfg/centers @{name=$tag;capacity=480}).id
        $steps=@(@{title='装配';centerId=$center;minutes=12})
        $version=(Call-Op mfg/boms/release @{productId=$parts.S;parts=@(@{productId=$parts.B;quantity=1;mode='BUY'});steps=$steps}).id
        $tomorrow=([datetime]$today).AddDays(1).ToString('yyyy-MM-dd')
        $a,$b=@((New-OpKey),(New-OpKey)) | Sort-Object
        foreach ($key in $b,$a) {
            Call-Op mfg/mrp/runs @{id=$key;bomId=$version;warehouseId=$warehouse;quantity=5;due=$tomorrow} | Out-Null
        }
        Invoke-DevSql "UPDATE erp_ops_job SET created_at=NOW(3)-INTERVAL 1 MINUTE WHERE id='$b';" | Out-Null
        $priority=(Call-Op mfg/work-orders).needs
        $sid=Call-Op scenarios/business @{name=$tag;horizon=7;parameters=@{demandPct=0;pricePct=0;supplyDays=0;rejectPct=0;collectionDays=0}}
        $frozen=(Call-Op "scenarios/business/$sid/compare").result
        Assert-Check (($priority | Where-Object job_id -eq $b).shortage -eq 0 -and ($priority | Where-Object job_id -eq $a).shortage -eq 5) 'P41: production gives B all 5 before A'
        Assert-Check ($a -in $frozen.baseline.risks -and $b -notin $frozen.baseline.risks -and $a -in $frozen.stress.risks) 'P41: frozen baseline and zero stress give B all 5 before A'
        $history="scenarios/business/$sid/shortages?scenario=baseline&page=1&size=100"
        $gap=(Call-Op $history).rows | Where-Object document -eq $a
        Assert-Check ($gap.day -eq 2 -and $gap.source.product -eq "$tag-B" -and $gap.source.warehouse -and $gap.available -eq 0 -and $gap.required -eq 5 -and $gap.shortage -eq 5) 'P48: actual day and warehouse shortage belongs to A'
        Call-Op $history -Who $planner -Deny
        Call-Op "scenarios/business/$sid/shortages?scenario=invalid" -Deny
        $filter="mfg/work-orders?keyword=$tag-S&state=PLAN&size=1"
        $firstPage=Call-Op "$filter&page=1"
        $nextPage=Call-Op "$filter&page=2"
        $byId=Call-Op "mfg/work-orders?page=1&keyword=$a"
        Assert-Check ($firstPage.total -eq 2 -and $firstPage.rows.Count -eq 1 -and $firstPage.rows[0].id -eq $a -and $nextPage.rows[0].id -eq $b -and $byId.total -eq 1 -and $byId.rows[0].gaps -eq 1 -and !$firstPage.reports -and !$firstPage.moves) 'P45: page boundaries, exact search and earlier demand outside page'
        $lineA=Call-Op "mfg/work-orders/$a"
        $preview=Call-Op 'mfg/work-orders/schedule'
        Assert-Check ($lineA.needs[0].shortage -eq 5 -and @($preview.jobs | Where-Object bom_id -eq $version).Count -eq 2 -and !$preview.moves -and !$preview.reports) 'P45: detail on demand and unfiltered active schedule'
        $readyB=$preview.needs | Where-Object job_id -eq $b
        $readyA=$preview.needs | Where-Object job_id -eq $a
        Assert-Check ($readyB.ready_on -eq $today -and $readyB.shortage -eq 0 -and !$readyA.ready_on -and $readyA.shortage -eq 5) 'P41/P49: same B wins all five across pages in joint preview'
        Call-Op 'mfg/work-orders?page=0' -Deny
        Call-Op "mfg/work-orders/$a" -Who $reviewer -Deny
        Invoke-DevSql "UPDATE erp_ops_job SET created_at=NOW(3) WHERE id IN ('$a','$b');" | Out-Null
        $tied=(Call-Op mfg/work-orders).needs
        $live=(Call-Op 'insights/overview?horizon=7').risks
        Assert-Check (($tied | Where-Object job_id -eq $b).shortage -eq 5 -and $b -in $live -and $a -notin $live) 'P41: tied timestamps use full id'
        foreach ($key in $a,$b) { Call-Op mfg/mrp/cancel @{jobId=$key} | Out-Null }
        Call-Op "product/stock/$($parts.B)" @{type='in';warehouseId=$warehouse;quantity=5;businessNo="$tag-B2";reason=$tag} | Out-Null
        Call-Op mfg/boms/release @{productId=$parts.S;parts=@(@{productId=$parts.A;quantity=2;mode='BUY'});steps=$steps} | Out-Null
        $replayed=(Call-Op "scenarios/business/$sid/run" @{}).baseline
        Assert-Check (((Call-Op $history).rows | Where-Object document -eq $a).shortage -eq 5) 'P48: frozen gap survives stock and version updates'
        $cancelled=(Call-Op "scenarios/business/$sid/review").execution | Where-Object document -eq $a
        Assert-Check ($cancelled.status -eq '已作废' -and $cancelled.actual -eq 0) 'P50: cancelled plan is not a delivery'
        Assert-Check ($a -in $replayed.risks -and $b -notin $replayed.risks -and $replayed.shortage -eq $frozen.baseline.shortage -and $a -notin (Call-Op 'insights/overview?horizon=7').risks) 'P41: cancelled plans drop out; changed recipe and inventory do not alter replay'
        $bom=(Call-Op mfg/boms/release @{productId=$parts.F;parts=@(@{productId=$parts.S;quantity=1;mode='EXPLODE'},@{productId=$parts.B;quantity=1;mode='BUY'});steps=$steps}).id
        Call-Op mfg/boms/release @{productId=$parts.A;parts=@(@{productId=$parts.F;quantity=1;mode='MAKE'});steps=$steps} -Deny
        Assert-Check (@((Call-Op mfg/boms).rows | Where-Object id -eq $bom).Count -eq 1) 'P30 multi-level recipe; rejects circular release'
        $device=(Call-Op maintenance/equipment @{name=$tag;centerId=$center;cycle=30;nextDue=$today}).id
        $ticket=(Call-Op maintenance/tickets/start @{deviceId=$device;started="${today}T06:00";reason='保养'}).id
        $sale=New-OpOrder SALE $customer $parts.F 10 50
        $project=(Call-Op projects @{name=$tag;leadId=$employee;saleId=$sale.order.id;budget=300;deadline=$today}).id
        $t1=(Call-Op projects/tasks @{title='制备';kind='TASK';employeeId=$employee;starts=$today;due=$today;projectId=$project}).id
        $t2=(Call-Op projects/tasks @{title='验收';kind='MILESTONE';employeeId=$employee;starts=$today;due=$today;projectId=$project;predecessor=$t1}).id
        Call-Op projects/tasks/finish @{taskId=$t2;note='跳过前序'} -Deny
        $job=(Call-Op mfg/mrp/runs @{bomId=$bom;warehouseId=$warehouse;quantity=10;due=$today;projectId=$project} $planner).id
        $needs=@((Call-Op mfg/work-orders).needs | Where-Object job_id -eq $job)
        $aNeed=$needs | Where-Object product_id -eq $parts.A
        $bNeed=$needs | Where-Object product_id -eq $parts.B
        Assert-Check ($needs.Count -eq 2 -and $aNeed.qty -eq 20 -and $aNeed.shortage -eq 4 -and $bNeed.qty -eq 10 -and $bNeed.shortage -eq 0) 'P30 F10 = S10(20A) + 10B; shortage A4'
        $case=Call-Op scenarios/business @{name=$tag;horizon=7;parameters=@{demandPct=0;pricePct=0;supplyDays=2;rejectPct=0;collectionDays=0}}
        $reviewPath="scenarios/business/$case/review"
        $originalRisk="scenarios/business/$case/shortages"
        $evidence=(Call-Op $originalRisk).rows | Where-Object document -eq $job
        $beforeReview=Call-Op $reviewPath
        $beforePlan=$beforeReview.execution | Where-Object document -eq $job
        Assert-Check ($evidence.shortage -eq 4 -and $beforePlan.expected -eq 0 -and $beforePlan.status -eq '进行中' -and $beforePlan.actual -eq 0) 'P50: snapshot records material shortfall and no actual release'
        $supply=@{jobId=$job;productId=$parts.A;quantity=4}
        $stale=@{id=New-OpKey;jobId=$job;productId=$parts.A;quantity=5}
        Call-Op mfg/mrp/supply $stale $planner -Deny
        Assert-Check ([int](Invoke-DevSql "SELECT COUNT(*) FROM erp_ops_event WHERE id='$($stale.id)';") -eq 0) 'P46: rejected stale requirement rolls back command receipt'
        Call-Op mfg/mrp/supply $supply $keeper -Deny
        $request=(Call-Op mfg/mrp/supply $supply $planner).id
        Call-Op mfg/mrp/supply $supply $planner | Out-Null
        Assert-Check ([int](Invoke-DevSql "SELECT COUNT(*) FROM erp_purchase_request WHERE product_id=$($parts.A);") -eq 1) 'P46: replay creates exactly one request'
        $requested=(Call-Op "mfg/work-orders/$job" -Who $planner).needs | Where-Object product_id -eq $parts.A
        Call-Op mfg/mrp/supply @{jobId=$job;productId=$parts.A;quantity=4} $planner -Deny
        Assert-Check ($requested.purchase_id -eq $request -and $requested.inbound -eq 0 -and $requested.shortage -eq 4) 'P47: planner request alone supplies nothing'
        $purchase=New-OpOrder PURCHASE $supplier $parts.A 4 5 $request
        $line=$purchase.lines[0].id
        $approved=(Call-Op "mfg/work-orders/$job" -Who $planner).needs | Where-Object product_id -eq $parts.A
        Call-Op "mfg/work-orders/$job/purchases" -Who $planner -Deny
        $linked=Call-Op "mfg/work-orders/$job/purchases"
        Assert-Check ($linked.order_id -contains $purchase.order.id -and $linked.remaining -contains 4) 'P48: authorized purchase lookup follows the exact request'
        Assert-Check ($approved.inbound -eq 4 -and $approved.available -eq 16 -and $approved.shortage -eq 0) 'P47: approval covers demand with four inbound'
        $receipt="trade/PURCHASE/orders/$($purchase.order.id)/fulfill"
        $batch=@{id=New-OpKey;revision=1;lines=@(@{lineId=$line;quantity=2})}
        Call-Op $receipt $batch $keeper | Out-Null
        Call-Op $receipt $batch $keeper | Out-Null
        $partial=(Call-Op "mfg/work-orders/$job" -Who $planner).needs | Where-Object product_id -eq $parts.A
        $joint=Call-Op 'mfg/work-orders/schedule' -Who $planner
        Assert-Check (($joint.devices | Where-Object id -eq $device).state -eq 'DOWN' -and @($joint.needs | Where-Object { $_.job_id -eq $job -and $_.ready_on -eq $today }).Count -eq 2) 'P49: partial receipt plus confirmed supply, center equipment down'
        Assert-Check ($partial.inbound -eq 2 -and $partial.available -eq 18 -and $partial.shortage -eq 0) 'P47: partial receipt and replay count 18 available plus two inbound once'
        $incoming=(Call-Op qms/inspections @{kind='INCOMING';lineId=$line;lot=$tag;quantity=2;standard='全数检验'}).id
        Call-Op $receipt @{id=New-OpKey;revision=1;lines=@(@{lineId=$line;quantity=1})} $keeper -Deny
        Call-Op qms/inspections/decide @{inspectionId=$incoming;passed=2;note='合格'} | Out-Null
        $received=(Call-Op "mfg/work-orders/$job" -Who $planner).needs | Where-Object product_id -eq $parts.A
        Call-Op mfg/mrp/supply @{jobId=$job;productId=$parts.A;quantity=4} $planner -Deny
        Assert-Check (($received.purchase_id -eq $request) -and [int](Invoke-DevSql "SELECT COUNT(*) FROM erp_purchase_request WHERE product_id=$($parts.A);") -eq 1) 'P48: existing and obsolete recommendations cannot create another request'
        Assert-Check ($received.inbound -eq 0 -and $received.available -eq 20 -and $received.shortage -eq 0) 'P47: final inspected receipt replaces all inbound'
        $current=Call-Op 'insights/shortages?horizon=7'
        $beforeRelease=(Call-Op $reviewPath).execution | Where-Object document -eq $job
        Assert-Check ($current.rows.document -notcontains $job -and $beforeRelease.links[0].request -eq $request -and $beforeRelease.links[0].number -eq $purchase.order.orderNo -and $beforeRelease.links[0].received -eq 4 -and $beforeRelease.actual -eq 0 -and $beforeRelease.status -eq '进行中') 'P50: confirmed request and receipt relieve current risk, not actual completion'
        Assert-Check ((Call-Op "trade/PURCHASE/orders/$($purchase.order.id)").order.posted -eq 20) 'P32 held receipt cannot bypass inspection; approved receipt posts 20 payable'
        Call-Op mfg/mrp/release @{jobId=$job} $planner | Out-Null
        $issue=@{jobId=$job;productId=$parts.A;quantity=18;lot='DEFAULT'}
        Call-Op mfg/work-orders/issue $issue | Out-Null
        Call-Op mfg/work-orders/issue $issue | Out-Null
        Call-Op mfg/work-orders/issue @{jobId=$job;productId=$parts.A;quantity=2;lot=$tag} $keeper | Out-Null
        Call-Op mfg/work-orders/issue @{jobId=$job;productId=$parts.B;quantity=10;lot='DEFAULT'} | Out-Null
        Call-Op mfg/work-orders/return @{jobId=$job;productId=$parts.B;quantity=1;lot='DEFAULT';note='退回'} | Out-Null
        Call-Op mfg/work-orders/extra @{jobId=$job;productId=$parts.B;quantity=1;lot='DEFAULT';note='补领'} | Out-Null
        $assignment=@{jobId=$job;stage=1;deviceId=$device;employeeId=$employee}
        Call-Op mfg/work-orders/dispatch $assignment -Deny
        Call-Op maintenance/tickets/complete @{ticketId=$ticket;ended="${today}T07:00";resolution='复机'} | Out-Null
        $repair=(Call-Op maintenance/equipment).repairs | Where-Object id -eq $ticket
        Assert-Check ($repair.minutes -eq 60) 'P33 downtime blocks dispatch and repair records 60 minutes'
        $rescheduled=Call-Op mfg/work-orders/schedule -Who $planner
        Assert-Check (($rescheduled.devices | Where-Object id -eq $device).state -eq 'READY' -and $job -notin $rescheduled.needs.job_id -and $job -in $rescheduled.jobs.id) 'P50: repaired equipment and fully issued materials unblock joint schedule'
        Call-Op mfg/work-orders/dispatch $assignment | Out-Null
        $sample=(Call-Op qms/inspections @{kind='PROCESS';jobId=$job;quantity=1;lot=$tag;standard='抽检'}).id
        Call-Op qms/inspections/decide @{inspectionId=$sample;passed=1;note='合格'} | Out-Null
        $time=@{employeeId=$employee;kind='TIME';jobId=$job;started="${today}T08:00";ended="${today}T10:00";note='加工'}
        $charge=(Call-Op projects/charges $time).id
        $time.id=New-OpKey
        Call-Op projects/charges $time -Deny
        Call-Op projects/charges/approve @{chargeId=$charge;comment='自审'} -Deny
        Call-Op projects/charges/approve @{chargeId=$charge;comment='工时复核'} $reviewer | Out-Null
        $final=(Call-Op mfg/work-orders/report @{jobId=$job;stage=1;minutes=120;lot="$tag-F";standard='逐件检验'}).id
        $pass=@{inspectionId=$final;passed=9;note='一件返工'}
        Call-Op qms/inspections/decide $pass | Out-Null
        Call-Op qms/inspections/decide $pass | Out-Null
        $held=(Call-Op qms/inspections).rows | Where-Object id -eq $final
        $send=@{id=New-OpKey;revision=1;lines=@(@{lineId=$sale.lines[0].id;quantity=10})}
        Call-Op "trade/SALE/orders/$($sale.order.id)/fulfill" $send -Deny
        Assert-Check ($held.remaining -eq 1 -and $held.state -eq 'QUARANTINE') 'P32 9 released, 1 quarantined; duplicate decision and premature delivery are safe'
        $partialRelease=(Call-Op $reviewPath).execution | Where-Object document -eq $job
        Assert-Check ($partialRelease.actual -eq 9 -and $partialRelease.status -eq '进行中') 'P50: quarantine excludes the tenth piece'
        Call-Op qms/inspections/rework @{inspectionId=$final;note='返工'} | Out-Null
        Call-Op qms/inspections/decide @{inspectionId=$final;passed=1;note='复检通过'} | Out-Null
        $done=(Call-Op mfg/work-orders).rows | Where-Object id -eq $job
        $detail=Call-Op "mfg/work-orders/$job"
        $shop=Call-Op "mfg/work-orders?page=1&shop=true&state=DONE&keyword=$job"
        Assert-Check ($shop.total -eq 1 -and $shop.rows[0].material -eq $done.material -and $detail.reports.Count -eq 1 -and $detail.moves.Count -ge 5 -and !$shop.moves) 'P45: workshop filters and lazy job history'
        Assert-Check ($done.state -eq 'DONE' -and $done.material -eq 180 -and $done.labor -eq 60 -and $done.passed -eq 10) 'P31 issue, return, supplement, labor and completion total 240'
        $qualityTrace=Call-Op "qms/trace/$tag" -Who $AdminToken
        $productionTrace=Call-Op "mfg/trace/$job" -Who $planner
        $desk=Call-Op workbench/queues -Who $keeper
        Assert-Check ($qualityTrace.inspections.Count -ge 2 -and $qualityTrace.dispositions.Count -ge 2 -and $qualityTrace.receipts.Count -ge 1 -and $qualityTrace.movements.Count -ge 1 -and $qualityTrace.links.Count -ge 1) 'P51/P52: quality trace joins inspection, disposition, receipt, movement and document links'
        Assert-Check ($productionTrace.job.id -eq $job -and $productionTrace.reports.Count -eq 1 -and $productionTrace.movements.Count -ge 5 -and $productionTrace.costs -ne $null -and $productionTrace.vouchers -ne $null) 'P53: production trace joins report, material, cost and voucher evidence'
        Assert-Check ($desk.qualitySummary -ne $null -and $desk.costSummary -ne $null -and $desk.traceSummary.unresolved -ge 0 -and $desk.workItems -ne $null) 'P54: workbench exposes permission-scoped quality, cost and unresolved trace queues'
        $qualityV1=Invoke-Api "/v1/erp/qms/trace/$tag" GET $AdminToken
        $productionV1=Invoke-Api "/v1/erp/mfg/trace/$job" GET $planner
        Assert-Check ($qualityV1.code -eq '200' -and $productionV1.code -eq '200' -and $qualityV1.data.inspections.Count -eq $qualityTrace.inspections.Count -and $productionV1.data.movements.Count -eq $productionTrace.movements.Count) 'P55: versioned trace endpoints preserve legacy read results'
        $unknownQuality=Invoke-Api "/v1/erp/qms/trace/$tag-unknown" GET $AdminToken
        $unknownProduction=Invoke-Api "/v1/erp/mfg/trace/$([guid]::NewGuid())" GET $planner
        Assert-Check ($unknownQuality.code -ne '200' -and $unknownQuality.HttpStatus -lt 500 -and $unknownProduction.code -ne '200' -and $unknownProduction.HttpStatus -lt 500) 'P55: unknown trace identifiers return business errors without server failures'
        Call-Op "trade/SALE/orders/$($sale.order.id)/fulfill" $send | Out-Null
        $executed=Call-Op $reviewPath
        $released=$executed.execution | Where-Object document -eq $job
        $shipped=$executed.execution | Where-Object document -eq $sale.order.orderNo
        Assert-Check ($released.actual -eq 10 -and $released.difference -eq 10 -and $released.status -eq '已完成' -and $shipped.amount -eq 500 -and $shipped.actual -eq 10 -and $shipped.status -eq '已完成' -and $executed.partial) 'P50: final release and shipment follow real events, not simulated output'
        $again=(Call-Op "scenarios/business/$case/run" @{}).baseline
        Assert-Check ($job -in $again.risks -and ((Call-Op $originalRisk).rows | Where-Object document -eq $job).shortage -eq 4) 'P50: original frozen shortage remains four after execution and replay'
        $other=(Call-Op projects/charges @{kind='EXPENSE';projectId=$project;employeeId=$employee;amount=30;advance=0;note='配送'}).id
        Call-Op projects/charges/approve @{chargeId=$other;comment='同意'} $reviewer | Out-Null
        Call-Op projects/charges @{kind='EXPENSE';employeeId=$employee;amount=420;advance=500;note='手填借款'} -Deny
        $approvedEntries=@((Call-Op projects/charges).rows | Where-Object employee_id -eq $employee)
        Assert-Check ($approvedEntries.Count -eq 2 -and @($approvedEntries | Where-Object state -ne 'APPROVED').Count -eq 0) 'P35 only approved time and delivery fee recorded; invalid loan and overlapping time rejected'
        if ([int](Invoke-DevSql 'SELECT COUNT(*) FROM erp_fin_book WHERE opened_at IS NOT NULL;') -eq 0) {
            $loan=(Call-Op projects/advances @{employeeId=$employee;amount=500;note='预借差旅费'}).id
            Call-Op projects/advances/approve @{advanceId=$loan;comment='自审'} -Deny
            Call-Op projects/advances/approve @{advanceId=$loan;comment='同意'} $reviewer | Out-Null
            Call-Op projects/advances/pay @{advanceId=$loan;voucher="$tag-OUT"} | Out-Null
            $claim=@{kind='EXPENSE';employeeId=$employee;amount=420;advanceId=$loan;note='差旅'}
            $rejected=(Call-Op projects/charges $claim).id
            $claim.id=New-OpKey
            Call-Op projects/charges $claim -Deny
            Call-Op projects/charges/reject @{chargeId=$rejected;comment='补交凭据'} $reviewer | Out-Null
            $expense=(Call-Op projects/charges $claim).id
            Call-Op projects/charges/approve @{chargeId=$expense;comment='同意'} $reviewer | Out-Null
            Call-Op projects/charges/settle @{chargeId=$expense;difference=81;voucher=$tag} -Deny
            Call-Op projects/charges/settle @{chargeId=$expense;difference=80;voucher=$tag} | Out-Null
            $ledger=Call-Op projects/charges
            $reimbursement=$ledger.rows | Where-Object id -eq $expense
            $advance=$ledger.advances | Where-Object id -eq $loan
            Assert-Check ($reimbursement.balance -eq -80 -and $reimbursement.state -eq 'SETTLED' -and $advance.state -eq 'SETTLED') 'P35 approved advance 500 less expense 420 requires 80 refund; rejection releases loan'
        }
        foreach ($task in $t1,$t2) { Call-Op projects/tasks/finish @{taskId=$task;note='完成'} | Out-Null }
        Call-Op projects/deliver @{projectId=$project;note='已交付'} | Out-Null
        $result=(Call-Op projects).rows | Where-Object id -eq $project
        Assert-Check ($result.revenue -eq 500 -and $result.cost -eq 270 -and $result.margin -eq 230 -and $result.delivered) 'P34 linked shipment and approved costs: 500 - 180 - 60 - 30 = 230'
        Call-Op people/employees/leave @{employeeId=$employee;note='离职'} | Out-Null
    } finally {
        if ($reviewer) {
            try {
                foreach ($pending in (Invoke-DevSql "SELECT CONCAT(kind,':',id) FROM erp_trade_order WHERE partner_name='$tag' AND state='PENDING';")) {
                    if ($pending) {
                        $kind,$pendingId=$pending -split ':'
                        Invoke-Api "/erp/trade/$kind/orders/$pendingId/1/decision" POST $reviewer @{approved=$false;comment='联调清理'} | Out-Null
                    }
                }
            } finally { Invoke-Api /sys/login/logout POST $reviewer | Out-Null }
        }
        foreach($session in $planner,$keeper,$maker){if($session){Invoke-Api /sys/login/logout POST $session | Out-Null}}
        $ids=(@($opIds | ForEach-Object { "'$([guid]$_)'" })+"'none'") -join ','
        Invoke-DevSql @"
START TRANSACTION;
DELETE ur FROM sys_user_role ur JOIN sys_user u ON u.user_id=ur.user_id WHERE u.user_name='$account';
DELETE FROM sys_user WHERE user_name='$account';
CREATE TEMPORARY TABLE op_products AS SELECT product_id FROM erp_product WHERE product_code IN ('$tag-A','$tag-B','$tag-S','$tag-F');
CREATE TEMPORARY TABLE op_orders AS SELECT id FROM erp_trade_order WHERE partner_name='$tag';
CREATE TEMPORARY TABLE op_receipts AS SELECT document_number FROM erp_inventory_log WHERE product_id IN (SELECT product_id FROM op_products);
DELETE FROM erp_business_scenario WHERE id IN ($ids) AND name='$tag';
DELETE FROM erp_ops_stock WHERE product_id IN (SELECT product_id FROM op_products);
DELETE FROM erp_ops_disposition WHERE id IN ($ids);
DELETE FROM erp_ops_inspection WHERE id IN ($ids);
DELETE FROM erp_ops_advance WHERE id IN ($ids);
DELETE FROM erp_ops_charge WHERE id IN ($ids);
DELETE FROM erp_ops_report WHERE id IN ($ids);
DELETE FROM erp_ops_need WHERE job_id IN ($ids);
DELETE FROM erp_ops_job WHERE id IN ($ids);
DELETE FROM erp_ops_route WHERE bom_id IN ($ids);
DELETE FROM erp_ops_part WHERE bom_id IN ($ids);
DELETE FROM erp_ops_bom WHERE id IN ($ids);
DELETE FROM erp_ops_repair WHERE id IN ($ids);
DELETE FROM erp_ops_device WHERE id IN ($ids);
DELETE FROM erp_ops_center WHERE id IN ($ids);
DELETE FROM erp_ops_task WHERE id IN ($ids) AND predecessor IS NOT NULL;
DELETE FROM erp_ops_task WHERE id IN ($ids);
DELETE FROM erp_ops_project WHERE id IN ($ids);
DELETE FROM erp_ops_workday WHERE employee_id IN ($ids);
DELETE FROM erp_ops_employee WHERE id IN ($ids);
DELETE FROM erp_ops_event WHERE id IN ($ids);
DELETE FROM erp_document_link WHERE target_no IN (SELECT document_number FROM op_receipts);
DELETE FROM erp_trade_movement WHERE business_no IN (SELECT document_number FROM op_receipts);
DELETE FROM erp_trade_entry WHERE order_id IN (SELECT id FROM op_orders);
DELETE FROM erp_trade_review WHERE order_id IN (SELECT id FROM op_orders);
DELETE FROM erp_trade_line WHERE order_id IN (SELECT id FROM op_orders);
DELETE FROM erp_trade_order WHERE id IN (SELECT id FROM op_orders);
DELETE FROM erp_purchase_request WHERE product_id IN (SELECT product_id FROM op_products);
DELETE FROM erp_stock_trace WHERE business_no IN (SELECT document_number FROM op_receipts);
DELETE FROM erp_stock_instruction WHERE product_id IN (SELECT product_id FROM op_products);
DELETE d FROM erp_stock_detail d JOIN erp_stock_lot l ON l.id=d.lot_id WHERE l.product_id IN (SELECT product_id FROM op_products);
DELETE FROM erp_stock_lot WHERE product_id IN (SELECT product_id FROM op_products);
DELETE FROM domain_event_outbox WHERE product_id IN (SELECT product_id FROM op_products);
DELETE FROM report_inventory_fact WHERE product_id IN (SELECT product_id FROM op_products);
DELETE FROM erp_inventory_event WHERE product_id IN (SELECT product_id FROM op_products);
DELETE FROM erp_inventory_log WHERE product_id IN (SELECT product_id FROM op_products);
DELETE FROM erp_inventory_operation WHERE business_no IN (SELECT document_number FROM op_receipts);
DELETE FROM erp_inventory WHERE product_id IN (SELECT product_id FROM op_products);
DELETE FROM erp_product WHERE product_id IN (SELECT product_id FROM op_products);
DELETE FROM erp_supplier WHERE supplier_code='$tag';
DELETE FROM erp_customer WHERE customer_code='$tag';
COMMIT;
"@ | Out-Null
    }
}

function Invoke-OperationsChecks([Parameter(Mandatory)][string]$AdminToken) {
    Test-Operations $AdminToken
}
