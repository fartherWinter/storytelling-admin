function Remove-ErpFixture([string]$Code) {
    if ($Code -notmatch '^(INV|UIERP)-[a-zA-Z0-9-]{5,54}$') { throw 'Unexpected ERP fixture identifier' }
    Invoke-DevSql @"
START TRANSACTION;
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

function Invoke-InventoryChecks($Token) {
    $code = 'INV-' + [guid]::NewGuid().ToString('N')
    function Post-Stock($path, $body) {
        Invoke-Api -Path "/erp/$path" -Token $Token -Method POST -Body $body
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
        $transfer = @{productId=$product;warehouseId=$a;targetWarehouseId=$b;quantity=30;businessNo="$code-transfer"}
        $moved = Post-Stock 'inventory/transfer' $transfer
        $again = Post-Stock 'inventory/transfer' $transfer
        Assert-Check ($moved.data -eq 1 -and $again.data -eq 1 -and (Get-Balance $a).quantity -eq 50 -and (Get-Balance $b).quantity -eq 30) 'Inventory idempotent transfer A 50 B 30'
        $take = @(@{productId=$product;warehouseId=$a;quantity=48;businessNo="$code-take"})
        $counted = Post-Stock 'inventory/stocktake' $take
        Assert-Check ($counted.data -eq 1 -and (Get-Balance $a).quantity -eq 48 -and (Count-Warnings) -eq 1) 'Inventory absolute stocktake A 48 raises warning'
        $badBatch = @(
            @{productId=$product;warehouseId=$a;quantity=0;businessNo="$code-rollback"},
            @{productId=$product;warehouseId=-1;quantity=0;businessNo="$code-rollback"}
        )
        $invalid = Post-Stock 'inventory/stocktake' $badBatch
        $rollback = Invoke-DevSql "SELECT COUNT(*) FROM erp_inventory_operation WHERE business_no='$code-rollback';"
        Assert-Check ($invalid.code -ne '200' -and [int]$rollback -eq 0 -and (Get-Balance $a).quantity -eq 48) 'Inventory failed batch rolls back prior quantities, operations and logs'
        $denied = Post-Stock 'inventory/transfer' @{productId=$product;warehouseId=$a;targetWarehouseId=$b;quantity=49;businessNo="$code-excess"}
        Assert-Check ($denied.code -ne '200' -and (Get-Balance $a).quantity -eq 48 -and (Get-Balance $b).quantity -eq 30) 'Inventory insufficient transfer leaves both warehouses intact'
        $history = (Post-Stock "inventory/history/$product" @{}).data
        $stored = Invoke-DevSql "SELECT COUNT(*) FROM erp_inventory_log WHERE product_id=$product AND before_quantity + change_quantity = after_quantity;"
        Assert-Check ($history.Count -eq 5 -and $history[0].afterQuantity -eq 48 -and [int]$stored -eq 5) 'Inventory five balanced journal entries for four operations'
        $adjusted = Post-Stock 'inventory/adjust' @{productId=$product;warehouseId=$a;quantity=50;businessNo="$code-adjust"}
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
        [ordered]@{
            recordedAt = [datetime]::UtcNow.ToString('o'); productCode=$code; workers=100; initialQuantity=50
            accepted=$wins; insufficient=$losses; unexpected=100-$wins-$losses
            warehouseA=$final.quantity; warehouseB=$other.quantity; availableA=$final.availableQuantity
            lockedA=$final.lockedQuantity; postedDeductions=[int]$workerLogs
        } | ConvertTo-Json | Set-Content -Encoding utf8 (Join-Path $script:ReportDir 'inventory-concurrency.json')
        Assert-Check ($wins -eq 50 -and $losses -eq 50) "Inventory concurrent 100 x 1 from 50: $wins committed, $losses insufficient"
        Assert-Check ($final.quantity -eq 0 -and $final.availableQuantity -eq 0 -and $final.lockedQuantity -eq 0 -and [int]$workerLogs -eq 50 -and $other.quantity -eq 30) 'Inventory final balance A 0 B 30, exactly 50 posted deductions'
    } finally {
        Remove-ErpFixture $code
    }
}
