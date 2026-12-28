# RadiDroid

<img src="logo.png" width="96" alt="RadiDroid logo">

A lightweight Android calendar that syncs **read/write** with a self-hosted
[Radicale](https://radicale.org/) CalDAV server — no third-party sync app needed. It also runs on
an old phone as an always-on desk display. (`applicationId` stays `com.deskcal`, so sideloaded
installs update in place.)

## Features

- Week, agenda and **month** views — switchable from the top bar; search, event reminders,
  pull-to-refresh and periodic sync with a local Room cache (works offline).
- Create, edit, delete and move events directly on the server (CalDAV `PUT`/`DELETE`).
- First-run wizard with live connection test; credentials in EncryptedSharedPreferences; optional
  self-signed-cert trust; desk mode (keep-screen-on, night dimming, launch on boot, burn-in shift).
- minSdk 24, Jetpack Compose Material 3, OkHttp + ical4j, fully unit-tested date/ICS logic.

## Build

JDK 17 + Android SDK, then:

```bash
./gradlew assembleDebug   # debug APK
./gradlew test            # unit tests
```

## Releases

Push a `v*` tag — GitHub Actions (`.github/workflows/build-apk.yml`) runs the tests, builds a
**stably signed** `RadiDroid-<version>.apk` (release key in the `DESKCAL_KEYSTORE_*` repo secrets —
keep a backup, losing it means no more updatable releases) and publishes it as a GitHub release:
https://github.com/RexC0lt/RadiDroid/releases

## Server setup

Run Radicale (default port 5232) on the LAN, create a user and calendar, then in the app enter the
server base URL (e.g. `http://192.168.1.50:5232`), your credentials, and pick the calendars to show.

## License

MIT
