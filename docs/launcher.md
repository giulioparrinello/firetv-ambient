# Ambient

A home screen for Fire TV in plain Java: about 200 KB, no libraries. Tested on Fire OS 7.7.1.8 (API 28).

## What it does

- **Home**: animated background that takes the colour of the selected app, clock and date, weather, word of the day, featured apps,
  then all your apps sorted by use. Weather and word of the day can be turned off.
- **Now playing**: a banner with cover art and controls. OK opens a mini player.
- **Weather**: the icon turns to rain when it is raining or likely in the next 3 hours. OK on the clock card opens the full forecast.
- **Word of the day**: one a day, English or Italian. OK opens meaning, origin and example, left/right moves through the days.
- **Sleep timer** (moon button): 15 minutes to 4 hours. While it runs the whole screen gets dimmer and warmer, over any app,
  and a bit more in the last half hour. One minute before the end a notice appears: any key adds 30 minutes. At the end it pauses what is playing
  and puts the stick in standby. The dimming acts on the picture, not on the TV's backlight.
- **Status panel** (menu key, or hold Home): memory, processes, network. *Free memory* closes cached background apps only:
  a real force stop is reserved to the system.
- **Settings**: direct links without ads, clock font, remote key shortcuts.

## Connect Spotify

Optional. Once connected, the player shows and controls whatever plays on your account, on any device. Ambient talks to Spotify
directly, with nothing in between. If you skip this, the banner still shows what plays on the stick.

You need **Spotify Premium**: Spotify requires it both to create an app and to skip or pause.

1. Create an app at [developer.spotify.com/dashboard](https://developer.spotify.com/dashboard) with Redirect URI `http://127.0.0.1:8888/callback`.
2. Give its Client ID to `install.ps1`, or run (needs Python 3):

```powershell
python launcher\spotify-login.py --adb <path-to-adb.exe> --device <stick-ip>:5555 --client-id <client-id>
```

The client secret is not needed. The token goes straight to the stick and is never printed or saved on the PC.

**If you already have Spotify apps**, still create a separate one for Ambient. Changing or deleting one project then doesn't break the
other. The same Client ID works on all your sticks: run the login once for each.

**Request limits are shared.** Spotify counts requests [per developer account](https://developer.spotify.com/blog/2026-07-23-web-api-quota-updates),
across all your apps in the Personal tier (also called Development Mode), and doesn't publish the numbers. Ambient asks what is playing
every 3 seconds while its home screen is visible, so it uses part of the allowance of your other apps, and each stick adds to it.
When Spotify answers that the limit is reached, Ambient waits as long as Spotify says and shows when it will try again.
If it happens often, raise the `3000` (milliseconds) of `mediaPoll` in `HomeActivity.java` and build again.

## Build

```powershell
.\scripts\setup-tools.ps1    # once: JDK 17, Android build-tools 34, platform 28
.\launcher\build.ps1         # -> launcher\build\ambient.apk
```

The first build creates a signing key, `ambient.keystore`, in the tools folder. **Keep it**: an APK signed with another key
does not install over the old one. The password in `build.ps1` is not a secret, the key file is.

## Permissions the installer grants

| What | Why |
|---|---|
| `DUMP`, `PACKAGE_USAGE_STATS`, app-op `GET_USAGE_STATS` | Process list in the status panel. Android 9 wants all three |
| Accessibility service `GuardService` | Home key, key shortcuts, dimming, sleep notice. It only watches the Amazon home, where it looks for the "My Fire TV" entry to tell when you leave the settings. Nothing is stored or sent |
| Notification listener `NowPlayingListener` | Media sessions for the banner and the player |
| `alarm_manager_constants min_futurity=0` | Immediate return when the Amazon home appears |
| Doze exception | Keeps the service awake |

`install.ps1 -Remove` takes them all away.

## Settings over ADB

Only the ADB shell can send them (the receiver requires the `DUMP` permission):

```powershell
adb -s <stick-ip>:5555 shell am broadcast -a dev.ambient.CONFIG -n dev.ambient.launcher/.ConfigReceiver --es lang en
```

| Extra (`--es`) | Values |
|---|---|
| `lang`, `words_lang` | `en`, `it` |
| `mod_weather`, `mod_words` | `1`, `0` |
| `city`, `lat`, `lon` | Name shown, coordinates |
| `sleep_dim` | `0` off, `1` low, `2` medium, `3` high |
| `sleep_seconds` | Starts the sleep timer, for tests. `0` cancels |
| `pinned` | Featured apps: package names separated by commas |
| `replace_home` | `true`, `false`: come back when the Amazon home appears |
| `clock_font` | Clock font ID, see `ClockFonts.java` |
| `spotify_logout` | `1` forgets the account |

## Things learned on Fire OS 7.7

- `Settings.ACTION_SETTINGS` opens an empty handler: the main settings page lives inside the Amazon home. Display, Account,
  Preferences and Accessibility need a `signature|privileged` permission.
- Non-wakeup alarms (`RTC`) can wait for minutes even with the screen on. Ambient uses `RTC_WAKEUP` to come back and its own clock timer.
- SELinux blocks the `meminfo` service for apps. `dumpsys activity processes` works and gives `lastPss` per process.
- An idle Spotify has no active media session, and its receiver ignores play: the player opens the app instead.
- aapt2 on Windows stores asset subfolders with a backslash and Android can't find them: keep assets in the root.
- The disc has its own `SurfaceView` and thread at 30 fps. On the UI thread it stuttered; 60 fps is too much for the stick.
- `FORCE_STOP_PACKAGES` is `signature|privileged`: adb cannot grant it.
- `adb shell input keyevent` skips accessibility services: test the Home key and shortcuts with the real remote.
