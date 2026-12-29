#requires -Version 7.4
[CmdletBinding()]
param(
    [string[]]$Module = @('All'),
    [switch]$Resume,
    [switch]$Offline,
    [ValidateRange(0,28000)][int]$PortOffset,
    [ValidateSet('Run','Start','Test','Stop','Status')][string]$Mode='Run'
)
$ErrorActionPreference = 'Stop'
$script:TestModules = 'Smoke','Gateway','Authentication','Conference','ERP','Inventory','Workflow','Mall','Report','Browser'
foreach ($lib in 'Environment','Infrastructure','Database','Services','Build','Api','Summary','Gateway') {
    . (Join-Path $PSScriptRoot "acceptance/$lib.ps1")
}
$selection = @($Module -split ',' | ForEach-Object { $_.Trim() })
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
        docker compose -p storytelling-acceptance -f $script:ComposeFile stop
        if ($LASTEXITCODE) { throw 'Docker stop failed.' }
        Write-Host 'Acceptance stopped. Data and reports retained.'
        return
    }
    $record = "$script:LocalDirectory/progress.json"
    if (Test-Path $record) { $previous = Get-Content $record -Raw | ConvertFrom-Json -AsHashtable }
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
                foreach ($file in 'inventory-concurrency.json','browser-results.json') {
                    if ($file -like 'inventory-*' -and !$script:Run.stages.Inventory) { continue }
                    if ($file -like 'browser-*' -and !$script:Run.stages.Browser) { continue }
                    if (Test-Path "$old/reports/$file") { Copy-Item -LiteralPath "$old/reports/$file" -Destination $script:ReportDir }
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
            if ($test -ne 'Gateway') { . (Join-Path $PSScriptRoot "acceptance/$test.ps1") }
            Invoke-Stage $test {
                if ($test -eq 'Smoke') { Invoke-SmokeChecks }
                elseif ($test -eq 'Browser') {
                    . (Join-Path $PSScriptRoot 'acceptance/Inventory.ps1')
                    Invoke-BrowserChecks $runId
                } else {
                    $session = Get-AcceptanceToken
                    try { & "Invoke-${test}Checks" $session }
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
        foreach ($file in 'maven-tests.json','inventory-concurrency.json','browser-results.json','migration-status.json','service-status.json','toolchain.json') {
            if (!(Test-Path "$script:ReportDir/$file")) { 'null' | Set-Content "$latest/$file" }
        }
        Get-ChildItem $script:ReportDir -File | Copy-Item -Destination $latest -Force
        $logDir = [IO.Directory]::CreateDirectory("$snapshot/logs")
        Get-ChildItem "$script:LocalDirectory/logs" -File | Where-Object { $_.LastWriteTime -ge [datetime]$script:Run.started } | Copy-Item -Destination $logDir.FullName -Force
    }
    if (!$script:Run.success) { throw 'Acceptance failed. See .local/acceptance/reports/summary.html.' }
} finally {
    [Console]::OutputEncoding = $originalEncoding
    if ($script:RunLock) { $script:RunLock.Dispose() }
    foreach ($var in (Get-ChildItem Env: | Where-Object Name -match '^(SPRING_|STORYTELLING_|REDIS_|RABBITMQ_|SERVER_|DB_URL$|ADMIN_|SYSTEM_PORT$|API_PORT$|WORKFLOW_PORT$|REPORT_|VITE_|SA_TOKEN_|APP_SECURITY_|COMPOSE_PROJECT_NAME$|MAVEN_OPTS$)')) {
        if ($originalEnv.Contains($var.Name)) { [Environment]::SetEnvironmentVariable($var.Name,$originalEnv[$var.Name],'Process') }
        else { Remove-Item -LiteralPath "Env:$($var.Name)" }
    }
    Pop-Location
}
