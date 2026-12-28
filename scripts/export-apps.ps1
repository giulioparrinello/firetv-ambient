<#
.SYNOPSIS
  Prepares the list of your apps for another device.
  - Appstore apps (installer com.amazon.venezia): only listed -> reinstall them from the store (Amazon DRM licences).
  - Sideloaded apps (SmartTube, Stremio, Moonlight, ...): pulls the APKs (split ones too) into apps\<package>\.
  App DATA (logins, settings) CANNOT be copied without root: it has to be set up again.
.EXAMPLE
  .\scripts\export-apps.ps1 -Device 192.168.1.50                    # sideloaded only
  .\scripts\export-apps.ps1 -Device 192.168.1.50 -IncludeAppstore   # pulls the Appstore APKs too
#>
param([string]$Device, [switch]$IncludeAppstore)
. "$PSScriptRoot\common.ps1"
Connect-Device $Device

$outDir = Join-Path $Root 'apps'
New-Item -ItemType Directory -Force $outDir | Out-Null
$list = @()
(Adb-Shell 'pm list packages -3 -i') -split "`n" | ForEach-Object {
    if ($_ -match '^package:(\S+)\s+installer=(\S+)') {
        $pkg = $Matches[1]; $inst = $Matches[2]
        if ($pkg -like '*.overlay.localisation.*' -or $pkg -eq 'dev.ambient.launcher') { return }   # Amazon overlays; Ambient is built here
        $ver = ((Adb-Shell "dumpsys package $pkg") -split "`n" | Where-Object { $_ -match 'versionName=' } | Select-Object -First 1) -replace '.*versionName=', ''
        $src = if ($inst -eq 'com.amazon.venezia') { 'appstore' } else { 'sideload' }
        $list += [pscustomobject]@{ package = $pkg; source = $src; installer = $inst; version = $ver.Trim() }
    }
}
$list | Sort-Object source, package | Format-Table -AutoSize | Out-Host
$list | Export-Csv -Delimiter ';' -NoTypeInformation -Encoding UTF8 (Join-Path $outDir 'apps.csv')

foreach ($a in $list | Where-Object { $_.source -eq 'sideload' -or $IncludeAppstore }) {
    $dest = Join-Path $outDir $a.package
    New-Item -ItemType Directory -Force $dest | Out-Null
    $paths = (Adb-Shell "pm path $($a.package)") -split "`n" | ForEach-Object { $_ -replace '^package:', '' } | Where-Object { $_ }
    foreach ($p in $paths) {
        Write-Host "  pull $p"
        Adb-Raw pull $p (Join-Path $dest (Split-Path $p -Leaf)) | Out-Null
    }
}
Write-Host "List in $outDir\apps.csv. APKs in $outDir\<package>\" -ForegroundColor Green
