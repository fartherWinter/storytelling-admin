#requires -Version 7.4
param([switch]$Offline,[ValidateRange(0,28000)][int]$PortOffset)
$ErrorActionPreference = 'Stop'
& (Join-Path $PSScriptRoot 'Run-All.ps1') -Mode Start @PSBoundParameters
