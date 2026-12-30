function Write-RunState {
    $files = @("$script:ReportDir/progress.json")
    if ($script:Run.mode -eq 'Run' -and $script:Run.stages.Count -gt 1) { $files += "$script:LocalDirectory/progress.json" }
    $script:Run.updated = [DateTime]::Now.ToString('o')
    $json = $script:Run | ConvertTo-Json -Depth 12
    foreach ($file in $files) {
        $json | Set-Content -Path "$file.tmp" -Encoding UTF8
        [IO.File]::Move("$file.tmp", $file, $true)
    }
}
function Invoke-Stage([string]$Name, [scriptblock]$Work, [switch]$Required) {
    $started = [datetime]::Now
    $script:Checks.Clear()
    $item = [ordered]@{name=$Name;status='RUNNING';started=$started.ToString('o');seconds=0;checks=@();error=''}
    $script:Run.stages[$Name]=$item
    Write-RunState
    Write-Host "[$($started.ToString('HH:mm:ss'))] $Name"
    try {
        & $Work
        $item.status='PASS'
    } catch {
        $item.status='FAIL'
        $message = $_.Exception.Message -replace '(?i)(token|password|jwt|secret|cookie)\s*[:=]\s*\S+', '$1=[redacted]'
        foreach ($prop in $script:DevCredentials.PSObject.Properties) {
            if ($prop.Value.Length -gt 10) { $message = $message.Replace($prop.Value,'[redacted]') }
        }
        $item.error = $message.Substring(0,[Math]::Min(500,$message.Length))
        Write-Host "FAIL ${Name}: $($item.error)" -ForegroundColor Red
        if ($Required) { throw "Required stage failed: $Name" }
    } finally {
        $item.seconds=[math]::Round(([datetime]::Now-$started).TotalSeconds,1)
        $item.checks=$script:Checks.ToArray()
        Write-RunState
    }
}
function Write-AcceptanceReport {
    $stages = @($script:Run.stages.Values)
    $failed = @($stages | Where-Object status -ne 'PASS')
    $passed = @($stages | Where-Object status -eq 'PASS')
    $missed = @($script:Run.modules | Where-Object { $_ -notin $stages.name })
    $script:Run.success = (!$failed.Count -and !$missed.Count -and !$script:Run.fatal)
    Write-RunState
    $script:Run | ConvertTo-Json -Depth 12 | Set-Content -Path "$script:ReportDir/results.json" -Encoding UTF8
    ConvertTo-Json -InputObject @($stages | Where-Object { $_.name -in $script:TestModules -and $_.name -ne 'Browser' }) -Depth 6 | Set-Content -Path "$script:ReportDir/api-results.json" -Encoding UTF8
    $count = ($stages | ForEach-Object { $_.checks.Count } | Measure-Object -Sum).Sum
    $verdict = if ($script:Run.success) { 'PASS' } else { 'FAIL' }
    $title = "Storytelling · $verdict · $($script:Run.id)"
    $description = "$($script:Run.mode) | $($passed.Count)/$($stages.Count) stages | $count checks | $script:UIBaseURL"
    $rows = foreach ($s in $stages) { [pscustomobject]@{Stage=$s.name;Status=$s.status;Seconds=$s.seconds;Checks=$s.checks.Count;Error=$s.error} }
    $issues = @('# 本次未通过或未执行的项目')
    if ($script:Run.fatal) { $issues += $script:Run.fatal }
    foreach ($s in $failed) { $issues += "- $($s.name): $($s.error)" }
    foreach ($name in $missed) { $issues += "- $name : 未运行" }
    if ($script:Run.success) { $issues += '本次所选范围已通过。外部付费接口不实调。' }
    $issues | Set-Content -Path "$script:ReportDir/remaining-issues.md" -Encoding UTF8
    @("# $title",'', $description, '', '| Stage | Status | Seconds | Checks | Error |','|---|---|---:|---:|---|',
        $(foreach ($s in $rows) { "| $($s.Stage) | $($s.Status) | $($s.Seconds) | $($s.Checks) | $($s.Error) |" }), '', $issues) | Set-Content -Path "$script:ReportDir/summary.md" -Encoding UTF8
    $css = '<meta charset="utf-8"><style>body{font:16px system-ui;color:#182c43;margin:5%}table{border-collapse:collapse;width:100%}th,td{text-align:left;border-bottom:1px solid #ced8e2;padding:10px}th{background:#edf5fa}p{color:#43607c}</style>'
    $rows | ConvertTo-Html -Head $css -PreContent "<h1>$title</h1><p>$description</p>" -PostContent '<a href="results.json">Detailed checks</a> · <a href="remaining-issues.md">Remaining issues</a>' | Set-Content -Path "$script:ReportDir/summary.html" -Encoding UTF8
    $settings = [Xml.XmlWriterSettings]::new()
    $settings.Encoding = [Text.UTF8Encoding]::new($false)
    $xml = [Xml.XmlWriter]::Create("$script:ReportDir/junit.xml", $settings)
    try {
        $xml.WriteStartElement('testsuite')
        $xml.WriteAttributeString('name','acceptance')
        $xml.WriteAttributeString('tests', [string]$stages.Count)
        $xml.WriteAttributeString('failures', [string]$failed.Count)
        foreach ($s in $stages) {
            $xml.WriteStartElement('testcase')
            $xml.WriteAttributeString('name',$s.name)
            $xml.WriteAttributeString('time',[string]$s.seconds)
            if ($s.status -ne 'PASS') { $xml.WriteElementString('failure',$s.error) }
            $xml.WriteElementString('system-out',($s.checks -join "`n"))
            $xml.WriteEndElement()
        }
        $xml.WriteEndElement()
    } finally { $xml.Dispose() }
    Write-Host "$title | $description"
    Write-Host "$script:ReportDir/summary.html"
}
