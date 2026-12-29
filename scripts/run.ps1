param(
    [switch] $Build,
    [switch] $PackageOnly,
    [switch] $Agent,
    [ValidateSet("deepseek","ollama")] [string] $Provider = "deepseek",
    [int] $AgentPort = 8000,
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
$agentJob = $null
Push-Location $backend
try {
    if ($Build -or $PackageOnly -or -not (Test-Path -LiteralPath $jar)) {
        if (Test-Path -LiteralPath $jar) {
            try {
                $check = [IO.File]::Open($jar, 'Open', 'ReadWrite', 'None')
                $check.Dispose()
            } catch { throw 'Stop the running RideSketch JAR before rebuilding.' }
        }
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
        if ($Agent) {
            $agentHome = Join-Path $root 'agent-service'
            $agentPython = Join-Path $agentHome '.venv\Scripts\python.exe'
            if (-not (Test-Path $agentPython)) { throw 'Install agent-service/requirements.txt in agent-service/.venv first. See README.' }
            if ($Provider -eq 'deepseek' -and -not $env:DEEPSEEK_API_KEY) {
                throw 'Set DEEPSEEK_API_KEY or use -Provider ollama.'
            }
            if ($AgentPort -eq $Port -or [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port -contains $AgentPort) {
                throw 'Agent port in use. Choose another -AgentPort.'
            }
            $env:AGENT_URL = "http://127.0.0.1:$AgentPort"
            $env:BACKEND_URL = "http://127.0.0.1:$Port"
            $env:AGENT_MODEL_PROVIDER = $Provider
            $agentJob = Start-Job -ArgumentList $agentHome,$agentPython,$AgentPort -ScriptBlock {
                param($dir,$exe,$listenPort)
                Set-Location $dir
                if ($env:AGENT_MODEL_PROVIDER -eq 'ollama') { Remove-Item Env:DEEPSEEK_API_KEY -ErrorAction SilentlyContinue }
                & $exe -m uvicorn app.main:app --host 127.0.0.1 --port $listenPort --no-access-log --log-level error
            }
            $ready = $false
            for ($attempt = 0; $attempt -lt 25; $attempt++) {
                if ($agentJob.State -ne 'Running') { break }
                try {
                    $spec = Invoke-RestMethod "$env:AGENT_URL/openapi.json" -TimeoutSec 1
                    if ($spec.info.title -eq 'rideSketch agent-service') { $ready = $true; break }
                } catch { Start-Sleep -Milliseconds 200 }
            }
            if (-not $ready) {
                Receive-Job $agentJob -ErrorAction Continue
                throw 'Agent startup failed. Check the agent port and Python requirements.'
            }
            Write-Host "Route agent enabled ($Provider)."
        }
        Write-Host "RideSketch: http://127.0.0.1:$Port/map"
        & "$env:JAVA_HOME\bin\java.exe" '-Dfile.encoding=UTF-8' -jar $jar '--server.address=127.0.0.1' "--server.port=$Port"
        if ($LASTEXITCODE) { throw 'Server stopped. Check the log above and the server port.' }
    }
} finally {
    if ($agentJob) {
        Stop-Job $agentJob
        Remove-Job $agentJob
    }
    Pop-Location
}
