# Each run creates a catalog entry and a pair of orders limited to this test.
function Invoke-MallChecks($Token) {
    $buyers = @()
    try {
        $buyers += Get-MallIdentity 'A'
        $buyers += Get-MallIdentity 'B'
        Test-MallData $Token $buyers[0] $buyers[1]
    } finally {
        $signedOut = 0
        foreach ($buyer in $buyers) {
            if ((Invoke-Api -Method POST -Path '/mall/login/logout' -Token $buyer.token).code -eq '200') { $signedOut++ }
        }
        Assert-Check ($signedOut -eq $buyers.Count) 'Mall buyers signed out'
    }
}

function Test-MallData($Token, $a, $b) {
    $code = 'MALL-' + [guid]::NewGuid().ToString('N')
    $userA = [long]$a.userId
    $userB = [long]$b.userId
    Assert-Check ($userA -gt 0 -and $userB -gt 0 -and $userA -ne $userB -and $a.token -and $b.token) 'Mall two separate signed-in customers'
    function Mall($method, $path, $auth, $body) {
        Invoke-Api -Method $method -Path "/mall/$path" -Token $auth -Body $body
    }
    function Verify-Likes($expected) {
        $stored = Invoke-DevSql @"
SELECT COUNT(*) FROM mall_product_review r
WHERE r.id=$reviewId AND r.like_count=$expected
AND r.like_count=(SELECT COUNT(*) FROM mall_product_review_like l WHERE l.review_id=r.id);
"@
        $detail = Mall GET "product-review/$reviewId" $a.token
        Assert-Check ([int]$stored -eq 1 -and $detail.code -eq '200' -and $detail.data.likeCount -eq $expected) "Mall $expected likes: relationship, stored count and API agree"
    }
    function Repeat-Like($method, $tokens) {
        $url = "$script:ApiBaseURL/mall/product-review/$reviewId/like"
        $results = @(1..20 | ForEach-Object -Parallel {
            $accounts = $using:tokens
            $response = Invoke-RestMethod -Uri $using:url -Method $using:method -Headers @{token=$accounts[$_ % $accounts.Count]} `
                -ContentType 'application/json' -TimeoutSec 30 -SkipHttpErrorCheck
            $response.code
        } -ThrottleLimit 10)
        Assert-Check ($results.Count -eq 20 -and @($results | Where-Object { $_ -ne '200' }).Count -eq 0) "Mall 20 concurrent $method like requests are idempotent"
    }
    try {
        $category = [long](Mall GET 'category/top' $a.token).data[0].id
        Assert-Check ($category -gt 0) 'Mall active category'
        $item = @{productName=$code;productCode=$code;categoryId=$category;salePrice=12.50;unit='件'}
        $product = [long](Mall POST 'product' $Token $item).data
        Assert-Check ($product -gt 0) 'Mall administrator creates product'
        $page = @{current=1;size=10}
        $products = (Mall POST "product/search?keyword=$code&categoryId=$category" $a.token $page).data
        $detail = (Mall GET "product/$product" $b.token).data
        Assert-Check ($products.total -eq 1 -and $products.records[0].id -eq $product -and $detail.productCode -eq $code) 'Mall keyword and category search, product details'

        $first = @{productId=$product;skuCode="$code-1";skuName='Blue';stock=10;salePrice=10;status=1;isDefault=1}
        $second = @{productId=$product;skuCode="$code-2";skuName='Green';stock=5;salePrice=12;status=1;isDefault=0}
        Assert-Check ((Mall POST 'product-sku' $a.token $first).code -ne '200') 'Mall customers cannot create SKUs'
        $sku = [long](Mall POST 'product-sku' $Token $first).data
        $other = [long](Mall POST 'product-sku' $Token $second).data
        Assert-Check ($sku -gt 0 -and $other -gt 0 -and $sku -ne $other) 'Mall administrator creates two SKUs'
        $edit = Mall PUT "product-sku/$sku" $Token @{skuName='Navy'}
        $price = Mall PUT "product-sku/$sku/price?salePrice=15.25&costPrice=8.50" $Token
        $stock = Mall PUT "product-sku/$sku/stock?operationType=in&stockQuantity=2" $Token
        $read = (Mall GET "product-sku/$sku" $a.token).data
        $detail = (Mall GET "product/$product" $b.token).data
        Assert-Check ($edit.code -eq '200' -and $price.code -eq '200' -and $stock.code -eq '200' -and $read.skuName -eq 'Navy' -and $read.salePrice -eq 15.25 -and $read.stock -eq 12 -and $detail.stock -eq 17 -and $detail.salePrice -eq 15.25) 'Mall SKU edits, price and stock reflected on product'

        $chosen = Mall PUT "product-sku/$other/default" $Token
        $list = (Mall GET "product-sku/product/$product" $a.token).data
        Assert-Check ($chosen.code -eq '200' -and $list.Count -eq 2 -and $list[0].id -eq $other -and $list[0].isDefault -eq 1 -and $list[1].isDefault -eq 0) 'Mall switching default keeps it unique'
        $off = Mall PUT "product-sku/$other/status?status=0" $Token
        $invalid = Mall PUT "product-sku/$other/default" $Token
        $list = (Mall GET "product-sku/product/$product" $b.token).data
        $detail = (Mall GET "product/$product" $a.token).data
        Assert-Check ($off.code -eq '200' -and $invalid.code -ne '200' -and $list.Count -eq 1 -and $list[0].id -eq $sku -and $list[0].isDefault -eq 1 -and $detail.stock -eq 12) 'Mall disabling default hides SKU and promotes active replacement'
        $on = Mall PUT "product-sku/$other/status?status=1" $Token
        $list = (Mall GET "product-sku/product/$product" $a.token).data
        Assert-Check ($on.code -eq '200' -and $list.Count -eq 2 -and $list[0].isDefault -eq 1 -and $list[1].isDefault -eq 0) 'Mall reactivation preserves a single default'
        $third = @{productId=$product;skuCode="$code-3";skuName='Red';stock=3;salePrice=10}
        $badCreate = Mall POST 'product-sku/batch' $Token @($third,$first)
        $badPrice = Mall PUT 'product-sku/batch/price' $Token @(@{skuId=$sku;salePrice=8},@{skuId=$other;salePrice=-2})
        $badStock = Mall PUT 'product-sku/batch/stock' $Token @(@{skuId=$sku;stockQuantity=1;operationType='out'},@{skuId=$other;stockQuantity=6;operationType='out'})
        $badStatus = Mall PUT "product-sku/batch/status?skuIds=$sku,-1&status=0" $Token
        $stored = Invoke-DevSql "SELECT COUNT(*) FROM mall_product_sku WHERE product_id=$product;"
        $read = (Mall GET "product-sku/$sku" $Token).data
        $detail = (Mall GET "product/$product" $a.token).data
        Assert-Check ($badCreate.code -ne '200' -and $badPrice.code -ne '200' -and $badStock.code -ne '200' -and $badStatus.code -ne '200' -and [int]$stored -eq 2 -and $read.stock -eq 12 -and $read.salePrice -eq 15.25 -and $read.status -eq 1 -and $read.isDefault -eq 1 -and $detail.stock -eq 17 -and $detail.salePrice -eq 15.25) 'Mall failed SKU batches roll back creation, price, stock, status and product totals'
        $favorite = "product-favorite?productId=$product"
        $check = "product-favorite/check?productId=$product"
        $added = Mall POST $favorite $a.token
        $repeated = Mall POST $favorite $a.token
        $mine = (Mall POST "product-favorite/user/$userA" $a.token $page).data
        $notMine = Mall GET $check $b.token
        $forbidden = Mall POST "product-favorite/user/$userA" $b.token $page
        $wrongOwner = Mall DELETE "$favorite&userId=$userA" $b.token
        $stored = Invoke-DevSql "SELECT COUNT(*) FROM mall_product_favorite WHERE product_id=$product AND user_id=$userA;"
        Assert-Check ($added.data -eq $true -and $repeated.data -eq $true -and [int]$stored -eq 1 -and $mine.records.productId -contains $product -and $notMine.data -eq $false -and $forbidden.code -ne '200' -and $wrongOwner.code -ne '200') 'Mall repeated favorite adds one row; another user cannot read or remove it'
        $added = Mall POST $favorite $b.token
        $removed = Mall DELETE $favorite $a.token
        $repeated = Mall DELETE $favorite $a.token
        $remaining = Mall GET $check $b.token
        $stored = Invoke-DevSql "SELECT COUNT(*) FROM mall_product_favorite WHERE product_id=$product;"
        Assert-Check ($added.data -eq $true -and $removed.data -eq $false -and $repeated.data -eq $false -and $remaining.data -eq $true -and [int]$stored -eq 1) 'Mall removing A favorite twice leaves B favorite intact'
        Assert-Check ((Mall DELETE $favorite $b.token).data -eq $false) 'Mall B removes own favorite'

        $buy = @{orderNo="$code-cancel";skuId=$sku;quantity=2}
        $receipt = (Mall POST 'orders' $a.token $buy).data
        $again = (Mall POST 'orders' $a.token $buy).data
        $id = $receipt.id
        Assert-Check ($id -gt 0 -and $again.id -eq $id -and $receipt.amount -eq 30.5 -and (Mall GET "product-sku/$sku" $a.token).data.stock -eq 10) 'Order reserves once and uses the server price'
        Assert-Check ((Mall POST "orders/$id/ship" $Token).code -ne '200' -and (Mall POST "orders/$id/cancel" $b.token).code -ne '200') 'Unpaid shipment and foreign cancellation rejected'
        $null = Mall POST "orders/$id/cancel" $a.token
        Assert-Check ((Mall POST "orders/$id/cancel" $a.token).data.status -eq 4 -and (Mall GET "product-sku/$sku" $a.token).data.stock -eq 12) 'Cancellation releases reservation once'
        foreach ($suffix in 'done','open') {
            $buy.orderNo = "$code-$suffix"
            $buy.quantity = if ($suffix -eq 'done') { 3 } else { 2 }
            $id = (Mall POST 'orders' $a.token $buy).data.id
            $paid = Mall POST "orders/$id/simulate-payment" $a.token
            Assert-Check ((Mall POST "orders/$id/simulate-payment" $a.token).data.status -eq 1) "Repeated payment stays paid: $suffix"
            $shipped = Mall POST "orders/$id/ship" $Token
            Assert-Check ($paid.data.status -eq 1 -and $shipped.data.status -eq 2) "Local payment and shipping: $suffix"
            if ($suffix -eq 'done') {
                $done = $id
                Assert-Check ((Mall POST "orders/$id/receive" $a.token).data.status -eq 3) 'Buyer confirms delivery'
            } else { $open = $id }
        }
        # Move only this fixture's completed payment into the last complete week. The other payment is today.
        $snapshot = Join-Path $script:ReportDir 'demand-orders.json'
        $from = Invoke-DevSql @"
UPDATE mall_product_sku SET create_time=CURRENT_DATE - INTERVAL 60 DAY WHERE id=$sku AND sku_code='$code-1';
UPDATE mall_order SET create_time=CURRENT_DATE - INTERVAL 7 DAY WHERE order_sn IN ('$code-done','$code-cancel');
UPDATE mall_order SET payment_time=CURRENT_DATE - INTERVAL 7 DAY WHERE id=$done AND order_sn='$code-done';
SELECT CURRENT_DATE - INTERVAL 56 DAY;
"@
        $stateSql = "SELECT stock,inventory_revision FROM mall_product_sku,erp_product WHERE id=$sku AND product_code='CHRONOS-01';"
        $before = Invoke-DevSql $stateSql
        & pwsh -NoProfile -File "$script:ProjectRoot/scripts/Export-Demand.ps1" -SkuCode "$code-1" -EffectiveFrom $from -CompleteFrom $from -OutputPath $snapshot
        if ($LASTEXITCODE) { throw 'Order snapshot failed' }
        $data = Get-Content -Path $snapshot -Encoding UTF8 -Raw | ConvertFrom-Json
        Assert-Check (($data.sales[49..55] -join ',') -eq '3,0,0,0,0,0,0' -and $data.scores.Count -eq 8) 'Weekly demand counts one paid line once; cancellation and today excluded'
        $recent = Invoke-DevSql 'SELECT CURRENT_DATE - INTERVAL 6 DAY;'
        $incomplete = "$script:ReportDir/demand-incomplete.json"
        & pwsh -NoProfile -File "$script:ProjectRoot/scripts/Export-Demand.ps1" -SkuCode "$code-1" -EffectiveFrom $recent -CompleteFrom $from -OutputPath $incomplete
        if ($LASTEXITCODE) { throw 'Incomplete order snapshot failed' }
        $missing = Get-Content -Path $incomplete -Encoding UTF8 -Raw | ConvertFrom-Json
        Assert-Check (($missing.sales[49..55] -join ',') -eq '-1,0,0,0,0,0,0' -and $missing.scores.Count -eq 0) 'Unmapped payment day is unknown, all incomplete pairs excluded'
        Assert-Check ($before -and $before -eq (Invoke-DevSql $stateSql)) 'Demand snapshot leaves SKU and ERP revision unchanged'
        $eligible = "product-review/check-reviewable?productId=$product&orderId="
        $available = (Mall GET "product-review/user/$userA/reviewable" $a.token).data
        $yes = Mall GET "$eligible$done" $a.token
        $pending = Mall GET "$eligible$open" $a.token
        $otherBuyer = Mall GET "$eligible$done" $b.token
        Assert-Check ($yes.data -eq $true -and $pending.data -eq $false -and $otherBuyer.data -eq $false -and $available.orderId -contains $done -and $available.orderId -notcontains $open) 'Mall review eligibility requires an owned completed order'
        $review = @{productId=$product;skuId=$sku;content=$code;rating=5}
        $draft = $review + @{orderId=$done}
        $wrongOrder = Mall POST 'product-review' $a.token ($review + @{orderId=$open})
        $wrongBuyer = Mall POST 'product-review' $b.token $draft
        $wrongSku = Mall POST 'product-review' $a.token @{orderId=$done;productId=$product;skuId=$other;content=$code;rating=5}
        Assert-Check ($wrongOrder.code -ne '200' -and $wrongBuyer.code -ne '200' -and $wrongSku.code -ne '200') 'Mall publishing rejects an incomplete order, another buyer and an unpurchased SKU'
        $reviewId = [long](Mall POST 'product-review' $a.token $draft).data
        $duplicate = Mall POST 'product-review' $a.token $draft
        $used = Mall GET "$eligible$done" $a.token
        $own = (Mall GET "product-review/$reviewId" $a.token).data
        Assert-Check ($reviewId -gt 0 -and $duplicate.code -ne '200' -and $used.data -eq $false -and $own.status -eq 0 -and $own.userId -eq $userA) 'Mall buyer publishes one pending review per purchase'
        $private = Mall GET "product-review/$reviewId" $b.token
        $hidden = (Mall POST "product-review/product/$product" $b.token $page).data
        $inbox = Mall POST 'product-review/pending-audit' $Token $page
        $tooEarly = Mall POST "product-review/$reviewId/like" $b.token
        $audit = "product-review/$reviewId/audit?status=1"
        $unauthorized = Mall PUT $audit $a.token
        Assert-Check ($private.code -ne '200' -and $hidden.total -eq 0) 'Mall pending review is private'
        Assert-Check ($inbox.data.records.id -contains $reviewId) "Mall review appears in moderation queue (HTTP $($inbox.HttpStatus), code $($inbox.code))"
        Assert-Check ($tooEarly.code -ne '200' -and $unauthorized.code -ne '200') 'Mall pending review cannot receive likes or be self-approved'
        $approved = Mall PUT $audit $Token
        $public = (Mall POST "product-review/product/$product" $b.token $page).data
        Assert-Check ($approved.code -eq '200' -and $public.total -eq 1 -and $public.records[0].id -eq $reviewId -and $public.records[0].content -eq $code) 'Mall administrative approval makes the review visible'
        Repeat-Like POST @($a.token,$b.token)
        Verify-Likes 2
        Repeat-Like DELETE @($a.token)
        Verify-Likes 1
        $remaining = Invoke-DevSql "SELECT user_id FROM mall_product_review_like WHERE review_id=$reviewId;"
        Assert-Check ([long]$remaining -eq $userB) 'Mall removing A likes leaves B relationship intact'
        Repeat-Like DELETE @($b.token)
        Verify-Likes 0
    } finally {
        Invoke-DevSql @"
START TRANSACTION;
DELETE r FROM mall_product_review r JOIN mall_order o ON r.order_id=o.id WHERE o.order_sn IN ('$code-done','$code-open');
DELETE f FROM mall_product_favorite f JOIN mall_product p ON f.product_id=p.id WHERE p.product_code='$code';
DELETE s FROM mall_sub_order s JOIN mall_order o ON s.order_id=o.id WHERE o.order_sn IN ('$code-done','$code-open','$code-cancel');
DELETE FROM mall_order WHERE order_sn IN ('$code-done','$code-open','$code-cancel');
DELETE s FROM mall_product_sku s JOIN mall_product p ON s.product_id=p.id WHERE p.product_code='$code';
DELETE FROM mall_product WHERE product_code='$code';
COMMIT;
"@ | Out-Null
    }
}
