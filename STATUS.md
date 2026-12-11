# couch status

## Current phase

Phase 0 (repo, toolchain, probes, baselines): implemented and reviewed 2026-12-11; Compose chosen. Remaining
Phase 0 probes (deep links, passthrough, Sony keys, `home.sh`) carry into the next round. Phase 1 not started
(needs the tvos-glass style package).

## Progress

- [x] Phase 0 repo, CLAUDE.md, STATUS.md, .gitignore
- [x] Phase 0 Gradle + Kotlin + Compose skeleton, pinned, `assembleRelease` + `check` pass
- [x] Phase 0 release signing via Keychain
- [x] Phase 0 floor measurements (Compose, Views, AT4K), states (a) and (b)
- [ ] Phase 0 state (c) with app-specific baseline profile (not possible on this TV, see Blockers)
- [x] Phase 0 read-only probes: wm size/density, HOME, HOME_SETTINGS, tv_input, IME, tvx
- [ ] Phase 0 remaining plan probes: intent_uri launches, passthrough `am start`, Sony key routing, `home.sh`
      (deliberately skipped this round: out of the authorized scope)
- [ ] Phase 1 Dock + Continue Watching + HOME + rollback
- [ ] Phase 2 Inputs, Live TV, Sony keys, rename inputs from the launcher
- [ ] Phase 3 Recommendation rows
- [ ] Phase 4 TMDB Trending in Spain
- [ ] Phase 5 Hardening and polish

## Decisions

- 2026-12-11 Kotlin + Compose for the launcher UI (user decision after the floor numbers below: Compose costs
  ~5-8 MB PSS and ~55-120 ms cold start over Views, still ~4x lighter than AT4K). Image memory is the real
  budget risk; measured every phase.
- 2026-12-11 Layout follows the Apple TV hardware home screen (tvOS), not the Apple TV app: Top Shelf at the
  top shows the focused app's Continue Watching / recommendations; rounded app-icon grid below; TMDB trending
  as its own tile. Own assets only (no Apple fonts, icons or wallpapers).
- 2026-12-11 Inputs can be renamed in the launcher (user requirement): CEC/custom labels are used when the TV
  provides them; a user label stored in couch's preferences, keyed by TV input id, always wins. Also hide an
  input. Phase 2.
- 2026-12-11 Pinned: Gradle 9.9.4 (wrapper, distributionSha256Sum b2e9488498a2495d12f499d55c9a16fc48b1961ef051d384e13276e333de9f9b),
  AGP 9.5.3 (built-in Kotlin), Kotlin Compose compiler plugin 2.5.0, Compose BOM 2026.12.00 (ui/foundation/runtime 1.13.1),
  activity-compose 1.13.0, profileinstaller 1.4.1, Spotless 8.12.0, ktfmt 0.64 (kotlinlang style). See `gradle/libs.versions.toml`.
- 2026-12-11 compileSdk 37.2 (androidx core 1.19 / Compose 1.13.1 require >= 37.1); minSdk 26; targetSdk 29.
  Lint disables ExpiredTargetSdkVersion and OldTargetApi (sideloaded TV app); warnings are errors.
- 2026-12-11 Release: R8 + shrinkResources, not debuggable, signed with `~/.android/couch.jks`; password from
  Keychain `couch-keystore`/`couch` (or env COUCH_KEYSTORE_PASSWORD) at build time.
- 2026-12-11 `:app` has no HOME intent filter yet and was never installed on the TV.
- 2026-12-11 Gradle only for the build; no Gradle-less script (plan section 1 superseded by the Kotlin choice).

## Measurements

Dated 2026-12-11, Sony BRAVIA UR3 (API 29, 32-bit userspace armeabi-v7a), release builds. Cold start = `am start -W`
TotalTime in ms, 10 runs, force-stop + HOME between runs. PSS in KB, median of 3 launches (force-stop, start, 5 s).
Jank = `gfxinfo` after 40 D-pad keys (2 x 10 right + 10 left, `sleep 0.15` between, ~24-26 s wall per burst, so the real
cadence is slower than 150 ms because each `input` spawns a process). Raw logs were kept in the scratchpad only.

(a) = right after `adb install` (the TV already dexopts at install: status speed-profile, reason install, for both apps).
(b) = after `cmd package compile -m speed-profile -f`.

| App / state | Cold median | Cold p90 | PSS total | Java | Native | Code | Graphics | Frames | Janky | p50/p90/p95/p99 ms | APK |
|---|---|---|---|---|---|---|---|---|---|---|---|
| Views (a) | 232 | 240 | 16554 | 984 | 4912 | 880 | 4092 | 645 | 0 (0.00%) | 5/5/5/5 | 22850 B |
| Views (b) | 226.5 | 233 | 15663 | 984 | 4876 | 196 | 4092 | 651 | 0 (0.00%) | 5/5/5/5 | 22850 B |
| Compose (a) | 349 | 356 | 20626 | 1828 | 6280 | 2040 | 3880 | 428 | 7 (1.64%) | 5/9/11/18 | 893538 B |
| Compose (b) | 282 | 298 | 24114 | 2408 | 5880 | 5416 | 4408 | 430 | 0 (0.00%) | 5/6/6/8 | 893538 B |
| AT4K (as is) | 409 (non-zero runs, n=5) | 477 (n=5) | 104936 | 9672 | 47476 | 12268 | 26680 | 986 | 109 (11.05%) | 7/18/20/26 | n/a |

Notes: AT4K cold start: every second run reported TotalTime 0 (the system restarts the HOME app right after
force-stop, so `am start -W` hit a running instance); the table uses the five non-zero runs (477, 409, 409, 422, 408).
AT4K PSS and jank were taken on its own HOME screen with D-pad left/right only. State (c) was not measurable.
`:app` release APK 713306 B. Compose APK already embeds the libraries' baseline profile (assets/dexopt/baseline.prof, 4256 B).

## Probes (read-only)

- `wm size` 1920x1080 (physical); `wm density` physical 320, override 290 (effective 290 dpi, so 1 dp = 1.8125 px,
  UI canvas 1059 x 596 dp). No overscan/cutout lines in `dumpsys display`; one mode 1920x1080@60.
- HOME resolves to `com.overdevs.at4k/.MainActivity` (AT4K).
- `android.settings.HOME_SETTINGS` resolves to `com.google.android.permissioncontroller/com.android.packageinstaller.role.ui.HomeSettingsActivity`
  (not started).
- Default IME: `com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME`.
- Live TV `com.sony.dtv.tvx`: LEANBACK_LAUNCHER resolves to `com.sony.dtv.tvx/.MainActivity`; no plain LAUNCHER activity.
- tv_input: HDMI hardware (type 9) HW2-HW5 = HDMI ports 1-4 (`com.sony.dtv.tvinput.external/.ExternalTvInputService/HW2..HW5`);
  HW6 hardware type 3 (composite/AV). CEC device inputs `.../HDMI200008` (port 2, "XBOX") and `.../HDMI400004` (port 4, "PlayStation 4").
  Tuner inputs `com.sony.dtv.tvinput.tuner/.DvbTerrCableInputService/HW0`, `.DvbGenSatInputService/HW0`, `.DvbPrefSatInputService/HW0`,
  `.DvbOpv1InputService/HW0`, `.DvbRegionAnalogInputService/HW1`; VLC `org.videolan.vlc/.PreviewVideoInputService`.
  States at probe time (0 connected, 1 standby, 2 disconnected): HW2 1, HW3 0, HW4 0, HW5 1, HW6 2, HDMI200008 0, HDMI400004 0.
  HDMI port 3 has ARC (soundbar HT-SF150, CEC type 5). Passthrough `am start` was not tried.
- Device is user build, shell uid, not rooted (`ro.debuggable=0`).

## Validation log

- 2026-12-11 `./gradlew assembleRelease` OK; all three APKs verified with apksigner (cert CN=couch, SHA-256 8c1f65da...a084).
- 2026-12-11 `./gradlew check` OK (Spotless + lint, warnings as errors).
- 2026-12-11 TV: both floor apps installed, measured, uninstalled; `pm list packages dev.ponytojas` empty; HOME resolves to AT4K.

## Blockers

- Baseline profile generation (androidx.baselineprofile / BaselineProfileRule) needs a rooted device on API 28-32 and the
  TV is a non-rooted user build on API 29: state (c) not obtained. Options later: API 33+ emulator or userdebug device,
  or a hand-written `baseline-prof.txt`.
- Style package tokens (tvos-glass) still needed before Phase 1 visual work.

## Next

1. Coordinator reviews and commits; decide Compose vs Views (see report).
2. Remaining Phase 0 probes (deep links, passthrough, key routing, `home.sh`).
3. Phase 1.
