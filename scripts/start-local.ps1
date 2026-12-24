# Starts the API, the realtime service and the web app on this PC, against docker compose.
#   .\scripts\start-local.ps1          start (add -Build after code changes)
#   .\scripts\start-local.ps1 -Stop    stop what this script started
param([switch]$Build, [switch]$Stop)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$run = Join-Path $root '.run'
$pids = Join-Path $run 'pids.json'
New-Item -ItemType Directory -Force $run | Out-Null

function Stop-Started {
  if (-not (Test-Path $pids)) { return }
  foreach ($p in (Get-Content $pids -Raw | ConvertFrom-Json)) {
    $live = Get-Process -Id $p.id -ErrorAction SilentlyContinue
    # Windows reuses process ids, so the start time must match as well.
    if ($live -and $live.StartTime.ToString('o') -eq $p.started) { Stop-Process -Id $p.id -Force }
  }
  Remove-Item $pids
}

Stop-Started
if ($Stop) { Write-Host 'Stopped.'; return }

$jdk = Get-ChildItem 'C:\Program Files\Eclipse Adoptium' -Directory -Filter 'jdk-25*' | Sort-Object Name | Select-Object -Last 1
if (-not $jdk) { throw 'JDK 25 is needed: winget install EclipseAdoptium.Temurin.25.JDK' }
$java = Join-Path $jdk.FullName 'bin\java.exe'
$web = Join-Path $root 'web'

foreach ($port in 8080, 8090, 3000) {
  if (Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue) { throw "Port $port is already in use." }
}
if (-not (Test-Path (Join-Path $web '.env.local'))) { throw 'web\.env.local is missing, see README.md.' }

# Only the exit code counts: with redirected output, PowerShell 5.1 takes any warning on stderr for an error.
function Invoke-Step([string]$file, [string[]]$arguments, [string]$folder) {
  $ErrorActionPreference = 'Continue'
  Push-Location $folder
  try { & $file @arguments; if ($LASTEXITCODE -ne 0) { throw "$file $arguments failed" } } finally { Pop-Location }
}

# The JARs are copied out of target\, so a later Maven run cannot pull them away from a running service.
$jars = @{ 'shop.jar' = 'target\shop-1.0.0-SNAPSHOT.jar'; 'realtime.jar' = 'shop-realtime\target\shop-realtime-1.0.0-SNAPSHOT.jar' }
if ($Build -or ($jars.Keys | Where-Object { -not (Test-Path (Join-Path $run $_)) })) {
  Invoke-Step (Join-Path $root 'mvnw.cmd') @('-q', 'package', '-DskipTests') $root
  Invoke-Step (Join-Path $root 'mvnw.cmd') @('-q', '-f', 'shop-realtime\pom.xml', 'package', '-DskipTests') $root
  foreach ($name in $jars.Keys) { Copy-Item (Join-Path $root $jars[$name]) (Join-Path $run $name) -Force }
}
if ($Build -or -not (Test-Path (Join-Path $web '.next\BUILD_ID'))) {
  if (-not (Test-Path (Join-Path $web 'node_modules'))) { Invoke-Step 'npm.cmd' @('ci') $web }
  Invoke-Step 'npm.cmd' @('run', 'build') $web
}

Invoke-Step 'docker' @('compose', 'up', '-d') $root

function Start-Part([string]$name, [string]$file, [string[]]$arguments, [string]$folder) {
  $p = Start-Process $file -ArgumentList $arguments -WorkingDirectory $folder -WindowStyle Hidden -PassThru `
    -RedirectStandardOutput (Join-Path $run "$name.log") -RedirectStandardError (Join-Path $run "$name.err.log")
  [pscustomobject]@{ id = $p.Id; started = $p.StartTime.ToString('o') }
}
# Java's internal Unix sockets fail now and then on Windows ("Unable to establish loopback connection").
# This folder must not exist: Java then uses TCP on 127.0.0.1 instead.
$sockets = '-Djdk.net.unixdomain.tmpdir=.run/no-unix-sockets'
$started = @(
  Start-Part 'api' $java @('-Xmx512m', $sockets, '-jar', '.run\shop.jar', '--spring.profiles.active=local') $root
  Start-Part 'realtime' $java @('-Xmx192m', $sockets, '-jar', '.run\realtime.jar') $root
  Start-Part 'web' 'node.exe' @('scripts\start.mjs') $web
)
ConvertTo-Json $started | Set-Content $pids -Encoding utf8

Write-Host 'Waiting for the API (about a minute)...'
foreach ($try in 1..90) {
  try { if ((Invoke-WebRequest 'http://localhost:8080/actuator/health' -UseBasicParsing -TimeoutSec 3).StatusCode -eq 200) { $up = $true; break } } catch { }
  Start-Sleep 2
}
if (-not $up) { throw 'The API did not start, see .run\api.log' }
Write-Host 'Ready: http://shop-a.localhost:3000  http://shop-b.localhost:3000  http://localhost:3000/platform'
