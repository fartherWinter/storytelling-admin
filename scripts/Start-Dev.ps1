param(
    [switch] $InfraOnly,
    [switch] $SkipBuild,
    [switch] $Restart
)
. (Join-Path $PSScriptRoot 'DevEnvironment.ps1')
Initialize-DevEnvironment

& docker compose -f $script:ComposeFile up -d --wait --wait-timeout 240
if ($LASTEXITCODE -ne 0) { throw 'Docker development services did not become healthy.' }
Update-DevDatabase
if ($InfraOnly) { return }

$jar = Join-Path $script:ProjectRoot 'storytelling-admin/target/storytelling-admin-0.0.1-SNAPSHOT.jar'
$pidPath = Join-Path $script:LocalDirectory 'admin.pid'
if (Test-Path -LiteralPath $pidPath) {
    $previousPid = [int](Get-Content -LiteralPath $pidPath)
    $previous = Get-CimInstance Win32_Process -Filter "ProcessId = $previousPid"
    if ($previous -and $previous.CommandLine.Contains($jar)) {
        if (-not $Restart) {
            Write-Host "Admin process $previousPid already exists. Use -Restart after changing code. Logs: .local/admin.stdout.log"
            return
        }
        # Oracle's java launcher may have a separate JVM child. Validate both
        # command lines before stopping only this launcher's process tree.
        $children = Get-CimInstance Win32_Process -Filter "ParentProcessId = $previousPid"
        foreach ($child in $children) {
            if ($child.CommandLine -and $child.CommandLine.Contains($jar)) {
                Stop-Process -Id $child.ProcessId -ErrorAction SilentlyContinue
            }
        }
        Stop-Process -Id $previousPid -ErrorAction SilentlyContinue
    }
}
if (-not $SkipBuild) {
    Push-Location $script:ProjectRoot
    try {
        & mvn -B -ntp -pl storytelling-admin -am -DskipTests package
        if ($LASTEXITCODE -ne 0) { throw 'Admin build failed.' }
    } finally { Pop-Location }
}
if (-not (Test-Path -LiteralPath $jar)) { throw 'Admin JAR is missing. Run without -SkipBuild.' }

if (Get-NetTCPConnection -LocalPort 8085 -State Listen -ErrorAction SilentlyContinue) {
    throw 'Port 8085 is occupied. No existing process was stopped.'
}
$process = Start-Process -FilePath 'java' -ArgumentList @('-jar', "`"$jar`"") `
    -WorkingDirectory $script:ProjectRoot -WindowStyle Hidden -PassThru `
    -RedirectStandardOutput (Join-Path $script:LocalDirectory 'admin.stdout.log') `
    -RedirectStandardError (Join-Path $script:LocalDirectory 'admin.stderr.log')
[System.IO.File]::WriteAllText($pidPath, [string]$process.Id)
Write-Host "Admin started with PID $($process.Id). Logs: .local/admin.stdout.log"
$deadline = (Get-Date).AddSeconds(180)
while ((Get-Date) -lt $deadline) {
    $process.Refresh()
    if ($process.HasExited) { throw 'Admin exited during startup. Inspect .local/admin.stdout.log and admin.stderr.log.' }
    if (Select-String -LiteralPath (Join-Path $script:LocalDirectory 'admin.stdout.log') `
            -Pattern 'Application run failed|APPLICATION FAILED TO START' -Quiet) {
        throw 'Admin startup failed. Inspect .local/admin.stdout.log.'
    }
    if (Select-String -LiteralPath (Join-Path $script:LocalDirectory 'admin.stdout.log') `
            -Pattern 'Started WebApplication' -Quiet) {
        Write-Host 'Admin startup completed: http://127.0.0.1:8085'
        return
    }
    Start-Sleep -Seconds 2
}
throw 'Admin startup timed out after 180 seconds. The process was left running for inspection.'
