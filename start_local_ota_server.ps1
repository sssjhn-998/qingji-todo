$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
node "$PSScriptRoot\ota_server.mjs"
