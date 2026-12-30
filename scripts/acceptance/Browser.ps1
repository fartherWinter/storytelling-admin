function Invoke-BrowserChecks([string]$RunId, [string[]]$Only = @(), $Ledger) {
    # Keep test account credentials off the command line and out of browser artifacts.
    $options = @{
        runId = $RunId
        baseURL = $script:UIBaseURL
        reportDir = $script:ReportDir
        screenDir = $script:ScreenDir
        compose = $script:ComposeFile
        only = @($Only)
        ledger = $Ledger
        users = @{}
    }
    foreach ($account in 'Admin','Operator','Keeper','Approver','Reader','Finance','Manager','Mallops') {
        $options.users[$account.ToLowerInvariant()] = $script:DevCredentials."${account}Password"
    }
    $driver = Join-Path $script:ProjectRoot 'storytelling-ui/tests/acceptance.mjs'
    $trade = !$Only.Count -or 'trade' -in $Only
    $mall = !$Only.Count -or 'mall' -in $Only
    $planning = !$Only.Count -or 'planning' -in $Only
    $safe = $RunId -replace '[^a-zA-Z0-9-]',''
    if (($trade -or $mall -or $planning) -and ($safe.Length -lt 5 -or $safe -cne $RunId)) { throw 'Browser fixtures require a run identifier' }
    $tradeCode = 'TRUI-' + $safe.Substring(0,[math]::Min($safe.Length,44))
    $mallCode = 'UIMALL-' + $safe.Substring(0,[math]::Min($safe.Length,48))
    try {
        if ($trade) {
            Invoke-DevSql @"
INSERT INTO erp_product(product_code,product_name,unit,purchase_price,sale_price) VALUES ('$tradeCode','$tradeCode','件',10.25,15.75);
INSERT INTO erp_supplier(supplier_code,supplier_name) VALUES ('$tradeCode','$tradeCode');
"@ | Out-Null
        }
        if (!$Only.Count -or 'erp' -in $Only) {
            & pwsh -NoProfile -File "$script:ProjectRoot/scripts/Export-Demand.ps1" -Sample -ProductCode "UIERP-$RunId" -OutputPath "$script:ReportDir/demand-sample.json"
            if ($LASTEXITCODE) { throw 'Demand sample preparation failed' }
        }
        $options | ConvertTo-Json -Depth 4 -Compress | & node $driver
        if ($LASTEXITCODE) { throw 'Browser acceptance failed; see the browser reports and screenshots for this run.' }
        Assert-Check $true 'Browser workflows, permissions and responsive layouts'
    } finally {
        try {
            if ($trade) { Remove-TradeBrowserData $RunId }
        } finally {
            try {
                if ($mall) {
                    Invoke-DevSql @"
START TRANSACTION;
DELETE s FROM mall_product_sku s JOIN mall_product p ON s.product_id=p.id WHERE p.product_code='$mallCode' AND s.sku_code='$mallCode-1';
DELETE FROM mall_product WHERE product_code='$mallCode';
COMMIT;
"@ | Out-Null
                }
            } finally {
                try {
                    if ($planning) {
                        $batchName = '补货验收 ' + $safe.Substring(0,[math]::Min($safe.Length,75))
                        $fixture = @"
s.run_name='$batchName' AND p.product_code='CHRONOS-01' AND s.run_key IS NOT NULL
AND NOT EXISTS (SELECT 1 FROM erp_transfer_plan t WHERE t.owner_id=s.owner_id AND t.run_key=s.run_key AND t.product_id=s.product_id)
"@
                        Invoke-DevSql @"
START TRANSACTION;
DELETE b FROM erp_simulation_branch b JOIN erp_simulation s ON s.id=b.simulation_id JOIN erp_product p ON p.product_id=s.product_id WHERE $fixture;
DELETE s FROM erp_simulation s JOIN erp_product p ON p.product_id=s.product_id WHERE $fixture;
COMMIT;
"@ | Out-Null
                    }
                } finally {
                    if ((!$Only.Count -or 'erp' -in $Only) -and (Get-Command Remove-ErpBrowserData -ErrorAction SilentlyContinue)) {
                        Remove-ErpBrowserData $RunId
                    }
                }
            }
        }
    }
}
