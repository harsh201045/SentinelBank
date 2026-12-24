# Stops the portal, the services and the containers. All data is kept.
#   stop.cmd -List   only shows what would be stopped
param([switch]$List)

$root = Split-Path $PSScriptRoot
Set-Location $root

# Only this project's services and portal, nothing else that happens to use Java or Node.
# Services started by hand (java -jar audit-service/target/...) are found too.
$names = "discovery-server|api-gateway|core-banking-service|audit-service|threat-detection-service|" +
         "access-governance-service|compliance-service|alert-service|ai-service"
$jar = "($names)[\\/]target[\\/]($names)-0\.1\.0-SNAPSHOT\.jar"
$portal = [regex]::Escape("$root\web-portal") + ".*vite"
$ours = @(Get-CimInstance Win32_Process -Filter "Name='java.exe' or Name='node.exe'" |
    Where-Object { $_.CommandLine -match $jar -or $_.CommandLine -match $portal })
if ($List) {
    $ours | ForEach-Object { "$($_.ProcessId)  $($_.CommandLine)" }
    exit 0
}
foreach ($process in $ours) { Stop-Process -Id $process.ProcessId -Force -ErrorAction SilentlyContinue }
Write-Host "Stopped $($ours.Count) programs. Stopping the containers..."
docker compose stop
Write-Host "Everything is stopped. Your data is kept." -ForegroundColor Green
