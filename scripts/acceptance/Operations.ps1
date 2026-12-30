function Test-Operations([Parameter(Mandatory)][string]$AdminToken) {
    $tag='OP-'+[guid]::NewGuid().ToString('N')
    $reviewer=$null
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
        $order=Call-Op "trade/$Kind/orders" $draft
        $path="trade/$Kind/orders/$($order.id)"
        Call-Op "$path/1/submit" @{} | Out-Null
        Call-Op "$path/1/decision" @{approved=$true;comment='联调复核'} $reviewer | Out-Null
        return Call-Op $path
    }
    try {
        $reviewer=Get-AcceptanceToken approver $script:DevCredentials.ApproverPassword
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
        Call-Op "product/stock/$($parts.B)" @{type='in';warehouseId=$warehouse;quantity=10;businessNo="$tag-B";reason=$tag} | Out-Null
        $employee=(Call-Op people/employees @{code=$tag;name=$tag;departmentId=100;title='学徒';skills='装配';rate=20;hired=$today}).id
        Call-Op people/employees/transfer @{employeeId=$employee;departmentId=100;title='技工';rate=30;skills='装配'} | Out-Null
        Call-Op people/employees/calendar @{employeeId=$employee;date=$today;hours=8} | Out-Null
        Call-Op people/employees/leave @{employeeId=$employee;note='越权'} $reviewer -Deny
        $staff=(Call-Op people/employees).rows | Where-Object id -eq $employee
        Assert-Check ($staff.rate -eq 30 -and $staff.title -eq '技工') 'P29 employee transfer, calendar and role boundary'
        $center=(Call-Op mfg/centers @{name=$tag;capacity=480}).id
        $steps=@(@{title='装配';centerId=$center;minutes=12})
        Call-Op mfg/boms/release @{productId=$parts.S;parts=@(@{productId=$parts.A;quantity=2;mode='BUY'});steps=$steps} | Out-Null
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
        $job=(Call-Op mfg/mrp/runs @{bomId=$bom;warehouseId=$warehouse;quantity=10;due=$today;projectId=$project}).id
        $needs=@((Call-Op mfg/work-orders).needs | Where-Object job_id -eq $job)
        $aNeed=$needs | Where-Object product_id -eq $parts.A
        $bNeed=$needs | Where-Object product_id -eq $parts.B
        Assert-Check ($needs.Count -eq 2 -and $aNeed.qty -eq 20 -and $aNeed.shortage -eq 4 -and $bNeed.qty -eq 10 -and $bNeed.shortage -eq 0) 'P30 F10 = S10(20A) + 10B; shortage A4'
        $supply=@{jobId=$job;productId=$parts.A;quantity=4}
        $request=(Call-Op mfg/mrp/supply $supply).id
        Call-Op mfg/mrp/supply $supply | Out-Null
        $purchase=New-OpOrder PURCHASE $supplier $parts.A 4 5 $request
        $line=$purchase.lines[0].id
        $incoming=(Call-Op qms/inspections @{kind='INCOMING';lineId=$line;lot=$tag;quantity=4;standard='全数检验'}).id
        Call-Op "trade/PURCHASE/orders/$($purchase.order.id)/fulfill" @{id=New-OpKey;revision=1;lines=@(@{lineId=$line;quantity=1})} -Deny
        Call-Op qms/inspections/decide @{inspectionId=$incoming;passed=4;note='合格'} | Out-Null
        Assert-Check ((Call-Op "trade/PURCHASE/orders/$($purchase.order.id)").order.posted -eq 20) 'P32 held receipt cannot bypass inspection; approved receipt posts 20 payable'
        Call-Op mfg/mrp/release @{jobId=$job} | Out-Null
        $issue=@{jobId=$job;productId=$parts.A;quantity=16;lot='DEFAULT'}
        Call-Op mfg/work-orders/issue $issue | Out-Null
        Call-Op mfg/work-orders/issue $issue | Out-Null
        Call-Op mfg/work-orders/issue @{jobId=$job;productId=$parts.A;quantity=4;lot=$tag} | Out-Null
        Call-Op mfg/work-orders/issue @{jobId=$job;productId=$parts.B;quantity=10;lot='DEFAULT'} | Out-Null
        Call-Op mfg/work-orders/return @{jobId=$job;productId=$parts.B;quantity=1;lot='DEFAULT';note='退回'} | Out-Null
        Call-Op mfg/work-orders/extra @{jobId=$job;productId=$parts.B;quantity=1;lot='DEFAULT';note='补领'} | Out-Null
        $assignment=@{jobId=$job;stage=1;deviceId=$device;employeeId=$employee}
        Call-Op mfg/work-orders/dispatch $assignment -Deny
        Call-Op maintenance/tickets/complete @{ticketId=$ticket;ended="${today}T07:00";resolution='复机'} | Out-Null
        $repair=(Call-Op maintenance/equipment).repairs | Where-Object id -eq $ticket
        Assert-Check ($repair.minutes -eq 60) 'P33 downtime blocks dispatch and repair records 60 minutes'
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
        Call-Op qms/inspections/rework @{inspectionId=$final;note='返工'} | Out-Null
        Call-Op qms/inspections/decide @{inspectionId=$final;passed=1;note='复检通过'} | Out-Null
        $done=(Call-Op mfg/work-orders).rows | Where-Object id -eq $job
        Assert-Check ($done.state -eq 'DONE' -and $done.material -eq 180 -and $done.labor -eq 60 -and $done.passed -eq 10) 'P31 issue, return, supplement, labor and completion total 240'
        Call-Op "trade/SALE/orders/$($sale.order.id)/fulfill" $send | Out-Null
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
        $ids=(@($opIds | ForEach-Object { "'$([guid]$_)'" })+"'none'") -join ','
        Invoke-DevSql @"
START TRANSACTION;
CREATE TEMPORARY TABLE op_products AS SELECT product_id FROM erp_product WHERE product_code IN ('$tag-A','$tag-B','$tag-S','$tag-F');
CREATE TEMPORARY TABLE op_orders AS SELECT id FROM erp_trade_order WHERE partner_name='$tag';
CREATE TEMPORARY TABLE op_receipts AS SELECT document_number FROM erp_inventory_log WHERE product_id IN (SELECT product_id FROM op_products);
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
