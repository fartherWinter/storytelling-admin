#requires -Version 7.4
param([string[]]$Module=@('All'))
$ErrorActionPreference = 'Stop'
& (Join-Path $PSScriptRoot 'Run-All.ps1') -Mode Test @PSBoundParameters
