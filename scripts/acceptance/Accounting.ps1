# Run after the normal Admin Maven test build. Does not require running application services.
param([ValidateSet('business','acceptance')] [string]$Environment='business')
$ErrorActionPreference='Stop'
$project=(Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$container="storytelling-$Environment-mysql-1"
$portLine=& docker port $container 3306/tcp
if ($LASTEXITCODE -or "$portLine" -notmatch '^127\.0\.0\.1:(\d+)$') { throw 'A loopback-only project MySQL container is required.' }
$dbPort=$Matches[1]
$suite=Get-ChildItem (Join-Path $project 'storytelling-admin/target/surefire-reports') -Filter 'TEST-*.xml' | Select-Object -First 1
if (!$suite) { throw 'Run the Admin Maven tests first to prepare the project classpath.' }
$classpath=([xml](Get-Content -LiteralPath $suite.FullName -Raw -Encoding utf8)).testsuite.properties.property |
    Where-Object name -eq 'java.class.path' | Select-Object -ExpandProperty value -First 1
if (!$classpath) { throw 'No test classpath available.' }
$tag='fin_'+[guid]::NewGuid().ToString('N').Substring(0,20)
$temporaryPassword=[guid]::NewGuid().ToString('N')
function Invoke-FinanceSql([string]$Sql) {
    $result=$Sql | docker exec -i $container sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -u root --default-character-set=utf8mb4 --batch --skip-column-names' 2>&1
    if ($LASTEXITCODE) { throw ('Isolated finance schema: '+(($result | Select-String '^ERROR' | Select-Object -Last 1) -replace $temporaryPassword,'[redacted]')) }
}
$scratch=Join-Path ([IO.Path]::GetTempPath()) $tag
$created=$false
try {
    [void][IO.Directory]::CreateDirectory($scratch)
    $cp=Join-Path $scratch 'classpath.args'
    [IO.File]::WriteAllText($cp,'-classpath "'+("$scratch;$classpath" -replace '\\','/')+'"')
    $sources=Get-ChildItem (Join-Path $project 'storytelling-admin/src/main/java/com/chennian/storytelling/admin/accounting') -Filter '*.java'
    $scenario=Join-Path $project 'storytelling-admin/src/test/java/com/chennian/storytelling/admin/accounting/AccountingScenario.java'
    & javac -encoding UTF-8 -Xlint:-options -d $scratch "@$cp" $sources.FullName $scenario
    if ($LASTEXITCODE) { throw 'Accounting scenario compilation failed.' }
    Invoke-FinanceSql "CREATE DATABASE $tag CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
    $created=$true
    Invoke-FinanceSql "CREATE USER '$tag'@'%' IDENTIFIED BY '$temporaryPassword'; GRANT ALL ON ``$tag``.* TO '$tag'@'%';"
    $scripts=foreach ($version in '001','002','004','005','010','011','013','016','017','025','026','028','029') {
        $migration=Get-ChildItem -LiteralPath (Join-Path $project 'dev/database') -Filter "V${version}__*.sql"
        if ($migration.Count -ne 1) { throw "Expected one migration V$version" }
        $sql=Get-Content -LiteralPath $migration.FullName -Encoding UTF8 -Raw
        if ($sql -match '(?im)^\s*(USE\s|DROP DATABASE|CREATE DATABASE)') { throw "Invalid finance test migration V$version" }
        $migration.FullName
    }
    $temporaryPassword | & java "@$cp" com.chennian.storytelling.admin.accounting.AccountingScenario $dbPort $tag $scripts
    if ($LASTEXITCODE) { throw 'Accounting validation failed.' }
} finally {
    if ($created -and $tag -match '^fin_[a-f0-9]{20}$') {
        Invoke-FinanceSql "DROP DATABASE IF EXISTS $tag; DROP USER IF EXISTS '$tag'@'%';"
    }
    $resolved=[IO.Path]::GetFullPath($scratch)
    if ([IO.Path]::GetDirectoryName($resolved) -eq [IO.Path]::TrimEndingDirectorySeparator([IO.Path]::GetTempPath()) -and
        [IO.Path]::GetFileName($resolved) -match '^fin_[a-f0-9]{20}$' -and (Test-Path -LiteralPath $resolved)) {
        Remove-Item -LiteralPath $resolved -Recurse -Force
    }
}
