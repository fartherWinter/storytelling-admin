#requires -Version 7.4
[CmdletBinding()]
param(
    [string[]]$Module = @('All'),
    [ValidateSet('Acceptance','Business')][string]$Stack='Acceptance',
    [switch]$Resume,
    [switch]$Offline,
    [ValidateRange(0,28000)][int]$PortOffset,
    [ValidateSet('Run','Start','Test','Stop','Status')][string]$Mode='Run'
)
$ErrorActionPreference = 'Stop'
$script:Business = $Stack -eq 'Business'
if ($script:Business -and $Mode -notin 'Start','Stop','Status') { throw 'Business mode does not accept test fixtures.' }
$selection = @($Module -split ',' | ForEach-Object { $_.Trim() })
$script:TestModules = 'Smoke','Gateway','Authentication','Conference','ERP','Commercial','Warehouse','Operations','Accounting','Inventory','Workflow','Mall','Report','Browser','ErpBrowser'
foreach ($extra in 'Recovery','Ledger','Experiments') {
    if ($extra -in $selection) { $script:TestModules += $extra }
}
$evidenceFiles = @{
    Inventory='inventory-concurrency.json'
    Mall='demand-orders.json','demand-incomplete.json'
    ErpBrowser='erp-browser-results.json'
    Browser='browser-results.json','demand-sample.json'
    Recovery='recovery.json','recovery-concurrency.json'
    Ledger='ledger.json','ledger-1000.json','ledger-10000.json','ledger-100000.json',
        'ledger-browser-1000.json','ledger-browser-10000.json','ledger-browser-100000.json'
    Experiments='thread-experiment.json','demand-experiment.json','demand-audit.json'
}
foreach ($lib in 'Environment','Infrastructure','Database','Services','Build','Api','Summary','Gateway') {
    . (Join-Path $PSScriptRoot "acceptance/$lib.ps1")
}
foreach ($test in $selection) {
    if ($test -ne 'All' -and $test -notin $script:TestModules) { throw "Unknown module $test. Use All or $($script:TestModules -join ', ')." }
}
$selected = @($script:TestModules | Where-Object { $_ -in $selection -or 'All' -in $selection })
if ($Mode -eq 'Start') { $selected = @() }
if ($Resume -and $Mode -ne 'Run') { throw '-Resume applies to Run-All only.' }
# Direct invocations in an existing PowerShell session must not redirect the dev tools to the acceptance stack.
$originalEnv = [Environment]::GetEnvironmentVariables('Process')
$originalEncoding = [Console]::OutputEncoding
$OutputEncoding = [Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
Push-Location $script:ProjectRoot
try {
    if ($Mode -in 'Status','Stop' -and !(Test-Path "$script:LocalDirectory/credentials.json")) {
        Write-Host 'Acceptance environment has not been initialized.'
        return
    }
    Initialize-Acceptance $PortOffset -ReadOnly:($Mode -eq 'Status') -ExplicitOffset:($PSBoundParameters.ContainsKey('PortOffset'))
    if ($Mode -eq 'Status') { Get-StackStatus | Format-Table; return }
    if ($Mode -eq 'Stop') {
        Stop-Stack
        docker compose -p $env:COMPOSE_PROJECT_NAME -f $script:ComposeFile stop
        if ($LASTEXITCODE) { throw 'Docker stop failed.' }
        Write-Host "$script:StackName stopped. Data and reports retained."
        return
    }
    $record = "$script:LocalDirectory/progress.json"
    if (Test-Path $record) { $previous = Get-Content -Path $record -Encoding UTF8 -Raw | ConvertFrom-Json -AsHashtable }
    $runId = (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N').Substring(0,6)
    $script:Run = [ordered]@{id=$runId;mode=$Mode;modules=$selected;started=[datetime]::Now.ToString('o');stages=[ordered]@{};success=$false;fatal='';stamp=''}
    $snapshot = "$script:LocalDirectory/runs/$runId"
    $script:ReportDir = "$snapshot/reports"
    $script:ScreenDir = "$snapshot/screenshots"
    [void][IO.Directory]::CreateDirectory($script:ReportDir)
    [void][IO.Directory]::CreateDirectory($script:ScreenDir)
    try {
        Invoke-Stage Preflight {
            Test-Toolchain
            if ($Mode -ne 'Test') { $script:Run.stamp = (Get-SourceStamp) + ':' + $script:PortMap.ui }
        } -Required
        $canResume = $Resume -and $previous.mode -eq 'Run' -and !$previous.success -and $previous.stamp -eq $script:Run.stamp
        if ($Resume -and !$canResume) { Write-Host 'No matching incomplete run. Running all selected stages.' }
        $reuse = $canResume -and $previous.stages.BackendBuild.status -eq 'PASS'
        if ($Mode -ne 'Test') {
            if ($reuse) {
                foreach ($app in $script:Apps) {
                    if ($app -eq 'ui') { continue }
                    $mod = if ($app -eq 'gateway') {'gateway'} else {"storytelling-$app"}
                    $path = "$mod/target/$mod-0.0.1-SNAPSHOT.jar"
                    if (!(Test-Path $path)) { $reuse=$false }
                }
            }
            if ($reuse) {
                $script:Run.stages.BackendBuild=$previous.stages.BackendBuild
                $script:Run.resumedFrom = $previous.id
                $old = "$script:LocalDirectory/runs/$($previous.id)"
                Copy-Item -LiteralPath "$old/reports/maven-tests.json" -Destination $script:ReportDir
            } else { Invoke-Stage BackendBuild { Invoke-BackendBuild } -Required }
            $reuse = $reuse -and $previous.stages.FrontendBuild.status -eq 'PASS' -and (Test-Path (Get-AppPath ui)) -and (Test-Path "$script:LocalDirectory/dist/index.html")
            if ($reuse) {
                $script:Run.stages.FrontendBuild=$previous.stages.FrontendBuild
                foreach ($test in $selected) {
                    if ($previous.stages[$test].status -eq 'PASS') { $script:Run.stages[$test] = $previous.stages[$test] }
                }
                foreach ($test in $evidenceFiles.Keys) {
                    if (!$script:Run.stages[$test]) { continue }
                    foreach ($file in $evidenceFiles[$test]) {
                        if (Test-Path "$old/reports/$file") { Copy-Item -LiteralPath "$old/reports/$file" -Destination $script:ReportDir }
                    }
                }
                if ($script:Run.stages.Browser) { Get-ChildItem "$old/screenshots" -Filter '*.png' | Copy-Item -Destination $script:ScreenDir }
            }
            else { Invoke-Stage FrontendBuild { Invoke-FrontendBuild } -Required }
            Invoke-Stage Infrastructure { Start-Infrastructure } -Required
            Invoke-Stage Database { Initialize-AcceptanceDatabase } -Required
        }
        Invoke-Stage Services {
            if ($Mode -ne 'Test') {
                if (!$reuse -or $previous.stages.Services.status -ne 'PASS') { Stop-Stack }
                Start-Stack
            }
            $status = Get-StackStatus
            Assert-Check (@($status | Where-Object { !$_.ready }).Count -eq 0) 'All six apps, UI and four middleware services are ready'
        } -Required
        foreach ($test in $selected) {
            if ($reuse -and $previous.stages[$test].status -eq 'PASS') {
                $script:Run.stages[$test] = $previous.stages[$test]
                Write-Host "Reusing passed $test from $($previous.id)"
                continue
            }
            if ($test -in 'Recovery','Ledger','Experiments') { . (Join-Path $PSScriptRoot 'acceptance/Inventory.ps1') }
            if ($test -in 'Ledger','Experiments') {
                . (Join-Path $PSScriptRoot 'acceptance/Browser.ps1')
                . (Join-Path $PSScriptRoot 'acceptance/Ledger.ps1')
            }
            if ($test -notin 'Gateway','Recovery','Ledger','Accounting') { . (Join-Path $PSScriptRoot "acceptance/$test.ps1") }
            if ($test -in 'ERP','Browser','Warehouse','ErpBrowser') { . (Join-Path $PSScriptRoot 'acceptance/Trade.ps1') }
            if ($test -eq 'Inventory') { . (Join-Path $PSScriptRoot 'acceptance/Planning.ps1') }
            if ($test -eq 'Mall') { . (Join-Path $PSScriptRoot 'acceptance/MallAdmin.ps1') }
            Invoke-Stage $test {
                if ($test -eq 'Smoke') { Invoke-SmokeChecks }
                elseif ($test -eq 'Accounting') {
                    & (Join-Path $PSScriptRoot 'acceptance/Accounting.ps1') -Environment acceptance
                    Assert-Check $true 'Accounting: isolated MySQL opening, production costs, reconciliation, budget, depreciation, statements and close'
                }
                elseif ($test -eq 'ErpBrowser') { Test-ErpBrowser $runId }
                elseif ($test -eq 'Browser') {
                    . (Join-Path $PSScriptRoot 'acceptance/Inventory.ps1')
                    Invoke-BrowserChecks $runId
                } else {
                    $session = Get-AcceptanceToken
                    try {
                        & "Invoke-${test}Checks" $session
                        if ($test -eq 'ERP') { Test-Trade $session }
                        if ($test -eq 'Inventory') { Test-Planning }
                        if ($test -eq 'Mall') { Test-MallAdmin }
                    }
                    finally { Invoke-Api /sys/login/logout POST $session | Out-Null }
                }
            }
        }
        Invoke-Stage FinalStatus {
            $state = Get-StackStatus
            Assert-Check (@($state | Where-Object { !$_.ready }).Count -eq 0) 'Stack still running after checks'
        }
    } catch {
        $script:Run.fatal = "Stopped at $($_.InvocationInfo.ScriptName | Split-Path -Leaf):$($_.InvocationInfo.ScriptLineNumber) — $($_.Exception.Message)"
        Write-Host $script:Run.fatal -ForegroundColor Red
    } finally {
        Write-AcceptanceReport
        $latest = "$script:LocalDirectory/reports"
        $published = @('maven-tests.json','migration-status.json','service-status.json','toolchain.json')
        foreach ($test in $evidenceFiles.Keys) { $published += $evidenceFiles[$test] }
        foreach ($file in $published) {
            if (!(Test-Path "$script:ReportDir/$file")) { 'null' | Set-Content -Path "$latest/$file" -Encoding UTF8 }
        }
        Get-ChildItem $script:ReportDir -File | Copy-Item -Destination $latest -Force
        $logDir = [IO.Directory]::CreateDirectory("$snapshot/logs")
        Get-ChildItem "$script:LocalDirectory/logs" -File | Where-Object { $_.LastWriteTime -ge [datetime]$script:Run.started } | Copy-Item -Destination $logDir.FullName -Force
    }
    if (!$script:Run.success) { throw "Startup or checks failed. See $script:LocalDirectory/reports/summary.html." }
} finally {
    [Console]::OutputEncoding = $originalEncoding
    if ($script:RunLock) { $script:RunLock.Dispose() }
    foreach ($var in (Get-ChildItem Env: | Where-Object Name -match '^(APP_MALL_|SPRING_|STORYTELLING_|REDIS_|RABBITMQ_|SERVER_|DB_URL$|ADMIN_|SYSTEM_PORT$|API_PORT$|WORKFLOW_PORT$|REPORT_|VITE_|SA_TOKEN_|APP_SECURITY_|COMPOSE_PROJECT_NAME$|MAVEN_OPTS$|GOTOOLCHAIN$|PYTHONUTF8$)')) {
        if ($originalEnv.Contains($var.Name)) { [Environment]::SetEnvironmentVariable($var.Name,$originalEnv[$var.Name],'Process') }
        else { Remove-Item -LiteralPath "Env:$($var.Name)" }
    }
    Pop-Location
}
