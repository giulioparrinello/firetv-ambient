# AGENTS.md

For AI coding agents working in this repository. People should start from [README.md](README.md).

## What this is

PowerShell 5.1 tools that debloat a Fire TV Stick over ADB, plus "Ambient", a home launcher in plain Java (no Gradle).
Reference device: Fire TV Stick 3rd gen (`AFTSSS`), Fire OS 7.7.1.8, API 28, 1 GB RAM. Host: Windows.

## Task: set up a stick from scratch

Follow the steps in order. Talk to the user in their language. Never guess an answer: ask.

**1. Prepare the TV.** Ask the user to:
- turn on ADB: *Settings > My Fire TV > About*, click the device name 7 times, then *Developer options > ADB debugging: ON*;
- tell you the address (*About > Network*) and reserve it in the router;
- stay near the TV: the first connection needs an OK on screen.

**2. Get the tools.** Check first: `scripts\common.ps1` looks in `$env:FIRETV_TOOLS`, `tools\`, then `Desktop\FireTV-tools`.
If they are missing, tell the user the size (about 330 MB), the sources (Google, Adoptium) and that `-Accept` accepts the
[Android SDK licence](https://developer.android.com/studio/terms) for them. After a yes:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\setup-tools.ps1 -Accept
```

**3. Ask what they want**, then write `answers.local.json` (git-ignored) from `answers.example.json`. Every key is required.

| Key | Ask |
|---|---|
| `language` | `en` or `it`, for the launcher |
| `device` | The stick's address |
| `weather`, `city` | Forecast? Which city? Add the country code: `"Paris, FR"` |
| `word`, `wordLanguage` | Word of the day? `en` or `it` |
| `dimLevel` | Dimmer screen while the sleep timer runs: 0 off, 1 low, 2 medium, 3 high |
| `apps.smarttube` | Replace the YouTube app with SmartTube beta? `true` installs SmartTube and **uninstalls YouTube**: say so |
| `apps.stremio`, `apps.airplay`, `apps.moonlight` | Stremio, AirPlay receiver, Moonlight: yes or no for each |
| `debloat` | Turn off Amazon's telemetry, ads and unused services? |
| `keep.*` | Prime Video, Alexa, casting, profiles, Live TV: which ones do they use? |
| `blockUpdates` | Hold back system updates? Say both sides: updates undo the debloat, no updates means no security patches |
| `nextDnsId` | Optional NextDNS profile ID. `""` for none |
| `spotifyClientId` | Optional, needs Spotify Premium. From their own Spotify app, a separate one if they have other projects ([setup](docs/launcher.md#connect-spotify)). `""` for none |
| `reboot` | `true`, unless they object |

Tell them about privacy too: we collect no data, and most of Amazon's telemetry is turned off, not all of it ([details](README.md#privacy)).

**4. Dry run.** It reads the stick and changes nothing:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File install.ps1 -Answers answers.local.json -DryRun
```

Check the model, the city, the app versions and the packages marked `TO DO`. Show the user a short summary and **wait for their yes**.

**5. Install.** Same command without `-DryRun`. It takes 5 to 10 minutes with the reboot: run it in the background.
If `spotifyClientId` is set, a browser opens and the user logs in themselves.

**6. Check.** The installer ends with `scripts\verify.ps1`, which exits with the number of problems. Report failures as they are.
Then ask the user to try with the real remote: Home key, volume, voice search, one app.

If the stick doesn't answer after the reboot, its address probably changed: ask the user to read it again on the TV.

## Safety rules

- Run a dry run before any `-Apply`. Never disable a package that `packages.csv` marks `keep`, or that is not listed there.
- `exp` packages: one at a time, reboot, check, only if the user asks.
- Wait 20 seconds after `pm` or `appops` changes before a reboot, or they are lost. `Invoke-SafeReboot` does it.
- On anything but API 28 the installer skips the debloat. Don't work around that.
- Don't update, reset or reboot a stick someone is watching without asking.
- To undo: `install.ps1 -Remove`, `scripts\restore.ps1` ([guide](docs/debloat.md#when-something-goes-wrong)).

## Secrets and personal data

Never commit or print keystores, tokens, NextDNS IDs, `answers.local.json`, `profiles/local.psd1`, or anything in `backups/`, `logs/`, `apps/`.
Before each commit check `git diff --cached` for addresses, names, IDs and cities of real people. Never ship a Spotify client ID.

## Working on the code

- Build: `launcher\build.ps1`, output `launcher\build\ambient.apk`. Install a development build with `adb install -r`, then
  `am start -n dev.ambient.launcher/.HomeActivity` (installing kills the running launcher).
- No APIs above 28 without a guard. No third-party libraries. No new network hosts without updating the privacy tables.
- UI text: `L.t("English text")`, with the Italian in the map in `L.java`. Installer text: `T 'English' 'Italian'`.
- Words: one JSON object per line in `launcher/assets/words.json` (Italian) and `words_en.json`.
- Settings reach the launcher through `ConfigReceiver` ([list](docs/launcher.md#settings-over-adb)).
- PowerShell must run on 5.1. Files with accents need UTF-8 **with BOM**.
- `adb shell input keyevent` skips the accessibility service: Home key and shortcuts need the real remote.
- Activities with `exported="false"` cannot be opened with `am start`: navigate with key events.
- `sleep_seconds 90` tests the sleep timer, and really puts the stick in standby.

There is no test suite. Before committing: build, check that every `.ps1` parses, do a dry run, and look at the screen
(`adb exec-out screencap -p`) after UI changes.

## Commits

English, imperative mood, subject under 72 characters, one topic each. No `Co-Authored-By` or other AI attribution lines.
