# Debloat guide

Measured on a Fire TV Stick 3rd gen (`AFTSSS`, codename `sheldonp`), Fire OS 7.7.1.8 (Android 9, API 28, 32-bit), December 2026.

## Why it helps

The stick has 1 GB of RAM and ships with 237 system packages. Before the debloat its swap was 100% full and `kswapd` never stopped.
The biggest Amazon processes:

| Process | Memory (PSS) | Default profile |
|---|---|---|
| `com.amazon.firebat` (Prime Video) | ~92 MB | off (the installer asks) |
| `com.amazon.tv.livetv` (Live TV) | ~69 MB | off (the installer asks) |
| `com.amazon.vizzini` (Alexa) | ~27 MB | kept |
| `com.amazon.prism.android.service` | ~10 MB | off |
| `com.amazon.whad` (multi-room) | ~10 MB | off |
| `com.amazon.device.messaging` | ~10 MB | kept (Alexa needs it) |
| `com.amazon.wifilocker` | 61 MB RSS, 29% CPU | off |

Result on the reference stick: about 80 packages disabled, 13 protected ones kept out of the background, stable across reboots.

## Levels in `packages.csv`

| Level | Packages | Meaning |
|---|---|---|
| `safe` | 38 | Telemetry, ads, tutorials, Android parts useless on a TV. No function lost |
| `balanced` | 31 | Functions many people don't use: Photos, Kids, Silk, multi-room, Matter, text-to-speech, screensaver, Live TV |
| `max` | 44 | System services: Alexa, casting, updates, sync, remote management, Prime Video |
| `exp` | 3 | Purpose unknown. Never applied automatically: try them one at a time |
| `keep` | 107 | Never touched: home, settings, keyboard, remote and pairing, Wi-Fi, Appstore, account, WebView, adb |
| `skip` | 16 | Stubs and resources: disabling them frees nothing |

Each row also has an **area** (`alexa`, `cast`, `ota`, `livetv`...). A profile picks levels and lists the areas to keep.
`install.ps1` writes your profile to `profiles/local.psd1`, which is git-ignored.

## Manual use

```powershell
.\scripts\apply-debloat.ps1 -Device <stick-ip>                  # simulation, changes nothing
.\scripts\apply-debloat.ps1 -Device <stick-ip> -Apply -Reboot   # snapshot, apply, log, safe reboot
.\scripts\verify.ps1 -Device <stick-ip>                         # read-only check
.\scripts\apply-debloat.ps1 -Device <stick-ip> -Packages <package> -Apply -Reboot   # one package
.\scripts\restore.ps1 -Device <stick-ip> -Packages <package> -Reboot                # and back
```

**Do not reboot right after a change.** Android writes package state about 10 seconds later, and an immediate `adb reboot` loses it.
`-Reboot` waits, reboots and checks that the home screen is in front.

## How packages are turned off

- `pm disable-user --user 0` is the default: it survives reboots and is undone by `pm enable`.
- `pm uninstall -k --user 0` works on 7.7.x only for packages that have an update in `/data`.
- 13 packages answer `Cannot disable a protected package`. The script sets their `RUN_ANY_IN_BACKGROUND` app-op to `ignore`:
  they cannot run in the background, though the system can still start them. This survives reboots.
- **Updates undo the work.** A system update re-enables disabled packages. App updates do it too: Prime Video, Live TV and Silk came
  back within hours on the reference stick. Run `verify.ps1` now and then, and apply again what it reports. Turning off automatic
  updates in the Appstore helps, but then your own apps stop updating as well.

## Blocking what is left: DNS

The protected packages and the update service (`ota`) can only be cut off by name. Fire OS 7 supports private DNS (DNS over TLS),
and the installer sets it when you give it a [NextDNS](https://nextdns.io) profile ID. In that profile, add:

- **Updates** to the denylist: `softwareupdates.amazon.com`, `updates.amazon.com`, `prod.ota-cloudfront.net`,
  `d1s31zyz7dcc2d.cloudfront.net`, `amzdigital-a.akamaihd.net`, `amzdigitaldownloads.edgesuite.net`, `fireos-fireos-update.s3.amazonaws.com`
- **Telemetry**: the Amazon native tracking list by HaGeZi

Don't block `aiv-delivery` or `aiv-cdn` (Prime Video), or everything from Amazon: the Appstore stops working.
AdGuard DNS and Cloudflare don't block the update domains by default. In a few reports private DNS broke clock synchronisation.

## Do by hand on the TV

These settings sync with the Amazon account, so use the menus:

- *Preferences > Privacy settings*: Device Usage Data, Collect App Usage Data and Interest-based Ads **off**
- *Preferences > Featured Content*: video and audio autoplay **off**

## Moving to another stick

Run `install.ps1` on the new one. To bring your own sideloaded apps along:

```powershell
.\scripts\export-apps.ps1 -Device <old-stick-ip>   # saves the APKs in apps\ (git-ignored)
.\scripts\import-apps.ps1 -Device <new-stick-ip>   # installs them, and lists what to get from the Appstore
```

Logins and app settings cannot be copied without root.

## When something goes wrong

| Symptom | What to do |
|---|---|
| "We can't detect your remote" | `restore.ps1 -Packages <last ones touched> -Reboot`. The remote stays paired |
| Stuck on the logo, adb answers | `restore.ps1 -Log <last log> -Reboot` |
| No adb, no home | Factory reset: hold **Back + Right** for 10 seconds |
| Disabled apps came back | An update did it: run the installer or `apply-debloat.ps1 -Apply` again |

Packages known to cause trouble, all marked `keep` or guarded by the scripts:

| Package | Effect | Reported by |
|---|---|---|
| `com.amazon.device.messaging` | Stuck at the boot animation | dumbtv #57 (Fire OS 8) |
| `com.amazon.imp` | Black home, crash loop | CleanYourTV, Victorlpzv22 |
| `com.amazon.vizzini` | "Can't detect your remote" | dumbtv, velmo, debloattv |
| `com.amazon.storm.lightning.tutorial` | Fire TV phone app can't pair | dumbtv |
| `com.amazon.tv.oobe` | Factory reset can fail, saved Wi-Fi lost | CleanYourTV, debloattv |
| recess, cirruscloud, neodelegate, neopactservice, h2clientservice, xpicker, addp | "Can't detect your remote" at boot | Verified here; culprit not isolated |

## The Amazon home cannot be removed

On 7.7.x without root, `com.amazon.tv.launcher` is protected and `set-home-activity` has no effect. Ambient uses an accessibility
service that brings itself back when the Amazon home appears. The Amazon home stays in memory (~107 MB).

## Sources

- [dumbtv](https://github.com/humblemuzzu/dumbtv): AFTSSS 7.7.1.8 catalogue, protected and never-disable lists
- [CleanYourTV](https://github.com/Gathin23/cleanyourtv): AFTSSS 7.7.1.7 lists, [private DNS notes](https://github.com/Gathin23/cleanyourtv/pull/3448)
- [FireDebloat](https://github.com/krishkatyal/FireDebloat): AFTSSS 7.7.1.6
- [aaronjothish/fire-tv-fireos7-notes](https://github.com/aaronjothish/fire-tv-fireos7-notes): Home key and redirect measurements
- [Victorlpzv22/firetv-debloat](https://github.com/Victorlpzv22/firetv-debloat), [roy9611/firetv-safe-debloat](https://github.com/roy9611/firetv-safe-debloat)
- [debloattv.com](https://debloattv.com/fire-tv-debloat/), [velmo.one](https://velmo.one/guides/debloat-fire-tv/), [carlosgasa's gist](https://gist.github.com/carlosgasa/b20dfa8664a8f15d52dd411292da5a70)
- [TroyPoint](https://troypoint.com/block-amazon-fire-tv-updates/): update domains
