# Optional apps offered by install.ps1. Always fetched from the project's own release page, never bundled here.
# Dot-source after common.ps1.
$OptionalApps = [ordered]@{
    # the beta is what the SmartTube project recommends; it is published as a GitHub pre-release
    smarttube = @{ Label = 'SmartTube beta'; Packages = @('org.smarttube.beta', 'org.smarttube.stable'); Repo = 'yuliskov/SmartTube'; Beta = $true
                   Asset = '^SmartTube_beta_.*_{abi}\.apk$'; Site = 'https://github.com/yuliskov/SmartTube' }
    moonlight = @{ Label = 'Moonlight'; Packages = @('com.limelight'); Repo = 'moonlight-stream/moonlight-android'
                   Asset = '^app-nonRoot-release\.apk$'; Site = 'https://moonlight-stream.org' }
    stremio   = @{ Label = 'Stremio'; Packages = @('com.stremio.one'); Repo = ''; Asset = ''; Site = 'https://www.stremio.com/downloads' }
    airplay   = @{ Label = 'AirPlay receiver'; Packages = @('io.github.jqssun.airplay'); Repo = 'jqssun/android-airplay-server'
                   Asset = '^app-release\.apk$'; Site = 'https://github.com/jqssun/android-airplay-server' }
}

# Returns @{ Url; Sha256; Version; File } of the current release. Sha256 is empty when the vendor publishes none (Stremio).
function Resolve-OptionalApp([string]$Key, [string]$Abi) {
    $app = $OptionalApps[$Key]
    if ($app.Repo) {
        $re = $app.Asset -replace '\{abi\}', [regex]::Escape($Abi)
        $api = "https://api.github.com/repos/$($app.Repo)/releases"
        $ua = @{ 'User-Agent' = 'firetv-installer' }
        if ($app.Beta) {
            $all = Invoke-RestMethod "${api}?per_page=20" -Headers $ua -ErrorAction Stop
            $rel = $all | Where-Object { $_.prerelease -and ($_.assets | Where-Object { $_.name -match $re }) } |
                Sort-Object { [datetime]$_.published_at } | Select-Object -Last 1
            if (-not $rel) { throw "$($app.Label): no beta release found for $Abi" }
        } else { $rel = Invoke-RestMethod "$api/latest" -Headers $ua -ErrorAction Stop }
        $a = $rel.assets | Where-Object { $_.name -match $re } | Select-Object -First 1
        if (-not $a) { throw "$($app.Label): no file for $Abi in release $($rel.tag_name)" }
        return @{ Url = $a.browser_download_url; Sha256 = ("$($a.digest)" -replace '^sha256:', ''); Version = $rel.tag_name; File = $a.name }
    }
    $html = (Invoke-WebRequest -UseBasicParsing $app.Site -ErrorAction Stop).Content
    $links = [regex]::Matches($html, 'https://dl\.strem\.io/android/v([\d.]+)-androidTV/[^"\s<>]+?-' + [regex]::Escape($Abi) + '\.apk')
    if ($links.Count -eq 0) { throw "$($app.Label): download link not found on $($app.Site)" }
    $m = $links | Sort-Object { [version]$_.Groups[1].Value } | Select-Object -Last 1
    return @{ Url = $m.Value; Sha256 = ''; Version = $m.Groups[1].Value; File = ($m.Value -split '/')[-1] }
}

# Downloads, checks and installs one app. Returns $true when the package is on the stick at the end.
function Install-OptionalApp([string]$Key, [string]$Abi) {
    $app = $OptionalApps[$Key]
    $here = Get-PackageSet '-3'
    foreach ($p in $app.Packages) { if ($here.ContainsKey($p)) { Write-Host "  $($app.Label): already installed ($p)"; return $true } }
    try {
        $r = Resolve-OptionalApp $Key $Abi
        $dir = "$Root\apps\download"
        New-Item -ItemType Directory -Force $dir | Out-Null
        $file = Join-Path $dir $r.File
        Write-Host "  $($app.Label) $($r.Version): $($r.Url)"
        $ProgressPreference = 'SilentlyContinue'
        Invoke-WebRequest -UseBasicParsing $r.Url -OutFile $file -ErrorAction Stop
        $hash = (Get-FileHash $file -Algorithm SHA256).Hash
        if ($r.Sha256) {
            if ($hash -ne $r.Sha256) { Remove-Item $file; throw 'checksum mismatch, file discarded' }
            Write-Host '    SHA-256 matches the release page' -ForegroundColor Green
        } else { Write-Host "    the vendor publishes no checksum; SHA-256 of this file: $hash" -ForegroundColor Yellow }
        Adb-Raw install -r $file | Select-Object -Last 1 | Out-Host
        Remove-Item $file
    } catch { Write-Host "  $($app.Label): not installed: $($_.Exception.Message)" -ForegroundColor Red; return $false }
    $here = Get-PackageSet '-3'
    return [bool]($app.Packages | Where-Object { $here.ContainsKey($_) })
}

# The official YouTube app, removed when the user chooses to replace it with SmartTube. Undo: install it again from the Appstore.
$YouTube = 'com.amazon.firetv.youtube'
function Remove-YouTube {
    if (-not (Get-PackageSet '').ContainsKey($YouTube)) { return $true }
    Adb-Shell "pm uninstall --user 0 $YouTube" | Out-Null
    if ((Get-PackageSet '').ContainsKey($YouTube)) { Adb-Shell "pm disable-user --user 0 $YouTube" | Out-Null }
    return (-not (Get-PackageSet '').ContainsKey($YouTube)) -or (Get-PackageSet '-d').ContainsKey($YouTube)
}
