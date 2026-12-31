function Test-ErpBrowser([Parameter(Mandatory)][string]$RunId) {
    if ($env:COMPOSE_PROJECT_NAME -ne 'storytelling-acceptance') { throw 'ERP browser checks require the isolated acceptance stack.' }
    . (Join-Path $PSScriptRoot 'Browser.ps1')
    if ($RunId -notmatch '^[a-zA-Z0-9-]{5,44}$') { throw 'Invalid ERP browser run identifier' }
    $tag="P37-$RunId"
    $center=[guid]::NewGuid().ToString()
    $bom=[guid]::NewGuid().ToString()
    $first=[guid]::NewGuid().ToString()
    $second=[guid]::NewGuid().ToString()
    # Two orders share a center, but only the second is selected via the risk list.
    Invoke-DevSql @"
START TRANSACTION;
INSERT INTO erp_product(product_code,product_name,unit) VALUES('$tag','$tag','件'),('$tag-M','$tag-M','件');
SET @factory=(SELECT id FROM erp_warehouse WHERE warehouse_code='A');
SET @part=(SELECT product_id FROM erp_product WHERE product_code='$tag-M');
INSERT INTO erp_ops_center(id,name,capacity) VALUES('$center','$tag',480);
INSERT INTO erp_ops_bom(id,product_id,revision,active) SELECT '$bom',product_id,1,1 FROM erp_product WHERE product_code='$tag';
INSERT INTO erp_ops_part(bom_id,product_id,qty,mode) VALUES('$bom',@part,1,'BUY');
INSERT INTO erp_ops_route(bom_id,seq,title,center_id,minutes) VALUES('$bom',1,'装配','$center',60);
INSERT INTO erp_ops_job(id,bom_id,warehouse_id,qty,due,state,created_at) VALUES
('$first','$bom',@factory,5,CURRENT_DATE,'PLAN',NOW()-INTERVAL 1 MINUTE),
('$second','$bom',@factory,4,CURRENT_DATE,'PLAN',NOW());
INSERT INTO erp_ops_need(job_id,product_id,qty,price) VALUES('$first',@part,5,0),('$second',@part,4,0);
COMMIT;
"@ | Out-Null
    try {
        Invoke-BrowserChecks -RunId $RunId -Only @('erp-pages')
        $unchanged=Invoke-DevSql "SELECT COUNT(*) FROM erp_ops_job WHERE bom_id='$bom' AND state='PLAN' AND stage=1 AND due=CURRENT_DATE;"
        Assert-Check ($unchanged -eq 2) 'P39: preview preserves both work orders'
        $preserved=Invoke-DevSql @"
SELECT COUNT(*) FROM erp_ops_need n JOIN erp_ops_job j ON j.id=n.job_id
 WHERE j.bom_id='$bom' AND j.device_id IS NULL AND n.qty=j.qty AND n.issued=0
 AND NOT EXISTS(SELECT 1 FROM erp_ops_stock s WHERE s.job_id=j.id)
 AND NOT EXISTS(SELECT 1 FROM erp_inventory_log l WHERE l.product_id=n.product_id)
 AND NOT EXISTS(SELECT 1 FROM erp_ops_device d WHERE d.center_id='$center');
"@
        Assert-Check ($preserved -eq 2) 'P49: no dispatch, device, material issue or stock writes'
        $receipts=Invoke-DevSql "SELECT COUNT(*) FROM erp_business_scenario WHERE name='retry-$RunId';"
        Assert-Check ($receipts -eq 1) 'P42: lost response produced only one persisted snapshot'
        $linked=Invoke-DevSql "SELECT COUNT(*) FROM erp_purchase_request r JOIN erp_ops_need n ON r.id=n.purchase_id WHERE n.job_id='$second' AND r.quantity=4;"
        Assert-Check ($linked -eq 1) 'P48: one confirmed shortage links to a real request'
    } finally {
        Invoke-DevSql @"
START TRANSACTION;
DELETE FROM erp_business_scenario WHERE name IN ('$tag','retry-$RunId') AND owner_id=(SELECT user_id FROM sys_user WHERE user_name='admin');
DELETE e FROM erp_ops_event e JOIN erp_ops_need n ON e.id=n.purchase_id WHERE n.job_id='$second';
DELETE FROM erp_ops_need WHERE job_id IN ('$first','$second');
DELETE r FROM erp_purchase_request r JOIN erp_product p ON p.product_id=r.product_id WHERE p.product_code='$tag-M';
DELETE FROM erp_ops_job WHERE bom_id='$bom';
DELETE FROM erp_ops_route WHERE bom_id='$bom';
DELETE FROM erp_ops_part WHERE bom_id='$bom';
DELETE FROM erp_ops_bom WHERE id='$bom';
DELETE FROM erp_ops_center WHERE id='$center';
DELETE FROM erp_product WHERE product_code IN ('$tag','$tag-M');
COMMIT;
"@ | Out-Null
    }
    $summary=Get-Content -LiteralPath (Join-Path $script:ReportDir 'erp-browser-results.json') -Raw -Encoding UTF8 | ConvertFrom-Json
    Assert-Check ($summary.runId -eq $RunId -and $summary.passed -and $summary.pages.Count -gt 0 -and
        $summary.screenshots.Count -eq $summary.pages.Count*$summary.viewports.Count+6) "ERP: $($summary.pages.Count) routes across $($summary.viewports.Count) viewports and six decision views"
}
