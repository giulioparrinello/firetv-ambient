<#
.SYNOPSIS
  Gets everything needed to talk to the stick and to build the launcher, into <repo>\tools (git-ignored).
  Nothing is installed system-wide: delete the folder to undo.

  platform-tools (adb)     ~8 MB    dl.google.com
  JDK 17 (Eclipse Temurin) ~190 MB  github.com/adoptium
  Android build-tools 34   ~58 MB   dl.google.com
  Android platform 28      ~76 MB   dl.google.com

  Every archive is checked against the checksum published by its vendor.
.EXAMPLE
  .\scripts\setup-tools.ps1              # shows the list and asks before downloading
  .\scripts\setup-tools.ps1 -Accept      # no question: you accept the Android SDK licence (developer.android.com/studio/terms)
  .\scripts\setup-tools.ps1 -AdbOnly     # only adb, when you already have an ambient.apk
#>
param([switch]$Accept, [switch]$AdbOnly, [string]$Target = '', [string]$Cache = '')
. "$PSScriptRoot\common.ps1"
if (-not $Target) { $Target = "$Root\tools" }
if (-not $Cache) { $Cache = "$Target\download" }

# Unpacks without the archive's own top folder. Expand-Archive would break on long paths (platform-28 has 13,000 files).
function Expand-Tool([string]$Zip, [string]$Dest, [string]$Only) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $z = [IO.Compression.ZipFile]::OpenRead($Zip)
    try {
        foreach ($e in $z.Entries) {
            $rel = ($e.FullName -split '/', 2)[1]
            if (-not $rel -or $rel.EndsWith('/') -or ($Only -and $rel -notmatch $Only)) { continue }
            if ($rel -match '(^|/)\.\.(/|$)') { throw "Unsafe path in ${Zip}: $rel" }
            $file = Join-Path $Dest $rel
            New-Item -ItemType Directory -Force (Split-Path $file) | Out-Null
            [IO.Compression.ZipFileExtensions]::ExtractToFile($e, $file, $true)
        }
    } finally { $z.Dispose() }
}

$ProgressPreference = 'SilentlyContinue'   # Invoke-WebRequest is many times slower with the progress bar

$google = 'https://dl.google.com/android/repository'
$items = @(
    @{ Name = 'platform-tools'; Url = "$google/platform-tools_r37.0.4-win.zip"; Algo = 'SHA1'; Hash = '1f41bf0a29e264e62226a9800c7e5b7c0f2b39e8'
       Dest = "$Target\platform-tools"; Probe = 'adb.exe' }
)
if (-not $AdbOnly) {
    $items += @{ Name = 'build-tools 34'; Url = "$google/build-tools_r34-windows.zip"; Algo = 'SHA1'; Hash = '62cfde1b6fcc3ad12a4d2ba1b537e752768bfd47'
                 Dest = "$Target\sdk\android\build-tools\34.0.0"; Probe = 'aapt2.exe' }
    $items += @{ Name = 'platform 28'; Url = "$google/platform-28_r06.zip"; Algo = 'SHA1'; Hash = '9a4e52b1d55bd2e24216b150aafae2503d3efba6'
                 Dest = "$Target\sdk\android\platforms\android-28"; Probe = 'android.jar'; Only = '^android\.jar$' }
    $items += @{ Name = 'JDK 17'; Url = ''; Algo = 'SHA256'; Hash = ''; Dest = "$Target\sdk\jdk"; Probe = 'bin\javac.exe' }
}
$missing = @($items | Where-Object { -not (Test-Path (Join-Path $_.Dest $_.Probe)) })
if ($missing.Count -eq 0) { Write-Host "Tools already in $Target" -ForegroundColor Green; return }

Write-Host "To download into ${Target}: $(($missing | ForEach-Object { $_.Name }) -join ', ')"
Write-Host 'The Android tools are covered by the Android SDK licence: https://developer.android.com/studio/terms'
if (-not $Accept) {
    $a = Read-Host 'Accept the licence and download? (y/N)'
    if ("$a".Trim().ToLower() -notin @('y', 'yes', 's', 'si')) { Write-Host 'Cancelled: nothing downloaded.'; return }
}

New-Item -ItemType Directory -Force $Cache | Out-Null
foreach ($i in $missing) {
    if ($i.Name -eq 'JDK 17') {
        $api = 'https://api.adoptium.net/v3/assets/latest/17/hotspot?architecture=x64&image_type=jdk&os=windows&vendor=eclipse'
        $pkg = @(Invoke-RestMethod $api)[0].binary.package
        $i.Url = $pkg.link; $i.Hash = $pkg.checksum
    }
    $zip = Join-Path $Cache ([uri]::UnescapeDataString(($i.Url -split '/')[-1]))
    if (-not (Test-Path $zip)) {
        Write-Host "== $($i.Name)" -ForegroundColor Cyan
        Invoke-WebRequest -UseBasicParsing $i.Url -OutFile "$zip.part" -ErrorAction Stop
        Move-Item -Force "$zip.part" $zip
    }
    if ((Get-FileHash $zip -Algorithm $i.Algo).Hash -ne $i.Hash) {
        Remove-Item $zip
        throw "Checksum mismatch for $($i.Name): file discarded. Run the script again."
    }
    Expand-Tool $zip $i.Dest $i.Only
    if (-not (Test-Path (Join-Path $i.Dest $i.Probe))) { throw "$($i.Name): $($i.Probe) not found after unpacking" }
    Write-Host "OK $($i.Name)" -ForegroundColor Green
}
Write-Host "Done. You can delete $Cache to save space." -ForegroundColor Green
