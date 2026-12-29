# Called by the isolated acceptance runner; each check owns only its UUID-tagged fixtures.
function Invoke-ErpChecks($Token) {
    $code = 'ERP-' + [guid]::NewGuid().ToString('N')
    function Post-Erp($path, $body = @{}, [switch]$Form) {
        Invoke-Api -Method POST -Path "/erp/$path" -Token $Token -Body $body -Form:$Form
    }
    try {
        $categories = Invoke-Api -Method GET -Path '/erp/product/categories' -Token $Token
        Assert-Check ($categories.code -eq '200' -and $categories.data.Count -gt 0) 'ERP categories available'
        $categoryId = $categories.data[0].categoryId
        $before = (Post-Erp 'customer/statistics').data
        $cases = @(
            @{domain='customer'; initial=@{customerType='2';status=1}; inactive=0},
            @{domain='product'; initial=@{categoryId=$categoryId;status=1;purchasePrice=12.25;salePrice=14.50;minStock=5;maxStock=80;unit='pcs'}; inactive=0},
            @{domain='supplier'; initial=@{supplierType='1';status='active';contactPerson='Acceptance'}; inactive='inactive'}
        )
        foreach ($case in $cases) {
            $domain = $case.domain
            $idField = "${domain}Id"
            $nameField = "${domain}Name"
            $codeField = "${domain}Code"
            $inputRow = $case.initial + @{$codeField=$code; $nameField=$code}
            $added = Post-Erp "$domain/add" $inputRow
            Assert-Check ($added.code -eq '200' -and $added.data -eq 1) "ERP $domain create"
            $page = Post-Erp "$domain/page" @{$codeField=$code;current=1;size=10} -Form
            $row = $page.data.records[0]
            $id = [long]$row.$idField
            Assert-Check ($page.data.total -eq 1 -and $id -gt 0 -and $row.$codeField -eq $code) "ERP $domain filtered page"
            if ($domain -eq 'customer') {
                $after = (Post-Erp 'customer/statistics').data
                Assert-Check ($after.totalCustomers -eq ($before.totalCustomers + 1) -and $after.activeCustomers -eq ($before.activeCustomers + 1) -and $after.newCustomersThisMonth -eq ($before.newCustomersThisMonth + 1)) 'ERP customer statistics reflect insert'
                $follow = Post-Erp 'customer/followup/add' @{customerId=$id;followupType='1';followupContent=$code;followupPerson='spoofed'}
                $history = (Post-Erp "customer/followup/$id").data
                $stored = Invoke-DevSql "SELECT COUNT(*) FROM erp_customer_followup WHERE customer_id=$id AND followup_content='$code';"
                Assert-Check ($follow.data -eq 1 -and $history.Count -eq 1 -and $history[0].followupContent -eq $code -and $history[0].followupPerson -ne 'spoofed' -and [int]$stored -eq 1) 'ERP customer followup persisted with signed-in operator'
            }
            if ($domain -eq 'product') {
                Assert-Check ($row.categoryId -eq $categoryId -and $row.purchasePrice -eq 12.25 -and $row.salePrice -eq 14.50) 'ERP product category and prices persisted'
                $invalid = Post-Erp 'product/update' @{productId=$id;purchasePrice=-1}
                Assert-Check ($invalid.code -ne '200') 'ERP negative price rejected'
            }
            $saved = Post-Erp "$domain/update" @{$idField=$id; $nameField="updated-$code"}
            $disabled = Post-Erp "$domain/changeStatus" @{$idField=$id; status=$case.inactive}
            $detail = (Post-Erp "$domain/info/$id").data
            $stored = Invoke-DevSql "SELECT COUNT(*) FROM erp_$domain WHERE ${domain}_id=$id AND ${domain}_code='$code' AND ${domain}_name='updated-$code' AND status='$($case.inactive)';"
            Assert-Check ($saved.data -eq 1 -and $disabled.data -eq 1 -and $detail.$nameField -eq "updated-$code" -and $detail.status -eq $case.inactive -and [int]$stored -eq 1) "ERP $domain update, status and MySQL round-trip"
            $removed = Post-Erp "$domain/remove/$id"
            $remaining = Invoke-DevSql "SELECT COUNT(*) FROM erp_$domain WHERE ${domain}_code='$code';"
            Assert-Check ($removed.data -eq 1 -and [int]$remaining -eq 0) "ERP $domain delete"
        }
        $after = (Post-Erp 'customer/statistics').data
        Assert-Check ($after.totalCustomers -eq $before.totalCustomers -and $after.activeCustomers -eq $before.activeCustomers) 'ERP statistics restored after deletion'
    } finally {
        Invoke-DevSql "DELETE FROM erp_customer WHERE customer_code='$code'; DELETE FROM erp_supplier WHERE supplier_code='$code'; DELETE FROM erp_product WHERE product_code='$code';" | Out-Null
    }
}
