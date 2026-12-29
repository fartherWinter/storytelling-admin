function Invoke-BrowserChecks([string]$RunId, [string[]]$Only = @()) {
    # Keep test account credentials off the command line and out of browser artifacts.
    $options = @{
        runId = $RunId
        baseURL = $script:UIBaseURL
        reportDir = $script:ReportDir
        screenDir = $script:ScreenDir
        compose = $script:ComposeFile
        only = @($Only)
        users = @{}
    }
    foreach ($account in 'Admin','Operator','Keeper','Approver','Reader') {
        $options.users[$account.ToLowerInvariant()] = $script:DevCredentials."${account}Password"
    }
    $driver = Join-Path $script:ProjectRoot 'storytelling-ui/tests/acceptance.mjs'
    try {
        $options | ConvertTo-Json -Depth 4 -Compress | & node $driver
        if ($LASTEXITCODE) { throw 'Browser acceptance failed; see browser-results.json and screenshots.' }
        Assert-Check $true 'Browser workflows, permissions and responsive layouts'
    } finally {
        if ((!$Only.Count -or 'erp' -in $Only) -and (Get-Command Remove-ErpBrowserData -ErrorAction SilentlyContinue)) {
            Remove-ErpBrowserData $RunId
        }
    }
}
