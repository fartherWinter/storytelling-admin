# Use real back-office and buyer sessions. Fixtures are independent from the demand snapshot checks.
function Test-MallAdmin {
    $ops = Get-AcceptanceToken mallops $script:DevCredentials.MallopsPassword
    $manager = Get-AcceptanceToken manager $script:DevCredentials.ManagerPassword
    $other = Get-AcceptanceToken operator $script:DevCredentials.OperatorPassword
    $buyer = Get-MallIdentity 'A'
    $key = 'P16-' + [guid]::NewGuid().ToString('N')
    function Staff($method,$path,$data,$token=$ops) {
        Invoke-Api -Method $method -Path "/mall/$path" -Body $data -Token $token
    }
    function Order($name) {
        $receipt = (Staff POST 'orders' @{skuId=$sku;orderNo="$key-$name";quantity=2} $buyer.token).data
        if (!$receipt.id -or $receipt.amount -ne 37) { throw "Mall order creation failed: $name" }
        $paid = Staff POST "orders/$($receipt.id)/simulate-payment" $null $buyer.token
        if ($paid.data.status -ne 1) { throw "Mall order payment failed: $name" }
        $receipt.id
    }
    function Ship($id,$tracking) {
        Staff POST "admin/orders/$id/ship" @{carrier='验收物流';trackingNo=$tracking}
    }
    function Start-Case($id,$kind,$amount) {
        Staff POST "admin/orders/$id/returns" @{kind=$kind;amount=$amount;reason='验收售后'}
    }
    function Process-Case($ticket,$step,$evidence=@{}) {
        Staff POST "admin/returns/$ticket/$step" $evidence
    }
    function Stock { (Staff GET "product-sku/$sku").data.stock }
    try {
        Assert-Check ((Staff GET 'admin/summary' $null $other).HttpStatus -eq 403 -and
            (Staff GET 'admin/summary' $null $buyer.token).HttpStatus -eq 403 -and
            (Staff GET 'admin/summary' $null $manager).code -eq '200') 'Mall back office excludes buyers and unassigned employees'
        $categoryBody = @{code=$key;name='验收分类';status=1}
        Assert-Check ((Staff POST 'admin/categories' $categoryBody $manager).HttpStatus -eq 403 -and
            (Staff POST 'admin/categories' $categoryBody).code -eq '200') 'Mall operations can manage categories; manager read only'
        $category = ((Staff GET 'admin/categories').data | Where-Object code -eq $key).id
        $product = (Staff POST 'product' @{productName=$key;productCode=$key;categoryId=$category;salePrice=15;unit='件'}).data
        $sku = (Staff POST 'product-sku' @{skuName='蓝色';skuCode=$key;stock=20;productId=$product;salePrice=15;skuAttributes='蓝色 / A5'}).data
        $price = Staff PUT 'product-sku/batch/price' @(@{skuId=$sku;salePrice=18.5})
        $stockChange = Staff PUT 'product-sku/batch/stock' @(@{skuId=$sku;operationType='in';stockQuantity=1})
        $catalog = (Staff GET "admin/products?keyword=$key&categoryId=$category").data
        Assert-Check ($price.code -eq '200' -and $stockChange.code -eq '200' -and $catalog.total -eq 1 -and
            $catalog.records[0].price -eq 18.5 -and $catalog.records[0].stock -eq 21) 'Mall catalog reflects SKU price and stock edits'
        $item = @{name=$key;categoryId=$category;unit='件';status=0}
        $off = Staff PUT "admin/products/$product" $item
        $invisible = Staff GET "product/$product" $null $buyer.token
        $item.status = 1
        Assert-Check ($off.code -eq '200' -and $invisible.code -ne '200' -and
            (Staff PUT "admin/products/$product" $item).code -eq '200') 'Mall delisting hides products from buyers and relisting restores availability'
        $beforeErp = Invoke-DevSql "SELECT inventory_revision FROM erp_product WHERE product_code='CHRONOS-01';"
        $id = Order 'return'
        $bad = Staff POST "admin/orders/$id/ship" @{carrier='验收物流'}
        Assert-Check ($bad.code -ne '200' -and (Staff GET "admin/orders/$id").data.order.status -eq 1 -and
            (Ship $id "$key-ship").code -eq '200' -and (Ship $id "$key-ship").code -ne '200') 'Mall shipment requires tracking and commits once'
        $received = Staff POST "orders/$id/receive" $null $buyer.token
        $review = (Staff POST 'product-review' @{orderId=$id;productId=$product;skuId=$sku;content=$key;rating=2} $buyer.token).data
        $negative = (Staff GET "admin/reviews?keyword=$key&negative=true&status=0").data
        Assert-Check ($received.data.status -eq 3 -and $negative.total -eq 1 -and
            (Staff POST "admin/reviews/$review/reply" @{content='过早回复'}).code -ne '200' -and
            (Staff PUT "product-review/$review/audit?status=1").code -eq '200' -and
            (Staff POST "admin/reviews/$review/reply" @{content='已受理'}).code -eq '200' -and
            (Staff GET "product-review/$review" $null $buyer.token).data.merchantReply -eq '已受理') 'Mall review filtering, moderation and public merchant reply'
        $rejected = (Start-Case $id 'RETURN' 37).data
        Assert-Check ((Process-Case $rejected 'REJECT' @{memo='退回补充'}).code -eq '200' -and
            (Start-Case $id 'RETURN' 38).code -ne '200') 'Mall rejected case can be reopened; excess refund blocked'
        $ticket = (Start-Case $id 'RETURN' 37).data
        Assert-Check ((Start-Case $id 'RETURN' 37).code -ne '200' -and
            (Process-Case $ticket 'REFUND' @{refundRef="$key-early"}).code -ne '200' -and
            (Process-Case $ticket 'APPROVE').code -eq '200' -and
            (Process-Case $ticket 'RECEIVE' @{memo='退件完好'}).code -eq '200' -and
            (Process-Case $ticket 'RECEIVE' @{memo='重复验收'}).code -ne '200' -and (Stock) -eq 21) 'Mall return blocks duplicate cases and credits accepted stock once'
        $register = Process-Case $ticket 'REFUND' @{refundRef="$key-refund"}
        $detail = (Staff GET "admin/orders/$id").data
        Assert-Check ($register.code -eq '200' -and $detail.order.paid -eq 37 -and $detail.order.caseState -eq 'REFUNDED' -and
            $detail.events.trackingNo -contains "$key-ship" -and $detail.events.refundRef -contains "$key-refund" -and
            (Process-Case $ticket 'REFUND' @{refundRef="$key-again"}).code -ne '200') 'Mall timeline retains payment, shipment and refund evidence'
        $swap = Order 'exchange'
        $shipped = Ship $swap "$key-swap"
        $exchange = (Start-Case $swap 'EXCHANGE' 0).data
        Assert-Check ($shipped.code -eq '200' -and (Process-Case $exchange 'APPROVE').code -eq '200' -and
            (Process-Case $exchange 'RECEIVE' @{memo='换货入库'}).code -eq '200' -and (Stock) -eq 21 -and
            (Process-Case $exchange 'REPLACE' @{carrier='验收物流';trackingNo="$key-swap"}).code -ne '200' -and
            (Process-Case $exchange 'REPLACE' @{carrier='验收物流';trackingNo="$key-replacement"}).code -eq '200' -and
            (Stock) -eq 19) 'Mall exchange receives goods before reshipment and rejects duplicate tracking'
        $refund = Order 'refund'
        $refundTicket = (Start-Case $refund 'REFUND' 37).data
        Assert-Check ((Ship $refund "$key-held").code -ne '200' -and
            (Process-Case $refundTicket 'APPROVE').code -eq '200' -and
            (Process-Case $refundTicket 'REFUND' @{refundRef="$key-prepaid"}).code -eq '200' -and
            (Stock) -eq 19 -and (Ship $refund "$key-hold").code -ne '200') 'Mall pre-shipment refund releases reservation and blocks dispatch'
        $stats = (Staff GET 'admin/analytics?days=7').data
        $page = (Staff GET "admin/orders?keyword=$key&current=2&size=2").data
        $comparison = Staff GET 'admin/reconcile?status=1'
        Assert-Check ($page.total -eq 3 -and $page.records.Count -eq 1 -and $stats.sales.orders -ge 3 -and
            $stats.sales.refundOrders -ge 2 -and $stats.sales.revenue -ge 111 -and $stats.reviews.negative -ge 1 -and
            $comparison.code -eq '200' -and $beforeErp -eq (Invoke-DevSql "SELECT inventory_revision FROM erp_product WHERE product_code='CHRONOS-01';")) 'Mall pagination, refund analysis and reconciliation leave ERP balances untouched'
    } finally {
        Invoke-DevSql @"
START TRANSACTION;
DELETE r FROM mall_product_review r JOIN mall_order o ON r.order_id=o.id WHERE o.order_sn LIKE '$key-%';
DELETE a FROM mall_aftercare a JOIN mall_order o ON a.order_id=o.id WHERE o.order_sn LIKE '$key-%';
DELETE s FROM mall_sub_order s JOIN mall_order o ON s.order_id=o.id WHERE o.order_sn LIKE '$key-%';
DELETE FROM mall_order WHERE order_sn LIKE '$key-%';
DELETE FROM mall_product_sku WHERE sku_code='$key';
DELETE FROM mall_product WHERE product_code='$key';
DELETE FROM mall_category WHERE category_code='$key';
COMMIT;
"@ | Out-Null
        $null = Staff POST 'login/logout' $null $buyer.token
        foreach ($token in $ops,$manager,$other) {
            $null = Invoke-Api -Path '/sys/login/logout' -Token $token
        }
    }
}
