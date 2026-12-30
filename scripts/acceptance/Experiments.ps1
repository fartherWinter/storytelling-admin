function Measure-ReplayRound($Token, $Url, $Product) {
    $watch = [Diagnostics.Stopwatch]::StartNew()
    $latencies = @(1..120 | ForEach-Object -Parallel {
        $timer = [Diagnostics.Stopwatch]::StartNew()
        $result = Invoke-RestMethod -Uri $using:Url -Headers @{token=$using:Token} -TimeoutSec 30
        if ($result.code -ne '200' -or $result.data.revision -ne 1000 -or $result.data.latest -ne 1000 -or
            $result.data.productId -ne $using:Product) { throw 'Unexpected replay result' }
        $timer.Elapsed.TotalMilliseconds
    } -ThrottleLimit 12)
    $watch.Stop()
    if ($latencies.Count -ne 120) { throw 'Missing benchmark responses' }
    return @{
        throughput = [math]::Round(120 / $watch.Elapsed.TotalSeconds,2)
        p95Ms = [math]::Round(($latencies | Sort-Object)[113],2)
    }
}

function Invoke-ExperimentsChecks($Token) {
    $sample = "$script:ReportDir/demand-experiment.json"
    & pwsh -NoProfile -File "$script:ProjectRoot/scripts/Export-Demand.ps1" -Sample -OutputPath $sample
    if ($LASTEXITCODE) { throw 'Could not prepare paired weeks' }
    $inputs = @($sample)
    foreach ($file in 'demand-orders.json','demand-incomplete.json') {
        if (Test-Path "$script:ReportDir/$file") { $inputs += "$script:ReportDir/$file" }
    }
    $env:PYTHONUTF8 = '1'
    $audit = & python ./scripts/experiments/demand.py @inputs
    if ($LASTEXITCODE) { throw 'Demand audit failed' }
    $audit | Set-Content -Path "$script:ReportDir/demand-audit.json" -Encoding UTF8
    $example = ($audit | ConvertFrom-Json)[0]
    Assert-Check ($example.matched -and $example.meetsThreshold -and $example.weeksWithMoreShortage.Count -eq 1) 'Independent weekly audit finds one worse week despite lower overall shortages'

    $env:GOTOOLCHAIN = 'local'
    $go = "$script:LocalDirectory/downloads/replay.exe"
    & go build -o $go ./scripts/experiments/replay.go
    if ($LASTEXITCODE) { throw 'Local Go build failed' }
    $code = 'INV-' + [guid]::NewGuid().ToString('N')
    $old = $env:SPRING_THREADS_VIRTUAL_ENABLED
    $runs = @()
    Read-ProcessMap
    try {
        $fixture = New-LedgerFixture $Token $code
        $product = $fixture.product
        $url = "$script:ApiBaseURL/erp/inventory/replay?productId=$product&revision=1000"
        foreach ($mode in 'platform','virtual','virtual','platform') {
            $env:SPRING_THREADS_VIRTUAL_ENABLED = if ($mode -eq 'virtual') { 'true' } else { 'false' }
            Restart-AcceptanceApp admin
            $probe = Invoke-WebRequest -Uri $url -Headers @{token=$Token} -TimeoutSec 30
            Assert-Check ($probe.Headers['X-Replay-Thread'][0] -eq $mode -and
                ($probe.Content | ConvertFrom-Json).data.revision -eq 1000) "Confirmed $mode HTTP worker on V1000"
            $rounds = @()
            $clients = if ($runs.Count -lt 2) { 'PowerShell','Go' } else { 'Go','PowerShell' }
            foreach ($client in $clients) {
                foreach ($round in 0..3) {
                    if ($client -eq 'PowerShell') {
                        $metrics = Measure-ReplayRound $Token $url $product
                    } else {
                        $metrics = @{port=$script:PortMap.gateway;product=$product;token=$Token;mode=$mode} |
                            ConvertTo-Json -Compress | & $go | ConvertFrom-Json
                        if ($LASTEXITCODE -or !$metrics) { throw 'Go replay failed' }
                    }
                    if (!$round) { continue }
                    $threads = Invoke-DevSql "SHOW GLOBAL STATUS LIKE 'Threads_connected';"
                    $rounds += [ordered]@{
                        client=$client;round=$round;throughput=$metrics.throughput;p95Ms=$metrics.p95Ms
                        workingSetMiB=[math]::Round((Get-OwnedProcess admin).WorkingSet64 / 1MB,1)
                        mysqlConnections=[int](($threads -split '\s+')[-1])
                    }
                }
                Write-Host "$mode / $client measured 3 rounds on V1000"
            }
            $runs += @{mode=$mode;rounds=$rounds}
            $evidence = [ordered]@{product=$product;revision=1000;requests=120;concurrency=12;warmups=1;runs=$runs}
            $evidence | ConvertTo-Json -Depth 6 | Set-Content -Path "$script:ReportDir/thread-experiment.json" -Encoding UTF8
        }
        Assert-Check ($runs.rounds.Count -eq 24) 'ABBA thread comparison: both clients completed 24 measured rounds'
    } finally {
        $env:SPRING_THREADS_VIRTUAL_ENABLED = $old
        try { Restart-AcceptanceApp admin } finally { Remove-ErpFixture $code }
    }
}
