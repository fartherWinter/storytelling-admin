function Test-ErpBrowser([Parameter(Mandatory)][string]$RunId) {
    if ($env:COMPOSE_PROJECT_NAME -ne 'storytelling-acceptance') { throw 'ERP browser checks require the isolated acceptance stack.' }
    . (Join-Path $PSScriptRoot 'Browser.ps1')
    Invoke-BrowserChecks -RunId $RunId -Only @('erp-pages')
    $summary=Get-Content -LiteralPath (Join-Path $script:ReportDir 'erp-browser-results.json') -Raw -Encoding UTF8 | ConvertFrom-Json
    Assert-Check ($summary.runId -eq $RunId -and $summary.passed -and $summary.pages.Count -gt 0 -and
        $summary.screenshots.Count -eq $summary.pages.Count*$summary.viewports.Count) "ERP: $($summary.pages.Count) new routes across $($summary.viewports.Count) viewports"
}
