# Functions shared by all scripts. Works with Windows PowerShell 5.1.
$ErrorActionPreference = 'Continue'
$Root = Split-Path -Parent $PSScriptRoot
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

# Folder with platform-tools\, sdk\ and ambient.keystore. First match wins:
#   $env:FIRETV_TOOLS, <repo>\tools (created by setup-tools.ps1), Desktop\FireTV-tools
function Get-ToolsDir {
    foreach ($d in @($env:FIRETV_TOOLS, "$Root\tools", "$env:USERPROFILE\Desktop\FireTV-tools")) {
        if ($d -and (Test-Path $d)) { return $d }
    }
    return "$Root\tools"
}

function Find-Adb {
    $p = "$(Get-ToolsDir)\platform-tools\adb.exe"
    if (Test-Path $p) { return $p }
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $p = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $p) { return $p }
    throw "adb.exe not found. Run scripts\setup-tools.ps1, or put adb in the PATH."
}

$script:Adb = $null
$script:Serial = $null

function Connect-Device([string]$Address) {
    # Address: "192.168.1.50", "192.168.1.50:5555", or empty when only one device is connected
    if (-not $script:Adb) { $script:Adb = Find-Adb }
    if ($Address) {
        if ($Address -notmatch ':') { $Address = "${Address}:5555" }
        & $script:Adb connect $Address | Out-Host
        $script:Serial = $Address
    } else {
        $devs = & $script:Adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\tdevice$' } | ForEach-Object { ($_ -split '\t')[0] }
        if (@($devs).Count -ne 1) { throw "Found $(@($devs).Count) devices: pass -Device <ip>" }
        $script:Serial = @($devs)[0]
    }
    # First connection: the TV shows "Allow USB debugging?" and someone has to accept it with the remote
    $asked = $false
    for ($i = 0; $i -lt 30; $i++) {
        $state = "$(& $script:Adb devices | Where-Object { $_ -like "$($script:Serial)*" })" -replace '^\S+\s+', ''
        if ($state.Trim() -ne 'unauthorized') { break }
        if (-not $asked) {
            Write-Host 'Look at the TV: tick "Always allow from this computer" and choose OK.' -ForegroundColor Yellow
            $asked = $true
        }
        Start-Sleep 2
    }
    if ($state.Trim() -ne 'device') {
        throw "Device $($script:Serial) is not ready (state: '$($state.Trim())'). Is it awake, on this network, with ADB debugging on?"
    }
    $model = Adb-Shell 'getprop ro.product.model'
    $fw = Adb-Shell 'getprop ro.build.version.name'
    Write-Host "Connected to $($script:Serial): $model - $fw" -ForegroundColor Cyan
}

function Adb-Shell([string]$Command) {
    $out = & $script:Adb -s $script:Serial shell $Command 2>&1 | ForEach-Object { "$_" }
    return ($out -join "`n").Trim()
}

function Adb-Raw {
    & $script:Adb -s $script:Serial @args 2>&1 | ForEach-Object { "$_" }
}

function Get-Setting([string]$Namespace, [string]$Key) {
    $v = Adb-Shell "settings get $Namespace $Key"
    if ($v -eq 'null') { return '' }
    return $v
}

function Get-PackageSet([string]$Flags) {
    $set = @{}
    (Adb-Shell "pm list packages $Flags") -split "`n" | ForEach-Object {
        $p = $_.Trim() -replace '^package:', ''
        if ($p) { $set[$p] = $true }
    }
    return $set
}

function Get-DeviceState {
    # Returns @{ All; Installed; Disabled } as hashtables of package names
    return @{
        All       = Get-PackageSet '-u'
        Installed = Get-PackageSet ''
        Disabled  = Get-PackageSet '-d'
    }
}

function Read-PackageDb {
    Get-Content "$Root\packages.csv" -Encoding UTF8 |
        Where-Object { $_ -and -not $_.StartsWith('#') } |
        ConvertFrom-Csv -Delimiter ';'
}

function Read-SettingsDb {
    Get-Content "$Root\settings.csv" -Encoding UTF8 |
        Where-Object { $_ -and -not $_.StartsWith('#') } |
        ConvertFrom-Csv -Delimiter ';'
}

function Get-DeviceTag {
    $model = Adb-Shell 'getprop ro.product.model'
    $sn = (Adb-Shell 'getprop ro.serialno')
    if ($sn.Length -gt 4) { $sn = $sn.Substring($sn.Length - 4) }
    return "$model-$sn"
}

function Invoke-SafeReboot {
    # Android writes package state and appops ~10 s after a change; "adb reboot" does not wait for it.
    # Verified on 7.7.1.8: rebooting at once loses the changes. "svc power reboot" is sometimes ignored.
    Write-Host 'Waiting 20 s for Android to save its state...' -ForegroundColor DarkGray
    Start-Sleep 20
    & $script:Adb -s $script:Serial reboot | Out-Null
    Start-Sleep 30
    $t0 = Get-Date
    $up = $false
    while (((Get-Date) - $t0).TotalSeconds -lt 240) {
        & $script:Adb connect $script:Serial | Out-Null
        if ("$(& $script:Adb -s $script:Serial shell getprop sys.boot_completed 2>$null)".Trim() -eq '1') { $up = $true; break }
        Start-Sleep 5
    }
    if (-not $up) {
        Write-Host "The stick did not answer at $($script:Serial) within 4 minutes. Its address may have changed: check the TV." -ForegroundColor Red
        return
    }
    Start-Sleep 25   # let the launcher and the services start
    Write-Host ('Rebooted. ' + (Adb-Shell 'uptime'))
    $focus = Adb-Shell 'dumpsys window windows | grep mCurrentFocus'
    if ($focus -match 'dev.ambient.launcher|com.amazon.tv.launcher') { Write-Host 'Home OK' -ForegroundColor Green }
    else { Write-Host "WARNING: something else is in front: $focus (check the screen)" -ForegroundColor Red }
}
