<#
.SYNOPSIS
  Applies a debloat profile. Without -Apply it only simulates (dry run).
.EXAMPLE
  .\scripts\apply-debloat.ps1 -Device 192.168.1.50                       # simulation
  .\scripts\apply-debloat.ps1 -Device 192.168.1.50 -Apply -Reboot        # apply the profile, then reboot safely
  .\scripts\apply-debloat.ps1 -Device 192.168.1.50 -Packages com.amazon.katoch -Apply   # try one package
#>
param(
    [string]$Device,
    [string]$ProfileFile = "$PSScriptRoot\..\profiles\local.psd1",
    [string[]]$Packages,              # explicit list: ignores the profile's levels and areas
    [ValidateSet('', 'disable', 'uninstall')][string]$Method = '',
    [switch]$Apply,
    [switch]$SkipSettings,
    [switch]$Reboot                   # afterwards: waits for Android to save, then reboots
)
. "$PSScriptRoot\common.ps1"
if (-not (Test-Path $ProfileFile)) {
    Write-Host 'No profiles\local.psd1: using the default profile (default.psd1)' -ForegroundColor Yellow
    $ProfileFile = "$PSScriptRoot\..\profiles\default.psd1"
}

# Safety net: these are NEVER touched, whatever the profile says
$Never = @('android', 'com.android.shell', 'com.android.systemui', 'com.android.settings',
    'com.android.providers.settings', 'com.android.bluetooth', 'com.android.packageinstaller',
    'com.amazon.tv.launcher', 'com.amazon.firehomestarter', 'com.amazon.tv.settings.v2',
    'com.amazon.tv.settings.core', 'com.amazon.tv.ime', 'com.amazon.net.smartconnect',
    'com.amazon.connectivitycontroller', 'com.amazon.venezia', 'com.amazon.tv.oobe',
    'com.amazon.imp', 'com.amazon.franktvinput', 'com.amazon.tv.devicecontrol',
    'com.amazon.tv.keypolicymanager', 'com.amazon.fireinputdevices', 'com.amazon.autopairservice',
    'com.amazon.identity.auth.device.authorization', 'com.amazon.dcp', 'com.amazon.webview.chromium')

# Can be disabled but the process stays alive (dumbtv): kept out of the background even when disabling works
$AlwaysStarve = @('com.amazon.tv.developer.dataservice', 'com.amazon.whad', 'com.amazon.neo.minerva.logcat',
    'com.amazon.tv.livetv')

$prof = Import-PowerShellDataFile (Resolve-Path $ProfileFile)
if (-not $Method) { $Method = $prof.Method }
Connect-Device $Device
$db = Read-PackageDb

# --- Targets
if ($Packages) {
    $targets = $Packages
} else {
    $targets = $db | Where-Object {
        ($prof.Levels -contains $_.level) -and
        ($prof.KeepAreas -notcontains $_.area) -and
        ($prof.KeepPackages -notcontains $_.package)
    } | ForEach-Object { $_.package }
    $targets = @($targets) + @($prof.ExtraPackages) | Where-Object { $_ } | Select-Object -Unique
}

$state = Get-DeviceState
$plan = foreach ($p in $targets) {
    $row = $db | Where-Object { $_.package -eq $p } | Select-Object -First 1
    $status =
        if ($Never -contains $p) { 'BLOCKED (safety list)' }
        elseif ($row -and $row.level -eq 'keep') { 'BLOCKED (level keep)' }
        elseif (-not $state.All.ContainsKey($p)) { 'absent on this device' }
        elseif (-not $state.Installed.ContainsKey($p)) { 'done: removed' }
        elseif ($state.Disabled.ContainsKey($p)) { 'done: disabled' }
        elseif ((Adb-Shell "appops get $p RUN_ANY_IN_BACKGROUND") -match 'ignore') { 'done: protected, kept out of the background' }
        else { 'TO DO' }
    [pscustomobject]@{ Package = $p; Level = $row.level; Area = $row.area; Status = $status }
}

$plan | Sort-Object Status, Level, Package | Format-Table -AutoSize | Out-Host
$todo = @($plan | Where-Object { $_.Status -eq 'TO DO' })
Write-Host ('Method: {0}  |  to do: {1}  |  done: {2}  |  absent: {3}' -f $Method, $todo.Count,
    @($plan | Where-Object { $_.Status -like 'done*' }).Count,
    @($plan | Where-Object { $_.Status -like 'absent*' }).Count) -ForegroundColor Cyan

if (-not $Apply) { Write-Host 'SIMULATION: nothing was changed. Run again with -Apply.' -ForegroundColor Yellow; return }

# --- Snapshot before touching anything
& "$PSScriptRoot\backup-state.ps1" -Device $script:Serial -Label 'pre-debloat' | Out-Null

New-Item -ItemType Directory -Force "$Root\logs" | Out-Null
$log = Join-Path $Root ('logs\{0}_{1}.csv' -f (Get-DeviceTag), (Get-Date -Format 'yyyy-MM-dd_HHmmss'))
'type;target;method;old;result;output' | Out-File -Encoding utf8 $log

foreach ($t in $todo) {
    $p = $t.Package
    if ($Method -eq 'uninstall') {
        $out = Adb-Shell "pm uninstall -k --user 0 $p"
        $ok = -not (Get-PackageSet '').ContainsKey($p)
    } else {
        $out = Adb-Shell "pm disable-user --user 0 $p"
        $ok = (Adb-Shell "pm list packages -d $p") -match "package:$([regex]::Escape($p))(\s|$)"
    }
    $res = if ($ok) { 'OK' } else { 'FAILED' }
    $color = if ($ok) { 'Green' } else { 'DarkYellow' }
    Write-Host ('  [{0}] {1}  {2}' -f $res, $p, ($out -replace "`n", ' ')) -ForegroundColor $color
    "pkg;$p;$Method;;$res;$($out -replace '[;\r\n]', ' ')" | Out-File -Append -Encoding utf8 $log

    # Protected packages (disable refused), or ones that stay alive when disabled: take away the
    # right to run in the background. Undo: appops set <pkg> RUN_IN_BACKGROUND allow
    if (-not $ok -or $AlwaysStarve -contains $p) {
        Adb-Shell "appops set $p RUN_IN_BACKGROUND ignore; appops set $p RUN_ANY_IN_BACKGROUND ignore; am force-stop $p" | Out-Null
        $chk = Adb-Shell "appops get $p RUN_ANY_IN_BACKGROUND"
        $sok = $chk -match 'ignore'
        $sres = if ($sok) { 'OK' } else { 'FAILED' }
        $scolor = if ($sok) { 'Green' } else { 'Red' }
        Write-Host ('      [BACKGROUND OFF {0}] {1}' -f $sres, $p) -ForegroundColor $scolor
        "starve;$p;appops;;$sres;$($chk -replace '[;\r\n]', ' ')" | Out-File -Append -Encoding utf8 $log
    }
}

# Private DNS (blocks updates and ads by name). Set only when the profile has PrivateDns.
if ($prof.PrivateDns -and -not $Packages) {
    foreach ($kv in @(@('private_dns_specifier', $prof.PrivateDns), @('private_dns_mode', 'hostname'))) {
        $old = Adb-Shell "settings get global $($kv[0])"
        Adb-Shell "settings put global $($kv[0]) $($kv[1])" | Out-Null
        Write-Host ('  [DNS] {0}: {1} -> {2}' -f $kv[0], $old, $kv[1])
        "set;global/$($kv[0]);put;$old;$($kv[1]);" | Out-File -Append -Encoding utf8 $log
    }
}

if (-not $SkipSettings -and -not $Packages) {
    foreach ($s in (Read-SettingsDb | Where-Object { $prof.SettingsLevels -contains $_.level })) {
        $old = Adb-Shell "settings get $($s.namespace) $($s.key)"
        Adb-Shell "settings put $($s.namespace) $($s.key) $($s.value)" | Out-Null
        Write-Host ('  [SET] {0}/{1}: {2} -> {3}' -f $s.namespace, $s.key, $old, $s.value)
        "set;$($s.namespace)/$($s.key);put;$old;$($s.value);" | Out-File -Append -Encoding utf8 $log
    }
}

Write-Host "`nLog for restore.ps1: $log" -ForegroundColor Green
if ($Reboot) { Invoke-SafeReboot } else { Write-Host 'Wait at least 20 s before rebooting, or the changes are lost.' -ForegroundColor Yellow }
