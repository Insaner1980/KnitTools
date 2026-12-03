$ErrorActionPreference = 'Stop'
& (Join-Path $PSScriptRoot "release-surface.ps1") @args
exit $LASTEXITCODE
