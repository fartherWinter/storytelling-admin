#requires -Version 7.4
param([ValidateSet('Acceptance','Business')][string]$Mode='Acceptance')
$ErrorActionPreference = 'Stop'
$options = @{} + $PSBoundParameters
$options.Remove('Mode')
& (Join-Path $PSScriptRoot 'Run-All.ps1') -Mode Stop -Stack $Mode @options
