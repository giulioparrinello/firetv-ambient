<#
.SYNOPSIS
  Read-only check: is the stick in the state install.ps1 should leave it in? Exit code = number of problems.
.EXAMPLE
  .\scripts\verify.ps1 -Device 192.168.1.50
#>
param([string]$Device, [string]$ProfileFile = '', [switch]$SkipDebloat)
. "$PSScriptRoot\common.ps1"
Connect-Device $Device
$pkg = 'dev.ambient.launcher'
$script:bad = 0
function Check([string]$What, [bool]$Ok, [string]$Hint = '') {
    if ($Ok) { Write-Host "  [ok]   $What" -ForegroundColor Green }
    else { $script:bad++; Write-Host "  [FAIL] $What$(if ($Hint) { "  -> $Hint" })" -ForegroundColor Red }
}

Write-Host '== Ambient' -ForegroundColor Cyan
$dump = Adb-Shell "dumpsys package $pkg"
Check 'installed' ($dump -match 'versionName=') 'run install.ps1'
Check 'DUMP permission' ($dump -match 'android.permission.DUMP: granted=true') "pm grant $pkg android.permission.DUMP"
Check 'usage stats permission' ($dump -match 'PACKAGE_USAGE_STATS: granted=true') "pm grant $pkg android.permission.PACKAGE_USAGE_STATS"
Check 'accessibility service on' (((Get-Setting secure enabled_accessibility_services) -split ':') -contains "$pkg/$pkg.GuardService") 'Home key and sleep timer need it'
Check 'media listener on' ((Get-Setting secure enabled_notification_listeners) -match [regex]::Escape($pkg)) 'the "now playing" banner needs it'
Check 'fast return from the Amazon home' ((Get-Setting global alarm_manager_constants) -match 'min_futurity=0')
Check 'exempt from Doze' ((Adb-Shell 'dumpsys deviceidle whitelist') -match [regex]::Escape($pkg))

if (-not $SkipDebloat) {
    Write-Host '== Debloat' -ForegroundColor Cyan
    if (-not $ProfileFile) { $ProfileFile = "$Root\profiles\local.psd1" }
    if (-not (Test-Path $ProfileFile)) { $ProfileFile = "$Root\profiles\default.psd1" }
    $prof = Import-PowerShellDataFile $ProfileFile
    $st = Get-DeviceState
    $left = @(); $starved = 0; $off = 0
    foreach ($r in Read-PackageDb) {
        if ($prof.Levels -notcontains $r.level -or $prof.KeepAreas -contains $r.area -or $prof.KeepPackages -contains $r.package) { continue }
        if (-not $st.Installed.ContainsKey($r.package) -or $st.Disabled.ContainsKey($r.package)) { $off++; continue }
        if ((Adb-Shell "appops get $($r.package) RUN_ANY_IN_BACKGROUND") -match 'ignore') { $starved++ } else { $left += $r.package }
    }
    Write-Host "  $off disabled or absent, $starved protected by Fire OS and kept out of the background"
    Check 'nothing left to debloat' ($left.Count -eq 0) ($left -join ', ')
    foreach ($s in (Read-SettingsDb | Where-Object { $prof.SettingsLevels -contains $_.level })) {
        $v = Get-Setting $s.namespace $s.key
        Check "$($s.namespace)/$($s.key) = $($s.value)" ($v -eq $s.value) "now '$v'"
    }
    if ($prof.PrivateDns) { Check 'private DNS' ((Get-Setting global private_dns_specifier) -eq $prof.PrivateDns) }
}
if ($script:bad -eq 0) { Write-Host 'All good.' -ForegroundColor Green } else { Write-Host "$($script:bad) problem(s)." -ForegroundColor Red }
exit $script:bad
