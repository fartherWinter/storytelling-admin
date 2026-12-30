#requires -Version 7.4
param([ValidateSet('Acceptance','Business')][string]$Mode='Acceptance',[switch]$Offline,[ValidateRange(0,28000)][int]$PortOffset)
$ErrorActionPreference = 'Stop'
$options = @{} + $PSBoundParameters
$options.Remove('Mode')
& (Join-Path $PSScriptRoot 'Run-All.ps1') -Mode Start -Stack $Mode @options
