<#
.SYNOPSIS
  Sets up a Fire TV Stick from scratch: optional apps, debloat, Ambient launcher, settings. Reversible.
.DESCRIPTION
  1. asks the language, then what you want (or reads the answers from a file)
  2. shows a summary and asks before changing anything
  3. snapshot -> optional apps -> debloat -> Ambient -> permissions -> your choices -> reboot -> check

  Privacy: this project has no servers and no telemetry. Section "Privacy" of README.md lists every connection.
.EXAMPLE
  .\install.ps1                                   # guided, English or Italian
  .\install.ps1 -Answers answers.local.json -DryRun   # reads the stick and shows the plan, changes nothing
  .\install.ps1 -Answers answers.local.json       # unattended: for scripts and AI agents (see AGENTS.md)
  .\install.ps1 -Device 192.168.1.50 -Remove      # uninstalls Ambient; scripts\restore.ps1 undoes the debloat
#>
param(
    [string]$Device = '',
    [string]$Answers = '',
    [switch]$DryRun,
    [switch]$Remove,
    [string]$Apk = "$PSScriptRoot\launcher\build\ambient.apk"
)
. "$PSScriptRoot\scripts\common.ps1"
. "$PSScriptRoot\scripts\optional-apps.ps1"

$Pkg = 'dev.ambient.launcher'
$Svc = "$Pkg/$Pkg.GuardService"
$Listener = "$Pkg/$Pkg.NowPlayingListener"
$Inv = [Globalization.CultureInfo]::InvariantCulture
$script:Lang = 'en'

function T([string]$En, [string]$It) { if ($script:Lang -eq 'it') { $It } else { $En } }
function Title([string]$s) { Write-Host ''; Write-Host $s -ForegroundColor Cyan }

function Ask([string]$Question, [string]$Default = '') {
    $suffix = if ($Default) { " [$Default]" } else { '' }
    $a = Read-Host "$Question$suffix"
    if ([string]::IsNullOrWhiteSpace($a)) { return $Default }
    return $a.Trim()
}

function Ask-YesNo([string]$Question, [bool]$Default) {
    $d = if ($Default) { T 'Y/n' 'S/n' } else { T 'y/N' 's/N' }
    while ($true) {
        $a = (Ask "$Question ($d)").ToLower()
        if (-not $a) { return $Default }
        if ($a -in @('y', 'yes', 's', 'si', 'sì')) { return $true }
        if ($a -in @('n', 'no')) { return $false }
    }
}

# "Rome", or "Paris, US" to pick the country. Returns the matches, best first.
function Find-City([string]$Text) {
    $name, $country = $Text -split ',', 2
    $q = [uri]::EscapeDataString($name.Trim())
    $r = Invoke-RestMethod "https://geocoding-api.open-meteo.com/v1/search?name=$q&count=10&language=$($script:Lang)&format=json" -ErrorAction Stop
    $hits = @($r.results | Where-Object { $_ })
    if ($country) { $hits = @($hits | Where-Object { $_.country_code -eq $country.Trim() }) }
    return $hits
}

# ---------- uninstall ----------
if ($Remove) {
    if (-not $Device) { $Device = Ask 'Address of the Fire TV' }
    Connect-Device $Device
    $rest = @((Get-Setting secure enabled_accessibility_services) -split ':' | Where-Object { $_ -and $_ -ne $Svc })
    if ($rest.Count -eq 0) {
        Adb-Shell 'settings delete secure enabled_accessibility_services' | Out-Null
        Adb-Shell 'settings put secure accessibility_enabled 0' | Out-Null
    } else { Adb-Shell "settings put secure enabled_accessibility_services $($rest -join ':')" | Out-Null }
    $rest = @((Get-Setting global alarm_manager_constants) -split ',' | Where-Object { $_ -and $_ -notmatch '^min_futurity=' })
    if ($rest.Count -eq 0) { Adb-Shell 'settings delete global alarm_manager_constants' | Out-Null }
    else { Adb-Shell "settings put global alarm_manager_constants $($rest -join ',')" | Out-Null }
    Adb-Shell "dumpsys deviceidle whitelist -$Pkg" | Out-Null
    Adb-Shell "cmd notification disallow_listener $Listener" | Out-Null
    Adb-Raw uninstall $Pkg | Out-Host
    Adb-Shell 'am start -n com.amazon.tv.launcher/.ui.HomeActivity_vNext' | Out-Null
    Write-Host 'Ambient removed, the Amazon home is back. The debloat stays: undo it with scripts\restore.ps1.' -ForegroundColor Green
    return
}

# ---------- answers ----------
$c = @{}
if ($Answers) {
    $j = Get-Content $Answers -Raw -Encoding UTF8 -ErrorAction Stop | ConvertFrom-Json
    # every key must be there: a missing answer is an error, never a silent default
    $need = 'language', 'device', 'weather', 'city', 'word', 'wordLanguage', 'dimLevel', 'apps', 'debloat', 'keep', 'blockUpdates', 'nextDnsId', 'spotifyClientId', 'reboot'
    $have = @($j.PSObject.Properties.Name)
    $miss = @($need | Where-Object { $have -notcontains $_ })
    foreach ($k in $OptionalApps.Keys) { if ($j.apps -and @($j.apps.PSObject.Properties.Name) -notcontains $k) { $miss += "apps.$k" } }
    foreach ($k in 'alexa', 'cast', 'profiles', 'primeVideo', 'liveTv') { if ($j.keep -and @($j.keep.PSObject.Properties.Name) -notcontains $k) { $miss += "keep.$k" } }
    if ($miss.Count) { throw "Missing in ${Answers}: $($miss -join ', '). See answers.example.json" }
    foreach ($p in $j.PSObject.Properties) { $c[$p.Name] = $p.Value }
    $bools = @('weather', 'word', 'debloat', 'blockUpdates', 'reboot' | ForEach-Object { @{ n = $_; v = $c[$_] } }) +
             @($j.apps.PSObject.Properties + $j.keep.PSObject.Properties | ForEach-Object { @{ n = $_.Name; v = $_.Value } })
    foreach ($b in $bools) { if ($b.v -isnot [bool]) { throw "$($b.n) must be true or false" } }
    $script:Lang = "$($c.language)"
    if ($Device) { $c.device = $Device }
} else {
    $l = (Ask 'Language / Lingua: en, it' 'en').ToLower()
    $script:Lang = if ($l.StartsWith('it')) { 'it' } else { 'en' }
    $c.language = $script:Lang

    Title 'PRIVACY'
    Write-Host (T @'
We collect no data: this project has no servers and sends nobody anything about you, your apps or what you watch.
Ambient, on the stick, connects only to:
  - api.open-meteo.com            weather, if you turn it on (sends the city's coordinates)
  - api/accounts.spotify.com and Spotify's image servers (cover art), only if you connect Spotify
This installer, on the PC, connects to geocoding-api.open-meteo.com (city search), to the release pages of
the apps you choose, and to Google and Adoptium if the build tools are missing.
The debloat turns off most of Amazon's telemetry and ads: 16 of 23 packages on the reference stick. The other 7 are
protected by Fire OS: they are kept out of the background, but not fully blocked.
Apps you install (YouTube, Stremio, Spotify...) follow their own privacy rules.
'@ @'
Non raccogliamo alcun dato: il progetto non ha server e non manda a nessuno informazioni su di te, sulle tue app o su cosa guardi.
Ambient, sulla stick, si collega solo a:
  - api.open-meteo.com            meteo, se lo attivi (manda le coordinate della città)
  - api/accounts.spotify.com e i server immagini di Spotify (copertine), solo se colleghi Spotify
Questo installer, sul PC, si collega a geocoding-api.open-meteo.com (ricerca della città), alle pagine di
rilascio delle app che scegli, e a Google e Adoptium se mancano gli strumenti di compilazione.
Il debloat spegne la maggior parte della telemetria e della pubblicità di Amazon: 16 pacchetti su 23 sulla stick di
riferimento. Gli altri 7 sono protetti da Fire OS: vengono tenuti fuori dal background, ma non bloccati del tutto.
Le app che installi (YouTube, Stremio, Spotify...) seguono le loro regole sulla privacy.
'@)

    Title (T 'FIRE TV' 'FIRE TV')
    Write-Host (T 'On the TV: Settings > My Fire TV > About: click the device name 7 times. Then Developer options > ADB debugging: ON.' `
                  'Sulla TV: Impostazioni > La mia Fire TV > Informazioni: clicca 7 volte sul nome del dispositivo. Poi Opzioni sviluppatore > Debug ADB: ON.')
    Write-Host (T 'The address is in About > Network. Reserve it in your router, or it may change.' `
                  'L''indirizzo è in Informazioni > Rete. Prenotalo nel router, altrimenti può cambiare.')
    $c.device = $Device
    while (-not $c.device) { $c.device = Ask (T 'Address of the Fire TV (e.g. 192.168.1.50)' 'Indirizzo della Fire TV (es. 192.168.1.50)') }

    Title (T 'HOME SCREEN' 'SCHERMATA HOME')
    $c.weather = Ask-YesNo (T 'Weather?' 'Meteo?') $true
    $c.city = ''
    while ($c.weather -and -not $c.city) {
        $c.city = Ask (T 'City for the forecast' 'Città per le previsioni')
        if (-not $c.city) { continue }
        try { $hits = @(Find-City $c.city) } catch { Write-Host (T 'City search not reachable: weather off.' 'Ricerca città non raggiungibile: meteo spento.') -ForegroundColor Yellow; $c.weather = $false; break }
        if ($hits.Count -eq 0) { Write-Host (T 'Not found, try again.' 'Non trovata, riprova.') -ForegroundColor Yellow; $c.city = ''; continue }
        $n = 1
        if ($hits.Count -gt 1) {
            for ($i = 0; $i -lt $hits.Count; $i++) { Write-Host "  $($i + 1)) $($hits[$i].name), $($hits[$i].admin1), $($hits[$i].country)" }
            $n = [int]('0' + ((Ask (T 'Which one? (0 = search again)' 'Quale? (0 = cerca di nuovo)') '1') -replace '\D', ''))
        }
        if ($n -lt 1 -or $n -gt $hits.Count) { $c.city = ''; continue }
        $script:Place = $hits[$n - 1]
    }
    $c.word = Ask-YesNo (T 'Word of the day?' 'Parola del giorno?') $true
    $c.wordLanguage = $c.language
    if ($c.word) { $c.wordLanguage = (Ask (T 'Language of the word of the day: en, it' 'Lingua della parola del giorno: en, it') $c.language).ToLower() }
    $c.dimLevel = [int]('0' + ((Ask (T 'Dimmer, warmer screen while the sleep timer runs: 0 off, 1 low, 2 medium, 3 high' `
                                       'Schermo più tenue e caldo con il timer di spegnimento: 0 no, 1 leggero, 2 medio, 3 forte') '2') -replace '\D', ''))

    Title (T 'OPTIONAL APPS (from their official release pages)' 'APP FACOLTATIVE (dalle loro pagine ufficiali)')
    $c.apps = @{}
    $c.apps.smarttube = Ask-YesNo (T 'Replace the YouTube app with SmartTube beta? (unofficial YouTube client without ads; the YouTube app gets uninstalled)' `
                                      'Sostituire l''app YouTube con SmartTube beta? (client non ufficiale senza pubblicità; l''app YouTube viene disinstallata)') $false
    $c.apps.stremio = Ask-YesNo (T 'Stremio (media centre)?' 'Stremio (media center)?') $false
    $c.apps.airplay = Ask-YesNo (T 'AirPlay receiver (mirror an iPhone or Mac)?' 'Ricevitore AirPlay (schermo di iPhone o Mac sulla TV)?') $false
    $c.apps.moonlight = Ask-YesNo (T 'Moonlight (stream games from your PC)?' 'Moonlight (giochi in streaming dal PC)?') $false

    Title 'DEBLOAT'
    Write-Host (T 'Turns off Amazon telemetry, ads and services you do not use. Everything can be turned back on.' `
                  'Spegne telemetria, pubblicità e servizi Amazon che non usi. Si può riattivare tutto.')
    $c.debloat = Ask-YesNo (T 'Apply the debloat?' 'Applicare il debloat?') $true
    $c.keep = @{ alexa = $true; cast = $true; profiles = $true; primeVideo = $true; liveTv = $true }
    $c.blockUpdates = $false; $c.nextDnsId = ''
    if ($c.debloat) {
        $c.keep.primeVideo = Ask-YesNo (T 'Keep Prime Video?' 'Tenere Prime Video?') $true
        $c.keep.alexa = Ask-YesNo (T 'Keep Alexa and voice search? (without it, some sticks show a "can''t detect your remote" warning)' 'Tenere Alexa e la ricerca vocale? (senza, alcune stick avvisano che non trovano il telecomando)') $true
        $c.keep.cast = Ask-YesNo (T 'Keep casting from a phone and the Fire TV phone app?' 'Tenere la trasmissione dal telefono e l''app Fire TV?') $true
        $c.keep.profiles = Ask-YesNo (T 'Keep the profile picker?' 'Tenere la scelta del profilo?') $true
        $c.keep.liveTv = Ask-YesNo (T 'Keep Live TV (channel guide)?' 'Tenere Live TV (guida canali)?') $false
        $c.blockUpdates = Ask-YesNo (T 'Hold back system updates? (an update undoes the debloat, but no updates means no security patches)' `
                                       'Frenare gli aggiornamenti di sistema? (un aggiornamento annulla il debloat, ma senza non arrivano le patch di sicurezza)') $true
        $c.nextDnsId = Ask (T 'NextDNS profile ID, to block ads and updates by name too (empty = none)' `
                              'ID del profilo NextDNS, per bloccare pubblicità e aggiornamenti anche via DNS (vuoto = nessuno)')
    }

    Title 'SPOTIFY'
    $c.spotifyClientId = Ask (T 'Client ID of your own Spotify app, for the player on the home (needs Premium, see docs/launcher.md; empty = skip)' `
                                'Client ID della tua app Spotify, per il player nella home (serve Premium, vedi docs/launcher.md; vuoto = salta)')
    $c.reboot = $true
}

# ---------- checks ----------
if ($c.language -notin @('en', 'it')) { throw 'language must be en or it' }
if ($c.word -and $c.wordLanguage -notin @('en', 'it')) { throw 'wordLanguage must be en or it' }
if ([int]$c.dimLevel -lt 0 -or [int]$c.dimLevel -gt 3) { throw 'dimLevel must be 0, 1, 2 or 3' }
if ("$($c.device)" -notmatch '^[\w.-]+(:\d+)?$') { throw "device is not an address: '$($c.device)'" }
if ($c.nextDnsId -and "$($c.nextDnsId)" -notmatch '^[A-Za-z0-9-]+$') { throw 'nextDnsId: only the ID, e.g. abc123' }
if ($c.spotifyClientId -and "$($c.spotifyClientId)" -notmatch '^[0-9a-f]{32}$') { throw 'spotifyClientId must be 32 hexadecimal characters' }
if ($c.weather -and -not $script:Place) {
    $script:Place = @(Find-City "$($c.city)")[0]
    if (-not $script:Place) { throw "City not found: $($c.city)" }
}

$keep = @('push')   # device messaging: suspected of boot loops when disabled, so it always stays
if ($c.keep.alexa) { $keep += 'alexa' }
if ($c.keep.cast) { $keep += 'cast' }
if ($c.keep.profiles) { $keep += 'profiles' }
if ($c.keep.primeVideo) { $keep += 'prime-video' }
if ($c.keep.liveTv) { $keep += 'livetv' }
if (-not $c.blockUpdates) { $keep += 'ota' }
$wanted = @($OptionalApps.Keys | Where-Object { $c.apps.$_ })
$yes = T 'yes' 'sì'; $no = 'no'

Title (T 'SUMMARY' 'RIEPILOGO')
Write-Host "  Fire TV:    $($c.device)"
Write-Host "  $(T 'Language:  ' 'Lingua:    ') $($c.language)"
Write-Host "  $(T 'Weather:   ' 'Meteo:     ') $(if ($c.weather) { "$($script:Place.name), $($script:Place.country)" } else { $no })"
Write-Host "  $(T 'Word:      ' 'Parola:    ') $(if ($c.word) { $c.wordLanguage } else { $no })"
Write-Host "  $(T 'Dim light: ' 'Luce tenue:') $($c.dimLevel)"
Write-Host "  App:        $(if ($wanted) { ($wanted | ForEach-Object { $OptionalApps[$_].Label }) -join ', ' } else { $no })"
Write-Host "  Debloat:    $(if ($c.debloat) { "$yes, $(T 'keeping' 'tenendo'): $($keep -join ', ')" } else { $no })"
Write-Host "  NextDNS:    $(if ($c.nextDnsId) { $yes } else { $no })"
Write-Host "  Spotify:    $(if ($c.spotifyClientId) { $yes } else { $no })"

# ---------- tools and APK ----------
try { $script:Adb = Find-Adb } catch {
    if ($DryRun -or $Answers) { throw }   # never stop at a question in unattended mode
    & "$PSScriptRoot\scripts\setup-tools.ps1"
    $script:Adb = Find-Adb
}
if (-not $DryRun -and -not (Test-Path $Apk)) {
    Title (T 'Building Ambient' 'Compilo Ambient')
    if (-not (Test-Path "$(Get-ToolsDir)\sdk\jdk\bin\javac.exe")) {
        if ($Answers) { throw 'Build tools missing: run scripts\setup-tools.ps1 first' }
        & "$PSScriptRoot\scripts\setup-tools.ps1"
    }
    & "$PSScriptRoot\launcher\build.ps1"
    if (-not (Test-Path $Apk)) { throw 'Ambient was not built: see the errors above' }
}

# ---------- the stick ----------
Title (T 'Connecting' 'Collegamento')
Connect-Device $c.device
$api = [int]"0$(Adb-Shell 'getprop ro.build.version.sdk')"
$abis = (Adb-Shell 'getprop ro.product.cpu.abilist') -split ','
$abi = @($abis | Where-Object { $_ -in @('arm64-v8a', 'armeabi-v7a') })[0]
if ($api -ne 28) {
    Write-Host (T "This is Android API $api, not Fire OS 7 (API 28): the package list was only tested there, so the debloat is skipped." `
                  "Questo è Android API $api, non Fire OS 7 (API 28): la lista dei pacchetti è provata solo lì, quindi il debloat viene saltato.") -ForegroundColor Yellow
    $c.debloat = $false
}

$local = "$PSScriptRoot\profiles\local.psd1"
$planned = if ($DryRun) { Join-Path ([IO.Path]::GetTempPath()) 'firetv-dryrun.psd1' } else { $local }
if ($c.debloat) {
    if (-not $DryRun -and (Test-Path $local)) { Copy-Item $local "$local.bak" -Force }
    @"
# Written by install.ps1 on $(Get-Date -Format 'yyyy-MM-dd'). Git-ignored. See default.psd1 for the meaning.
@{
    Name           = 'local'
    Levels         = @('safe', 'balanced', 'max')
    KeepAreas      = @($(($keep | ForEach-Object { "'$_'" }) -join ', '))
    KeepPackages   = @()
    ExtraPackages  = @()
    Method         = 'disable'
    PrivateDns     = '$(if ($c.nextDnsId) { "$($c.nextDnsId).dns.nextdns.io" })'
    SettingsLevels = @('safe', 'balanced')
}
"@ | Out-File -Encoding utf8 $planned
}

if ($DryRun) {
    if ($wanted) { Title (T 'Apps' 'App') }
    $here = Get-PackageSet '-3'
    foreach ($k in $wanted) {
        $there = $OptionalApps[$k].Packages | Where-Object { $here.ContainsKey($_) } | Select-Object -First 1
        try { $r = Resolve-OptionalApp $k $abi; Write-Host "  $($OptionalApps[$k].Label) $($r.Version)$(if ($there) { " ($(T 'already installed, would be skipped' 'già installata, verrebbe saltata'))" })`n    $($r.Url)" }
        catch { Write-Host "  $($OptionalApps[$k].Label): $($_.Exception.Message)" -ForegroundColor Red }
    }
    if ($c.apps.smarttube -and (Get-PackageSet '').ContainsKey($YouTube)) { Write-Host (T '  The YouTube app would be uninstalled' '  L''app YouTube verrebbe disinstallata') }
    if ($c.debloat) { Title 'Debloat'; & "$PSScriptRoot\scripts\apply-debloat.ps1" -Device $c.device -ProfileFile $planned; Remove-Item $planned }
    Title (T 'DRY RUN: nothing was changed on the stick.' 'PROVA: sulla stick non è cambiato nulla.')
    return
}
if (-not $Answers -and -not (Ask-YesNo (T 'Go ahead?' 'Procedo?') $true)) { Write-Host (T 'Cancelled.' 'Annullato.'); return }

# ---------- optional apps (before the debloat, so the Appstore pieces are untouched) ----------
if ($wanted) {
    Title (T 'Apps' 'App')
    foreach ($k in $wanted) { Install-OptionalApp $k $abi | Out-Null }
}

# ---------- debloat ----------
if ($c.debloat) {
    Title 'Debloat'
    & "$PSScriptRoot\scripts\apply-debloat.ps1" -Device $c.device -Apply
}

# ---------- Ambient ----------
Title 'Ambient'
$out = (Adb-Raw install -r $Apk) -join "`n"
Write-Host $out
if ($out -notmatch 'Success') {
    if ($out -match 'UPDATE_INCOMPATIBLE') { Write-Host (T 'An Ambient signed with another key is installed: run install.ps1 -Remove first.' 'C''è già un Ambient firmato con un''altra chiave: esegui prima install.ps1 -Remove.') -ForegroundColor Red }
    throw 'Ambient was not installed'
}
# the activity service dump needs DUMP plus the usage-stats permission and its app-op
Adb-Shell "pm grant $Pkg android.permission.DUMP; pm grant $Pkg android.permission.PACKAGE_USAGE_STATS; appops set $Pkg GET_USAGE_STATS allow" | Out-Host
Adb-Shell "dumpsys deviceidle whitelist +$Pkg" | Out-Null
$alarm = Get-Setting global alarm_manager_constants
if ($alarm -notmatch 'min_futurity=') { Adb-Shell "settings put global alarm_manager_constants $(if ($alarm) { "$alarm," })min_futurity=0" | Out-Null }
$acc = Get-Setting secure enabled_accessibility_services
if (($acc -split ':') -notcontains $Svc) { Adb-Shell "settings put secure enabled_accessibility_services $(if ($acc) { "${acc}:" })$Svc" | Out-Null }
Adb-Shell 'settings put secure accessibility_enabled 1' | Out-Null
Adb-Shell "cmd notification allow_listener $Listener" | Out-Null

# large cards at the top: the apps that are really there
$here = Get-PackageSet '-3'
$pins = @('org.smarttube.beta', 'org.smarttube.stable', 'com.limelight', 'com.spotify.tv.android', 'com.stremio.one' | Where-Object { $here.ContainsKey($_) })
$x = "--es lang $($c.language) --es mod_weather $([int][bool]$c.weather) --es mod_words $([int][bool]$c.word) --es sleep_dim $([int]$c.dimLevel)"
if ($c.word) { $x += " --es words_lang $($c.wordLanguage)" }
if ($pins) { $x += " --es pinned $($pins -join ',')" }
if ($c.weather) {
    $name = $script:Place.name -replace "[^\p{L}\p{M}\p{N} .-]", ' '
    $x += " --es city '$name' --es lat $(([double]$script:Place.latitude).ToString($Inv)) --es lon $(([double]$script:Place.longitude).ToString($Inv))"
}
Adb-Shell 'input keyevent KEYCODE_WAKEUP' | Out-Null
Adb-Shell "am start -n $Pkg/.HomeActivity" | Out-Null
Start-Sleep 3
$out = Adb-Shell "am broadcast -a dev.ambient.CONFIG -n $Pkg/.ConfigReceiver $x"
if ($out -notmatch 'data="ok"') { Write-Host "$(T 'Ambient did not take the settings' 'Ambient non ha preso le impostazioni'): $out" -ForegroundColor Red }

# only now: Ambient has just saved YouTube's banner to show it on SmartTube's card
if ($c.apps.smarttube) {
    if ($OptionalApps.smarttube.Packages | Where-Object { $here.ContainsKey($_) }) {
        Start-Sleep 3
        if (Remove-YouTube) { Write-Host (T 'YouTube replaced with SmartTube.' 'YouTube sostituito con SmartTube.') -ForegroundColor Green }
        else { Write-Host (T 'The YouTube app could not be removed: uninstall it from the TV.' 'Non riesco a togliere l''app YouTube: disinstallala dalla TV.') -ForegroundColor Yellow }
    } else { Write-Host (T 'SmartTube is not installed, so the YouTube app stays.' 'SmartTube non è installato, quindi l''app YouTube resta.') -ForegroundColor Yellow }
}

if ($c.spotifyClientId) {
    Title 'Spotify'
    $py = Get-Command python -ErrorAction SilentlyContinue
    if ($py) { & $py.Source "$PSScriptRoot\launcher\spotify-login.py" --adb $script:Adb --device $script:Serial --client-id $c.spotifyClientId }
    else { Write-Host (T 'Python 3 not found: install it, then run launcher\spotify-login.py' 'Python 3 non trovato: installalo, poi esegui launcher\spotify-login.py') -ForegroundColor Yellow }
}

# ---------- reboot and check ----------
if ($c.reboot) { Title (T 'Reboot (about 2 minutes)' 'Riavvio (circa 2 minuti)'); Invoke-SafeReboot }
Title (T 'Final check' 'Controllo finale')
& "$PSScriptRoot\scripts\verify.ps1" -Device $script:Serial -SkipDebloat:(-not $c.debloat)
Write-Host (T 'Now try the remote: Home key, volume, voice search.' 'Ora prova il telecomando: tasto Home, volume, ricerca vocale.')
