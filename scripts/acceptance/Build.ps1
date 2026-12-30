function Test-Toolchain {
    if (!$IsWindows -or $PSVersionTable.PSVersion -lt [version]'7.4') { throw 'Use PowerShell 7.4+ on Windows.' }
    foreach ($command in 'docker','java','javac','mvn.cmd','node','npm.cmd') {
        if (!(Get-Command $command -ErrorAction SilentlyContinue)) { throw "Missing tool: $command" }
    }
    $docker = docker info --format '{{.OSType}}'
    if ($LASTEXITCODE -or "$docker".Trim() -ne 'linux') { throw 'Start Docker Desktop in Linux containers mode.' }
    $compose = docker compose version --short
    if ($LASTEXITCODE) { throw 'Docker Compose v2 is required.' }
    $java = javac -version
    $node = node --version
    $mvn = mvn.cmd -version | Select-Object -First 1
    if ($java -notmatch '^javac (\d+)' -or [int]$Matches[1] -lt 21) { throw 'Use JDK 21 or later.' }
    if ($node -notmatch '^v(\d+)' -or [int]$Matches[1] -lt 20) { throw 'Use Node 20 or later.' }
    $font = if ($env:REPORT_PDF_FONT) { $env:REPORT_PDF_FONT.Split(',')[0] } else { 'C:/Windows/Fonts/msyh.ttc' }
    if (!(Test-Path -LiteralPath $font)) { throw 'Use REPORT_PDF_FONT to select an installed Chinese TTF or TTC font.' }
    [ordered]@{java=$java;node=$node;maven=$mvn;compose=$compose;pwsh=$PSVersionTable.PSVersion.ToString()} | ConvertTo-Json | Set-Content -Path "$script:ReportDir/toolchain.json" -Encoding UTF8
    Read-ProcessMap
    foreach ($name in $script:Apps) {
        if ((Test-Port $script:PortMap[$name]) -and !(Get-OwnedProcess $name)) { throw "Unmanaged listener on $($script:PortMap[$name]) ($name). Choose -PortOffset." }
    }
}
function Get-SourceStamp {
    # Include untracked source files, including new modules and migrations. Exclude output directories.
    $files = foreach ($dir in (Get-ChildItem $script:ProjectRoot -Directory -Filter 'storytelling-*') + (Get-Item "$script:ProjectRoot/gateway")) {
        if (Test-Path "$dir/src") { Get-ChildItem "$dir/src" -Recurse -File }
        if (Test-Path "$dir/pom.xml") { Get-Item "$dir/pom.xml" }
        if ($dir.Name -eq 'storytelling-security') { Get-Item "$dir/*/pom.xml" }
        if (Test-Path "$dir/public") { Get-ChildItem "$dir/public" -Recurse -File }
        if ($dir.Name -eq 'storytelling-security') { Get-ChildItem "$dir/*/src" -Recurse -File }
    }
    $files += Get-ChildItem "$script:ProjectRoot/storytelling-ui/tests","$script:ProjectRoot/scripts","$script:ProjectRoot/dev/database" -File -Recurse
    $files += Get-Item "$script:ProjectRoot/pom.xml","$script:ProjectRoot/compose.dev.yml","$script:ProjectRoot/storytelling-ui/package*.json","$script:ProjectRoot/storytelling-ui/index.html","$script:ProjectRoot/storytelling-ui/vite.config.js","$script:ProjectRoot/storytelling-ui/tsconfig.json"
    $hash = [Security.Cryptography.IncrementalHash]::CreateHash('SHA256')
    try {
        foreach ($file in ($files | Sort-Object FullName -Unique)) {
            $hash.AppendData([Text.Encoding]::UTF8.GetBytes($file.FullName))
            $hash.AppendData([Security.Cryptography.SHA256]::HashData([IO.File]::ReadAllBytes($file.FullName)))
        }
        return [Convert]::ToHexString($hash.GetHashAndReset())
    } finally { $hash.Dispose() }
}
function Invoke-BackendBuild {
    $log = "$script:LocalDirectory/logs"
    $env:MAVEN_OPTS = "$env:MAVEN_OPTS -Dfile.encoding=UTF-8"
    $mavenArgs = @('-B','-ntp','-fae','clean','verify')
    if ($Offline) { $mavenArgs += '-o' }
    Write-Host 'Maven clean verify (full reactor) ...'
    # The runtime injects MySQL/Redis/profile overrides. Maven tests use their own embedded configurations.
    $runtime = @{}
    foreach ($var in (Get-ChildItem Env: | Where-Object Name -match '^(SPRING_|STORYTELLING_|REDIS_|RABBITMQ_|SERVER_|DB_URL$|ADMIN_BASE_URL$|SA_TOKEN_|APP_SECURITY_)')) {
        $runtime[$var.Name] = $var.Value
        Remove-Item -LiteralPath "Env:$($var.Name)"
    }
    try { & mvn.cmd @mavenArgs 2>&1 | Set-Content -Path "$log/maven.log" -Encoding UTF8 }
    finally { foreach ($key in $runtime.Keys) { [Environment]::SetEnvironmentVariable($key,$runtime[$key],'Process') } }
    if ($LASTEXITCODE) { throw 'Maven failed: see logs/maven.log and target/surefire-reports.' }
    $tests = foreach ($line in (Select-String -Path "$log/maven.log" -Pattern 'Tests run: (\d+), Failures: (\d+), Errors: (\d+), Skipped: (\d+)$')) {
        $m = $line.Matches[0].Groups
        @{total=[int]$m[1].Value;failed=[int]$m[2].Value;errors=[int]$m[3].Value;skipped=[int]$m[4].Value}
    }
    $tests | ConvertTo-Json -AsArray | Set-Content -Path "$script:ReportDir/maven-tests.json" -Encoding UTF8
}
function Invoke-FrontendBuild {
    $log = "$script:LocalDirectory/logs"
    Stop-AcceptanceApp ui
    $uiRoot = Join-Path $script:ProjectRoot 'storytelling-ui'
    if ($script:Business) {
        # Use an independent dependency tree so npm ci cannot disrupt a running acceptance Vite server.
        $uiBuild = Join-Path $script:LocalDirectory 'ui'
        [void][IO.Directory]::CreateDirectory($uiBuild)
        Copy-Item -Path "$uiRoot/package*.json","$uiRoot/vite.config.js" -Destination $uiBuild -Force
        Push-Location $uiBuild
    } else { Push-Location $uiRoot }
    try {
        Write-Host 'npm ci and Vite production build ...'
        $npmArgs = @('ci','--prefer-offline','--no-audit','--no-fund')
        if ($Offline) { $npmArgs += '--offline' }
        & npm.cmd @npmArgs 2>&1 | Set-Content -Path "$log/npm-ci.log" -Encoding UTF8
        if ($LASTEXITCODE) { throw 'npm ci failed: see logs/npm-ci.log.' }
        if ($script:Business) {
            $sources = Join-Path $script:LocalDirectory "ui/$($script:Run.id)"
            [void][IO.Directory]::CreateDirectory($sources)
            Copy-Item -LiteralPath "$uiRoot/src","$uiRoot/public","$uiRoot/tsconfig.json","$uiRoot/index.html","$uiRoot/package.json","$uiRoot/vite.config.js" -Destination $sources -Recurse
            Set-Location $sources
        }
        & npm.cmd run build -- --outDir "$script:LocalDirectory/dist" --emptyOutDir 2>&1 | Set-Content -Path "$log/vite-build.log" -Encoding UTF8
        if ($LASTEXITCODE) { throw 'UI build failed: see logs/vite-build.log.' }
        if (('Browser' -in $selected -or 'ErpBrowser' -in $selected) -and !$Offline -and !$env:PLAYWRIGHT_CHANNEL) {
            & node node_modules/playwright/cli.js install chromium 2>&1 | Set-Content -Path "$log/playwright-install.log" -Encoding UTF8
            if ($LASTEXITCODE) { throw 'Browser setup failed: see logs/playwright-install.log.' }
        }
    } finally { Pop-Location }
}
