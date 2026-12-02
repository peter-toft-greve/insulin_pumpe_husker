# YpsoPump Reminder

[![Android build](https://github.com/peter-toft-greve/insulin_pumpe_husker/actions/workflows/android.yml/badge.svg)](https://github.com/peter-toft-greve/insulin_pumpe_husker/actions/workflows/android.yml)

Open-source Android app concept for tracking recurring replacement dates for YpsoPump-related supplies.

## License

BSD 3-Clause License. See [LICENSE](LICENSE).

## Current starter scope

- Kotlin + Jetpack Compose Android project
- Five configurable replacement intervals
- Sorts upcoming replacements by due date
- Visual states for upcoming and overdue items
- Manual confirmation of a replacement
- Initial settings screen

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

[`.github/workflows/android.yml`](.github/workflows/android.yml) builds the debug APK on every push to `master`/`main`, on pull requests and on manual runs (*Actions → Android build → Run workflow*).

- Android lint runs too, but only reports (artifact `lint-report`) and does not fail the build.
- The APK is attached to each run as the artifact `ypsopump-reminder-debug-apk` (download it from the run summary page; GitHub delivers it as a zip).
- Pushing a tag that starts with `v` (for example `git tag v0.1.0 && git push origin v0.1.0`) also creates a GitHub Release with the APK attached, which is the easiest way to download it on a phone.

The APK is signed with the debug key, so Android will ask you to allow installation from unknown sources. A Play Store release would need a proper signing key.

## Planned work

1. Persist settings and replacement history locally (DataStore/Room).
2. First-run setup: enter the last replacement date for each part.
3. Schedule reliable Android reminders and request notification permission.
4. Add Google OAuth and Google Calendar API integration, with explicit account consent.
5. Add Danish/English localization, tests, accessibility checks and backup/export.
6. Add contribution guidelines and a signed release build.

## Google Calendar

Calendar integration is intentionally not stubbed with fake credentials. It requires a Google Cloud project, OAuth consent configuration, Android package/signing fingerprints and a properly scoped Calendar API authorization flow. Each replacement event should be created only after the user confirms a replacement.

## Safety and scope

This app is a reminder and record-keeping aid only. It does not control an insulin pump, calculate insulin doses, or replace manufacturer instructions or clinical advice. Do not rely on this starter version for medical-critical alarms.
