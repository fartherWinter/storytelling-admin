function Invoke-CommercialChecks([Parameter(Mandatory)][string]$AdminToken) {
    Test-Commercial -AdminToken $AdminToken
}

function Test-Commercial([Parameter(Mandatory)][string]$AdminToken) {
    $tag='COMM-'+[guid]::NewGuid().ToString('N')
    $actors=@{admin=$AdminToken}
    $lead=[guid]::NewGuid().ToString()
    $contract=[guid]::NewGuid().ToString()
    $rfq=[guid]::NewGuid().ToString()
    function Invoke-Commercial($Who,$Path,$Data=$null,[switch]$Deny) {
        $method=if ($null -eq $Data) {'GET'} else {'POST'}
        $reply=Invoke-Api "/erp/$Path" $method $actors[$Who] $Data
        if ($Deny) {
            if ($reply.code -eq '200' -or $reply.HttpStatus -ge 500) { throw "Expected a business rejection: $Who $method $Path" }
            return
        }
        if ($reply.code -ne '200') { throw "Commercial $Who $method $Path failed ($($reply.code)): $($reply.msg)" }
        return $reply.data
    }
    try {
        foreach ($account in 'operator','keeper','finance','manager') {
            $actors[$account]=Get-AcceptanceToken $account $script:DevCredentials."${account}Password"
        }
        Invoke-DevSql @"
INSERT INTO erp_product(product_code,product_name,unit) VALUES('$tag','$tag','件');
INSERT INTO erp_supplier(supplier_code,supplier_name) VALUES ('$tag-A','$tag-A'),('$tag-B','$tag-B'),('$tag-C','$tag-C');
"@ | Out-Null
        $p=[long](Invoke-DevSql "SELECT product_id FROM erp_product WHERE product_code='$tag';")
        $w=[long](Invoke-DevSql "SELECT id FROM erp_warehouse WHERE warehouse_code='A';")
        $suppliers=@(Invoke-DevSql "SELECT supplier_id FROM erp_supplier WHERE supplier_code IN ('$tag-A','$tag-B','$tag-C') ORDER BY supplier_code;")
        $today=[string](Invoke-DevSql 'SELECT CURRENT_DATE;')
        $later=[string](Invoke-DevSql 'SELECT CURRENT_DATE+INTERVAL 30 DAY;')
        $past=[string](Invoke-DevSql 'SELECT CURRENT_DATE-INTERVAL 1 DAY;')
        $owner=[long](Invoke-DevSql "SELECT user_id FROM sys_user WHERE user_name='operator';")
        $tel='186'+(Get-Random -Minimum 10000000 -Maximum 99999999)
        $leadPayload=@{id=$lead;company=$tag;contact='联系人';phone=$tel;source='转介绍';expected=5000;pool=$true;followOn=$past}
        Invoke-Commercial manager crm/leads $leadPayload -Deny
        Invoke-Commercial operator crm/leads $leadPayload | Out-Null
        $leadPayload.id=[guid]::NewGuid().ToString()
        $leadPayload.phone=$tel.Insert(3,'-')
        Invoke-Commercial operator crm/leads $leadPayload -Deny
        $pool=Invoke-Commercial manager "crm/leads?keyword=$tag&scope=LATE"
        Invoke-Commercial admin "crm/leads/$lead/claim" @{} | Out-Null
        Invoke-Commercial operator "crm/leads/$lead/claim" @{} -Deny
        Invoke-Commercial admin "crm/leads/$lead/transfer" @{ownerId=$owner;note='由业务员跟进'} | Out-Null
        $buyer=Invoke-Commercial operator "crm/leads/$lead/convert" @{}
        Invoke-Commercial operator "crm/leads/$lead/contacts" @{name='张女士';phone=($tel+'1');job='采购'} | Out-Null
        Invoke-Commercial operator "crm/leads/$lead/follow" @{note='需求 100 件';followOn=$later} | Out-Null
        $trace=Invoke-Commercial operator "crm/leads/$lead"
        Assert-Check ($pool.total -eq 1 -and $trace.history.Count -eq 6 -and $trace.contacts.Count -eq 2) 'CRM phone deduplication, public pool, transfer, conversion and overdue activity'
        $pricing=@{customerId=$buyer;productId=$p;price=50;startsOn=$today;endsOn=$later}
        Invoke-Commercial operator crm/prices $pricing | Out-Null
        Invoke-Commercial operator crm/prices $pricing -Deny
        $quote=@{leadId=$lead;revision=0;productId=$p;warehouseId=$w;quantity=100;startsOn=$today;endsOn=$later}
        $first=Invoke-Commercial operator crm/quotations $quote
        $quote.revision=1
        $quote.price=48
        $next=Invoke-Commercial operator crm/quotations $quote
        Invoke-Commercial operator crm/quotations $quote -Deny
        $terms=@{id=$contract;leadId=$lead;revision=1;deliveryOn=$today;plan=@(@{dueOn=$today;amount=2800},@{dueOn=$later;amount=2000})}
        Invoke-Commercial operator trade/contracts $terms -Deny
        $terms.revision=2
        $signed=Invoke-Commercial operator trade/contracts $terms
        $versions=@(Invoke-Commercial manager "crm/quotations/$lead")
        Assert-Check ($versions.Count -eq 2 -and $first.total -eq 5000 -and $next.total -eq 4800 -and $signed.total -eq 4800) 'Quote price window, versions and signed latest revision'
        $split="trade/contracts/$contract/orders"
        $sale=@{id=[guid]::NewGuid().ToString();quantity=60}
        Invoke-Commercial operator "trade/credit/$buyer" @{amount=1000} -Deny
        Invoke-Commercial finance "trade/credit/$buyer" @{amount=1000} | Out-Null
        Invoke-Commercial operator $split $sale -Deny
        Invoke-Commercial finance "trade/credit/$buyer" @{amount=4800} | Out-Null
        $part=Invoke-Commercial operator $split $sale
        Invoke-Commercial operator $split $sale -Deny
        $sale.id=[guid]::NewGuid().ToString()
        $sale.quantity=41
        Invoke-Commercial operator $split $sale -Deny
        $sale.quantity=40
        $last=Invoke-Commercial operator $split $sale
        $overview=Invoke-Commercial manager "trade/contracts?keyword=$tag"
        $detail=Invoke-Commercial finance "trade/contracts/$contract"
        Assert-Check ($part.total -eq 2880 -and $last.total -eq 1920 -and $overview.records[0].remaining -eq 0 -and
            $detail.orders.Count -eq 2 -and $detail.plan.Count -eq 2) 'Contract credit check, 60+40 releases, duplicates and excess quantities rejected'
        $requests=@(foreach ($qty in 70,30) {
            Invoke-Commercial keeper trade/requests @{id=[guid]::NewGuid().ToString();productId=$p;warehouseId=$w;quantity=$qty;reason=$tag}
        })
        $invitation=Invoke-Commercial operator procurement/rfqs @{id=$rfq;requestIds=$requests;neededOn=$today}
        Invoke-Commercial operator trade/PURCHASE/orders @{id=[guid]::NewGuid().ToString();revision=0;partnerId=$suppliers[0];deliveryOn=$today;
            dueOn=$later;requestId=$requests[0];lines=@(@{productId=$p;warehouseId=$w;price=10;quantity=100})} -Deny
        $prices=@(10,9.8,10.2)
        for ($i=0;$i -lt 3;$i++) {
            Invoke-Commercial operator "procurement/rfqs/$rfq/bids" @{supplierId=$suppliers[$i];price=$prices[$i];taxRate=13;deliveryOn=$today} | Out-Null
        }
        $award=@{reason='比价和产能分配';dueOn=$later;lines=@(@{supplierId=$suppliers[1];quantity=60},@{supplierId=$suppliers[0];quantity=41})}
        Invoke-Commercial operator "procurement/rfqs/$rfq/award" $award -Deny
        $award.lines[1].quantity=40
        $result=Invoke-Commercial operator "procurement/rfqs/$rfq/award" $award
        Invoke-Commercial operator "procurement/rfqs/$rfq/award" $award -Deny
        $comparison=Invoke-Commercial manager "procurement/rfqs/$rfq"
        $ranking=@(Invoke-Commercial manager "procurement/performance?keyword=$tag")
        Assert-Check ($invitation.quantity -eq 100 -and $comparison.requests.Count -eq 2 -and $comparison.bids.Count -eq 3 -and
            $comparison.awards.Count -eq 2 -and $ranking.Count -eq 3 -and $result.total -eq 988) 'Procurement merges requests, compares three bids and awards two drafts for 988'
    } finally {
        try {
            Invoke-DevSql @"
START TRANSACTION;
CREATE TEMPORARY TABLE c_orders AS SELECT DISTINCT l.order_id id FROM erp_trade_line l JOIN erp_product p
ON p.product_id=l.product_id WHERE p.product_code='$tag';
DELETE FROM erp_rfq_award WHERE rfq_id='$rfq';
DELETE FROM erp_rfq_bid WHERE rfq_id='$rfq';
DELETE FROM erp_purchase_request WHERE product_id IN (SELECT product_id FROM erp_product WHERE product_code='$tag');
DELETE FROM erp_rfq WHERE id='$rfq';
DELETE FROM erp_sale_release WHERE contract_id='$contract';
DELETE FROM erp_collection_plan WHERE contract_id='$contract';
DELETE FROM erp_sale_contract WHERE id='$contract';
DELETE FROM erp_quotation WHERE lead_id='$lead';
DELETE FROM erp_crm_activity WHERE lead_id='$lead';
DELETE FROM erp_crm_lead WHERE company='$tag';
DELETE FROM erp_crm_contact WHERE customer_id IN (SELECT customer_id FROM erp_customer WHERE customer_name='$tag');
DELETE FROM erp_customer_credit WHERE customer_id IN (SELECT customer_id FROM erp_customer WHERE customer_name='$tag');
DELETE FROM erp_customer_price WHERE product_id IN (SELECT product_id FROM erp_product WHERE product_code='$tag');
DELETE FROM erp_trade_line WHERE order_id IN (SELECT id FROM c_orders);
DELETE FROM erp_trade_order WHERE id IN (SELECT id FROM c_orders);
DELETE FROM erp_customer WHERE customer_name='$tag';
DELETE FROM erp_supplier WHERE supplier_code IN ('$tag-A','$tag-B','$tag-C');
DELETE FROM erp_product WHERE product_code='$tag';
COMMIT;
"@ | Out-Null
        } finally {
            foreach ($account in $actors.Keys) {
                if ($account -ne 'admin') { Invoke-Api /sys/login/logout POST $actors[$account] | Out-Null }
            }
        }
    }
}
