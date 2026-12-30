function Invoke-GatewayChecks($Token) {
    $targets = @(
        @('admin','POST','/sys/login/getInfo'),
        @('system','POST','/system/user/page'),
        @('workflow','GET','/workflow/approval/list'),
        @('report','GET','/report/api/templates'),
        @('api','GET','/mall/category/top')
    )
    foreach ($target in $targets) {
        $name,$method,$path = $target
        $direct = "http://127.0.0.1:$($script:PortMap[$name])"
        foreach ($base in $direct,$script:ApiBaseURL,"$script:UIBaseURL/api") {
            $response = Invoke-RestMethod "$base$path" -Headers @{token=$Token} -Method $method -TimeoutSec 30
            Assert-Check ($response.code -eq '200' -and $null -ne $response.data) "Service $name $method $base$path"
        }
        $anon = Invoke-Api $path $method
        Assert-Check ($anon.HttpStatus -eq 401) "Service $name anonymous request denied"
    }
    $info = Invoke-WebRequest "$script:UIBaseURL/api/sys/login/getInfo" -Method POST -Headers @{token=$Token} -TimeoutSec 20
    Assert-Check ($info.Headers['X-Request-Id'][0] -match '^[a-f0-9-]{36}$') 'Gateway request identifier reaches the UI proxy'
    $ui = Invoke-WebRequest $script:UIBaseURL -Headers @{Accept='text/html'} -TimeoutSec 20
    Assert-Check ($ui.StatusCode -eq 200 -and $ui.Content.Contains('id="app"')) 'Vite UI entry point'
}
function Get-StackStatus {
    Read-ProcessMap
    $state = foreach ($app in $script:Apps) {
        $process = Get-OwnedProcess $app
        [pscustomobject]@{name=$app;port=$script:PortMap[$app];pid=$process.Id;ready=[bool]($process -and (Test-Port $script:PortMap[$app]))}
    }
    # Full `ps` includes a truncated command string, which can be corrupted by a redirected Windows console.
    $containers = docker compose -f $script:ComposeFile ps --format '{{.Service}}|{{.Health}}'
    if ($LASTEXITCODE) { throw 'Cannot read Compose health status.' }
    foreach ($name in 'mysql','redis','mongodb','rabbitmq') {
        $portKey = switch ($name) { mongodb {'mongo'} rabbitmq {'amqp'} default {$name} }
        $state += [pscustomobject]@{name=$name;port=$script:PortMap[$portKey];pid=$null;ready=("$name|healthy" -in $containers -and (Test-Port $script:PortMap[$portKey]))}
    }
    $state | ConvertTo-Json -AsArray | Set-Content -Path "$script:ReportDir/service-status.json" -Encoding UTF8
    return $state
}
function Stop-Stack {
    Read-ProcessMap
    foreach ($app in 'ui','gateway','api','report','workflow','system','admin') { Stop-AcceptanceApp $app }
    Remove-Item -LiteralPath "$script:LocalDirectory/processes.json" -ErrorAction Ignore
}
