. (Join-Path $PSScriptRoot '../DevEnvironment.ps1')
$script:StackName = if ($script:Business) {'business'} else {'acceptance'}
$script:LocalDirectory = Join-Path $script:ProjectRoot ".local/$script:StackName"
$script:ReportDir = Join-Path $script:LocalDirectory 'reports'
$script:ScreenDir = Join-Path $script:LocalDirectory 'screenshots'
$script:PortMap = [ordered]@{ui=13000; gateway=18100; admin=18085; system=18081; workflow=18083; report=18084; api=18086; mysql=23306; redis=26379; mongo=37018; amqp=15673; management=25673}
function Initialize-Acceptance([int]$Offset=0,[switch]$ReadOnly,[switch]$ExplicitOffset) {
    foreach ($folder in 'runs','logs','reports','downloads','screenshots','files','apps') {
        [void][IO.Directory]::CreateDirectory((Join-Path $script:LocalDirectory $folder))
    }
    if (!$ReadOnly) {
        try { $script:RunLock = [IO.File]::Open((Join-Path $script:LocalDirectory 'run.lock'),'OpenOrCreate','ReadWrite','None') }
        catch [IO.IOException] { throw 'An acceptance task is still running. Check scripts/Get-Status.ps1.' }
    }
    $path = Join-Path $script:LocalDirectory 'environment.json'
    if (Test-Path $path) {
        $previous = Get-Content -Path $path -Encoding UTF8 -Raw | ConvertFrom-Json
        if (!$ExplicitOffset -and !$Offset) { $Offset = $previous.Offset }
        if ($Offset -ne $previous.Offset -and (Test-Path "$script:LocalDirectory/processes.json")) { throw 'Stop the current stack before changing port offset.' }
    }
    elseif ($script:Business -and !$ExplicitOffset) { $Offset = 2000 }
    if ($Offset -lt 0 -or $Offset -gt 28000) { throw 'PortOffset must be 0..28000' }
    foreach ($name in @($script:PortMap.Keys)) {
        $script:PortMap[$name] += $Offset
        [Environment]::SetEnvironmentVariable(('STORYTELLING_'+$name.ToUpper()+'_PORT'), [string]$script:PortMap[$name], 'Process')
    }
    if (!$ReadOnly) { @{Offset=$Offset;Ports=$script:PortMap} | ConvertTo-Json | Set-Content -Encoding utf8 $path }
    $env:COMPOSE_PROJECT_NAME = "storytelling-$script:StackName"
    if ($ReadOnly) {
        $creds = Get-Content -Path "$script:LocalDirectory/credentials.json" -Encoding UTF8 -Raw | ConvertFrom-Json
        foreach ($var in 'DB','DB_ROOT','RABBITMQ','REDIS','MONGODB') {
            $key = switch ($var) { 'DB' {'DatabasePassword'} 'DB_ROOT' {'DatabaseRootPassword'} default {"${var}Password"} }
            [Environment]::SetEnvironmentVariable("STORYTELLING_${var}_PASSWORD",$creds.$key,'Process')
        }
        return
    }
    Initialize-DevEnvironment -Acceptance
    $ports = $script:PortMap
    $script:ApiBaseURL = "http://127.0.0.1:$($ports.gateway)/api"
    $script:UIBaseURL = "http://127.0.0.1:$($ports.ui)"
    $env:APP_SECURITY_ALLOWED_ORIGINS = "$script:UIBaseURL,http://localhost:$($ports.ui)"
    $env:REDIS_PORT = $env:SPRING_DATA_REDIS_PORT = $ports.redis
    $env:SPRING_DATA_REDIS_HOST = '127.0.0.1'
    $env:RABBITMQ_PORT = $env:SPRING_RABBITMQ_PORT = $ports.amqp
    $env:SPRING_RABBITMQ_HOST = '127.0.0.1'
    $env:SPRING_DATA_MONGODB_URI = $env:SPRING_DATA_MONGODB_URI.Replace(':27018/',":$($ports.mongo)/")
    $env:DB_URL = $env:SPRING_DATASOURCE_URL = $env:DB_URL.Replace(':13306/',":$($ports.mysql)/") + '&nullCatalogMeansCurrent=true&nullDatabaseMeansCurrent=true'
    $env:SPRING_DATASOURCE_DRIVER_CLASS_NAME = 'com.mysql.cj.jdbc.Driver'
    $env:SPRING_CLOUD_NACOS_CONFIG_ENABLED = 'false'
    $env:SPRING_CLOUD_NACOS_CONFIG_IMPORT_CHECK_ENABLED = 'false'
    $env:SPRING_CLOUD_DISCOVERY_ENABLED = 'false'
    $env:SPRING_CLOUD_NACOS_DISCOVERY_REGISTER_ENABLED = 'false'
    $env:ADMIN_BASE_URL = "http://127.0.0.1:$($ports.admin)"
    $env:REPORT_STORAGE_PATH = Join-Path $script:LocalDirectory 'files'
    $env:VITE_GATEWAY_URL = "http://127.0.0.1:$($ports.gateway)"
    $env:VITE_FULL_STACK = 'true'
    $env:VITE_ACCEPTANCE = (!$script:Business).ToString().ToLowerInvariant()
    $env:APP_MALL_SIMULATE_PAYMENT = $env:VITE_ACCEPTANCE
    $env:SPRING_PROFILES_ACTIVE = $script:StackName
    $env:STORYTELLING_ACCEPTANCE_DIR = $script:LocalDirectory
    foreach ($name in 'admin','system','api','workflow','report') {
        [Environment]::SetEnvironmentVariable(($name.ToUpper()+'_PORT'),[string]$ports[$name],'Process')
    }
}
