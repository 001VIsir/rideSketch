# Store a user-scoped, DPAPI-protected key without command-line arguments.
$ErrorActionPreference = 'Stop'
Import-Module (Join-Path $PSHOME 'Modules\Microsoft.PowerShell.Security\Microsoft.PowerShell.Security.psd1')
$folder = Join-Path $env:LOCALAPPDATA 'RideSketch'
[void][IO.Directory]::CreateDirectory($folder)
$secret = Read-Host 'DeepSeek API key' -AsSecureString
try {
    if ($secret.Length -eq 0) { throw 'Empty key. No changes made.' }
    $secret | ConvertFrom-SecureString | Set-Content -LiteralPath (Join-Path $folder 'deepseek.dpapi') -Encoding Ascii
    Write-Host 'Key saved for this Windows account. Restart RideSketch to use it.'
} finally {
    $secret.Dispose()
}
