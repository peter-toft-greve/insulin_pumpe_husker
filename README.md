# YpsoPump Reminder

[![Android build](https://github.com/peter-toft-greve/insulin_pumpe_husker/actions/workflows/android.yml/badge.svg)](https://github.com/peter-toft-greve/insulin_pumpe_husker/actions/workflows/android.yml)

Open-source Android app concept for tracking recurring replacement dates for YpsoPump-related supplies.

## License

BSD 3-Clause License. See [LICENSE](LICENSE).

## Features

- All five parts fit on one screen, most urgent at the top, with a live countdown (days/hours) and a bar that empties as the due time approaches.
- Colours: grayed out when more than a week away, red frame and text within 24 hours, red background when overdue.
- **Skiftet** restarts the countdown for that part. A message confirms it, with **Fortryd** (undo) for 10 seconds.
- **dag −1** moves the replacement back one day per tap, for when you forgot to register it (two taps, then **Skiftet**, means "replaced two days ago"). **I dag** clears it again.
- Optional calendar notes: pick a calendar in *Indstillinger* and every replacement is written as `ypso: ampul skiftet 02-12-2026 18:30` on the day it happened.
- Intervals are configurable in *Indstillinger*. Everything is stored on the phone (DataStore).

## Default intervals

| Part | Interval |
|---|---:|
| Infusionssæt | 3 days |
| Ampul | 7 days |
| Pumpebatteri | 30 days |
| Batterilåg | 90 days |
| Sensor | 15 days |

These are user-configurable defaults, not medical advice. Users should follow the instructions supplied with their device and consumables and advice from their healthcare team.

## Build

### Android Studio

Open this directory in Android Studio (a recent version with Android Gradle Plugin 8.7.3 support), allow Gradle sync, then run the `app` configuration on an Android device or emulator.

### Command line

Requires JDK 17 and an Android SDK with platform 35 (set `ANDROID_HOME` or `sdk.dir` in `local.properties`):

```bash
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

### GitHub Actions

[`.github/workflows/android.yml`](.github/workflows/android.yml) builds the app for **every push to `master`** (and `main`), for pull requests and on manual runs (*Actions → Android build → Run workflow*). Builds on `master` are never cancelled or skipped when you push again quickly; only superseded pull request builds are. (GitHub runs one build per push, for the newest commit in that push.)

- The APK is uploaded as a plain `.apk` file (not a zip) named `ypsopump-reminder-build-<run number>-<commit>.apk`. Find it under *Artifacts* on the run's summary page.
- The CI run number is used as `versionCode`, and the version (for example `0.2.0-build.12`) is shown at the bottom of *Indstillinger*.
- Unit tests (`testDebugUnitTest`) must pass. Kotlin compiler errors are shown as annotations on the commit.
- Android lint runs after the APK is uploaded: the APK is always available, but lint errors fail the run (details in the artifact `reports`).
- Pushing a tag that starts with `v` (for example `git tag v0.2.0 && git push origin v0.2.0`) also creates a GitHub Release with the APK attached, which is the easiest way to download it on a phone.

All builds are signed with the same debug key, [`app/debug.keystore`](app/debug.keystore), so a newer APK installs as an update over an older one and keeps your stored dates. The key is deliberately public (password `android`) and only meant for sideloading. A Play Store release would need a private signing key. APKs built before this key was added (build 1) were signed with a random key, so uninstall that version once before installing a new one.

## Planned work

1. Schedule reliable Android reminders/alarms (due within 24 hours, overdue) and request notification permission.
2. Replacement history view and backup/export.
3. Danish/English localization and accessibility checks.
4. Raise targetSdk to 36 (needed for Google Play) and add a signed release build.

## Google Calendar

The app writes through Android's own calendar provider (`CalendarContract`), not the Google Calendar web API. In *Indstillinger*, tap **Giv adgang til kalenderen**, then choose a calendar listed under your Google account. Android's Google account sync then puts the note on [calendar.google.com](https://calendar.google.com/calendar/u/0/r). No Google Cloud project, OAuth client or API key is needed.

Requirements: the Google account must be added on the phone with calendar sync turned on. Each note is a 15-minute event without reminders at the moment of the replacement, with the next due date in the description. **Fortryd** also deletes the note again.

## Safety and scope

This app is a reminder and record-keeping aid only. It does not control an insulin pump, calculate insulin doses, or replace manufacturer instructions or clinical advice. Do not rely on this starter version for medical-critical alarms.
