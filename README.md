<div align="center">

<img src="app/src/main/ic_launcher-playstore.png" alt="OneDataMonitor icon" width="120">

# OneDataMonitor

**Your mobile and Wi-Fi usage, your plan and your widgets, in Samsung One UI style.**

![Platform](https://img.shields.io/badge/platform-Android-green)
![Version](https://img.shields.io/badge/version-1.3.1-orange)
![License](https://img.shields.io/badge/license-GPL--3.0-green)

[Download](https://github.com/Star-Dust-0/OneDataMonitor/releases/latest) · [Features](#features) · [Screenshots](#screenshots) · [Install](#download-and-install)

</div>

OneDataMonitor is a data usage monitor for Android, rebuilt in Samsung One UI 9. It tracks mobile and Wi-Fi usage, keeps a data plan with a daily quota, tests your connection, and puts the numbers on your home screen in eight widgets.

## Features

| Feature | What it does |
| --- | --- |
| **Usage dashboard** | Cycle summary with plan progress, today's mobile and Wi-Fi usage, and a seven day overview chart. |
| **App usage** | Mobile and Wi-Fi usage for every app, with session and type filters, and a detail view per app. |
| **Data plan** | Daily, monthly or custom billing cycles, remaining balance, a smart daily quota, and the days left in the cycle. |
| **Data warnings** | A trigger level you choose, with a notification when the plan runs low. |
| **App data limit** | Set a limit on one app and get told when it passes it. |
| **Network diagnostics** | Download and upload speed test with latency, current connection details, and the history of past tests. |
| **Notifications** | An optional status bar notification with live speed and today's usage. |
| **Home screen widgets** | Eight widgets in two styles and four sizes (2×1, 2×2, 4×1, 4×2), each resizable. |
| **Widget colours** | Background colour, opacity, progress bar colour and Wi-Fi accent colour, with a live preview. |
| **Appearance** | Light and dark theme, following the phone, with a One UI look on both. |

## Screenshots

<div align="center">

| Home | App usage | Data plan |
| --- | --- | --- |
| <img src="docs/screenshots/01-home.png" width="220"> | <img src="docs/screenshots/02-app-usage.png" width="220"> | <img src="docs/screenshots/03-data-plan.png" width="220"> |
| **Network diagnostics** | **Settings** | **App detail** |
| <img src="docs/screenshots/04-network-diagnostics.png" width="220"> | <img src="docs/screenshots/05-settings.png" width="220"> | <img src="docs/screenshots/06-app-detail.png" width="220"> |
| **Home, dark** | **Widget style** | **Widgets on the home screen** |
| <img src="docs/screenshots/07-home-dark.png" width="220"> | <img src="docs/screenshots/08-widget-style.png" width="220"> | <img src="docs/screenshots/09-widget-home.png" width="220"> |

</div>

## Download and install

The current version is **1.3.1**. Get the signed APK from the [latest release](https://github.com/Star-Dust-0/OneDataMonitor/releases/latest):

1. Download the APK.
2. Open it on the phone.
3. Allow installing from that source when Android asks.
4. Grant usage access when the app asks for it, so it can read the counters.

## Requirements

- Android with usage access granted to the app.
- A data plan if you want the plan, quota and warning features.

## Project structure

```
OneDataMonitor/
├── app/
│   ├── build.gradle              app module, SDK levels and signing
│   ├── proguard-rules.pro        release shrinking rules
│   ├── src/main/                 app code and resources
│   └── ic_launcher-playstore.png the icon used by this README
├── docs/
│   ├── screenshots/              the screenshots above
│   └── oneui-reference.md        the One UI reference notes
├── images/                       store badges and the icon
├── gradle/                       wrapper
├── build.gradle                  root build file
└── settings.gradle               module list
```

## Branches and releases

`main` is the only branch, and every change lands on it. Releases are cut from `main` as signed APKs published on the [releases page](https://github.com/Star-Dust-0/OneDataMonitor/releases), and the notes for each one live in `RELEASE_NOTES.md` and `CHANGELOG.md`, not in this file.

## License

GPL-3.0. See [LICENSE](LICENSE).

<div align="center">

**brought to you by [Instinct](https://instinct.com)**

</div>
