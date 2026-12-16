# couch

A Jetpack Compose launcher for Android TV with a tvOS look (style `tvos-glass`): a hero on top, a dock of apps,
Continue Watching / recommendation rows, an app grid, TV inputs (Live TV, HDMI) and settings in the clock pill.
Built for one device, a Sony BRAVIA (Android TV 10, API 29, 32-bit ARM, 1920x1080 UI), where it is the **only HOME app**.

## Requirements

- JDK 17 (not 24), Android command-line tools, `adb` connected to the TV (`192.168.4.23:5555`, override with `TV_HOST`).
- `export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools`
  `JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home`
- The `tvos-glass` style tokens (`~/.claude/skills/design-styles/styles/tvos-glass/tokens.json`, or a project override in
  `design/styles/`); a generator turns them into Kotlin/resources at build time.

## Build

```
./gradlew spotlessApply check test assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk` (R8 + resource shrinking, about 1 MB, `armeabi-v7a` only).
Release signing uses `~/.android/couch.jks` (alias `couch`); the password is read from the macOS Keychain
(service `couch-keystore`, account `couch`) or the env var `COUCH_KEYSTORE_PASSWORD`. Never print or store it, and keep a
backup of the keystore: a new key forces an uninstall (and loses app data).

Only install builds that pass `check test`: a broken release breaks the TV's home screen.

## Install

Always use `scripts/install.sh [apk]`, never a bare `adb install`:

- installing a HOME-capable APK resets the TV's preferred HOME; the script records it and restores it afterwards;
- adb installs get no cloud profile, so the script warms couch up with D-pad keys and compiles it with
  `speed-profile` (otherwise the first minutes run interpreted and scroll janks);
- it keeps a copy of every installed build in `releases/` (gitignored, newest 5, named by date and commit).

Check HOME afterwards: `scripts/home.sh show` (must print `dev.ponytojas.couch/.HomeActivity`).

## Using it

- Up from the dock: the content row (a console that just turned on comes first). Up again: the clock pill.
- Hold OK on a card in the content row for its details (synopsis, cast, "Abrir en ...") and to save it, mark it
  as seen or say it is not for you (the same button takes it back); a short OK opens it directly.
- Clock pill, "Mi lista y buscar": your saved titles and a search that says which of your apps plays each one.
- "Ajustes de couch", Recomendaciones: turn off the apps you have no subscription for.
- Hold OK on a dock app, or MENU, to rearrange and hide apps.
- After 2 minutes without a key (1 / 2 / 5 min / off in "Ajustes de couch") the chrome fades out and only the art stays;
  any key wakes it and does nothing else.

## Backup

`scripts/backup.sh` saves what only lives on the TV (my list, seen and dismissed titles, dock order, hidden and muted apps,
input names) to `backups/` (gitignored); `scripts/restore.sh <file>` puts it back. The TMDB key and the avatar are not in it.

## Secrets and personal data

Nothing personal is in the repo. Both go to couch's private app files through a write-only provider that only the adb
shell may use:

- `scripts/set-tmdb-key.sh`: TMDB key, read without echo, sent through stdin.
- `scripts/set-avatar.sh [png]`: the Memoji/avatar shown in the pill, shrunk to about 160 px.

## Rollback / recovery

couch is the TV's only HOME. If a release misbehaves:

1. `scripts/rollback.sh` reinstalls the newest saved build that differs from the one installed (`scripts/rollback.sh list`
   shows them; `scripts/rollback.sh path/to/apk` installs a specific one). It goes through `install.sh`, so HOME stays couch.
   If `releases/` is empty, rebuild an older commit and run `scripts/install.sh`.
2. `scripts/home.sh show` prints what HOME resolves to; `scripts/home.sh couch` makes couch HOME again if it was reset.
3. couch has a safe mode: after 3 early crashes it starts a minimal screen instead of crash-looping.
4. Last resort, only if you decide so: enable the stock launcher
   (`adb shell pm enable com.google.android.tvlauncher`). Nothing in this repo does this for you.

adb stays enabled on the TV, so all of the above works from the Mac even when the screen is unusable.

## Layout

`:app` is the launcher; `:floor-compose` and `:floor-views` are measurement apps (never HOME; uninstall after use).
Progress, measurements and decisions: `STATUS.md`. Agent rules: `CLAUDE.md`.
