# Dedicated product codes keep the planning checks independent of the current demo inventory.
function Test-Planning {
    $fixture = 'INV-' + [guid]::NewGuid().ToString('N')
    $codes = @("$fixture-A","$fixture-B")
    $keeper = $approver = $manager = $admin = $null
    $plans = @()
    try {
        $keeper = Get-AcceptanceToken keeper $script:DevCredentials.KeeperPassword
        $approver = Get-AcceptanceToken approver $script:DevCredentials.ApproverPassword
        $manager = Get-AcceptanceToken manager $script:DevCredentials.ManagerPassword
        $admin = Get-AcceptanceToken
        $warehouses = (Invoke-Api '/erp/inventory/warehouses' GET $keeper).data
        $a = [long]($warehouses | Where-Object warehouseCode -eq A).id
        $b = [long]($warehouses | Where-Object warehouseCode -eq B).id
        $ids = @()
        foreach ($code in $codes) {
            $created = Invoke-Api '/erp/product/add' POST $admin @{productCode=$code;productName=$code;status=1;minStock=10;maxStock=100;unit='pcs';purchasePrice=5}
            $id = [long](Invoke-DevSql "SELECT product_id FROM erp_product WHERE product_code='$code';")
            $stock = Invoke-Api "/erp/product/stock/$id" POST $keeper @{warehouseId=$a;quantity=80;type='in';businessNo="$code-in"}
            Assert-Check ($created.code -eq '200' -and $stock.code -eq '200') "Planning: setup $code"
            $ids += $id
        }
        $id = $ids[0]
        $sku = [long](Invoke-DevSql @"
INSERT INTO mall_product(product_code,product_name,category_id,unit,sale_price,stock)
    SELECT '$fixture','$fixture',id,'件',1,40 FROM mall_category WHERE category_code='OFFICE';
SET @p=LAST_INSERT_ID();
INSERT INTO mall_product_sku(product_id,sku_code,sku_name,sale_price,stock,status,is_default,create_time)
    VALUES(@p,'$fixture','test',1,40,1,1,CURRENT_DATE-INTERVAL 65 DAY);
SET @sku=LAST_INSERT_ID();
INSERT INTO mall_order(order_sn,user_id,status,total_amount,pay_amount,payment_time)
    SELECT '$fixture',id,3,3,3,CURRENT_DATE-INTERVAL 7 DAY FROM mall_user WHERE username='buyerA';
INSERT INTO mall_sub_order(order_id,order_sn,product_id,product_sku_id,product_quantity) VALUES(LAST_INSERT_ID(),'$fixture',@p,@sku,3);
INSERT INTO erp_trade_order(id,order_no,kind,state,revision,owner_id,partner_id,partner_name,delivery_on,due_on,reason,total)
    VALUES(UUID(),'$fixture','PURCHASE','PARTIAL',2,1,1,'验收',CURRENT_DATE+INTERVAL 1 DAY,CURRENT_DATE+INTERVAL 7 DAY,'验收',10);
INSERT INTO erp_trade_line(order_id,revision,product_id,warehouse_id,product_code,product_name,warehouse_name,price,quantity,fulfilled)
    SELECT id,1,$id,$b,'$fixture','$fixture','B',1,30,0 FROM erp_trade_order WHERE order_no='$fixture'
    UNION ALL SELECT id,2,$id,$b,'$fixture','$fixture','B',1,10,4 FROM erp_trade_order WHERE order_no='$fixture';
SELECT @sku;
"@)
        $dates = (Invoke-DevSql "SELECT CURRENT_DATE,CURRENT_DATE-INTERVAL 56 DAY,CURRENT_DATE-INTERVAL 14 DAY;") -split "`t"
        $mapping = @{skuId=$sku;productId=$id;warehouseId=$b;effectiveFrom=$dates[1];completeFrom=$dates[2]}
        $mapped = Invoke-Api '/erp/planning/mappings' POST $keeper $mapping
        $duplicate = Invoke-Api '/erp/planning/mappings' POST $keeper $mapping
        $mapId = (Invoke-Api "/erp/planning/mappings?productId=$id&targetId=$b" GET $keeper).data[0].id
        Assert-Check ($mapped.code -eq '200' -and $duplicate.code -ne '200' -and $mapId -gt 0) 'Planning: effective SKU intervals cannot overlap'
        $snapshot = (Invoke-Api "/erp/planning/snapshot?mappingId=$mapId&productId=$id&targetId=$b" GET $keeper).data
        Assert-Check ($snapshot.sales.Count -eq 56 -and $snapshot.sales[41] -eq -1 -and $snapshot.sales[42] -eq 0 -and $snapshot.sales[49] -eq 3) 'Planning: paid quantities, unknown collection dates and known zero days'
        $alerts = (Invoke-Api "/erp/planning/alerts?keyword=$fixture" GET $manager).data
        $items = (Invoke-Api "/erp/planning/items?keyword=$fixture&sourceId=$a&targetId=$b" GET $keeper).data
        Assert-Check ($alerts.total -eq 1 -and $alerts.records[0].missing -and $alerts.records[0].available -eq 0 -and $items.total -eq 2 -and $items.records[0].sourceAvailable -eq 80) 'Planning: only assigned missing positions raise alerts; target search includes both'
        $schedule = (Invoke-Api "/erp/planning/schedule?productId=$id&sourceId=$a&targetId=$b" GET $keeper).data
        Assert-Check ($schedule.Count -eq 7 -and $schedule[1].targetIn -eq 6) 'Planning: only open quantity of the current approved trade revision'
        $runKey = [guid]::NewGuid().ToString()
        foreach ($index in 0,1) {
            $id = $ids[$index]
            $days = @(1..7 | ForEach-Object { @{sourceIn=0;targetIn=0;sourceDemand=45*([int]($_ -eq 5));targetDemand=30*([int]($_ -eq 3))} })
            $request = @{runKey=$runKey;name=$fixture;mode='BATCH';amounts=@(20,30,40);unitFee=1.25
                input=@{productId=$id;revision=1;assumptions=@{sourceId=$a;targetId=$b;days=$days}}}
            if ($index -eq 0) {
                $request.origin=@{kind='ONLINE';skuCode=$fixture;mappingId=$mapId;cutoff=$dates[0];original=@(3,0,0,0,0,0,0)}
                $request.schedule=$schedule
                $days[1].targetIn=6
                Assert-Check ((Invoke-Api '/erp/planning/runs' POST $manager $request).HttpStatus -eq 403) 'Planning: manager is read-only'
            }
            $run = (Invoke-Api '/erp/planning/runs' POST $keeper $request).data
            $retry = (Invoke-Api '/erp/planning/runs' POST $keeper $request).data
            Assert-Check ($run.baseline.id -and $run.baseline.id -eq $retry.baseline.id -and $run.stress.Count -eq 3 -and $run.baseline.branches[0].result.quantity -eq 30) "Planning: frozen stress group and retry for item $index"
            $draft = @{businessNo="$($codes[$index])-transfer";productId=$id;warehouseId=$a;targetWarehouseId=$b;quantity=30;revision=1;reason='P15';branchId=$run.stress[1].branches[0].id}
            Assert-Check ((Invoke-Api '/erp/transfer-plans' POST $keeper $draft).code -ne '200') 'Planning: pressure-only choices cannot create drafts'
            $draft.branchId=$run.baseline.branches[0].id
            $plan = (Invoke-Api '/erp/transfer-plans' POST $keeper $draft).data
            $plans += $plan
            $approval = (Invoke-Api "/erp/transfer-plans/$($plan.id)/submit" POST $keeper @{}).data
            Assert-Check ($approval.state -eq 'PENDING' -and $approval.plan.evidence.fee -eq 37.5 -and $approval.plan.evidence.noTransfer -gt $approval.plan.evidence.selected) 'Planning: server freezes costs and counterfactual in approval'
            $accepted = Invoke-Api "/workflow/transfer-approvals/$($plan.id)/decision" POST $approver @{approved=$true}
            Assert-Check ($accepted.data.state -eq 'APPROVED') "Planning: independently approve item $index"
        }
        $history = (Invoke-Api "/erp/planning/batches/$runKey" GET $keeper).data
        Assert-Check ($history.Count -eq 2 -and $history[0].run.origin.original[0] -eq 3 -and $history[0].run.input.assumptions.days[2].targetDemand -eq 30 -and
            (Invoke-Api "/erp/planning/batches/$runKey" GET $manager).data.Count -eq 0) 'Planning: private batch restores source and edits'
        $null = Invoke-Api "/erp/product/stock/$($ids[1])" POST $keeper @{warehouseId=$a;quantity=1;type='in';businessNo="$($codes[1])-changed"}
        $stale = Invoke-Api "/erp/transfer-plans/$($plans[1].id)/execute" POST $keeper @{}
        $ok = Invoke-Api "/erp/transfer-plans/$($plans[0].id)/execute" POST $keeper @{}
        $again = Invoke-Api "/erp/transfer-plans/$($plans[0].id)/execute" POST $keeper @{}
        $actual = Invoke-DevSql "SELECT (SELECT stock FROM mall_product_sku WHERE id=$sku),COUNT(*),SUM(change_quantity) FROM erp_inventory_log WHERE document_number='$($codes[0])-transfer';"
        Assert-Check ($stale.data.state -eq 'STALE' -and $ok.data.state -eq 'EXECUTED' -and $again.data.state -eq 'EXECUTED' -and $actual -eq "40`t2`t0") 'Planning: only the changed product expires; two stock legs once; shop untouched'
    } finally {
        Invoke-DevSql @"
START TRANSACTION;
DELETE l FROM erp_trade_line l JOIN erp_trade_order o ON o.id=l.order_id WHERE o.order_no='$fixture';
DELETE FROM erp_trade_order WHERE order_no='$fixture';
DELETE d FROM erp_demand_mapping d JOIN mall_product_sku s ON s.id=d.sku_id WHERE s.sku_code='$fixture';
DELETE FROM mall_sub_order WHERE order_sn='$fixture';
DELETE FROM mall_order WHERE order_sn='$fixture';
DELETE FROM mall_product_sku WHERE sku_code='$fixture';
DELETE FROM mall_product WHERE product_code='$fixture';
COMMIT;
"@ | Out-Null
        foreach ($code in $codes) { Remove-ErpFixture $code }
        foreach ($token in $keeper,$approver,$manager,$admin) { if ($token) { Invoke-Api /sys/login/logout POST $token | Out-Null } }
    }
}
