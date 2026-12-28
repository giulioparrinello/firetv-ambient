<#
.SYNOPSIS
  Takes a snapshot of the device (packages, settings, memory). Read-only.
  The result holds personal data (account, network names): backups\ is git-ignored, keep it that way.
.EXAMPLE
  .\scripts\backup-state.ps1 -Device 192.168.1.50
#>
param([string]$Device, [string]$Label = 'snapshot')
. "$PSScriptRoot\common.ps1"
Connect-Device $Device

$dir = Join-Path $Root ('backups\{0}_{1}_{2}' -f (Get-DeviceTag), (Get-Date -Format 'yyyy-MM-dd_HHmm'), $Label)
New-Item -ItemType Directory -Force $dir | Out-Null

$dumps = [ordered]@{
    'props.txt'              = 'getprop'
    'packages-all.txt'       = 'pm list packages -u -f'
    'packages-installed.txt' = 'pm list packages'
    'packages-disabled.txt'  = 'pm list packages -d'
    'packages-system.txt'    = 'pm list packages -s'
    'packages-3rdparty.txt'  = 'pm list packages -3 -i --show-versioncode'
    'settings-global.txt'    = 'settings list global'
    'settings-secure.txt'    = 'settings list secure'
    'settings-system.txt'    = 'settings list system'
    'meminfo.txt'            = 'dumpsys meminfo'
    'deviceidle.txt'         = 'dumpsys deviceidle whitelist'
    'home.txt'               = 'cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME'
}
foreach ($f in $dumps.Keys) {
    Adb-Shell $dumps[$f] | Out-File -Encoding utf8 (Join-Path $dir $f)
    Write-Host "  $f"
}

# Packages removed for user 0 (listed by -u but not installed)
$s = Get-DeviceState
$s.All.Keys | Where-Object { -not $s.Installed.ContainsKey($_) } | Sort-Object |
    Out-File -Encoding utf8 (Join-Path $dir 'packages-uninstalled-user0.txt')

Write-Host "Snapshot saved in $dir" -ForegroundColor Green
return $dir
