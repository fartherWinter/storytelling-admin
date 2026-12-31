function Invoke-WarehouseChecks($AdminToken) {
    if ($env:COMPOSE_PROJECT_NAME -ne 'storytelling-acceptance') { throw 'Isolated acceptance environment required' }
    $code='TRAPI-'+[guid]::NewGuid().ToString('N')
    $tokens=@{admin=$AdminToken}
    function Id { [guid]::NewGuid().ToString() }
    function Call($Who,$Path,$Data=$null,[switch]$Deny) {
        $method=if($null -eq $Data){'GET'}else{'POST'}
        $reply=Invoke-Api "/erp/$Path" $method $tokens[$Who] $Data
        if($Deny){if($reply.code -eq '200'){throw "Not rejected: $Path"};return}
        if($reply.code -ne '200'){throw "$Who $method $Path failed: $($reply.code) $($reply.msg)"}
        return $reply.data
    }
    function Order($quantity){
        $o=Call operator 'trade/SALE/orders' @{id=Id;revision=0;partnerId=$customer;deliveryOn=$today;dueOn=$today;reason=$code;lines=@(@{productId=$p;warehouseId=$w;quantity=$quantity;price=15})}
        $path="trade/SALE/orders/$($o.id)"
        Call operator "$path/1/submit" @{} | Out-Null
        Call approver "$path/1/decision" @{approved=$true} | Out-Null
        return Call keeper $path
    }
    try {
        foreach($role in 'keeper','operator','approver','manager','finance'){$tokens[$role]=Get-AcceptanceToken $role $script:DevCredentials."${role}Password"}
        Invoke-DevSql @"
INSERT INTO erp_customer(customer_code,customer_name) VALUES('$code','$code');
INSERT INTO erp_product(product_code,product_name,unit,purchase_price,sale_price) VALUES('$code','$code','件',10,15),('$code-B','$code-B','件',10,15);
"@ | Out-Null
        $customer=[long](Invoke-DevSql "SELECT customer_id FROM erp_customer WHERE customer_code='$code'")
        $p=[long](Invoke-DevSql "SELECT product_id FROM erp_product WHERE product_code='$code'")
        $b=[long](Invoke-DevSql "SELECT product_id FROM erp_product WHERE product_code='$code-B'")
        $w=[long](Invoke-DevSql "SELECT id FROM erp_warehouse WHERE warehouse_code='A'")
        $target=[long](Invoke-DevSql "SELECT MIN(id) FROM erp_warehouse WHERE id<>$w")
        $today=[string](Invoke-DevSql 'SELECT CURRENT_DATE')
        $balance="SELECT CONCAT_WS(':',quantity,locked_quantity,available_quantity) FROM erp_inventory WHERE product_id=$p AND warehouse_id=$w"
        $batch=@{id=Id;batchNo=$code;productId=$p;warehouseId=$w;quantity=10}
        Call keeper wms/putaways $batch | Out-Null
        Call keeper wms/putaways $batch | Out-Null
        $sale=Order 8
        $hold=@{id=Id;orderId=$sale.order.id;lineId=$sale.lines[0].id;quantity=6}
        Call manager wms/reservations $hold -Deny
        Call keeper wms/reservations $hold | Out-Null
        Call keeper wms/reservations $hold | Out-Null
        $week=Call keeper "planning/schedule?productId=$p&sourceId=$w&targetId=$target"
        Assert-Check ((Invoke-DevSql $balance) -eq '10:6:4' -and $week[0].sourceDemand -eq 2) 'WMS: reserve 6/8 once; stock 10, available 4, net demand 2'
        $scenario=@{id=Id;name=$code;horizon=7;parameters=@{demandPct=100;pricePct=15;supplyDays=3;rejectPct=2;collectionDays=7}}
        $sid=Call manager scenarios/business $scenario
        $frozen=Call manager "scenarios/business/$sid/compare"
        Call admin "scenarios/business/$sid/compare" -Deny
        Call admin "scenarios/business/$sid/shortages?scenario=stress" -Deny
        Call admin "scenarios/business/$sid/review" -Deny
        $gap=(Call manager "scenarios/business/$sid/shortages?scenario=stress").rows | Where-Object document -eq $sale.order.orderNo
        Assert-Check ($gap.kind -eq 'SALE' -and $gap.held -eq 6 -and $gap.allocated -eq 10 -and $gap.shortage -eq 6) 'P48: held six plus four available for sale, not raw material procurement'
        Assert-Check ($frozen.result.baseline.days.Count -eq 7 -and $frozen.result.stress.risks -contains $sale.order.orderNo -and (Invoke-DevSql $balance) -eq '10:6:4') 'Projection: private frozen scenario, stress shortage and no stock effects'
        $ship=@{id=Id;revision=1;lines=@(@{lineId=$hold.lineId;quantity=4})}
        $path="trade/SALE/orders/$($hold.orderId)"
        Call keeper "$path/fulfill" $ship | Out-Null
        Call keeper "$path/fulfill" $ship | Out-Null
        Assert-Check ((Invoke-DevSql $balance) -eq '6:2:4') 'WMS: partial shipment and replay leave a reservation of two'
        Call operator "$path/close" @{revision=1;note='取消余量'} | Out-Null
        Assert-Check ((Invoke-DevSql $balance) -eq '6:0:6') 'WMS: closing releases remaining locks'
        $repeat=Call manager "scenarios/business/$sid/run" @{}
        $review=Call manager "scenarios/business/$sid/review"
        Assert-Check ($repeat.stress.shortage -eq $frozen.result.stress.shortage -and $repeat.baseline.revenue -eq $frozen.result.baseline.revenue -and $review.revenue -ge 60) 'Projection: replay uses frozen inputs; actual review sees shipment'
        $firstSale=$sale
        $sale=Order 3
        $hold=@{id=Id;orderId=$sale.order.id;lineId=$sale.lines[0].id;quantity=3}
        Call keeper wms/reservations $hold | Out-Null
        $pick=Call keeper wms/pick-lists @{id=Id;reservationId=$hold.id;wave=$code}
        Call keeper "wms/pick-lists/$pick/confirm" @{value='wrong'} -Deny
        Call keeper "wms/pick-lists/$pick/confirm" @{value=$code} | Out-Null
        $shipment=@{id=Id;pickId=$pick;carrier='承运测试';trackingNo=$code}
        Call keeper wms/shipments $shipment | Out-Null
        Call keeper wms/shipments $shipment | Out-Null
        Call keeper "wms/shipments/$($shipment.id)/sign" @{value='收货人'} | Out-Null
        $inbox=Call operator notifications
        $msg=$inbox|Where-Object title -like "*$code*"|Select-Object -First 1
        Call operator "notifications/$($msg.id)/read" @{} | Out-Null
        $matched=Call operator "search?keyword=$($sale.order.orderNo)&mine=true"
        $audit=Call keeper workbench/audit
        Assert-Check ((Invoke-DevSql $balance) -eq '3:0:3' -and $msg.id -and $matched.related -and $audit.action -contains 'POST /erp/wms/shipments') 'WMS: scan, ship once, sign, notify, audit and linked document search'
        $money="trade/settlements/$($firstSale.order.id)"
        Call finance $money @{id=Id;amount=60;refund=$false;note='收到部分交付货款'} | Out-Null
        $original=(Call keeper $path).movements[0].businessNo
        $returnLine=@{lineId=$firstSale.lines[0].id;quantity=1;originalNo=$original}
        $back=@{id=Id;revision=1;lines=@($returnLine);note='退一件'}
        Call keeper "$path/return" $back | Out-Null
        Call keeper "$path/return" $back | Out-Null
        $refund=Call finance $money @{id=Id;amount=15;refund=$true;note='原路退款'}
        Assert-Check ($refund.posted -eq 45 -and $refund.settled -eq 45 -and (Invoke-DevSql $balance) -eq '4:0:4') 'P47: shipped 4 + 3, returned 1 once, refund 15; available 4 and net sale 45'
        $reviewed=Call manager "scenarios/business/$sid/review"
        $net=$reviewed.execution | Where-Object document -eq $firstSale.order.orderNo
        Assert-Check ($net.expected -eq 8 -and $net.actual -eq 3 -and $net.difference -eq -5 -and $net.amount -eq 45 -and $net.status -ne '已完成') 'P50: net shipment and return matched by full number; another sale excluded'
        if([int](Invoke-DevSql 'SELECT COUNT(*) FROM erp_fin_book WHERE opened_at IS NOT NULL') -eq 0){
            Assert-Check ($null -eq $reviewed.cash -and $null -eq $reviewed.cashDifference) 'P50: unopened book has no cash comparison'
        }
        foreach($lot in @(@{name='late';amount=40;days=80},@{name='early';amount=60;days=14})){
            Call keeper wms/putaways @{id=Id;productId=$b;warehouseId=$w;batchNo="$code-$($lot.name)";quantity=$lot.amount;expiryDate=(Get-Date).AddDays($lot.days).ToString('yyyy-MM-dd')} | Out-Null
        }
        Call keeper wms/issues @{id=Id;productId=$b;warehouseId=$w;quantity=70;strategy='FEFO'} | Out-Null
        $left=Call keeper "wms/lots?keyword=$code-B"
        $trace=Call keeper "wms/trace/$code-early"
        Assert-Check ($left.quantity -eq 30 -and $left.batchNo -eq "$code-late" -and $trace.delta -contains -60) 'WMS: FEFO consumes 60 early and 10 late; trace agrees'
        $snapshot=Call admin workbench/overview
        $favorites=Invoke-Api '/erp/workbench/favorites' GET $AdminToken
        Assert-Check ($null -ne $snapshot.unread -and $favorites.code -eq '200') 'Desk: role-filtered queues and personal menu preferences'
    } finally {
        try {Remove-TradeData $code $tokens.approver}finally{
            foreach($role in $tokens.Keys){if($role -ne 'admin'){Invoke-Api /sys/login/logout POST $tokens[$role] | Out-Null}}
        }
    }
}
