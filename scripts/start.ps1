# Starts the whole project: Docker containers, the 9 services and the web portal.
#   start.cmd                 everything except monitoring
#   start.cmd -Monitoring     also Grafana, Prometheus and Zipkin (needs about 1 GB more memory)
#   start.cmd -Skip ai-service,compliance-service     leaves services out, to save memory
#   start.cmd -Build          builds the services again first (after changing Java code)
# Safe to run again: whatever already runs is left alone. Logs are in the logs folder.
param([switch]$Monitoring, [switch]$Build, [string]$Skip = "")

$ErrorActionPreference = "Stop"
$root = Split-Path $PSScriptRoot
$logs = Join-Path $root "logs"
Set-Location $root
New-Item -ItemType Directory -Force $logs | Out-Null

function Write-Step($text) { Write-Host "`n== $text" -ForegroundColor Cyan }
function Stop-Script($text) { Write-Host "`n$text" -ForegroundColor Red; exit 1 }

function Test-Url($url) {
    try { return (Invoke-WebRequest $url -UseBasicParsing -TimeoutSec 3).StatusCode -eq 200 } catch { return $false }
}

# Waits for an address. Gives up early if the program has already ended.
function Wait-Url($name, $url, $process, $log) {
    for ($i = 0; $i -lt 120; $i++) {
        if (Test-Url $url) { Write-Host "   $name is ready"; return }
        if ($process.HasExited) { break }
        Start-Sleep 1
    }
    Write-Host "`nLast lines of ${log}:" -ForegroundColor Yellow
    Get-Content $log -Tail 15 -ErrorAction SilentlyContinue
    Stop-Script "$name did not start. Fix the problem and run start.cmd again: it continues where it stopped."
}

function Get-Setting($name) {
    $line = Get-Content .env | Where-Object { $_ -like "$name=*" } | Select-Object -Last 1
    if ($line) { return $line.Substring($name.Length + 1).Trim() }
}

# True if Keycloak knows this service account and its password from .env
function Test-ServiceAccount($client, $setting) {
    $body = @{ grant_type = "client_credentials"; client_id = $client; client_secret = (Get-Setting $setting) }
    try {
        Invoke-RestMethod "http://localhost:8180/realms/sentinelbank/protocol/openid-connect/token" -Method Post -Body $body -TimeoutSec 10 | Out-Null
        return $true
    } catch { return $false }
}

# ---------------------------------------------------------------- checks
if (-not (Test-Path .env)) { Stop-Script "There is no .env file. Copy .env.example to .env and fill it in first." }
foreach ($tool in "docker", "java", "node") {
    if (-not (Get-Command $tool -ErrorAction SilentlyContinue)) { Stop-Script "$tool is not installed, or not in the PATH." }
}
cmd /c "docker info >nul 2>&1"
if ($LASTEXITCODE -ne 0) { Stop-Script "Docker is not running. Start Docker Desktop and wait until it is ready." }

$services = [ordered]@{
    "discovery-server" = 8761; "api-gateway" = 8080; "core-banking-service" = 8082; "audit-service" = 8083
    "threat-detection-service" = 8084; "access-governance-service" = 8081; "compliance-service" = 8085
    "alert-service" = 8086; "ai-service" = 8087
}
$left = @($Skip -split "[, ]+" | Where-Object { $_ })
foreach ($name in $left) {
    if (-not $services.Contains($name)) { Stop-Script "Unknown service '$name'. Known: $($services.Keys -join ', ')" }
    $services.Remove($name)
}
$free = [math]::Round((Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory / 1MB, 1)
if ($free -lt 3) {
    Write-Host "Only $free GB of memory is free, and about 3 GB are needed. Close IntelliJ or browser tabs if it gets slow." -ForegroundColor Yellow
}

# ---------------------------------------------------------------- containers
Write-Step "Docker containers"
$containers = @("postgres", "redis", "kafka", "keycloak", "mailpit")
if ($services.Contains("ai-service")) { $containers += "elasticsearch" }
if ($Monitoring) { $containers += "prometheus", "grafana", "zipkin" }
docker compose up -d --wait --wait-timeout 240 $containers
if ($LASTEXITCODE -ne 0) { Stop-Script "A container did not start. See: docker compose ps" }

if (-not ((Test-ServiceAccount "sentinel-governance" "KEYCLOAK_GOVERNANCE_SECRET") -and
          (Test-ServiceAccount "sentinel-compliance" "KEYCLOAK_COMPLIANCE_SECRET"))) {
    Write-Step "Updating Keycloak (only needed once)"
    # Git's bash, not the one of WSL, which can't see this folder in the same way
    $git = Get-Command git -ErrorAction SilentlyContinue | Select-Object -First 1
    $folder = if ($git) { Split-Path $git.Source }
    while ($folder -and -not (Test-Path "$folder\bin\bash.exe")) { $folder = Split-Path $folder }
    $bash = if ($folder) { "$folder\bin\bash.exe" }
    if (-not $bash) {
        Stop-Script "Open Git Bash in this folder, run 'bash infra/keycloak/upgrade-realm.sh', then run start.cmd again."
    }
    & $bash infra/keycloak/upgrade-realm.sh
    if ($LASTEXITCODE -ne 0) { Stop-Script "Keycloak could not be updated." }
}

# ---------------------------------------------------------------- services
$missing = @($services.Keys | Where-Object { -not (Test-Path "$_\target\$_-0.1.0-SNAPSHOT.jar") })
if ($Build -or $missing.Count -gt 0) {
    Write-Step "Building the services"
    .\mvnw.cmd -B -q -T 1C package -DskipTests
    if ($LASTEXITCODE -ne 0) { Stop-Script "The build failed. If a file is in use, run stop.cmd first." }
}

Write-Step "Services"
if (-not $Monitoring) { $env:TRACING_SAMPLING = "0" }   # without Zipkin, there is nobody to send traces to
foreach ($name in $services.Keys) {
    $health = "http://localhost:$($services[$name])/actuator/health"
    if (Test-Url $health) { Write-Host "   $name already runs"; continue }
    $log = Join-Path $logs "$name.log"
    $jar = Join-Path $root "$name\target\$name-0.1.0-SNAPSHOT.jar"
    $process = Start-Process java "-Xmx256m -jar `"$jar`"" -WorkingDirectory $root -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput $log -RedirectStandardError "$log.err"
    Wait-Url $name $health $process $log
}

# ---------------------------------------------------------------- portal
Write-Step "Web portal"
$portal = Join-Path $root "web-portal"
if (Test-Url "http://localhost:3000") {
    Write-Host "   already runs"
} else {
    # npm writes this file last, so an older one means that packages were added since then
    $installed = Get-Item "$portal\node_modules\.package-lock.json" -Force -ErrorAction SilentlyContinue
    if (-not $installed -or $installed.LastWriteTime -lt (Get-Item "$portal\package-lock.json").LastWriteTime) {
        Push-Location $portal; npm.cmd ci; Pop-Location
        if ($LASTEXITCODE -ne 0) { Stop-Script "npm could not install the packages." }
    }
    $log = Join-Path $logs "web-portal.log"
    $process = Start-Process node "`"$portal\node_modules\vite\bin\vite.js`"" -WorkingDirectory $portal -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput $log -RedirectStandardError "$log.err"
    Wait-Url "web-portal" "http://localhost:3000" $process $log
}

Write-Host "`nEverything runs." -ForegroundColor Green
Write-Host "   Portal   http://localhost:3000   (users and password: see README.md)"
Write-Host "   Emails   http://localhost:8025"
if ($Monitoring) { Write-Host "   Grafana  http://localhost:3001   (user admin, password: GRAFANA_ADMIN_PASSWORD in .env)" }
Write-Host "   Logs     $logs"
Write-Host "   Stop     stop.cmd"
Start-Process "http://localhost:3000"
