#requires -Version 7.4
[CmdletBinding()]
param(
    [switch]$Offline,
    [switch]$FullAcceptance
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

Write-Host '== Storytelling release checks =='
Write-Host '1/5 decisions'
node storytelling-ui/tests/decisions.mjs
if ($LASTEXITCODE) { throw 'decisions.mjs failed' }

Write-Host '2/5 frontend typecheck'
npm.cmd --prefix .\storytelling-ui run typecheck
if ($LASTEXITCODE) { throw 'frontend typecheck failed' }

Write-Host '3/5 frontend production build'
npm.cmd --prefix .\storytelling-ui run build
if ($LASTEXITCODE) { throw 'frontend build failed' }

Write-Host '4/5 backend tests'
mvn -pl storytelling-admin -am test
if ($LASTEXITCODE) { throw 'backend tests failed' }

if ($FullAcceptance) {
    Write-Host '5/5 full acceptance'
    $args = @('-NoProfile', '-File', '.\scripts\Run-All.ps1', '-Module', 'All')
    if ($Offline) { $args += '-Offline' }
    & pwsh @args
    if ($LASTEXITCODE) { throw 'full acceptance failed' }
} else {
    Write-Host '5/5 full acceptance skipped (use -FullAcceptance)'
}

git diff --check
if ($LASTEXITCODE) { throw 'git diff --check failed' }
Write-Host 'Release checks passed.'
