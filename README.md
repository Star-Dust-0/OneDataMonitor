<div align="center">

<img src="app/src/main/ic_launcher-playstore.png" alt="OneDataMonitor app icon" width="160"/>

# OneDataMonitor

A data usage monitor for Android, rebuilt in Samsung One UI 9. It tracks mobile and Wi-Fi usage, keeps a data plan with a daily quota, tests your connection, and puts the numbers on your home screen in eight widgets.

[Download the APK](https://github.com/Star-Dust-0/OneDataMonitor/releases/latest) · [Report an issue](https://github.com/Star-Dust-0/OneDataMonitor/issues)

</div>

---

## Screenshots

The automated refresh updates selected screens using captures from the running app on a GitHub Actions Android Emulator. Other curated screenshots are retained.

| Home | App usage | Data plan |
| --- | --- | --- |
| <img src="docs/screenshots/01-home.png" width="240"/> | <img src="docs/screenshots/02-app-usage.png" width="240"/> | <img src="docs/screenshots/03-data-plan.png" width="240"/> |

| Network diagnostics | Settings | App detail |
| --- | --- | --- |
| <img src="docs/screenshots/04-network-diagnostics.png" width="240"/> | <img src="docs/screenshots/05-settings.png" width="240"/> | <img src="docs/screenshots/06-app-detail.png" width="240"/> |

| Home in dark mode | Widget style and colors | Widgets on the home screen |
| --- | --- | --- |
| <img src="docs/screenshots/07-home-dark.png" width="240"/> | <img src="docs/screenshots/08-widget-style.png" width="240"/> | <img src="docs/screenshots/09-widget-home.png" width="240"/> |
## Features

| Feature | What it does |
| --- | --- |
| Usage dashboard | Cycle summary with plan progress, today's mobile and Wi-Fi usage, and a seven day overview chart |
| App usage | Mobile and Wi-Fi usage for every app, with session and type filters, and a detail view per app |
| Data plan | Daily, monthly or custom billing cycles, remaining balance, a smart daily quota, and days left in the cycle |
| Data warnings | A trigger level you choose, with a notification when the plan runs low |
| App data limit | Set a limit on one app and get told when it passes it |
| Network diagnostics | Download and upload speed test with latency, current connection details, and the history of past tests |
| Notifications | An optional status bar notification with live speed and today's usage |
| Home screen widgets | Eight widgets in two styles and four sizes (2×1, 2×2, 4×1, 4×2), each resizable |
| Widget colors | Background color, opacity, progress bar color and Wi-Fi accent color, with a live preview |
| Appearance | Light and dark theme, following the phone, with a One UI look on both |

### Widgets

Two styles, four sizes each:

| Style | 2×1 | 2×2 | 4×1 | 4×2 |
| --- | --- | --- | --- | --- |
| Data plan bar | Progress bar and cycle percentage | Progress bar with mobile and Wi-Fi totals | Wide bar with totals | Bar, totals and a seven day chart |
| Data numbers | Mobile and Wi-Fi numbers only | Numbers with the cycle | Wide numbers | Numbers with the chart |

Long press a widget on the home screen to open its own settings, where you can refresh it or open the app.

## Requirements

- An Android phone or tablet running Android 7.0 (API 24) or newer.
- Usage access permission, which Android asks for the first time the app opens. Without it the app cannot read per-app usage.

## Install

1. Download `OneDataMonitor-v1.0.0.apk` from [Releases](https://github.com/Star-Dust-0/OneDataMonitor/releases/latest).
2. Open the file on the phone and allow installing from this source when Android asks.
3. Open OneDataMonitor and grant usage access when the setup screen asks for it.
4. Add a data plan so the app knows your monthly allowance, then pick the cycle start day.

To add a widget, long press an empty part of the home screen, choose **Widgets**, then **OneDataMonitor**, and drag the size you want.

## Build from source

You need JDK 21 and the Android SDK with compile SDK 37 installed.

```bash
git clone https://github.com/Star-Dust-0/OneDataMonitor.git
cd OneDataMonitor
git checkout release/2.4.0
./gradlew :app:assembleDebug
```

The debug APK lands in `app/build/outputs/apk/debug/`.

## License

OneDataMonitor is free software under the [GNU General Public License v3.0](LICENSE).

It is built on [DataMonitor](https://github.com/itsdrnoob/DataMonitor) by itsdrnoob, also released under the GPL v3.0. The One UI 9 interface, the widgets and the screens are this project's own work.
