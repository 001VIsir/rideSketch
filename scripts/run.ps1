param(
    [switch] $Build,
    [switch] $PackageOnly,
    [int] $Port = 8080
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$backend = Join-Path $root 'backend'
$jar = Join-Path $backend 'target\rideSketch-backend-0.2.0-SNAPSHOT.jar'
$portable = Join-Path $root 'RideSketch.jar'
if (Test-Path -LiteralPath $portable) {
    $jar = $portable
    $backend = $root
}

function Find-RideSketchJdk {
    $homes = @($env:JAVA_HOME)
    $homes += @(Get-ChildItem "$env:USERPROFILE\.jdks\*" -Directory -ErrorAction SilentlyContinue |
        Sort-Object { if ($_.Name -match '17') { 0 } else { 1 } } | Select-Object -ExpandProperty FullName)
    $java = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($java) { $homes += Split-Path -Parent (Split-Path -Parent $java.Source) }
    foreach ($homePath in $homes) {
        if (-not $homePath) { continue }
        $release = Join-Path $homePath 'release'
        if ((Test-Path -LiteralPath $release) -and (Test-Path -LiteralPath (Join-Path $homePath 'bin\java.exe'))) {
            $versionInfo = Get-Content -LiteralPath $release -Raw
            if ($versionInfo -match 'JAVA_VERSION="(\d+)' -and [int]$Matches[1] -ge 17) { return $homePath }
        }
    }
    throw 'Please install JDK 17 or later and set JAVA_HOME.'
}

$env:JAVA_HOME = Find-RideSketchJdk
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
Write-Host "JDK: $env:JAVA_HOME"
Push-Location $backend
try {
    if ($Build -or $PackageOnly -or -not (Test-Path -LiteralPath $jar)) {
        Set-Location (Join-Path $root 'frontend')
        if (-not (Test-Path 'node_modules\.bin\vue-tsc.cmd')) {
            & npm.cmd ci --no-audit --no-fund
            if ($LASTEXITCODE) { throw 'npm ci failed' }
        }
        & npm.cmd test
        if ($LASTEXITCODE) { throw 'Frontend tests failed' }
        & npm.cmd run build
        if ($LASTEXITCODE) { throw 'Frontend build failed' }
        Set-Location $backend
        & .\mvnw.cmd -B package
        if ($LASTEXITCODE) { throw 'Maven build failed' }
    }
    if (-not $PackageOnly) {
        $keyPath = Join-Path $env:LOCALAPPDATA 'RideSketch\deepseek.dpapi'
        if (-not $env:DEEPSEEK_API_KEY -and (Test-Path -LiteralPath $keyPath)) {
            try {
                Import-Module (Join-Path $PSHOME 'Modules\Microsoft.PowerShell.Security\Microsoft.PowerShell.Security.psd1')
                $protected = Get-Content -LiteralPath $keyPath | ConvertTo-SecureString
                $env:DEEPSEEK_API_KEY = [Net.NetworkCredential]::new('', $protected).Password
            } catch { Write-Warning 'Unable to read the local DeepSeek key.' }
        }
        $adapter = Join-Path $root 'agent-service\app\outline.py'
        if ($env:DEEPSEEK_API_KEY -and (Test-Path -LiteralPath $adapter)) {
            $python = Join-Path $root 'agent-service\.venv\Scripts\python.exe'
            if (-not (Test-Path -LiteralPath $python)) {
                $python = $null
                if (Get-Command python -ErrorAction SilentlyContinue) {
                    $python = & python -I -c 'import sys; print(sys.executable)' 2>$null
                }
            }
            if ($python -and (Test-Path -LiteralPath $python)) {
                $env:APP_OUTLINE_PYTHON = $python
                $env:APP_OUTLINE_SCRIPT = $adapter
                Write-Host 'DeepSeek pattern design enabled.'
            } else { Write-Warning 'Install Python 3.11 to enable custom AI shapes.' }
        }
        Write-Host "RideSketch: http://127.0.0.1:$Port/map"
        & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' -jar $jar '--server.address=127.0.0.1' "--server.port=$Port"
        if ($LASTEXITCODE) { throw 'Server stopped. Check the log above and the server port.' }
    }
} finally {
    Pop-Location
}
