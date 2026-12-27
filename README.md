# RadiDroid

RadiDroid is a **full Android calendar app** that syncs directly with a self-hosted
[Radicale](https://radicale.org/) CalDAV server over the local network — no third-party sync app
(DAVx5 etc.) required, the CalDAV client (discovery, sync, and read/write) is built in. It can
also run on an old phone as an **always-on desk display** (see "Desk behaviour" below).

The package name and `applicationId` remain `com.deskcal` on purpose, so existing sideloaded
installs update in place.

## Features

- **Week view** (Monday–Sunday), one section per day, swipe left/right to move between weeks,
  auto-advances to the new week when the current week ends.
- **Month view** with a month grid (event bars per day, today highlighted); switch between
  Week / Agenda / Month directly from the top bar — no trip to Settings needed. Tapping a day
  in the month grid jumps to that week in the week view; ‹ › / Today navigate months.
- Each event shows start–end time (24-hour by default, 12-hour optional), title and location.
  All-day events are marked **All day**; today is highlighted; past events of today are dimmed.
- Days without events can be hidden (settings), and the view can be limited to the current and
  next day only (settings).
- Large, high-contrast typography on a dark theme, readable from ~1 m; adapts to portrait and
  landscape (days reflow into columns in landscape).
- **CalDAV sync built in** (OkHttp + ical4j): calendar discovery via `/.well-known/caldav` →
  principal → calendar-home-set, then `calendar-query` REPORT with a time-range filter for the
  visible week plus a configurable look-ahead (default 8 weeks).
- **Local cache in Room**: the week renders instantly on launch and keeps showing the last known
  data with an **offline** indicator when the server is unreachable. The cache is never cleared on
  a failed sync.
- **Refresh**: on launch, every 5/15/30/60 minutes (configurable), pull-to-refresh, and an
  immediate retry when connectivity returns. One periodic sync (in-app coroutine loop plus a
  WorkManager backstop) — no aggressive polling.
- **Read/write**: create, edit and delete events directly on the server (CalDAV `PUT`/`DELETE`),
  then re-sync.
- **Search** across all cached events, configurable week start (Mon/Sun), week number in the
  header, and an **agenda list** view as an alternative to the day cards.
- **Optional always-on desk mode**: screen stays on while the app is visible
  (`FLAG_KEEP_SCREEN_ON`), night mode dims the screen between configurable hours, optional
  launch-on-boot, and a subtle 1–2 px content shift every 60 s to guard against OLED burn-in
  (all toggleable).
- **First-run wizard**: server URL, username, password, self-signed-certificate toggle, then a
  calendar picker. Every step is validated against the live server with clear error messages
  (unreachable host, TLS failure, wrong credentials).
- Credentials are stored in **EncryptedSharedPreferences** (Android Keystore) and are never logged.

## Requirements

- Android phone with **Android 7.0 (API 24)** or newer; the app is optimised for old, low-end
  hardware (2 GB RAM or less).
- A Radicale server reachable over the LAN (plain HTTP or HTTPS, including self-signed).
- Build machine: **JDK 17** and Android Studio (or just the Android SDK + Gradle 8.7 via the
  included wrapper).

## Building the APK

```bash
./gradlew assembleDebug      # debug APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease    # release APK (minified): app/build/outputs/apk/release/app-release-unsigned.apk
./gradlew test               # runs the unit tests (week logic, iCalendar parsing, RRULE expansion)
```

No `local.properties` is required if `ANDROID_HOME` / `ANDROID_SDK_ROOT` is set, otherwise create
`local.properties` with `sdk.dir=/path/to/android-sdk` (the file is git-ignored).

Project setup: Gradle 8.7 (wrapper included), AGP 8.5.2, Kotlin 1.9.24, KSP, Jetpack Compose
(Material 3, BOM 2024.06.00), Room 2.6.1, WorkManager 2.9.1, OkHttp 4.12.0, ical4j 3.2.19.
`minSdk 24`, `targetSdk/compileSdk 34`. Core library desugaring is enabled so ical4j's `java.time`
usage works on API 24–25.

## Radicale setup and finding the base URL

1. Install and start Radicale (default port **5232**), e.g.:

   ```ini
   # /etc/radicale/config
   [server]
   hosts = 0.0.0.0:5232
   [auth]
   type = htpasswd
   htpasswd_filename = /etc/radicale/users
   htpasswd_encryption = bcrypt
   ```

2. Create a user (`htpasswd -B -c /etc/radicale/users alice`) and a calendar. Radicale creates a
   calendar collection per user at `/<username>/<calendar-name>/`, e.g. `alice/personal/`.
3. In the RadiDroid first-run wizard enter the **base URL** of the server, for example
   `http://192.168.1.50:5232` (plain HTTP on the LAN) or `https://calendar.example.lan`.
   The app appends `/.well-known/caldav` itself, follows Radicale's redirect to the principal,
   reads the calendar-home-set and lists the calendars for you to pick.
4. If the server uses HTTPS with a **self-signed certificate**, enable
   "Trust self-signed certificates" in the wizard/settings (a warning is shown; certificate
   validation is disabled for that connection only).

## Sideloading the APK onto the old phone

1. On the phone: **Settings → About phone → tap "Build number" 7 times** to enable Developer
   options, then **Settings → System → Developer options → enable "USB debugging"**.
2. Connect the phone via USB and authorise the computer when the dialog appears.
3. Install the debug APK:

   ```bash
   adb devices                 # verify the phone is listed
   adb install app/build/outputs/apk/debug/app-debug.apk
   ```

   Alternatively copy `app-debug.apk` to the phone (USB file transfer, SD card, or a LAN share)
   and tap it in a file manager to install; allow "Install unknown apps" for that source when
   prompted.
4. Open **RadiDroid** and complete the setup wizard. The week view opens directly afterwards.
5. To keep the screen on while charging, leave the app open on the stand. Optionally enable
   "Launch on boot" in settings so the app starts after a reboot (on Android 10+ the system may
   block background activity starts on some devices; on Android 8 it works directly).

## Settings overview

Server URL / username / password / trust-self-signed toggle, calendar selection, refresh interval
(5/15/30/60 min), 12/24-hour time, hide empty days, "only show current and next day", look-ahead
weeks, night-mode hours, launch on boot, burn-in protection, and a **Test connection** button. All settings persist across reboots
(plain `SharedPreferences` for UI settings, `EncryptedSharedPreferences` for credentials).

## Architecture

MVVM with manual dependency injection (`di/AppContainer`), no Hilt:

- `caldav/` — OkHttp-based CalDAV client: PROPFIND discovery, REPORT calendar-query, Basic auth,
  optional trust-all TLS for self-signed LAN servers, typed errors.
- `ical/` — iCalendar parsing (ical4j for the structure, own date-time/duration parsing for
  timezone correctness on API 24) and RRULE expansion (daily/weekly/monthly/yearly, INTERVAL,
  COUNT, UNTIL, BYDAY, BYMONTHDAY, EXDATE). Malformed events are skipped individually.
- `data/` — `SettingsRepository` (EncryptedSharedPreferences + SharedPreferences), Room
  (`occurrences`, `calendars`), `DeskCalRepository` (sync orchestration; replaces only the fetched
  range per calendar and never wipes the cache on failure).
- `week/` — pure date logic (week boundaries incl. month/year/DST edges, night-mode hours) and
  day grouping; covered by unit tests.
- `sync/` — in-app periodic sync loop + `SyncWorker` (WorkManager) backstop; connectivity callback
  triggers an immediate re-sync when the network returns.
- `ui/` — Compose screens: setup wizard, week view (horizontal week pager, adaptive day grid,
  pull-to-refresh, status line with date / next sync / sync state), settings.

Sync flow: sync on launch → every N minutes → pull-to-refresh → connectivity-restored retry.
The sync range is `[start of displayed week − 1 day, now + look-ahead weeks]`, so swiping ahead
also fetches data for the weeks you look at.

## Security notes

- HTTP Basic auth over LAN HTTP is sent in cleartext by design (the server is trusted LAN
  infrastructure); use HTTPS if the server is reachable that way. The network security config
  permits cleartext so `http://…:5232` works.
- The "trust self-signed certificates" toggle disables certificate and hostname validation for the
  CalDAV connection only, and shows a warning when enabled. It is off by default.
- Credentials live only in EncryptedSharedPreferences (Android Keystore, AES-256-GCM) and are
  never written to logs.

## Known limitations

- Recurrence overrides (`RECURRENCE-ID`) are not applied; the master event's rule is expanded and
  `EXDATE` exceptions are honoured. Unsupported RRULE parts (e.g. `BYWEEKNO`, `BYSETPOS`, monthly
  ordinal `BYDAY` like `2MO`) fall back to the base pattern.
- `RDATE` extra dates are not expanded.
- WorkManager's minimum periodic interval is 15 minutes; the 5-minute option is honoured by the
  in-app loop while the app is running (which, on a desk phone, is always).

## Publishing a release on GitHub

1. Bump `versionCode` / `versionName` in `app/build.gradle.kts` for each release.
2. Build an installable APK. Android requires every APK to be signed, so either:
   - **Recommended — sign the release with your own keystore** (sideload updates must keep
     the same signature, so keep the keystore safe and backed up):
     ```bash
     keytool -genkeypair -v -keystore deskcal-release.jks -alias deskcal \
       -keyalg RSA -keysize 2048 -validity 10000
     ```
     Then create a `keystore.properties` file in the repo root (**never commit it** —
     `keystore.properties`, `*.jks`, `*.keystore` are already in `.gitignore`; you can also
     use environment variables with the same names):
     ```
     DESKCAL_KEYSTORE_PATH=/absolute/path/to/deskcal-release.jks
     DESKCAL_KEYSTORE_PASSWORD=...
     DESKCAL_KEY_ALIAS=deskcal
     DESKCAL_KEY_PASSWORD=...
     ```
     ```bash
     ./gradlew assembleRelease
     # -> app/build/outputs/apk/release/app-release.apk
     ```
   - **Quick alternative — ship the debug APK** (signed with the Android debug key, fine for
     a personal desk phone):
     ```bash
     ./gradlew assembleDebug
     # -> app/build/outputs/apk/debug/app-debug.apk
     ```
3. Tag and create the release (requires `gh` authenticated, `gh auth login`):
   ```bash
   ./scripts/make-release.sh v1.0.0
   ```
   The script picks the release APK when signing is configured (otherwise the debug APK),
   creates and pushes the git tag, and runs `gh release create` with the APK attached.
   Equivalent manual steps:
   ```bash
   git tag v1.0.0 && git push origin v1.0.0
   gh release create v1.0.0 app/build/outputs/apk/release/app-release.apk \
     --title "RadiDroid v1.0.0" \
     --notes "Full Android calendar synced from your self-hosted Radicale server. See the README for sideload instructions."
   ```
   You can also create the release in the GitHub web UI: **Releases → Draft a new release →
   choose/create the tag → drag the APK onto the page → Publish release**.
4. Users download the APK from the release page and install it on the phone (allow
   "install unknown apps" for the browser or file manager, or use
   `adb install app-release.apk`).

### Automated builds (GitHub Actions)

`.github/workflows/build-apk.yml` runs on every push of a `v*` tag (and on manual dispatch
from the **Actions** tab). It runs the unit tests, builds the APK, stores it as a downloadable
workflow artifact, and on tag pushes creates/updates the GitHub release with the APK
attached as `RadiDroid-<version>.apk` (e.g. `RadiDroid-2.0.apk`).

**Tag builds are signed with a stable release key, so the APK updates in place over previous
installs.** The key lives in repository secrets (never in git — the repo is public), under
**Settings → Secrets and variables → Actions**:

| Secret | Content |
| --- | --- |
| `DESKCAL_KEYSTORE_B64` | `base64 -w0 radidroid-release.p12` (the PKCS12 keystore) |
| `DESKCAL_KEYSTORE_PASSWORD` | keystore password |
| `DESKCAL_KEY_ALIAS` | key alias, e.g. `radidroid` |
| `DESKCAL_KEY_PASSWORD` | key password |

Create the keystore once on any machine with a JDK:

```bash
keytool -genkeypair -v -keystore radidroid-release.p12 -storetype PKCS12 \
  -alias radidroid -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=RadiDroid"
base64 -w0 radidroid-release.p12   # -> DESKCAL_KEYSTORE_B64
```

Keep a backup of the keystore: losing it means no more updatable releases. Without the
secrets, tag builds fail (instead of shipping a debug APK whose signature changes every run
and cannot update an installed app); manual runs on a branch still build the debug APK.

## License

MIT
