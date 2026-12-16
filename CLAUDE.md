# couch

Android TV launcher (Kotlin + Jetpack Compose) for a
Sony BRAVIA (Android TV 10, API 29, 1920x1080 UI, 2.2 GB RAM). Package `dev.ponytojas.couch`, label "couch".
Plan: `/Users/ponytojas/Developer/plans/couch/plan-2026-12-11.md`; TV facts:
`/Users/ponytojas/Developer/plans/couch/tv-findings-2026-12-11.md`. Progress lives in `STATUS.md`.

## Modules

- `:app` couch itself (placeholder in Phase 0; MAIN+LEANBACK_LAUNCHER only, no HOME filter yet).
- `:floor-compose`, `:floor-views` floor-measurement apps kept to re-run the Compose-vs-Views baseline (never
  HOME); uninstall after use.

## Commands

Environment: `export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home` (JDK 17, not 24).

- `./gradlew assembleRelease` signed, R8 + resource shrinking, non-debuggable.
- `./gradlew check` Spotless (ktfmt, kotlinlang style) + Android lint (warnings are errors).
- `./gradlew spotlessApply` format.
- `scripts/install.sh [apk]` installs on the TV and keeps the current HOME (installing a HOME-capable APK
  resets the TV's preferred HOME). Use it instead of a bare `adb install`.
- TV: `adb -s 192.168.4.23:5555 ...` (always pass `-s`; redirect stdin from /dev/null in shell loops).

## Signing

Keystore `~/.android/couch.jks` (alias `couch`); password in macOS Keychain (service `couch-keystore`,
account `couch`), read at build time by the root `build.gradle.kts` (or env `COUCH_KEYSTORE_PASSWORD`).
Never print the password or write it to a file. Back the keystore up: a new key forces an uninstall.

## Visual style

tvos-glass (package in progress; tokens via generator, never hard-coded colours/spacing/radii/durations).

## TV rules

- couch is the TV's HOME (user decision 2026-12-12; AT4K uninstalled). There is no other launcher: the stock
  Google TV launcher (`com.google.android.tvlauncher`) is disabled and the only fallback is the system's
  FallbackHome. A broken couch release breaks the TV's home screen: install only builds that pass `check test`, via
  `scripts/install.sh`. Recovery if couch is unusable: reinstall a good APK; enabling the stock launcher is the
  user's call.
- Verify HOME with `scripts/home.sh show`.
- Never enable/disable/uninstall packages other than our own test apps. No TV settings changes.
- Only HOME (keyevent 3) and D-pad keys during measurements; no deep links of other apps, no playback.

## Git

Never add AI attribution (Co-Authored-By, "Generated with" lines) to commits, tags, PRs or issues.
Never commit agent reference files (screenshots, scratch notes) unless asked.
Remote `origin` (github.com/ponytojas/couch): the user asked for commits to be pushed as work progresses.
