$script:Apps = 'admin','system','workflow','report','api','gateway','ui'
function Get-AppPath($Name) {
    if ($Name -eq 'ui' -and $script:Business) { return Join-Path $script:LocalDirectory 'ui/node_modules/vite/bin/vite.js' }
    if ($Name -eq 'ui') { return Join-Path $script:ProjectRoot 'storytelling-ui/node_modules/vite/bin/vite.js' }
    $mod = if ($Name -eq 'gateway') {'gateway'} else {"storytelling-$Name"}
    return Join-Path $script:LocalDirectory "apps/$mod.jar"
}
function Save-ProcessMap {
    $script:ProcessMap | ConvertTo-Json | Set-Content -Path "$script:LocalDirectory/processes.json" -Encoding UTF8
}
function Read-ProcessMap {
    $script:ProcessMap = @{}
    if (Test-Path "$script:LocalDirectory/processes.json") {
        $script:ProcessMap = Get-Content -Path "$script:LocalDirectory/processes.json" -Encoding UTF8 -Raw | ConvertFrom-Json -AsHashtable
    }
}
function Get-OwnedProcess($Name) {
    $entry = $script:ProcessMap[$Name]
    if (!$entry) { return }
    $p = Get-Process -Id $entry.Id -ErrorAction SilentlyContinue
    if ($p -and "$($p.StartTime.ToUniversalTime().Ticks)" -eq "$($entry.Start)" -and $p.CommandLine.Contains((Get-AppPath $Name))) { return $p }
}
function Stop-AcceptanceApp($Name) {
    $proc = Get-OwnedProcess $Name
    if ($proc) {
        $proc.Kill($true)
        if (!$proc.WaitForExit(15000)) { throw "Stop timed out: $Name" }
    }
    $script:ProcessMap.Remove($Name)
    Save-ProcessMap
}
function Test-Port([int]$Port) {
    $client = [Net.Sockets.TcpClient]::new()
    try { return $client.ConnectAsync('127.0.0.1',$Port).Wait(500) -and $client.Connected } catch { return $false } finally { $client.Dispose() }
}
function Start-AcceptanceApp($Name) {
    $port = $script:PortMap[$Name]
    $app = Get-AppPath $Name
    if (Get-OwnedProcess $Name) { return }
    if (Test-Port $port) { throw "Port $port occupied by an unmanaged process; cannot start $Name" }
    $working = Join-Path $script:LocalDirectory "apps/$Name"
    [void][IO.Directory]::CreateDirectory($working)
    $envOverride = @{}
    if ($Name -eq 'ui') {
        $exe = (Get-Command node.exe).Source
        $working = Join-Path $script:ProjectRoot storytelling-ui
        $argsList = "`"$app`" --host 127.0.0.1 --port $port --strictPort"
        if ($script:Business) {
            $working = Join-Path $script:LocalDirectory 'ui'
            $argsList = "`"$app`" preview --outDir ../dist --host 127.0.0.1 --port $port --strictPort"
        }
    } else {
        $mod = if ($Name -eq 'gateway') {'gateway'} else {"storytelling-$Name"}
        $source = Join-Path $script:ProjectRoot "$mod/target/$mod-0.0.1-SNAPSHOT.jar"
        Copy-Item -LiteralPath $source -Destination $app -Force
        $exe = (Get-Command java.exe).Source
        $argsList = "-Xms96m -Xmx512m -XX:ActiveProcessorCount=4 -Dfile.encoding=UTF-8 -jar `"$app`""
        $envOverride.SERVER_PORT = "$port"
        if ($Name -eq 'admin') { $envOverride.SPRING_PROFILES_ACTIVE = "dev,local,$script:StackName" }
        if ($Name -eq 'api') { $envOverride.SPRING_PROFILES_ACTIVE = "$script:StackName,mall-core" }
        if ($Name -eq 'workflow') {
            $envOverride.SPRING_DATASOURCE_URL = $env:DB_URL.Replace('/storytelling?', '/storytelling_workflow?')
            $envOverride.DB_URL = $envOverride.SPRING_DATASOURCE_URL
        }
    }
    $log = "$script:LocalDirectory/logs/$Name"
    $proc = Start-Process -FilePath $exe -ArgumentList $argsList -WorkingDirectory $working -Environment $envOverride -PassThru -WindowStyle Hidden -RedirectStandardOutput "$log.log" -RedirectStandardError "$log.err"
    $script:ProcessMap[$Name]=@{Id=$proc.Id;Start="$($proc.StartTime.ToUniversalTime().Ticks)";Port=$port}
    Save-ProcessMap
    Write-Host "Started $Name on $port PID $($proc.Id)"
}
function Wait-AcceptanceApp($Name) {
    $until = [datetime]::UtcNow.AddSeconds(180)
    $port = $script:PortMap[$Name]
    do {
        if (!(Get-OwnedProcess $Name)) { throw "$Name exited; see logs/$Name.log" }
        if ((Test-Port $port) -and ($Name -eq 'ui' -or (Select-String -LiteralPath "$script:LocalDirectory/logs/$Name.log" -Pattern 'Started \w+Application in ' -Quiet))) {
            Write-Host "$Name ready on 127.0.0.1:$port"
            return
        }
        Start-Sleep -Seconds 1
    } while ([datetime]::UtcNow -lt $until)
    throw "Timeout: $Name"
}
function Restart-AcceptanceApp($Name) {
    Stop-AcceptanceApp $Name
    Start-AcceptanceApp $Name
    Wait-AcceptanceApp $Name
}
function Start-Stack {
    Read-ProcessMap
    $failures = @()
    foreach ($batch in @(@('admin','system'),@('workflow','report'),@('api','gateway'),@('ui'))) {
        foreach ($name in $batch) {
            try { Start-AcceptanceApp $name } catch { $failures += $_.Exception.Message }
        }
        foreach ($name in $batch) {
            try { Wait-AcceptanceApp $name } catch { $failures += $_.Exception.Message }
        }
    }
    if ($failures.Count) { throw ($failures -join ' / ') }
}
