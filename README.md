# SwiftSense

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84)
[![GitHub Release](https://img.shields.io/github/v/release/itsmelissadev/SwiftSense)](https://github.com/itsmelissadev/SwiftSense/releases)
[![Google Play](https://img.shields.io/badge/Google_Play-Open_Testing-414141?style=flat&logo=google-play&logoColor=white)](https://play.google.com/store/apps/details?id=io.github.itsmelissadev.swiftsense)

SwiftSense is an open-source Android utility app for sensor tuning, display protection, app management, and device tweaks without root. System-level features work through [Shizuku](https://shizuku.rikka.app/) or SwiftSense's built-in Wireless Debugging service.

> **Google Play Open Testing Notice:** SwiftSense is currently in **open testing** on [Google Play](https://play.google.com/store/apps/details?id=io.github.itsmelissadev.swiftsense). Builds downloaded from Google Play use the `playStore` variant and **may omit certain features** (such as in-app GitHub updates and plain HTTP downloads) or behave differently from direct GitHub releases due to Google Play policies.

---

## Features

### System & App Control

- **App Manager:** Browse user and system apps, filter by status, and enable or disable apps individually or in custom lists across user profiles. Includes [UAD-NG](https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation) safety ratings and confirmation warnings for sensitive system apps.
- **Background App Stopper:** Stop background apps manually or automatically on a set schedule, with multi-user profile support and a Quick Settings tile.
- **Package & APK Installer:** Install standard `.apk` files and split app bundles (`.xapk`, `.apks`, `.apkm`) with game expansion data, batch queues, install history, and permission/signature checks.
- **Cache Cleaner:** Clear temporary app cache files across the device to free up storage space without affecting personal data.
- **System Table Macros:** Browse and edit hidden Android system settings, save tweaks as reusable macros, and optionally keep them applied automatically in the background.
- **Command Executor:** Run quick shell commands through Shizuku or Wireless Debugging with presets and live output logs.
- **Privacy Quick Settings Tiles (Android 12+):** Toggle device Camera and Microphone access right from Quick Settings.

### Hardware & Display

- **Sensor Optimization:** Boost gyroscope and motion sensor responsiveness (200+ Hz when supported by your device) with live frequency monitoring and a Quick Settings tile.
- **Screen Resolution & DPI:** Adjust screen resolution and scaling dynamically with aspect-ratio lock, saved profiles, and a 10-second safety revert timer.
- **AMOLED Screen Protect:** Apply a subtle protective layer over AMOLED screens to help reduce burn-in on static bars, game controls, or custom areas, with optional warm color filters.
- **Always-On Display:** Customizable lock screen clock, date, battery, and charging speed display with burn-in protection, gesture controls, and a Quick Settings tile.

### Media, Downloads & Updates

- **Screen Recorder:** Record smooth MP4 screen videos (up to 1080p, 60 FPS) with optional internal audio capture and a Quick Settings tile.
- **Turbo Downloader:** Speed up downloads using parallel connections (4, 8, or 16 streams) with pause/resume controls and one-tap APK installer handoff.
- **In-App Updates:** Browse GitHub releases with changelogs and download new versions directly in standard builds.

### Interface & Languages

- Built with Jetpack Compose and Material 3, including dynamic colors on Android 12+ and light/dark themes.
- Available in 7 languages: English, Turkish, Spanish, Brazilian Portuguese, Russian, Indonesian, and German.

---

## Requirements

| Module | Requirement |
| :--- | :--- |
| App Manager, App Stopper, Cache Cleaner, Resolution & DPI, System Tables, Command Executor, APK Installer | Shizuku or Wireless Debugging |
| Privacy Quick Settings Tiles | Shizuku or Wireless Debugging, Android 12+ |
| Always-On Display, AMOLED Screen Protect | Accessibility Service permission |
| Screen Recorder | Screen capture permission (Android 10+ for internal audio) |
| Sensor Optimization | Android 8.0+ |
| Turbo Downloader, In-App Updates, Safety List Sync | Internet access |

---

## Building from Source

Copy `local.properties.example` to `local.properties` and fill in your Android SDK path and signing keystore details, then run:

```bash
./gradlew assembleRelease
# or for the Play Store variant:
./gradlew assembleReleasePlayStore
```

- **Standard builds (`debug` / `release`):** Include in-app GitHub updates and optional confirmation-based downloads over plain HTTP links.
- **Play Store builds (`debugPlayStore` / `releasePlayStore`):** Tailored for Google Play Store policies with in-app updating disabled and encrypted HTTPS-only downloads.

---

## Privacy & Play Protect Notice

- **No Ads or Analytics:** SwiftSense contains no ads, trackers, or analytics SDKs. Settings and history stay locally on your device.
- **Network Usage:** Internet access is only used for local Wireless Debugging communication, user downloads, public UAD-NG list updates, and release checks in standard builds.
- **Play Protect:** Because SwiftSense uses Wireless Debugging and system-level controls, Google Play Protect may occasionally show a warning on sideloaded builds. The full source code is open for review in this repository.
- **Google Play Open Testing:** The listing on [Google Play](https://play.google.com/store/apps/details?id=io.github.itsmelissadev.swiftsense) (`io.github.itsmelissadev.swiftsense`) is in open testing, and some features present in standard GitHub builds may be unavailable or restricted in Play Store builds.

---

## License

SwiftSense's source code is licensed under the [GNU General Public License v3.0](LICENSE).

The **SwiftSense** name, app logo, icons, and visual branding assets are not covered by the GPLv3 license. All rights to the SwiftSense trademark and branding remain reserved; forks or modified distributions must use a different name and logo and must not imply official endorsement.