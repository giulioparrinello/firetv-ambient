<#
.SYNOPSIS
  Installs on a new device the APKs saved by export-apps.ps1, and prints the apps to get from the Appstore.
.EXAMPLE
  .\scripts\import-apps.ps1 -Device 192.168.1.50
#>
param([string]$Device)
. "$PSScriptRoot\common.ps1"
Connect-Device $Device
$appsDir = Join-Path $Root 'apps'
if (-not (Test-Path $appsDir)) { throw 'No apps\ folder: run export-apps.ps1 on the old device first' }
$installed = Get-PackageSet '-3'

foreach ($d in Get-ChildItem $appsDir -Directory | Where-Object { $_.Name -ne 'download' }) {
    if ($installed.ContainsKey($d.Name)) { Write-Host "  [already there] $($d.Name)"; continue }
    $apks = @(Get-ChildItem $d.FullName -Filter *.apk | ForEach-Object { $_.FullName })
    if (-not $apks) { continue }
    Write-Host "  installing $($d.Name) ($($apks.Count) apk)"
    if ($apks.Count -eq 1) { Adb-Raw install -r $apks[0] | Out-Host }
    else { Adb-Raw install-multiple -r @apks | Out-Host }
}

$csv = Join-Path $appsDir 'apps.csv'
if (Test-Path $csv) {
    $missing = Import-Csv $csv -Delimiter ';' | Where-Object { $_.source -eq 'appstore' -and -not $installed.ContainsKey($_.package) }
    if ($missing) {
        Write-Host "`nTo install from the Appstore (search by name, or open the page with this command):" -ForegroundColor Yellow
        $missing | ForEach-Object { Write-Host "  $($_.package)   ->  adb shell am start -a android.intent.action.VIEW -d amzn://apps/android?p=$($_.package)" }
    }
}
