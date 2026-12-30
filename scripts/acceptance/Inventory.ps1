function Close-ErpTestApprovals([string]$Code) {
    if ($Code -notmatch '^(INV|UIERP)-[a-zA-Z0-9-]{5,54}$') { throw 'Unexpected ERP fixture identifier' }
    $pending = Invoke-DevSql @"
SELECT plan_id FROM wf_transfer_approval WHERE state='PENDING'
AND JSON_UNQUOTE(JSON_EXTRACT(snapshot,'$.request.businessNo')) IN ('$Code-transfer','$Code-stale');
"@ 'storytelling_workflow'
    if (!$pending) { return }
    $reviewer = Get-AcceptanceToken 'approver' $script:DevCredentials.ApproverPassword
    try {
        foreach ($id in $pending) {
            $closed = Invoke-Api "/workflow/transfer-approvals/$id/decision" POST $reviewer @{approved=$false;comment='验收结束，关闭未处理的测试申请'}
            if ($closed.data.state -ne 'REJECTED') { throw 'Failed to close pending test transfer' }
        }
    } finally { Invoke-Api /sys/login/logout POST $reviewer | Out-Null }
}

function Remove-ErpFixture([string]$Code) {
    if ($Code -notmatch '^(INV|UIERP)-[a-zA-Z0-9-]{5,54}$') { throw 'Unexpected ERP fixture identifier' }
    Close-ErpTestApprovals $Code
    Invoke-DevSql @"
START TRANSACTION;
DELETE t FROM erp_stock_trace t JOIN erp_stock_detail d ON d.id=t.detail_id JOIN erp_stock_lot l ON l.id=d.lot_id JOIN erp_product p ON p.product_id=l.product_id WHERE p.product_code='$Code';
DELETE d FROM erp_stock_detail d JOIN erp_stock_lot l ON l.id=d.lot_id JOIN erp_product p ON p.product_id=l.product_id WHERE p.product_code='$Code';
DELETE l FROM erp_stock_lot l JOIN erp_product p ON p.product_id=l.product_id WHERE p.product_code='$Code';
DELETE t FROM erp_transfer_plan t JOIN erp_product p ON p.product_id=t.product_id WHERE p.product_code='$Code';
DELETE b FROM erp_simulation_branch b JOIN erp_simulation s ON b.simulation_id=s.id JOIN erp_product p ON p.product_id=s.product_id WHERE p.product_code='$Code';
DELETE s FROM erp_simulation s JOIN erp_product p ON p.product_id=s.product_id WHERE p.product_code='$Code';
DELETE o FROM domain_event_outbox o JOIN erp_product p ON p.product_id=o.product_id WHERE p.product_code='$Code';
DELETE f FROM report_inventory_fact f JOIN erp_product p ON p.product_id=f.product_id WHERE p.product_code='$Code';
DELETE e FROM erp_inventory_event e JOIN erp_product p ON p.product_id=e.product_id WHERE p.product_code='$Code';
DELETE l FROM erp_inventory_log l JOIN erp_product p ON p.product_id=l.product_id WHERE p.product_code='$Code';
DELETE FROM erp_inventory_operation WHERE business_no LIKE '$Code-%';
DELETE i FROM erp_inventory i JOIN erp_product p ON p.product_id=i.product_id WHERE p.product_code='$Code';
DELETE FROM erp_product WHERE product_code='$Code';
DELETE FROM erp_supplier WHERE supplier_code='$Code';
DELETE FROM erp_customer WHERE customer_code='$Code';
COMMIT;
"@ | Out-Null
}

function Remove-ErpBrowserData([string]$RunId) {
    $safe = ($RunId -replace '[^a-zA-Z0-9-]', '')
    Remove-ErpFixture ('UIERP-' + $safe.Substring(0, [math]::Min($safe.Length, 54)))
}

function Invoke-RecoveryChecks($Token) {
    Read-ProcessMap
    Assert-Check (!!(Get-OwnedProcess report)) 'Recovery uses the acceptance Report process'
    try {
        Stop-AcceptanceApp report
        Invoke-InventoryChecks $Token -Recovery
    } finally {
        if (!(Get-OwnedProcess report)) { Restart-AcceptanceApp report }
    }
}

function Invoke-InventoryChecks($Token, [switch]$Recovery) {
    $code = 'INV-' + [guid]::NewGuid().ToString('N')
    $keeper = $approver = $null
    function Post-Stock($path, $body, $actor = $Token) {
        Invoke-Api -Path "/erp/$path" -Token $actor -Method POST -Body $body
    }
    function Get-Balance($warehouse) {
        $page = Invoke-Api -Path '/erp/inventory/page' -Method POST -Token $Token -Form -Body @{current=1;size=10;productId=$product;warehouseId=$warehouse}
        if ($page.code -ne '200' -or $page.data.total -ne 1) { throw 'Expected one stock position' }
        return $page.data.records[0]
    }
    function Count-Warnings {
        $alerts = Invoke-Api -Path '/erp/inventory/alerts' -Method GET -Token $Token
        if ($alerts.code -ne '200') { throw 'Failed to read stock warnings' }
        return @($alerts.data.lowStockList | Where-Object { $_.productId -eq $product -and $_.warehouseId -eq $a }).Count
    }
    function Wait-InventoryFacts {
        $limit = [datetime]::UtcNow.AddSeconds(30)
        do {
            $projection = Invoke-DevSql @"
SELECT COUNT(*) FROM domain_event_outbox o JOIN erp_inventory_event e
ON o.product_id=e.product_id AND o.revision=e.revision
JOIN erp_inventory_log l ON l.product_id=e.product_id AND l.document_number=e.business_no
JOIN report_inventory_fact f ON f.product_id=e.product_id AND f.revision=e.revision AND f.warehouse_id=l.warehouse_id
WHERE o.product_id=$product AND o.published_at IS NOT NULL AND f.delta=l.change_quantity AND f.quantity=l.after_quantity;
"@
            if ([int]$projection -eq 56) { return $true }
            Start-Sleep -Milliseconds 500
        } while ([datetime]::UtcNow -lt $limit)
        return $false
    }
    try {
        $warehouses = (Invoke-Api -Method GET -Path '/erp/inventory/warehouses' -Token $Token).data
        $a = [long]($warehouses | Where-Object warehouseCode -eq 'A').id
        $b = [long]($warehouses | Where-Object warehouseCode -eq 'B').id
        Assert-Check ($a -gt 0 -and $b -gt 0 -and $a -ne $b) 'Inventory two active warehouses'
        $created = Post-Stock 'product/add' @{productCode=$code;productName=$code;status=1;minStock=48;maxStock=150;unit='pcs';purchasePrice=5}
        $product = [long](Invoke-DevSql "SELECT product_id FROM erp_product WHERE product_code='$code';")
        Assert-Check ($created.data -eq 1 -and $product -gt 0) 'Inventory test product persisted'
        $stock = "product/stock/$product"
        $in = @{warehouseId=$a;quantity=100;type='in';businessNo="$code-in";reason='receipt'}
        $receipt = Post-Stock $stock $in
        $replay = Post-Stock $stock $in
        $changed = Post-Stock $stock (@{warehouseId=$a;quantity=200;type='in';businessNo="$code-in"})
        Assert-Check ($receipt.data -eq 1 -and $replay.data -eq 1 -and $changed.code -ne '200' -and (Get-Balance $a).quantity -eq 100) 'Inventory receipt, replay and conflicting reuse'
        $issued = Post-Stock $stock @{warehouseId=$a;quantity=20;type='out';businessNo="$code-out"}
        Assert-Check ($issued.data -eq 1 -and (Get-Balance $a).quantity -eq 80) 'Inventory A 100 - 20 = 80'
        $days = @(1..7 | ForEach-Object { @{sourceIn=0;targetIn=0;sourceDemand=45*([int]($_ -eq 5));targetDemand=30*([int]($_ -eq 3))} })
        $spec = @{productId=$product;revision=2;assumptions=@{sourceId=$a;targetId=$b;days=$days}}
        $keeper = Get-AcceptanceToken 'keeper' $script:DevCredentials.KeeperPassword
        $scenario = (Post-Stock 'simulations' $spec $keeper).data
        foreach ($qty in 20,30,40) {
            $comparison = (Post-Stock "simulations/$($scenario.id)/branches" @{quantity=$qty} $keeper).data
        }
        Assert-Check (($comparison.branches.result.shortage -join ',') -eq '0,5,10,30' -and ($comparison.branches.result.quantity -join ',') -eq '30,40,20,0' -and (Get-Balance $a).quantity -eq 80) 'Chronos four ordered branches without posting stock'
        $transfer = @{productId=$product;revision=2;warehouseId=$a;targetWarehouseId=$b;quantity=30;businessNo="$code-transfer";reason='rebalance';branchId=$comparison.branches[0].id}
        $direct = Post-Stock 'inventory/transfer' @{productId=$product;warehouseId=$a;targetWarehouseId=$b;quantity=30;businessNo="$code-direct"}
        Assert-Check ($direct.code -ne '200' -and $direct.msg -like '*调拨申请*') 'Legacy transfer payload requires approval'
        $plan = (Post-Stock 'transfer-plans' $transfer $keeper).data
        $path = "transfer-plans/$($plan.id)"
        $first = Post-Stock "$path/submit" @{} $keeper
        $second = Post-Stock "$path/submit" @{} $keeper
        Assert-Check ($first.data.state -eq 'PENDING' -and $first.data.instanceId -eq $second.data.instanceId) 'Single Flowable task on submit retry'
        $decision = "/workflow/transfer-approvals/$($plan.id)/decision"
        Assert-Check ((Post-Stock "$path/execute" @{} $keeper).msg -like '*尚未通过审批*') 'Keeper cannot execute before approval'
        $approver = Get-AcceptanceToken 'approver' $script:DevCredentials.ApproverPassword
        $approved = Invoke-Api -Path $decision -Token $approver -Body @{approved=$true}
        Assert-Check ($approved.data.state -eq 'APPROVED' -and (Get-Balance $a).quantity -eq 80) 'Approval alone does not move stock'
        $proxy = Post-Stock "$path/execute" @{}
        $before = (Invoke-Api "/erp/inventory/replay?productId=$product" GET $Token).data
        Assert-Check ($proxy.code -ne '200' -and $proxy.msg -like '*调拨申请不存在*' -and $before.revision -eq 2 -and
            $before.positions."$a".quantity -eq 80 -and !$before.positions."$b") 'Admin cannot execute an approved keeper plan; still V2, A 80 B 0'
        $moved = Post-Stock "$path/execute" @{} $keeper
        $again = Post-Stock "$path/execute" @{} $keeper
        Assert-Check ($moved.data.state -eq 'EXECUTED' -and $again.data.state -eq 'EXECUTED' -and (Get-Balance $a).quantity -eq 50 -and (Get-Balance $b).quantity -eq 30) 'Inventory idempotent transfer A 50 B 30'
        $at = (Invoke-Api -Path "/erp/inventory/replay?productId=$product" -Method GET -Token $Token).data
        Assert-Check ($at.revision -eq 3 -and $at.positions."$a".quantity -eq 50 -and $at.positions."$b".quantity -eq 30) 'Keeper retry leaves both transfer legs at V3'
        $take = @(@{productId=$product;warehouseId=$a;quantity=48;businessNo="$code-take"})
        $counted = Post-Stock 'inventory/stocktake' $take
        Assert-Check ($counted.data -eq 1 -and (Get-Balance $a).quantity -eq 48 -and (Count-Warnings) -eq 1) 'Inventory absolute stocktake A 48 raises warning'
        $review = (Invoke-Api -Path "/erp/simulations/$($scenario.id)/branches/$($comparison.branches[0].id)/review" -Method GET -Token $keeper).data
        Assert-Check ($review.Count -eq 1 -and $review[0].partial -and $review[0].sourceGap -eq -2 -and $review[0].targetGap -eq 0 -and $review[0].movements.Count -eq 3) 'Review attributes balance gaps to post-baseline movements only'
        $badBatch = @(
            @{productId=$product;warehouseId=$a;quantity=0;businessNo="$code-rollback"},
            @{productId=$product;warehouseId=-1;quantity=0;businessNo="$code-rollback"}
        )
        $invalid = Post-Stock 'inventory/stocktake' $badBatch
        $rollback = Invoke-DevSql "SELECT COUNT(*) FROM erp_inventory_operation WHERE business_no='$code-rollback';"
        Assert-Check ($invalid.code -ne '200' -and [int]$rollback -eq 0 -and (Get-Balance $a).quantity -eq 48) 'Inventory failed batch rolls back prior quantities, operations and logs'
        $denied = Post-Stock 'transfer-plans' @{productId=$product;revision=4;warehouseId=$a;targetWarehouseId=$b;quantity=49;businessNo="$code-excess";reason='excess'}
        Assert-Check ($denied.code -ne '200' -and (Get-Balance $a).quantity -eq 48 -and (Get-Balance $b).quantity -eq 30) 'Inventory insufficient transfer leaves both warehouses intact'
        $history = (Post-Stock "inventory/history/$product" @{}).data
        $stored = Invoke-DevSql "SELECT COUNT(*) FROM erp_inventory_log WHERE product_id=$product AND before_quantity + change_quantity = after_quantity;"
        Assert-Check ($history.Count -eq 5 -and $history[0].afterQuantity -eq 48 -and [int]$stored -eq 5) 'Inventory five balanced journal entries for four operations'
        $stale = (Post-Stock 'transfer-plans' @{productId=$product;revision=4;warehouseId=$a;targetWarehouseId=$b;quantity=1;businessNo="$code-stale";reason='check stale'}).data
        $null = Post-Stock "transfer-plans/$($stale.id)/submit" @{}
        $self = Invoke-Api -Path "/workflow/transfer-approvals/$($stale.id)/decision" -Token $Token -Body @{approved=$true}
        Assert-Check ($self.HttpStatus -eq 403) 'Admin cannot approve their own plan'
        $null = Invoke-Api -Path "/workflow/transfer-approvals/$($stale.id)/decision" -Token $approver -Body @{approved=$true}
        $adjusted = Post-Stock 'inventory/adjust' @{productId=$product;warehouseId=$a;quantity=50;businessNo="$code-adjust"}
        Assert-Check ((Post-Stock "transfer-plans/$($stale.id)/execute" @{}).data.state -eq 'STALE') 'Changed revision invalidates approval'
        Assert-Check ($adjusted.data -eq 1 -and (Get-Balance $a).quantity -eq 50 -and (Count-Warnings) -eq 0) 'Inventory absolute adjustment to 50 clears warning'

        # Synchronize 100 actual worker runspaces before dispatch, not 100 serial requests.
        $url = "$script:ApiBaseURL/erp/$stock"
        $gate = [Threading.CountdownEvent]::new(100)
        try {
            $responses = @(1..100 | ForEach-Object -Parallel {
                $barrier = $using:gate
                $payload = @{warehouseId=$using:a;type='out';quantity=1;businessNo="$using:code-worker-$_"} | ConvertTo-Json -Compress
                [void]$barrier.Signal()
                if (!$barrier.Wait(45000)) { throw 'Inventory worker start barrier timeout' }
                $res = Invoke-RestMethod -Uri $using:url -Method Post -ContentType 'application/json' -Body $payload `
                    -Headers @{token=$using:Token} -SkipHttpErrorCheck -TimeoutSec 60
                if ($res.code -eq '200' -and $res.data -eq 1) { 'accepted' }
                elseif ($res.msg -like '*库存不足*') { 'insufficient' }
                else { 'unexpected' }
            } -ThrottleLimit 100)
        } finally { $gate.Dispose() }
        $wins = @($responses | Where-Object { $_ -eq 'accepted' }).Count
        $losses = @($responses | Where-Object { $_ -eq 'insufficient' }).Count
        $final = Get-Balance $a
        $workerLogs = Invoke-DevSql "SELECT COUNT(*) FROM erp_inventory_log WHERE product_id=$product AND document_number LIKE '$code-worker-%' AND change_quantity=-1;"
        $other = Get-Balance $b
        $concurrency = if ($Recovery) { 'recovery-concurrency.json' } else { 'inventory-concurrency.json' }
        [ordered]@{
            recordedAt = [datetime]::UtcNow.ToString('o'); productCode=$code; workers=100; initialQuantity=50
            accepted=$wins; insufficient=$losses; unexpected=100-$wins-$losses
            warehouseA=$final.quantity; warehouseB=$other.quantity; availableA=$final.availableQuantity
            lockedA=$final.lockedQuantity; postedDeductions=[int]$workerLogs
        } | ConvertTo-Json | Set-Content -Path (Join-Path $script:ReportDir $concurrency) -Encoding UTF8
        Assert-Check ($wins -eq 50 -and $losses -eq 50) "Inventory concurrent 100 x 1 from 50: $wins committed, $losses insufficient"
        Assert-Check ($final.quantity -eq 0 -and $final.availableQuantity -eq 0 -and $final.lockedQuantity -eq 0 -and [int]$workerLogs -eq 50 -and $other.quantity -eq 30) 'Inventory final balance A 0 B 30, exactly 50 posted deductions'
        if ($Recovery) {
            $queued = Invoke-DevSql @"
SELECT COUNT(*), (SELECT COUNT(*) FROM report_inventory_fact WHERE product_id=$product)
FROM domain_event_outbox WHERE product_id=$product;
"@
            Assert-Check ($queued -eq "55`t0" -and !(Test-Port $script:PortMap.report)) '55 events committed while Report is offline, no projected rows'
            $timer = [Diagnostics.Stopwatch]::StartNew()
            Restart-AcceptanceApp report
            $startupMs = $timer.ElapsedMilliseconds
        }
        Assert-Check (Wait-InventoryFacts) 'RabbitMQ projected 55 events into 56 balanced warehouse facts'
        if ($Recovery) { $catchupMs = $timer.ElapsedMilliseconds }
        # Remove one test leg and resend the transfer. This proves both recovery and duplicate handling.
        Invoke-DevSql "DELETE FROM report_inventory_fact WHERE product_id=$product AND revision=3 AND warehouse_id=$b;" | Out-Null
        Assert-Check ((Invoke-Api '/report/api/inventory-activity/pending' GET $Token).data -ge 1) 'Report detects an incomplete transfer'
        Invoke-DevSql "UPDATE domain_event_outbox SET published_at=NULL WHERE product_id=$product AND revision=3;" | Out-Null
        Assert-Check (Wait-InventoryFacts) 'Re-delivery restores the missing leg without double-counting its counterpart'
        if ($Recovery) {
            $finalState = Invoke-DevSql @"
SELECT COUNT(*),SUM(published_at IS NULL),(SELECT COUNT(*) FROM report_inventory_fact WHERE product_id=$product)
FROM domain_event_outbox WHERE product_id=$product;
"@
            Assert-Check ($finalState -eq "55`t0`t56") 'All 55 published, zero waiting, exactly 56 facts after retry'
            [ordered]@{
                events=55; offlineFacts=0; startupMs=$startupMs; catchupIncludingStartupMs=$catchupMs
                pending=0; factsAfterRetry=56; replayedRevision=3
            } | ConvertTo-Json | Set-Content -Path "$script:ReportDir/recovery.json" -Encoding UTF8
        }
        $activity = Invoke-Api '/report/api/inventory-activity' GET $Token
        Assert-Check ($activity.code -eq '200' -and $activity.data.Count -ge 2) 'Report center serves projected warehouse activity'
    } finally {
        Remove-ErpFixture $code
        if ($keeper) { Invoke-Api /sys/login/logout POST $keeper | Out-Null }
        if ($approver) { Invoke-Api /sys/login/logout POST $approver | Out-Null }
    }
}
