# Fire TV debloat + Ambient launcher

Turns an ad-filled, slow Fire TV Stick into a quiet one, over ADB and without root:

- **Debloat**: about 80 Amazon packages turned off (telemetry, ads, shopping, unused services). Fully reversible.
- **Ambient**: a small home screen with clock, weather, word of the day, "now playing", sleep timer and your apps. No ads.
- **Optional apps**: SmartTube beta in place of YouTube, Stremio, Moonlight, AirPlay receiver, fetched from their official release pages.

Tested on one device: Fire TV Stick 3rd gen (`AFTSSS`), Fire OS 7.7.1.8. Interface and installer in English and Italian.

> Not affiliated with Amazon, Google, Spotify or the apps named here. You change your own device at your own risk.

## Install from scratch

You need a Windows PC on the same network as the stick. Nothing else has to be installed beforehand.

1. **On the TV**: *Settings > My Fire TV > About*, click the device name 7 times. Then *Developer options > ADB debugging: ON*.
2. Read the address in *About > Network* and reserve it in your router, or it may change after a reboot.
3. **On the PC**, download this repository (*Code > Download ZIP*, then extract it, or `git clone`), open PowerShell in its folder and run:

```powershell
Set-ExecutionPolicy -Scope Process Bypass
.\install.ps1
```

4. The first time, the TV asks *Allow USB debugging?* Tick *Always allow* and choose OK.

The installer asks for:

| Question | Choices |
|---|---|
| Language | English, Italian |
| Weather | on/off, and the city |
| Word of the day | on/off, English (about 500 words) or Italian (about 1,560) |
| Dimmer screen during the sleep timer | off, low, medium, high |
| YouTube | keep it, or replace it with SmartTube beta (the YouTube app gets uninstalled) |
| Other apps | Stremio, AirPlay receiver, Moonlight |
| What to keep | Prime Video, Alexa, casting, profiles, Live TV |
| System updates | hold back or leave on |
| NextDNS, Spotify | optional, with your own accounts (Spotify needs Premium) |

It shows a summary before changing anything, takes a snapshot, applies everything, reboots and checks the result.
If the build tools are missing it offers to download them (about 330 MB) into `tools\`, inside this folder.

Try it first without touching the stick: `.\install.ps1 -DryRun` (needs `adb`: `.\scripts\setup-tools.ps1 -AdbOnly`).

**With an AI agent**: open this folder in a coding agent and ask it to set up your Fire TV. [AGENTS.md](AGENTS.md) has the procedure.

## Privacy

**We collect no data. None.** This project has no servers, no analytics, no crash reports and no account. Nothing about
you, your apps or what you watch is ever sent to us.

**Most of Amazon's telemetry is turned off.** Of the 23 telemetry and advertising packages on the reference stick, 16 are disabled,
among them the metrics pipeline, the log uploader, the advertising ID and Wi-Fi metrics. Fire OS protects the other 7, so
they cannot be disabled without root: they are kept out of the background, but the system can still start them. To cut those off
too, filter their domains with a DNS service such as NextDNS ([how](docs/debloat.md#blocking-what-is-left-dns)).

These are all the connections this project makes:

| Who | Connects to | When |
|---|---|---|
| Ambient, on the stick | `api.open-meteo.com` | Weather is on. Sends the city's coordinates |
| Ambient, on the stick | `accounts.spotify.com`, `api.spotify.com`, Spotify's cover image servers | You connected Spotify |
| Installer, on the PC | `geocoding-api.open-meteo.com` | City search |
| Installer, on the PC | GitHub, stremio.com and `dl.strem.io` | You chose optional apps |
| Tool setup, on the PC | `dl.google.com`, `api.adoptium.net`, GitHub | The tools are missing |

Apps you install (YouTube through SmartTube, Stremio, Spotify...) follow their own privacy rules.

## Undo

```powershell
.\install.ps1 -Device <stick-ip> -Remove                             # removes Ambient, the Amazon home returns
.\scripts\restore.ps1 -Device <stick-ip> -Log .\logs\<file>.csv -Reboot   # undoes one debloat run
.\scripts\restore.ps1 -Device <stick-ip> -All -Reboot                # turns every package back on
```

If you replaced YouTube with SmartTube, install YouTube again from the Appstore.

A factory reset (hold **Back + Right** for 10 seconds) also brings everything back: the system partition is never touched.

## Keep in mind

- **Holding back updates means no security patches.** With updates on, a system update can undo the debloat: run the installer again.
- **ADB over the network stays open on port 5555.** Never forward it on your router. You can turn ADB debugging off when you are done.
- **The sleep timer puts the stick in standby.** The TV switches off with it only if it supports HDMI-CEC and has it enabled.
- **Supported devices**: Fire OS 7. On Fire OS 8 only Ambient and the apps are installed, untested. Vega OS devices have no ADB.

## What is where

| Path | What it is |
|---|---|
| `install.ps1` | The guided installer |
| `answers.example.json` | Answers file for unattended installs |
| `scripts/` | Tool setup, backup, debloat, restore, app export/import, final check |
| `packages.csv` | Every known system package: level, area, what it does, risks |
| `settings.csv` | System settings the debloat changes |
| `profiles/default.psd1` | Default choices |
| `launcher/` | Ambient's source: plain Java, no libraries, no Gradle |
| [docs/debloat.md](docs/debloat.md) | How the debloat works, manual use, findings, sources |
| [docs/launcher.md](docs/launcher.md) | Ambient's features, Spotify setup, settings over ADB |

## License

[MIT](LICENSE). It covers this project's own code and texts.

The clock fonts in `launcher/assets` are digit-only subsets under the SIL Open Font License
([full texts](launcher/assets/clock_fonts_LICENSES-OFL.txt)). Weather data by [Open-Meteo](https://open-meteo.com) (CC BY 4.0).
