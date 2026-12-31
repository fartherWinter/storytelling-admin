function Remove-TradeData([string]$Code, [string]$ReviewerToken) {
    if ($Code -notmatch '^(TRAPI|TRUI)-[a-zA-Z0-9-]{5,44}$') { throw 'Invalid trade fixture identifier' }
    # These products and partners belong solely to this run. Preserve Flowable
    # history; if the test was interrupted, do not leave a live reviewer task.
    $pending=Invoke-DevSql "SELECT CONCAT(id,':',kind,':',revision) FROM erp_trade_order WHERE partner_name='$Code' AND state='PENDING';"
    if ($pending) {
        $reviewer=if ($ReviewerToken) { $ReviewerToken } else { Get-AcceptanceToken approver $script:DevCredentials.ApproverPassword }
        try {
            foreach ($row in $pending) {
                $order,$kind,$revision=$row -split ':'
                $result=Invoke-Api "/erp/trade/$kind/orders/$order/$revision/decision" POST $reviewer @{approved=$false;comment='验收结束'}
                if ($result.data.state -ne 'REJECTED') { throw 'Failed to close pending trade review' }
            }
        } finally { if (!$ReviewerToken) { Invoke-Api /sys/login/logout POST $reviewer | Out-Null } }
    }
    Invoke-DevSql @"
START TRANSACTION;
CREATE TEMPORARY TABLE trade_test_order AS SELECT id FROM erp_trade_order WHERE partner_name='$Code';
CREATE TEMPORARY TABLE trade_test_product AS SELECT product_id FROM erp_product WHERE product_code IN ('$Code','$Code-B');
DELETE n FROM erp_notification n JOIN erp_trade_order o ON n.path=CONCAT('/trade/sales?orderId=',o.id) WHERE o.partner_name='$Code';
DELETE k FROM erp_document_link k JOIN erp_trade_order o ON k.source_no=o.order_no WHERE o.partner_name='$Code';
DELETE s FROM erp_shipment s JOIN erp_pick_list p ON s.pick_id=p.id JOIN erp_stock_reservation r ON p.reservation_id=r.id WHERE r.order_id IN (SELECT id FROM trade_test_order);
DELETE p FROM erp_pick_list p JOIN erp_stock_reservation r ON p.reservation_id=r.id WHERE r.order_id IN (SELECT id FROM trade_test_order);
DELETE FROM erp_stock_reservation WHERE order_id IN (SELECT id FROM trade_test_order);
DELETE FROM erp_stock_instruction WHERE product_id IN (SELECT product_id FROM trade_test_product);
DELETE t FROM erp_stock_trace t JOIN erp_stock_detail d ON d.id=t.detail_id JOIN erp_stock_lot l ON l.id=d.lot_id WHERE l.product_id IN (SELECT product_id FROM trade_test_product);
DELETE d FROM erp_stock_detail d JOIN erp_stock_lot l ON l.id=d.lot_id WHERE l.product_id IN (SELECT product_id FROM trade_test_product);
DELETE FROM erp_stock_lot WHERE product_id IN (SELECT product_id FROM trade_test_product);
DELETE FROM erp_business_scenario WHERE name='$Code';
CREATE TEMPORARY TABLE trade_test_documents AS SELECT document_number FROM erp_inventory_log WHERE product_id IN (SELECT product_id FROM trade_test_product);
DELETE m FROM erp_trade_movement m JOIN erp_trade_entry e ON e.id=m.entry_id
WHERE m.original_no IS NOT NULL AND e.order_id IN (SELECT id FROM trade_test_order);
DELETE m FROM erp_trade_movement m JOIN erp_trade_entry e ON e.id=m.entry_id WHERE e.order_id IN (SELECT id FROM trade_test_order);
DELETE FROM erp_trade_entry WHERE order_id IN (SELECT id FROM trade_test_order);
DELETE FROM erp_trade_review WHERE order_id IN (SELECT id FROM trade_test_order);
DELETE FROM erp_trade_line WHERE order_id IN (SELECT id FROM trade_test_order);
DELETE FROM erp_trade_order WHERE id IN (SELECT id FROM trade_test_order);
DELETE FROM erp_purchase_request WHERE product_id IN (SELECT product_id FROM trade_test_product);
DELETE FROM domain_event_outbox WHERE product_id IN (SELECT product_id FROM trade_test_product);
DELETE FROM report_inventory_fact WHERE product_id IN (SELECT product_id FROM trade_test_product);
DELETE FROM erp_inventory_event WHERE product_id IN (SELECT product_id FROM trade_test_product);
DELETE FROM erp_inventory_log WHERE product_id IN (SELECT product_id FROM trade_test_product);
DELETE FROM erp_inventory_operation WHERE business_no IN (SELECT document_number FROM trade_test_documents);
DELETE FROM erp_inventory WHERE product_id IN (SELECT product_id FROM trade_test_product);
DELETE FROM erp_product WHERE product_id IN (SELECT product_id FROM trade_test_product);
DELETE FROM erp_supplier WHERE supplier_code='$Code';
DELETE FROM erp_customer WHERE customer_code='$Code';
COMMIT;
"@ | Out-Null
}

function Remove-TradeBrowserData([string]$RunId) {
    $safe=$RunId -replace '[^a-zA-Z0-9-]',''
    Remove-TradeData ('TRUI-'+$safe.Substring(0,[math]::Min($safe.Length,44)))
}

function Test-PurchaseWorkbook($File,$Number,$Product) {
    $archive=[IO.Compression.ZipFile]::OpenRead($File)
    try {
        function Read-SheetXml($Name) {
            $reader=[IO.StreamReader]::new($archive.GetEntry("xl/$Name.xml").Open())
            try { return [xml]$reader.ReadToEnd() } finally { $reader.Dispose() }
        }
        $strings=(Read-SheetXml 'sharedStrings').sst.si
        $sheet=Read-SheetXml 'worksheets/sheet1'
        foreach ($row in $sheet.worksheet.sheetData.row) {
            $cells=$row.c
            if ($strings[[int]$cells[0].v].InnerText -eq $Number -and $strings[[int]$cells[3].v].InnerText -eq $Product) {
                # Revision 2 changed the quantity from five to six. Four arrived and two were returned.
                return [int]$cells[5].v -eq 6 -and [int]$cells[6].v -eq 4 -and
                    [int]$cells[7].v -eq 2 -and [decimal]$cells[8].v -eq 20.50
            }
        }
        return $false
    } finally { $archive.Dispose() }
}

function Test-AgingPdf($File,$SaleNo,$PurchaseNo) {
    # Use the report service's own PDF reader. Text in narrow columns can wrap;
    # read in drawing order so each individual order number stays together.
    $lib="$File.jar"
    $check="$File.java"
    try {
        $jar=[IO.Compression.ZipFile]::OpenRead((Get-AppPath report))
        try {
            $dep=$jar.Entries | Where-Object FullName -like 'BOOT-INF/lib/itextpdf-*.jar' | Select-Object -First 1
            [IO.Compression.ZipFileExtensions]::ExtractToFile($dep,$lib,$false)
        } finally { $jar.Dispose() }
        @'
import com.itextpdf.text.pdf.PdfReader;
import com.itextpdf.text.pdf.parser.*;
class TradePdf {
    public static void main(String[] args) throws Exception {
        var pdf = new PdfReader(args[0]);
        var text = new StringBuilder();
        try {
            for (int n = 1; n <= pdf.getNumberOfPages(); n++)
                text.append(PdfTextExtractor.getTextFromPage(pdf,n,new SimpleTextExtractionStrategy()));
        } finally { pdf.close(); }
        String content = text.toString().replaceAll("\\s+", "");
        if (!content.contains("未结金额") || !content.contains(args[1]) || !content.contains("应收")
            || !content.contains("15.75") || content.contains(args[2])) System.exit(1);
    }
}
'@ | Set-Content -LiteralPath $check -Encoding utf8
        & java '-Dfile.encoding=UTF-8' -cp $lib $check $File $SaleNo $PurchaseNo
        return $LASTEXITCODE -eq 0
    } finally {
        Remove-Item -LiteralPath $lib,$check -ErrorAction SilentlyContinue
    }
}

function Test-TradeReports($AdminToken,$Product,$PurchaseNo,$SaleNo,$ReceiptNo,$ShipmentNo,$Today) {
    $tag='TRREPORT-'+[guid]::NewGuid().ToString('N')
    $formats=[ordered]@{purchase='xlsx';sale='csv';fulfillment='csv';aging='pdf';turnover='csv'}
    $templates=(Invoke-Api '/report/api/templates?status=0' GET $AdminToken).data
    # Inventory timestamps use the application clock; order dates use the database clock.
    $day=[DateOnly]::ParseExact($Today,'yyyy-MM-dd',[cultureinfo]::InvariantCulture)
    $dates=@{from=$day.AddDays(-1).ToString('yyyy-MM-dd');to=$day.AddDays(1).ToString('yyyy-MM-dd')}
    try {
        foreach ($source in $formats.Keys) {
            $format=$formats[$source]
            $template=$templates | Where-Object dataSourceType -eq $source | Select-Object -First 1
            if (!$template.id) { throw "No active trade report template: $source" }
            $url="/report/api/reports/generate?templateId=$($template.id)&reportName=$tag&reportFormat=$format"
            $record=(Invoke-Api $url POST $AdminToken $dates).data
            Assert-Check ($record.id -and $record.status -eq '1' -and $record.fileSize -gt 0) "Trade $source $format generated"
            $file=Join-Path $script:LocalDirectory "downloads/$tag-$source.$format"
            try {
                $path="$script:ApiBaseURL/report/api/reports/$($record.id)/download"
                $download=Invoke-WebRequest $path -Headers @{token=$AdminToken} -OutFile $file -PassThru -TimeoutSec 60
                Assert-Check ($download.StatusCode -eq 200 -and $download.Headers['Content-Disposition'][0].Contains($tag) -and
                    (Get-Item -LiteralPath $file).Length -eq $record.fileSize) "Trade $source $format download matches record"
                if ($format -eq 'csv') { $rows=Import-Csv -LiteralPath $file -Encoding utf8 }
                switch ($source) {
                    purchase {
                        Assert-Check (Test-PurchaseWorkbook $file $PurchaseNo $Product) 'Trade purchase XLSX has revised quantity, receipts, returns and net amount'
                    }
                    sale {
                        $line=@($rows | Where-Object { $_.订单号 -eq $SaleNo -and $_.商品 -eq $Product })
                        Assert-Check ($line.Count -eq 1 -and $line[0].数量 -eq '3' -and $line[0].履约量 -eq '1' -and
                            [decimal]$line[0].净金额 -eq 15.75) 'Trade sale CSV has one partial shipment at its sale price'
                    }
                    fulfillment {
                        $moves=@($rows | Where-Object 商品 -eq $Product)
                        Assert-Check ($moves.Count -eq 3 -and
                            @($moves | Where-Object { $_.库存业务号 -eq $ReceiptNo -and $_.订单号 -eq $PurchaseNo -and $_.业务 -eq '采购入库' }).Count -eq 1 -and
                            @($moves | Where-Object { $_.订单号 -eq $PurchaseNo -and $_.业务 -eq '采购退货' -and $_.数量 -eq '2' }).Count -eq 1 -and
                            @($moves | Where-Object { $_.库存业务号 -eq $ShipmentNo -and $_.订单号 -eq $SaleNo -and $_.业务 -eq '销售发货' }).Count -eq 1
                        ) 'Trade fulfillment CSV links the receipt, return and shipment to the original orders'
                    }
                    aging {
                        Assert-Check (Test-AgingPdf $file $SaleNo $PurchaseNo) 'Trade aging PDF includes the unpaid sale but excludes the settled purchase'
                    }
                    turnover {
                        $line=@($rows | Where-Object 商品编码 -eq $Product)
                        Assert-Check ($line.Count -eq 1 -and $line[0].期初数量 -eq '0' -and $line[0].期末数量 -eq '1' -and
                            $line[0].出库件数 -eq '3' -and [decimal]$line[0].周转次数 -eq 6) 'Trade turnover CSV reconciles stock and external outflows'
                    }
                }
            } finally { Remove-Item -LiteralPath $file -ErrorAction SilentlyContinue }
        }
    } finally {
        $paths=Invoke-DevSql "SELECT REPLACE(file_path,CHAR(92),'/') FROM report_record WHERE report_name='$tag' AND file_path IS NOT NULL;"
        foreach ($path in $paths) {
            $full=[IO.Path]::GetFullPath($path)
            if ([IO.Path]::GetDirectoryName($full) -eq $env:REPORT_STORAGE_PATH -and
                [IO.Path]::GetFileName($full) -match '^report_\d+_\d+\.(pdf|xlsx|csv)$') {
                Remove-Item -LiteralPath $full -ErrorAction SilentlyContinue
            }
        }
        Invoke-DevSql "DELETE FROM report_record WHERE report_name='$tag';" | Out-Null
    }
}

# Run-All owns the administrator session for the ERP stage.
function Test-Trade([Parameter(Mandatory)][string]$AdminToken) {
    $code='TRAPI-'+[guid]::NewGuid().ToString('N')
    $root='/erp/trade'
    $tokens=@{}
    function New-TradeId { [guid]::NewGuid().ToString() }
    function Trade-Call($Who,$Path,$Data=$null,[switch]$Deny) {
        $method=if ($null -eq $Data) {'GET'} else {'POST'}
        $reply=Invoke-Api "$root/$Path" $method $tokens[$Who] $Data
        if ($Deny) {
            if ($reply.code -eq '200') { throw "Unexpected success $Who $method $Path" }
            return
        }
        if ($reply.code -ne '200') { throw "Trade $Who $method $Path failed ($($reply.code)): $($reply.msg)" }
        return $reply.data
    }
    try {
        foreach ($account in 'operator','keeper','approver','finance','manager') {
            $tokens[$account]=Get-AcceptanceToken $account $script:DevCredentials."${account}Password"
        }
        Invoke-DevSql @"
INSERT INTO erp_supplier(supplier_code,supplier_name) VALUES('$code','$code');
INSERT INTO erp_customer(customer_code,customer_name) VALUES('$code','$code');
INSERT INTO erp_product(product_code,product_name,unit,purchase_price,sale_price) VALUES
('$code','$code','件',10.25,15.75),('$code-B','$code-B','件',11,20);
"@ | Out-Null
        $p=[long](Invoke-DevSql "SELECT product_id FROM erp_product WHERE product_code='$code';")
        $b=[long](Invoke-DevSql "SELECT product_id FROM erp_product WHERE product_code='$code-B';")
        $supplier=[long](Invoke-DevSql "SELECT supplier_id FROM erp_supplier WHERE supplier_code='$code';")
        $customer=[long](Invoke-DevSql "SELECT customer_id FROM erp_customer WHERE customer_code='$code';")
        $warehouse=[long](Invoke-DevSql "SELECT id FROM erp_warehouse WHERE warehouse_code='A';")
        $today=[string](Invoke-DevSql 'SELECT CURRENT_DATE;')
        $request=@{id=New-TradeId;productId=$p;warehouseId=$warehouse;quantity=5;reason=$code}
        Trade-Call operator requests $request -Deny
        $requestId=Trade-Call keeper requests $request
        $repeated=Trade-Call keeper requests $request
        Assert-Check ($requestId -eq $request.id -and $repeated -eq $requestId) 'Trade keeper purchase request is idempotent'
        $purchase=@{id=New-TradeId;revision=0;partnerId=$supplier;requestId=$requestId;deliveryOn=$today;dueOn=$today;reason=$code;lines=@(
            @{productId=$p;warehouseId=$warehouse;quantity=5;price=10.25},@{productId=$b;warehouseId=$warehouse;quantity=1;price=11}
        )}
        Trade-Call manager PURCHASE/orders $purchase -Deny
        $draft=Trade-Call operator PURCHASE/orders $purchase
        $po="PURCHASE/orders/$($draft.id)"
        Assert-Check ($draft.total -eq 62.25 -and $draft.state -eq 'DRAFT') 'Trade server prices a two-line purchase order'
        $submitted=Trade-Call operator "$po/1/submit" @{}
        Trade-Call operator "$po/1/decision" @{approved=$true} -Deny
        $rejected=Trade-Call approver "$po/1/decision" @{approved=$false;comment='请复核数量'}
        Assert-Check ($submitted.state -eq 'PENDING' -and $rejected.state -eq 'REJECTED') 'Trade independent review and rejection'
        $purchase.revision=1
        $purchase.Remove('requestId')
        $purchase.lines[0].quantity=6
        $edited=Trade-Call operator PURCHASE/orders $purchase
        $resubmitted=Trade-Call operator "$po/2/submit" @{}
        $approved=Trade-Call approver "$po/2/decision" @{approved=$true;comment='已核对'}
        $detail=Trade-Call keeper $po
        $schedule=@(Trade-Call keeper "schedule?productId=$p")
        Assert-Check ($edited.revision -eq 2 -and $resubmitted.state -eq 'PENDING' -and $approved.state -eq 'APPROVED' -and
            $detail.reviews.Count -eq 2 -and $schedule.Count -eq 1 -and $schedule[0].remaining -eq 6) 'Trade revision history and seven-day inbound schedule exclude rejected lines'
        $lineId=$detail.lines[0].id
        $receipt=@{id=New-TradeId;revision=2;lines=@(@{lineId=$lineId;quantity=4});note='第一批'}
        Trade-Call operator "$po/fulfill" $receipt -Deny
        $posted=Trade-Call keeper "$po/fulfill" $receipt
        $retry=Trade-Call keeper "$po/fulfill" $receipt
        $after=Trade-Call keeper $po
        Assert-Check ($posted.posted -eq 41 -and $retry.state -eq 'PARTIAL' -and $after.movements.Count -eq 1) 'Trade receipt retry creates one stock movement and payable'
        Trade-Call keeper "$po/fulfill" @{id=New-TradeId;revision=2;lines=@(@{lineId=$lineId;quantity=3})} -Deny
        $money="settlements/$($draft.id)"
        $first=@{id=New-TradeId;amount=25;refund=$false;note='付款凭证 A'}
        Trade-Call keeper $money $first -Deny
        $partial=Trade-Call finance $money $first
        $same=Trade-Call finance $money $first
        Trade-Call finance $money @{id=New-TradeId;amount=20;refund=$false;note='超额'} -Deny
        Assert-Check ($partial.settled -eq 25 -and $same.settled -eq 25) 'Trade partial settlement, duplicate posting and overpayment guard'
        $return=@{id=New-TradeId;revision=2;lines=@(@{lineId=$lineId;quantity=2;originalNo=$after.movements[0].businessNo});note='退两件'}
        $credit=Trade-Call keeper "$po/return" $return
        $refunded=Trade-Call finance $money @{id=New-TradeId;amount=4.50;refund=$true;note='已收退款'}
        $closed=Trade-Call operator "$po/close" @{revision=2;note='取消余量'}
        Assert-Check ($credit.posted -eq 20.50 -and $refunded.settled -eq 20.50 -and $closed.state -eq 'CLOSED') 'Trade returns consume unpaid amounts first, then refund and close remainder'
        $source="/erp/accounting/sources/$($draft.id)"
        $trace=(Invoke-Api $source GET $tokens.finance).data
        $denied=Invoke-Api $source GET $tokens.keeper
        Assert-Check ($trace.number -eq $draft.orderNo -and $trace.fulfilled -eq 20.50 -and $trace.settled -eq 20.50 -and $trace.balance -eq 0 -and $trace.rows.Count -eq 4 -and $denied.HttpStatus -eq 403) 'P44/P47: finance traces original purchase, stock, return and refund; keeper denied'

        $sale=@{id=New-TradeId;revision=0;partnerId=$customer;deliveryOn=$today;dueOn=$today;reason=$code;lines=@(
            @{productId=$p;warehouseId=$warehouse;quantity=3;price=15.75},@{productId=$b;warehouseId=$warehouse;quantity=1;price=20}
        )}
        $sales=Trade-Call operator SALE/orders $sale
        $so="SALE/orders/$($sales.id)"
        Trade-Call operator "$so/1/submit" @{} | Out-Null
        Trade-Call approver "$so/1/decision" @{approved=$true} | Out-Null
        $order=Trade-Call keeper $so
        $balance="SELECT quantity FROM erp_inventory WHERE product_id=$p AND warehouse_id=$warehouse;"
        Assert-Check ([int](Invoke-DevSql $balance) -eq 2) 'Trade approved sales do not reserve or deduct stock'
        $shipping=@{id=New-TradeId;revision=1;lines=@(@{lineId=$order.lines[0].id;quantity=1},@{lineId=$order.lines[1].id;quantity=1})}
        Trade-Call keeper "$so/fulfill" $shipping -Deny
        Assert-Check ([int](Invoke-DevSql $balance) -eq 2 -and (Trade-Call keeper $so).movements.Count -eq 0) 'Trade multi-line shipment rolls back if another product is short'
        $shipping.lines=@($shipping.lines[0])
        $shipped=Trade-Call keeper "$so/fulfill" $shipping
        $ledger=Trade-Call finance "settlements/$($sales.id)"
        Assert-Check ([int](Invoke-DevSql $balance) -eq 1 -and $shipped.state -eq 'PARTIAL' -and $ledger.order.posted -eq 15.75) 'Trade partial shipment deducts stock and records receivable'
        $settlements=Trade-Call finance "settlements?keyword=$code"
        $summary=Trade-Call manager summary
        Assert-Check ($settlements.total -eq 2 -and $summary.receivable -ge 15.75) 'Trade finance reconciliation and manager totals'
        Test-TradeReports $AdminToken $code $draft.orderNo $sales.orderNo $after.movements[0].businessNo $ledger.movements[0].businessNo $today
    } finally {
        try { Remove-TradeData $code $tokens.approver } finally {
            foreach ($t in $tokens.Values) { Invoke-Api /sys/login/logout POST $t | Out-Null }
        }
    }
}
