<#
.SYNOPSIS
  Undoes the debloat.
  -Log <file>  : undoes exactly what one run of apply-debloat did (packages + settings)
  -All         : re-enables/reinstalls EVERY package in packages.csv that is disabled or removed
  -Packages x  : re-enables only the given packages
.EXAMPLE
  .\scripts\restore.ps1 -Device 192.168.1.50 -Log .\logs\AFTSSS-1234_2026-12-08_130000.csv -Reboot
  .\scripts\restore.ps1 -Device 192.168.1.50 -Packages com.amazon.vizzini
#>
param([string]$Device, [string]$Log, [switch]$All, [string[]]$Packages, [switch]$Reboot)
. "$PSScriptRoot\common.ps1"
Connect-Device $Device

function Restore-Package([string]$p) {
    $st = Get-DeviceState
    if (-not $st.All.ContainsKey($p)) { Write-Host "  [--] $p does not exist"; return }
    if (-not $st.Installed.ContainsKey($p)) {
        $o = Adb-Shell "cmd package install-existing --user 0 $p"
        Write-Host "  [REINSTALL] $p  $o" -ForegroundColor Green
    }
    if ((Get-PackageSet '-d').ContainsKey($p)) {
        $o = Adb-Shell "pm enable --user 0 $p"
        Write-Host "  [ENABLE] $p  $o" -ForegroundColor Green
    }
    Adb-Shell "appops set $p RUN_IN_BACKGROUND allow; appops set $p RUN_ANY_IN_BACKGROUND allow" | Out-Null
}

if ($Log) {
    $rows = Get-Content $Log -Encoding UTF8 | ConvertFrom-Csv -Delimiter ';'
    foreach ($r in $rows | Where-Object { $_.type -eq 'pkg' -and $_.result -eq 'OK' }) { Restore-Package $r.target }
    foreach ($r in $rows | Where-Object { $_.type -eq 'starve' }) {
        Adb-Shell "appops set $($r.target) RUN_IN_BACKGROUND allow; appops set $($r.target) RUN_ANY_IN_BACKGROUND allow" | Out-Null
        Write-Host "  [BACKGROUND ON] $($r.target)" -ForegroundColor Green
    }
    foreach ($r in $rows | Where-Object { $_.type -eq 'set' }) {
        $ns, $key = $r.target -split '/', 2
        if ($r.old -eq 'null' -or -not $r.old) { Adb-Shell "settings delete $ns $key" | Out-Null }
        else { Adb-Shell "settings put $ns $key $($r.old)" | Out-Null }
        Write-Host "  [SET] $ns/$key -> $($r.old)"
    }
} elseif ($Packages) {
    $Packages | ForEach-Object { Restore-Package $_ }
} elseif ($All) {
    $factoryDisabled = @('com.android.nfc')
    Read-PackageDb | ForEach-Object { $_.package } | Where-Object { $factoryDisabled -notcontains $_ } |
        ForEach-Object { Restore-Package $_ }
} else {
    throw 'Pass -Log, -Packages or -All'
}
if ($Reboot) { Invoke-SafeReboot } else { Write-Host 'Done. Wait at least 20 s before rebooting, or the changes are lost.' -ForegroundColor Yellow }
