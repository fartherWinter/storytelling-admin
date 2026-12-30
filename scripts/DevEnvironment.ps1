$ErrorActionPreference = 'Stop'
$script:ProjectRoot = Split-Path -Parent $PSScriptRoot
$script:LocalDirectory = Join-Path $script:ProjectRoot '.local'
$script:ComposeFile = Join-Path $script:ProjectRoot 'compose.dev.yml'

function New-LocalSecret {
    $bytes = New-Object byte[] 24
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return -join ($bytes | ForEach-Object { $_.ToString('x2') })
}

function Initialize-DevEnvironment([switch]$Acceptance) {
    [void][System.IO.Directory]::CreateDirectory($script:LocalDirectory)
    $credentialsPath = Join-Path $script:LocalDirectory $(if ($Acceptance) {'credentials.json'} else {'dev-credentials.json'})
    if (-not (Test-Path -LiteralPath $credentialsPath)) {
        $credentials = [ordered]@{
            DatabasePassword = New-LocalSecret
            DatabaseRootPassword = New-LocalSecret
            RabbitMqPassword = New-LocalSecret
            RedisPassword = New-LocalSecret
            MongoDbPassword = New-LocalSecret
            JwtSecret = New-LocalSecret
            AdminUser = 'admin'
            AdminPassword = New-LocalSecret
            AdminSalt = New-LocalSecret
        }
        [System.IO.File]::WriteAllText($credentialsPath, ($credentials | ConvertTo-Json),
            [System.Text.UTF8Encoding]::new($false))
    }
    $script:DevCredentials = Get-Content -Path $credentialsPath -Encoding UTF8 -Raw | ConvertFrom-Json
    if (-not $script:DevCredentials.RedisPassword) {
        $script:DevCredentials | Add-Member -NotePropertyName RedisPassword -NotePropertyValue (New-LocalSecret)
        [System.IO.File]::WriteAllText($credentialsPath, ($script:DevCredentials | ConvertTo-Json),
            [System.Text.UTF8Encoding]::new($false))
    }
    if ($Acceptance -and !$script:Business) {
        foreach ($account in 'Operator','Keeper','Approver','Reader','Finance','Manager','Mallops') {
            if (!$script:DevCredentials."${account}Password") {
                $script:DevCredentials | Add-Member -NotePropertyName "${account}Password" -NotePropertyValue (New-LocalSecret).Substring(0,18)
            }
        }
        [IO.File]::WriteAllText($credentialsPath, ($script:DevCredentials | ConvertTo-Json))
    }
    $env:STORYTELLING_DB_PASSWORD = $script:DevCredentials.DatabasePassword
    $env:STORYTELLING_DB_ROOT_PASSWORD = $script:DevCredentials.DatabaseRootPassword
    $env:STORYTELLING_RABBITMQ_PASSWORD = $script:DevCredentials.RabbitMqPassword
    $env:STORYTELLING_REDIS_PASSWORD = $script:DevCredentials.RedisPassword
    $env:STORYTELLING_MONGODB_PASSWORD = $script:DevCredentials.MongoDbPassword
    $env:SPRING_PROFILES_ACTIVE = 'dev,local'
    $env:DB_URL = 'jdbc:mysql://127.0.0.1:13306/storytelling?sslMode=DISABLED&serverTimezone=UTC&useUnicode=true&characterEncoding=UTF-8&allowPublicKeyRetrieval=true'
    $env:SPRING_DATASOURCE_USERNAME = 'storytelling'
    $env:SPRING_DATASOURCE_PASSWORD = $script:DevCredentials.DatabasePassword
    $env:REDIS_HOST = '127.0.0.1'
    $env:REDIS_PORT = '16379'
    $env:SPRING_DATA_REDIS_PASSWORD = $script:DevCredentials.RedisPassword
    $env:RABBITMQ_HOST = '127.0.0.1'
    $env:RABBITMQ_PORT = '5672'
    $env:SPRING_RABBITMQ_USERNAME = 'storytelling'
    $env:SPRING_RABBITMQ_PASSWORD = $script:DevCredentials.RabbitMqPassword
    $env:SPRING_DATA_MONGODB_URI = "mongodb://storytelling:$($script:DevCredentials.MongoDbPassword)@127.0.0.1:27018/storytelling?authSource=admin"
    $env:SPRING_CLOUD_NACOS_DISCOVERY_ENABLED = 'false'
    $env:SA_TOKEN_JWT_SECRET_KEY = $script:DevCredentials.JwtSecret
    $env:SERVER_PORT = '8085'
    $env:SERVER_ADDRESS = '127.0.0.1'
    $env:APP_SECURITY_ALLOWED_ORIGINS = 'http://127.0.0.1:3000,http://localhost:3000'
}

function Invoke-DevSql([string] $Sql, [ValidateSet('storytelling','storytelling_workflow')]$Database='storytelling') {
    # The app account is confined to the dedicated storytelling database.
    $result = $Sql | & docker compose -f $script:ComposeFile exec -T mysql sh -c `
        'MYSQL_PWD="$MYSQL_PASSWORD" mysql --default-character-set=utf8mb4 -h 127.0.0.1 -u storytelling "$1" --batch --skip-column-names' sh $Database 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw "Database error: $([string]($result | Select-String '^ERROR' | Select-Object -Last 1))"
    }
    return $result
}

function Update-DevDatabase([switch]$Acceptance) {
    $files = Get-ChildItem -LiteralPath (Join-Path $script:ProjectRoot 'dev/database') -Filter 'V*.sql' | Sort-Object Name
    foreach ($file in $files) {
        if (!$Acceptance -and $file.Name -notmatch '^V00[124]__') { continue }
        if ($Acceptance -and $script:Business) {
            if ($file.Name -match '^V022__') { continue }
            $baseline = Join-Path $script:ProjectRoot "dev/business/$($file.Name)"
            if (Test-Path -LiteralPath $baseline) { $file = Get-Item -LiteralPath $baseline }
        }
        $db = if ($file.Name -match '^V(007|014|018)__') {'storytelling_workflow'} else {'storytelling'}
        if ($file.Name -notmatch '^V[0-9]+__[a-zA-Z0-9_]+[.]sql$') { throw 'Invalid migration name' }
        Invoke-DevSql 'CREATE TABLE IF NOT EXISTS dev_schema_version (version VARCHAR(150) PRIMARY KEY, checksum CHAR(64) NOT NULL, applied_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP);' $db | Out-Null
        $checksum = (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
        $existing = Invoke-DevSql "SELECT checksum FROM dev_schema_version WHERE version = '$($file.Name)';" $db
        if ($existing) {
            if ("$existing".Trim() -ne $checksum) { throw "Applied migration $($file.Name) changed. Use a new version." }
            continue
        }
        $sql = Get-Content -Path $file.FullName -Encoding UTF8 -Raw
        Invoke-DevSql "$sql`nINSERT INTO dev_schema_version (version, checksum) VALUES ('$($file.Name)', '$checksum');" $db | Out-Null
        Write-Host "Applied $($file.Name) to $db"
    }
    $adminExists = Invoke-DevSql 'SELECT COUNT(*) FROM sys_user WHERE user_id = 1;'
    if ("$adminExists".Trim() -eq '0') {
        $md5 = [System.Security.Cryptography.MD5]::Create()
        try {
            $bytes = [System.Text.Encoding]::UTF8.GetBytes($script:DevCredentials.AdminPassword + $script:DevCredentials.AdminSalt)
            $hash = -join ($md5.ComputeHash($bytes) | ForEach-Object { $_.ToString('x2') })
        } finally { $md5.Dispose() }
        Invoke-DevSql "INSERT INTO sys_user (user_id, dept_id, user_name, nick_name, password, salt, status, del_flag, create_by) VALUES (1, 100, 'admin', 'Local Administrator', '$hash', '$($script:DevCredentials.AdminSalt)', 0, 0, 'dev-bootstrap');" | Out-Null
        Write-Host 'Created local admin. Credentials stored in the isolated environment directory.'
    }
}
