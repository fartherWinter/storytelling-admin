#requires -Version 7.4
param()
$ErrorActionPreference = 'Stop'
& (Join-Path $PSScriptRoot 'Run-All.ps1') -Mode Status @PSBoundParameters
