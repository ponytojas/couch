# couch status

## Current phase

Phase 0 done 2026-12-11 (Sony key routing moved to Phase 2, see Probes). Phase 1 (Top Shelf + app grid, tvos-glass)
built 2026-12-12; design critique round 1 (14 items) fixed in round 2, awaiting the next critique pass and user
acceptance. Since 2026-12-12 couch is the TV's HOME (user decision); AT4K was uninstalled.

## Progress

- [x] Phase 0 repo, CLAUDE.md, STATUS.md, .gitignore
- [x] Phase 0 Gradle + Kotlin + Compose skeleton, pinned, `assembleRelease` + `check` pass
- [x] Phase 0 release signing via Keychain
- [x] Phase 0 floor measurements (Compose, Views, AT4K), states (a) and (b)
- [ ] Phase 0 state (c) with app-specific baseline profile (not possible on this TV, see Blockers)
- [x] Phase 0 read-only probes: wm size/density, HOME, HOME_SETTINGS, tv_input, IME, tvx
- [x] Phase 0 deep-link launches (one recommendation per app), HDMI passthrough, `scripts/home.sh`
- [x] Sony remote key routing: dropped 2026-12-12 (user uses only the basic buttons, no quick-action keys)
- [x] Phase 1 Top Shelf + app grid + Continue Watching, launch policy, edit mode (built, critique round 1 fixed)
- [ ] Phase 1 acceptance, then HOME + rollback
- [ ] Phase 2 Inputs, Live TV, rename inputs from the launcher
- [ ] Phase 3 Recommendation rows
- [~] Phase 4 TMDB Trending in Spain: built in round 7, waiting for the user's key (`scripts/set-tmdb-key.sh`)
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

### Phase 1 (2026-12-12), couch release build on the TV

Same protocol both rounds: cold start = 10x (force-stop, `am start -W`, HOME, 2 s); PSS = 3x (force-stop, start, 4 s, keys
right x4, down x3, up x4, left x4 at 0.3 s, 3 s) with `dumpsys meminfo`; jank = `gfxinfo reset`, 2 x (10 right + 10 left at
0.15 s) + 3 down + 4 up, `gfxinfo` summary. Budgets: cold <= 600 ms median, PSS <= 60 MB, janky <= 3%, p95 <= 16 ms.

| Build | Cold median | PSS median | Janky | p50/p90/p95/p99 ms | APK |
|---|---|---|---|---|---|
| Round 1 (commit f5d7f95) | 557 | 53.2 MB | 0.72% | 5/10/11/16 | 793 KB |
| Round 2 (this fix) | 597.5 | 55.8 MB (59.2 / 55.8 / 55.4) | 2.84% (12 of 422) | 5/10/12/28 | 809 KB |
| Round 2, quiet TV, earlier sample | 523 | 43.8 MB | 4.95% | 5/11/14/21 | 809 KB |
| Round 1 build re-measured the same afternoon (noisy TV) | ~665 | 53.4 MB | 3.36% | 5/11/12/25 | n/a |
| Round 3 (critique round 2 fixed), run A (noisy TV: every cold run +100 ms) | 649.5 (first after install 1069) | 52.8 MB (54.8 / 52.8 / 52.8) | 0.24% (1 of 419) | 5/9/11/14 | 822 KB |
| Round 3, run B (quiet TV, minutes later, same APK) | 516.5 | 40.0 MB (40.0 / 40.0 / 38.6) | 0.24% (1 of 419) | 6/9/12/14 | 822 KB |
| Round 4 (critique round 3 fixed), run A (first cold 592, PSS sample high) | 536 | 56.5 MB (57.4 / 56.1 / 56.0) | 0.48% (2 of 418) | 7/10/12/14 | 822 KB |
| Round 4, run B (same APK, right after) | 527 | 42.9 MB (42.7 / 43.0 / 43.0) | 0.48% (2) | n/a/n/a/13/n/a | 822 KB |

The TV is noisy (AT4K busy in the background, video pipeline active): the same round 1 APK measured 665 ms cold and 3.36%
janky later that day, so single runs vary by +-100 ms and +-3 points of jank. First cold start after `adb install` is
always slow (1.0-1.2 s) and counts as one of the ten. Code PSS varies between 2.7 and 12 MB with the JIT/dexopt state.

## Phase 1 decisions (2026-12-12)

- Critique round 1 fixes: grid scrolls by whole rows (`core/GridScroll`, tested) and clamps to the safe area (rows
  fade out over half a tile outside it); shelf and clock fade out while scrolled; glass backdrop = one 1/16-canvas
  (120x67) blurred bitmap per app (`img/Backdrop`, box blur in Kotlin, scrim token baked in at 2 layers, LRU of 12 = ~0.4
  MB), crossfaded with paint alpha (expressive tier) and drawn scaled; glass band behind the grid; restDim 0.6 (style
  package); edit mode names itself ("Arrange apps" + key hints) in the shelf area, moved tile lifts +0.05, others dim to
  restDim^2; content cards get a scrim and a progress bar; permission card is short and lifts; no fake fallback card;
  left column / first card scale from the left edge; gear glyph for Settings; row gap 48 with the label overlaid;
  ellipsis without the stray space.
- Memory: the first backdrop build cost +8 MB PSS (full-screen alpha layers = +17 MB GL, then second decode of other apps'
  banner APKs). Fixes: no `graphicsLayer` alpha layers on full-screen content (ModulateAlpha / paint alpha), one crossfade
  for shelf and edit header, scrim baked into the 120x67 bitmap, backdrop computed from the tile's soft bitmap
  (`Backdrop.offer`) instead of decoding the banner again, image worker threads at background priority.
- The shelf still follows the focused app only in the first row (tvOS behaviour); content of apps in lower rows is
  not shown (the user's Max is in row 2 today). Left as is.

## Round 3 decisions (2026-12-12, critique round 2)

- Style package (commit 82cf407 in the design-styles repo): `layout.rowGap` 48 -> 80 (focus label lives in the gap),
  `layout.shelfHeight` 560 -> 512 (two grid rows + the second row's label stay inside the safe area). `tileApp` and
  `tileCard` unchanged: `ui/Metrics` derives the widths (app tile 313.6 x 180 = 5 columns + gutters fill x80-1840; shelf
  card 404 x 227.25 = 4 across the same width), so grid and shelf share the right edge (item 11).
- Tiles: opaque `surfaceRaised` body at rest (Settings too), one step lighter (`borderStrong`) on focus; dark banners get a
  faint white veil on focus; the banner art alone is dimmed (not the tile). Rest brightness is luminance-aware: mean banner
  luminance is sampled from the soft bitmap already decoded (`Backdrop.offer`, 48x48 grid, no extra bitmap) and the
  rest opacity is capped so the displayed luminance is <= 0.5 x restDim (floor restDim^3). Bright banners (Netflix, Play,
  Living Decor, YouTube) went from ~116 to ~85 of 255 on screen. Edit mode: no extra scale on the moving tile; the others
  sit at restDim alpha.
- Shelf cards: art + progress bar only; the focused card shows title (sm, medium) + episode line (sm, textMuted) on one
  line under it (space.3 under the scaled card). Progress slot is fixed at the bottom (small scrim only when a bar exists).
- Permission card: copy centred, lighter body on focus, hint by state ("Pulsa ↑ y luego OK" in the grid, "OK para permitir"
  on the card). Empty shelf message and the edit-mode header are centred in the free shelf area.
- Backdrop tint: one scrim layer instead of two (art clearly visible; white text still AA over it). Band: one gradient rect
  drawn behind the scrolling content (feather = space.12 on top, no bottom edge), so it covers y=0 when scrolled; the
  earlier sized child was cut by the screen constraints (a bright strip at the bottom on deep rows).
- Grid geometry: `GridGeometry.labelSlot` (overhang + space.3 + one text line); a row fits when tile + label are inside the
  safe area (2 rows unscrolled, label of row 2 ends at 1004 < 1020). Tests updated. Grid focus label sits at overhang +
  space.3 under the tile.
- UI strings are Spanish in `values/strings.xml` (single locale); season/episode code is "T5 E2".
- 14 (progress cards) again uses a temporary local build (`shelf follows row 0 and 1`), not committed:
  `shots/2026-12-12-r3/14-shelf-content-max-temp-build.png`.
- Performance: no new layers or bitmaps. Run A was slow across the board (TV busy), run B met all budgets.

## Round 4 decisions (2026-12-12, critique round 3)

- Rest dim multiplies towards black (draw rect in `color.dark.bg` at alpha 1 - brightness inside the tile clip), not alpha
  over the dark background, so light banners read as resting. Luminance cap lowered to 0.4 x restDim (the cap is
  now `rest x cap / luma`). Shelf cards use the same dim (cards no longer alpha-dimmed); full brightness only on the focused
  card. Cards without progress draw the empty track (`color.dark.border`, `layout.progressHeight`).
- Backdrop: `BoxBlur.compressLuma` maps luminance to 0.08..0.30 (gamma space, 60% of the chroma kept) once at blur time, then
  the baked scrim; a gradient (transparent at 35% of shelfHeight, `color.dark.bg` at shelfHeight, one rect, no layer) fades it
  out and the area below the shelf is plain `bg`. Worst case: pixel luma 0.30 -> 0.141 after scrim (linear 0.0175);
  clock `textMuted` 6.2:1, title `text` 14.1:1 (AA needs 4.5 / 3).
- Labels of first-column tiles/cards are as wide as the lifted bounds (w x focusScale) so they centre on the lifted tile.
- Empty shelf keeps the "Seguir viendo" subtitle; the smudgy blobs were banner-blur contrast and are flattened by the luma
  compression.
- No first-row app has Watch Next content on the TV today (all five show the empty shelf), so no real shelf-card shot.

## Phase 1 redesign: tvOS 26 home (2026-12-12, round 5)

Rebuilt from the rewritten tvos-glass package (Apple's own screenshots as ground truth; side by side in
`shots/2026-12-12-r5/00-side-by-side.png`). Decisions:

- Full-bleed art is the screen: the focused (else first) Continue Watching item's art, decoded 1280x720 RGB_565
  (hardware bitmap, 1.8 MB, `ImageLoader.loadHero`, LRU of 2 = the crossfade pair, WebP on disk), scaled up, sharp. The
  legibility gradients (bottom, behind the title) are BAKED into the pixels once on the worker (`core/Shade`, tested)
  instead of two more full-screen draws per frame. Apps with nothing to show: the banner, blurred (1/16 canvas) and
  enlarged, light variant (`Backdrop.Entry.frost`), with the app name top-left. The Settings tile keeps the last art.
- Title top-left (2xl bold, one sm metadata line), clock = glass pill top-right, no app-name header, no message boxes.
- Cards: `tileCard` 400x225 just above the dock, 4 across from the keyline, one `Canvas` per card (art + scrim +
  progress), decoded at card size, only the visible window composed and appearing 3 frames apart (`STAGGER_FRAMES`).
- Dock: one glass panel (radius.xl, `color.dark.glass`, rim `glassEdge` brightest on top, light blurred copy of the art
  under the glass), its own layer translated with the grid scroll, rounded clip = the layer's (no path clip). Six 252x142
  icons inset 40, row 2 peeks at y 1044 (tokens give rowGap 72; reference 1052).
- Focus: scale 1.2 from the centre, `shadow.focus`, soft diagonal white sheen on the upper part, faint light rim on dark
  icons. NO dimming (restDim 1.0): dim code and luminance-aware rest brightness removed. Rows 2+ name the focused icon.
- Rows 2+: grid scrolls by whole rows (dock with row 0), art crossfades to its blurred darkened copy (`Backdrop.dark`),
  title and cards fade out, clock stays. Edit header sits where the title goes (fades with it when scrolled; the hints
  are therefore not visible while editing in rows 2+, accepted).
- Font Inter 4.1 (OFL), Regular/SemiBold(=medium)/Bold subset to Latin-1 + punctuation + arrows, 122 KB, `res/font`;
  licence in `app/src/main/assets/licenses/Inter-OFL.txt`. Generator learned `border`; `shelfHeight` is gone from code.
- Deviations from the references: icons 16:9 (252x142, Android banners) not 5:3; no "swipe up" hint (D-pad has no
  swipe); the first column scales from the centre (the 40 px dock padding absorbs the 25 px overhang); portrait poster
  art would be centre-cropped (providers here give 16:9); frost is aligned to the screen only while focus is in row 1.
- Measured: the shelf of an app WITH content (HBO Max is now in row 1 of the grid) costs jank on the main thread when
  it appears; before the card stagger, left/right over it gave 6-9% janky (no-content apps 3%); after it 0.4%. Vertical
  scroll (focus row 1 -> 3 and back, keys 0.4 s apart) still shows 25-40% janky frames in a dedicated run even with
  shelf, background and dock disabled (16%), so it is the tile grid scroll itself; not in the standard bench protocol
  (0.15 s keys cut the animation). Open item for the next round.

| Build | Cold median | PSS median | Janky | p50/p90/p95/p99 ms | APK |
|---|---|---|---|---|---|
| Round 5 first cut (before shade bake / card stagger) | 543 | 61 MB (Code 13-14 MB) | 6.75% | 9/12/19/48 | 917 KB |
| Round 5 final, bench2.sh | 522 (first after install 590) | 46.0 MB (46.0 / 46.2 / 45.8) | 0.42% (2 of 480) | 5/8/10/13 | 885 KB |

### Round 6 (2026-12-12): critique fixes and the vertical-scroll jank

Screens in `shots/2026-12-12-r6/` (not committed). Done:

- Rows 2+: the background crossfades to `Backdrop.dark`, the blurred copy of the current hero art (luma range
  0.06-0.60, chroma x1.2, then `color.dark.scrim` baked in), never a flat colour. The hero's disk copy is now UNSHADED
  (`hero3:` cache key): the blurred copies come from the plain art, the legibility shade is baked only into the bitmap
  that is drawn (before, the dark copy inherited the shade = dark band and brown field). Scrolled, only the dark copy is
  drawn (1 image, not 3).
- Banner fallback (`Backdrop.Entry.frost`, apps with no content): 1/8 canvas (240x135) and radius 2 instead of 1/16 and 3;
  dark banners (mean luma < 0.35) are lifted (luma 0.20-0.92) and saturated (chroma x1.8); shade (bottom + title corner)
  baked in. Only banners have a `frost`; hero art has none.
- Dock glass: `Entry.glass` (unshaded blurred copy, luma 0.08-0.55) in screen register under `color.dark.glass`, clipped by
  the panel layer, plus the 1px `glassEdge` rim (brightest on top). No RenderEffect; the same bitmap serves the clock.
- Action cards (permission, safe mode) are normal cards: the app's banner, a local bottom gradient, ONE left-aligned sm
  line (title at rest, `focusedText` while focused), `color.dark.text`. `ShelfCard.Action` lost its `text` field; the
  string `card_perm_hint_grid` is gone.
- Hero art: `WatchNextSource` already prefers `COLUMN_THUMBNAIL_URI` (landscape) and falls back to the poster; the Apple
  TV item's thumbnail itself carries the title, so it stays. `Shade`'s title gradient is now an ellipse (1300 x 440 px
  from the title anchor, flat 0.55 alpha to 55% of its radii, smooth fall) covering the 2-line title, the meta line and
  `space.16`.
- Edit mode: the tile being moved wobbles +-`motion.focusTiltDeg`/2 (infinite transition, one way = `duration.expressive`).
  No new token needed.
- Dark icons: faint `glassEdge` rim at rest (alpha x0.5 = 0.08), full on focus. Focus sheen alpha 0.26 -> 0.34.
- Clock pill: 60 px (`space.12 + space.3`; reference about 58) tall, right edge on the dock's (x 1866), text on the safe
  keyline (horizontal padding `dockPad`), glass fill over the blurred art.
- Row gap = `space.20` (80, not `layout.rowGap` 72): row-2 peek at y 1052 as in the reference.

Vertical scroll jank (focus row 1 -> 3 and back, keys 0.4 s apart, `jank2.sh ud`): 25-40% janky was NOT the grid, the
shelf or the background. Profiling (framestats phases, atrace, bisecting with debug flags, recomposition counters):
every key press's first frame cost 25-37 ms (12-20 ms recomposition + 8-11 ms record) while later frames were 7-10 ms,
and the same code got faster with each press (grid composition 5.4 -> 1.7 ms) = cold, interpreted code. `adb install`
gives no cloud profile, so couch's own classes ran interpreted/JIT-cold; `cmd package compile -f -m speed` alone took the
old code from 33% to 3.1% / 0%. Fix: `app/src/main/baseline-prof.txt` (R8-expanded wildcard over our package; on its own
a fresh install still showed 28%, the bundled profile is too thin) plus `scripts/install.sh`: start couch, walk the
D-pad through rows and shelf (D-pad keys only), wait 25 s for ART's profile saver, `compile -f -m speed-profile`, HOME
(`COMPILE_FILTER=none` skips it, about 1 min in total). Full `speed` was worse for cold start (668 ms). Row
pre-composition and cached label text layouts were tried and dropped (no gain once the code is compiled). A new install
must go through `install.sh`; a bare `adb install` brings the jank back until the next background dexopt.

| Build | Cold median | PSS median | Janky | p50/p90/p95/p99 ms | APK | Vertical scroll (ud) |
|---|---|---|---|---|---|---|
| Round 5 final (HEAD~ of round 6, bare adb install) | 522 | 46.0 MB | 0.42% | 5/8/10/13 | 885 KB | 33-34% (103 frames) |
| Round 6 final, bench2.sh after install.sh | 430 | 50.6 MB (50.9 / 50.5 / 50.6) | 0.00% (0 of 485) | 5/6/7/10 | 900 KB | 0.0-1.0% (3 runs) |

## Round 7 (2026-12-12): clean rest state, content row, pill, TMDB

- Rest (focus in the dock): no cards. Hero = focused dock app's latest Continue Watching item (first app: latest across all
  apps), title/logo top-left, metadata line, "T5 E2 · 56 %" + thin bar, pill, dock. Apps without content: blurred banner +
  app name. Hero follows the dock after `motion.duration.normal` of stillness (debounce); no neighbour prefetch was needed.
- Up from the dock: the dock steps down `Metrics.dockStep` (one grid pitch) with `motion.duration.normal` (graphicsLayer
  translation only) and the content row (`layout.tileCard`) rises with it: permission/safe-mode card, Continue Watching across
  apps (most recent first, 12 max), then TMDB trending recommendations. Up again: the pill. Down returns. Focus model:
  `Zone.GRID / SHELF / PILL` (`FocusNav.revealed`, tested). With an empty row up goes straight to the pill.
- Pill: time (Inter Display) + round avatar, `layout.pillHeight`, focus lifts it like a tile; OK opens a glass panel under it
  ("Ajustes de la TV" = Settings.ACTION_SETTINGS, "Ajustes de couch" = the old settings screen + TMDB key row). Down on the last
  entry or BACK closes it. Settings tile removed from the grid.
- Avatar and TMDB key: `data/Secrets.kt`. Private files in `noBackupFilesDir/secrets` (allowBackup is false anyway), written
  only through `SecretsProvider` (authority `dev.ponytojas.couch.secrets`, exported, `android:permission=android.permission.DUMP`,
  write-only: `openFile` refuses read modes, query/insert/update/delete are no-ops). The adb shell holds DUMP, apps cannot
  (signature|privileged|development). `scripts/set-avatar.sh` (sips -Z 160, stdin) and `scripts/set-tmdb-key.sh` (`read -s`,
  stdin) use `adb shell content write --uri ...`; verified on this TV: the avatar written with `content write` shows in the pill.
  The key is typed on the TV in a small platform dialog (EditText, masked) so no Compose text-input code is shipped.
- TMDB (`tmdb/`): own JSON reader, search (title + year, es-ES), details with images + watch/providers in one call, text-free
  backdrop (iso_639_1 null, best voted), logo (es, en, any; PNG only), trending Spain top 20 filtered to installed providers
  (`ProviderMap`: ids from memory, to be re-checked against `/3/watch/providers/{movie,tv}?watch_region=ES` once a key exists),
  12 h disk cache including misses and key validation (by fingerprint), stale served offline. States none / checking / valid /
  invalid / offline. The user has not entered a key: everything is covered by unit tests with a fake HTTP; on the TV only the
  no-key state was checked (hero shows today's art, no network use).
- Hero treatment with a match: TMDB backdrop (w1280) gets a left-side shade + the bottom fade baked in (`Shade` side mode); the
  logo is drawn aspect-kept in the `layout.heroLogo` box, left-aligned, else the name in Inter Display bold 2xl.
- Font: Inter Display (OFL, Inter 4.1, Latin subset; semibold + bold, 44 KB each) for titles, clock and panel titles.

Hero switching cost (release, after install.sh, TV noisy as usual). Hero decode from the disk cache (fetch-free, crop, shade,
blurred copies, hardware copy; background thread) 114-136 ms warm, 802 ms for the very first one after an uncompiled install.
Fast along the dock = 3 x (5 right, 5 left) with 0.35 s between keys (every stop outlasts the debounce, so every stop switches
the hero): 754 frames, 0 janky, p50/p90/p95/p99 5/6/6/8 ms, PSS 44.3 MB. At most two hero bitmaps are alive (the crossfade
pair), so no budget was missed and the fixed last-watched fallback was not needed.

| Build | Cold median | PSS median | Janky | p50/p90/p95/p99 ms | APK | Vertical (jank2 ud) |
|---|---|---|---|---|---|---|
| Round 7 final, bench2.sh | 443 (432-451) | 48.3 MB (48.3 / 45.1 / 48.4) | 0.00% (0 of 58) | 6/8/9/10 | 962 KB | 0.6% (1 of 168), twice |

## Round 9 (2026-12-12): provider heroes, spacing, smooth hero switch

- Dock apps without Continue Watching: (a) a streaming-provider app shows the top TMDB trending-in-Spain title available on
  it ("Disponible en <Proveedor>"); (b) any other app keeps the picture on screen and only its name changes (font.display);
  (c) the blurred banner only when no hero exists yet. Style PRINCIPLES 2 updated (style repo commit).
- Provider ids now come from `/3/watch/providers/{movie,tv}?watch_region=ES` (cached 12 h), matched by name to a small
  package-to-names table (`ProviderMap.NAMES`); the old ids are only the fallback before the list is fetched.
- Hero title block: token gap (space.4) between logo, metadata, second line and progress bar; the logo is bottom-aligned in
  its box and the box's room is reserved while it loads (no jump).
- Hero switch: the lookup starts at once; the previous art/heading stay up to motion.duration.normal, then the item's own
  art shows and the TMDB art crossfades in once. The whole Continue Watching row is looked up in the background (JSON only,
  cache first); backdrops are prefetched to disk (not memory) for the +-1 neighbour cards.

| Build | Cold median | PSS (3 runs) | Janky | p50/p90/p95/p99 ms | APK | Vertical (jank2 ud) | Fast along the dock (herotest) |
|---|---|---|---|---|---|---|---|
| Round 9, bench2/jank2/herotest | 452 (439-467) | 41.3 / 48.7 / 39.7 MB | 0.00% (0 of 58) | 6/7/9/10 | 962 KB | 0.59% (1 of 169) | 765 frames, 0 janky, 5/7/7/9, PSS 40.1 MB |

## Round 10 (2026-12-12): Apple TV hero, YouTube art policy

- Apple TV failure: the package and name mapping were fine ("com.apple.atve.sony.appletv" matches "Apple TV", "Apple TV+"
  and "Apple TV Plus"). Cause: heroes and recommendations came only from the worldwide top 20 of `/trending/all/week`, which
  rarely contains an Apple TV+ title, so the app had no hero and no cards; and the first dock app always showed the latest
  item of any app, so Apple TV (first) never showed its own. Fix: per provider app the most popular flatrate titles in Spain
  (`/discover/{movie,tv}?watch_region=ES&with_watch_providers=<ids>&sort_by=popularity.desc`, merged, top 4, cached 12 h)
  feed the dock hero and the content-row recommendations; the first app shows the latest item only until focus has left it.
  Names added for Atresplayer and RTVE Play. Tests: ProviderTopTest, ArtPolicyTest.
- `ArtPolicy.LOW_RES` (YouTube, YouTube Music): their items never head the screen with the thumbnail and are not looked up
  on TMDB; hero keeps the previous picture, title in font.display; cards keep the thumbnail.
- Bench (couch as HOME): PSS 51.9-52.6 MB, 0 of 58 janky, 6/7/9/11 ms; herotest 728 frames, 0 janky, 5/6/7/9, PSS 42.3 MB.
  bench2's cold-start numbers are not comparable now (couch is HOME and stays resident; TotalTime 0-85 ms).

## Round 11 (2026-12-12): rest-hero rotation, YouTube title, OK routing

- Bug 1 cause: at rest the dock hero came from `restItem()`, the Continue Watching item of the focused app, and
  `heroOf(item)` for a LOW_RES app returned the item's title (the video title) with `keepArt`. Now the rest hero ignores
  LOW_RES items (`restHero()` in `HomeState`), so YouTube falls to `dockHero()`: only the app name over the previous
  picture. A YouTube card in the content row still shows the video title.
- Bug 2: in the code the dock/grid OK already went `activate() -> launcher.openApp(app)` (the app's leanback launch
  intent, no link); no path sends the hero's deep link from a tile. What can look like it: after a card opens an item
  (`CLEAR_TASK` + link) the app's task keeps that screen, and a plain launch of the app brings that task back (stock
  launcher behaviour, `RESET_TASK_IF_NEEDED`). The routing is now one pure function (`OkRoute`) with a unit test that
  pins "GRID zone = launch the app, SHELF zone = open the card". Not verified on the TV (OK is never pressed there).
- Rotation: `core/HeroRotation.kt` (candidates: first/rest item, own Continue Watching, provider top titles, deduped by
  title, max 10; `RotationTimer` pure timer: key press resets, pause = inactive, prefetch 5 s before the switch),
  `HomeState.rotationScope/rotationDots/rotationTick`, driver loop in `HomeScreen` (500 ms poll, only while rotating and
  resumed), pauses via `onPause`, ↑ row, pill panel, settings, edit mode. Provider discover list 4 -> 8 (cache key
  `top8:` so the old 4-item cache is not reused). Interval in "Ajustes de couch" (OK cycles 30/45/60/off, default 45,
  `Prefs.rotationSeconds`). The next item is looked up and its image prefetched to disk only; the crossfade is the usual
  `Hero.show` (two bitmaps alive at most).
- Dots: bottom-centre just above the dock (tvOS puts its carousel mark there, refs 01/08; under the metadata they
  would crowd the progress bar and the "Disponible en" line). `color.text`, others 40 %.
- Style: PRINCIPLES 2 + forbidden.md + changelog updated in the style repo (own commit).
- Soak (HBO Max resting, rotation 30 s via a temporary uncommitted build, then the release was reinstalled): 5 min,
  about 10 switches, PSS 40.1 -> 38.6 MB, 209 frames rendered, 1 janky (0.48 %), p50/p90/p95/p99 5/8/9/13 ms.
- bench2 (release 979 KB): PSS 47.2 MB, 0 of 58 janky, 5/8/9/11 ms; herotest 725 frames, 0 janky, 5/6/7/9, PSS 34.9 MB.
- Shots: `shots/2026-12-12-r11/` (not committed).

## Round 13 (2026-12-12): Phase 5 hardening, OK start screen, per-app rotation memory

- A: OK on a dock/grid tile launches the app with `NEW_TASK | CLEAR_TASK` after `killBackgroundProcesses` (Prime Video crashes
  on CLEAR_TASK with a live process); ↑-row cards still open their item. B: `RotationMemory` keeps the rotation item per dock
  app (by key, clamped if the list changed); `goHome` clears it; the timer restarts on return. Unit tests for both.
- Crash resilience (TV): `am crash` with couch on top relaunches HomeActivity (new pid), never FallbackHome; 3 early crashes
  give safe mode ("Modo seguro"), a crash after >60 s uptime resets the counter. Shots `shots/2026-12-12-r13/`.
- Failure modes: TMDB calls catch any exception (tests: 401/429/500/503, malformed/truncated JSON, timeout, odd exception);
  cache writes guarded; bodies read bounded; package add/remove/replace receiver refreshes dock and grid; READ_TV_LISTINGS
  revoked on the TV -> restart, "OK para permitir" card and recommendations, no crash (re-granted).
- StrictMode (temporary release build, all penalties logged): no network on main; no violations during focus moves or hero
  switches. Fixed: TmdbCache `mkdirs` in onCreate (250 ms) and `Secrets.tmdbKey()` on main. Left: ~15-20 ms of prefs/file reads
  in Application.onCreate (needed for safe mode).
- Soak 1 h, HBO Max resting, rotation 30 s (temporary build), wander every 5 min: PSS MB 40.5, 40.2, 40.9, 41.6, 42.6, 41.6,
  41.7, 42.0, 41.9, 41.8, 41.8, 42.0, 42.1 (+1.6 MB, steady after 20 min); final TOTAL 41.1 MB; 3802 frames, 19 janky (0.50 %),
  p50/p90/p95/p99 5/6/8/13 ms.
- 20 returns to HOME from our own test app (floor-views, uninstalled after): `am start -W` TotalTime median 64 ms
  (56-78, one 147 ms); gfxinfo over the 20 returns 89 frames, 33 janky (about 1.6 per return, the resume/transition frames).

## Round 14 (2026-12-12): TV inputs in the pill panel

- Pill panel (Zone.PILL, OK on the pill): "Ajustes de la TV", "Ajustes de couch", then the section "Entradas" with the TV's inputs
  (icon HDMI plug / antenna / jack drawn as strokes, name, "Sin señal" and a dimmed row when disconnected, "En espera" for standby).
  The panel still opens on the first settings item, so a double OK never switches input.
- Source: `TvInputManager.getTvInputList()` needs no permission on API 29 (hidden inputs dropped with `isHidden`, label from
  `loadCustomLabel`/`loadLabel`, `getInputState`); channel query for the tuner uses READ_TV_LISTINGS (granted). Registered
  `TvInputCallback` (added/removed/updated/state) from the first frame to `onDestroy`, unregistered there; list reloaded off the
  main thread, debounced 300 ms, and on every panel open.
- Merge (`core/TvInputs.kt`, tested): one tuner entry (first with channels), passthrough inputs in system order, a port input is
  replaced by its HDMI-CEC device child (same screen, better name); user names/hidden flags by input id override the system.
  Saved names of inputs not listed (CEC device off) are kept in prefs, just not shown.
- Launch: ACTION_VIEW, type `vnd.android.cursor.item/channel`, flags NEW_TASK|CLEAR_TOP; HDMI/composite -> passthrough URI, tuner
  -> `content://android.media.tv/channel/<first channel>`, no channel -> tvx LEANBACK launch intent. `resolveActivity` first; if it
  fails a quiet line "No se pudo abrir la entrada" shows 4 s.
- Couch settings: per input a row (OK renames with the on-TV text dialog, empty resets; MENU hides/shows); settings panel now scrolls
  (max 90 % height). `KeyDialog` is built on a generic `TextDialog`.
- TV (read-only checks): `resolve-activity` resolves passthrough, channel and tvx launch intents to `com.sony.dtv.tvx/.MainActivity`.
  Intents not fired in this round (HDMI switching verified by the user on 2026-12-11). Shots in shots/2026-12-12-r14/.
- Bench after install: PSS 37-40 MB, jank 0 % (59 frames), APK 1063 KB.
- Not verified on the TV: couch-settings screen with input rows (would need OK on a panel item), rename dialog, tuner launch,
  no separate fresh-eyes critique subagent was available in this session (self-critique only: panel bottom overlaps the first card
  row slightly while open).

## Round 15 (2026-12-12): Phase 5 finish (README, rollback, size, resume jank)

- README.md (install only via install.sh, secrets scripts, Rollback / recovery). `install.sh` now saves every installed APK to
  `releases/` (gitignored, newest 5, date+commit); `scripts/rollback.sh [list|apk]` pulls the installed APK, compares sha256 and
  reinstalls the newest saved build that differs, through install.sh (HOME kept). Not fired on the TV (would reinstall couch).
- APK 1063 KB -> 972 KB (995,284 bytes before the final build): `armeabi-v7a` ABI only (the TV's abilist; drops arm64/x86 stored
  libs), packaging excludes for androidx licence copies, kotlin_builtins (kotlin-reflect only), DebugProbesKt.bin. Fonts were already
  subsetted (5 x ~41 KB, all used); classes.dex (1.5 MB raw, 788 KB packed) is the bulk. Lint `ChromeOsAbiSupport` disabled for this.
- HOME-return jank: cause found on the main thread, `AppSource.load` (package query + labels for every app) ran in `onResume`.
  Now loaded on IO and applied on main (`refreshApps`). 20 returns from floor-views (uninstalled after): janky frames 29 of 98
  (1.45 per return) before; 21-23 of 41-42 (about 1.1 per return) after, runs of 20. Remaining janky frames are 19-21 ms, GPU
  issue/swap bound (full-screen redraw of hero + blurred backdrop on resume), not main thread. Left as is.
- Overdraw: `debug.hwui.overdraw show` set temporarily and reset to false (verified); the overlay did not render on this user build
  without restarting the process (shots/2026-12-12-r15 show no tint), and force-stopping HOME was not acceptable. Not obtained;
  layers (hero art, scrim, glass bars) are intentional. Left.
- Bench after install: PSS 39.2 MB, HOME unchanged (couch).
- Phase 5 done except the overdraw overlay reading.

## Round 16 (2026-12-12): idle mode, detail sheet, console card

- **Idle mode** (style principle 11, recorded in the style repo with `motion.duration.ambient` 36 s and a rule-break note): after
  1 / 2 / 5 min (default 2, "Ajustes de couch" > "Reposo de pantalla", OK cycles, 0 = off, `Prefs.idleMinutes`) without a key at
  rest (home screen, focus in the first row or the ↑ row/pill, no panel, sheet, dialog or edit mode, couch on top) the chrome
  (dock, grid, ↑ row, pill, title block, dots) fades out as ONE layer (alpha, `expressive` 420 ms; wake `normal`) and the hero art
  drifts: scale 1.00 to 1.08 plus a small pan, 36 s per leg, reversing, `graphicsLayer` only (no recomposition per frame).
  Rotation keeps running (crossfades visible). Low-res kept art (YouTube) and banner-only heroes stay still. Any key wakes and is
  CONSUMED, press, repeats and release (`IdleGate`, tested); volume/power/TV-input keys pass through; HOME (an intent) wakes
  without going to the first app; exact focus is untouched because nothing acts. No wake locks; the system's Ambient Mode
  (dream) started at 5 min and couch simply yielded (resumed=false, idle cleared, back to couch afterwards).
  Idle only counts while the screen is eligible, the clock restarts when it becomes eligible again. Not idle when scrolled below
  the first row (the art is then the blurred copy).
- **Detail sheet**: long OK (repeat 1, `OkPress`: LONG never also SHORT, release without a seen press does nothing) on a Continue
  Watching or recommendation card opens a near-opaque glass sheet: card picture, logo (else title), meta line (year · genres ·
  runtime or "N temporadas" · rating), progress line, synopsis (es-ES, English fallback when empty), top 5 cast, buttons "Abrir en
  <app>" (= short OK) and "Cerrar" (D-pad left/right, OK, BACK closes, focus stays on the card). Data: `/3/{movie|tv}/{id}?language=es-ES&append_to_response=credits`
  via `TmdbService.titleDetails` (12 h cache, stale offline, IO thread, 2 MB body cap). Loading = static skeleton lines; no
  key / offline = the card's own title, picture and an honest line. Hint decision: NO on-screen hint (no unobtrusive spot in
  the row; documented in README "Using it").
- **Console card**: probe findings below. First card of the ↑ row (HDMI plug, name, "Encendida"; custom name wins; hidden inputs
  never), short OK switches to the input (existing InputLaunch path) and removes it; also goes when the device leaves ON, after
  10 min. Transitions only (first list = baseline, an empty list is a failed read). Focus is kept on its card when a card is
  inserted/removed; nothing steals focus or moves the dock.
- **Probe (read-only) which signal means "on"**: `getInputState` of the CEC child inputs (HDMI400004 PS4, HDMI200008 XBOX) is 0
  (CONNECTED) even with the PS4 in standby, so it is useless. The PORT input behind it follows the device: HW5 (port 4, PS4,
  `dumpsys hdmi_control` power_status 1 = standby) reads 1 (CONNECTED_STANDBY); HW3 (port 2, XBOX, power_status 0 = on) reads 0.
  HW4 (port 3, the soundbar, CEC standby) reads 0 and HW2 (port 1, no CEC device) reads 1, so the port state is not a pure CEC
  mirror. couch uses the parent port's state for a CEC child (`SystemInput.power`). The authoritative CEC power_status is only in
  `dumpsys hdmi_control` (DUMP, shell only; the TV polls each device every 60 s) or HdmiControlManager (signature), not
  available to the app. NOT verified: that `onInputStateChanged` fires for the port when a console powers on/off (consoles
  cannot be powered from here); soundbar port may give a false card if it flips standby to on (hide it in settings).
- Tests: `IdleModeTest` (setting cycle, timer, reset on input, waking key consumed incl. repeat/release, back, disabled, not
  eligible), `OkPressTest`, `DetailsTest` (fixtures, ES/EN fallback, cache, offline, errors), `ConsoleWatchTest` (baseline,
  transitions, hidden, custom name, expiry, dismiss, empty list, power merge), `OkRoute` sheet, Prefs idle. All of `spotlessApply
  check test assembleRelease` pass; APK 992 KB.
- TV: idle verified (chrome gone at 2 min, drift, wake key consumed: first RIGHT woke and did not move focus, second moved it);
  sheet verified with `input keyevent --longpress 23` on the first card (opened the sheet, did NOT open HBO Max, D-pad moved the
  button, BACK closed with focus on the card); console card shown through a temporary uncommitted debug hook (XBOX · Encendida).
  Shots `shots/2026-12-12-r16/` (not committed): 02/03 idle, 04 after the system dream, 06/13 sheet, 07 after BACK,
  09/10/11 idle wake sequence, 12 console card.
- Numbers: idle drift 3 min: 8372 frames, 6 janky (0.07 %), p50-p99 5 ms, PSS 46-48 MB (no growth over the 3 min). The planned 10 min
  idle could not be reached: after 5 min without input the system's Ambient Mode (dream) takes the screen and couch yields (not
  changeable, TV settings untouchable), so 10 min of drift was not measured. Rest bench after install: wander 567 frames, 5 janky
  (0.88 %), p50/p90/p95/p99 6/10/11/16 ms, PSS 51.8 MB right after force-stop and keys.
- Not verified on the TV: console power-on/off transitions (fakes only), OK on "Abrir en ..." in the sheet, the rename/1-min setting
  by D-pad, tuner/other launches.
- Not reproduced: two idle waits after a HOME key press did not go idle in the first two attempts (a user remote press is the likely cause;
  with debug logging the clock restarts at HOME and goes idle 2 min later as designed).

## Round 17 (2026-12-12): performance and correctness review

Review of the whole app plus TV measurements, then fixes (commit e14c8b7):

- Idle drift steps about 15 times a second (`DRIFT_STEP_MS`, snapTo on the eased leg) instead of every vsync: the art moves
  under a pixel per frame, so it looks the same. Measured 20 s idle: 321 frames (16 fps), couch 4.6 % CPU, SurfaceFlinger
  3.2 % (before: ~30-60 fps, 17.8 % and 10.4 %).
- TMDB lists (providers, provider tops, trending) reload in `reloadIfStale` once older than `TmdbCache.TTL_MS` (before: only
  at activity creation or a key change, so stale for days); retried after 10 min when nothing came back. A refresh does not
  set the "checking" state; a reload asked for during one runs again right after.
- HTTP: a fully read body is closed, not disconnected (`UrlGet`, `ImageLoader.fetch`), so the TLS connection is reused.
  `TmdbService` fetches details on 4 shared workers; provider tops and trending run at once.
- Apps: `applyApps` compares package, activity, label, banner flag and APK path (`AppEntry.stamp`); `ImageSrc.App` keys
  include the APK path hash, so an updated app gets its new banner and launch activity. The list is saved in prefs
  (`Prefs.apps`) and the first frame uses it; only the first run ever scans in the constructor.
- Clock: driven by TIME_TICK / TIME_CHANGED / TIMEZONE_CHANGED / CONFIGURATION_CHANGED and couch resuming (a coroutine delay
  does not count standby time).
- Detail sheet: `DetailState.card` is what "Abrir en" opens, even when the row changed under the sheet.
- Watch Next changes while another app is on top only mark the row dirty; it is read on resume.
- `Hero.show`: an interrupted crossfade snaps to the new picture (NonCancellable) instead of staying half-mixed (seen in
  code, not reproduced with adb, whose key injection takes ~450 ms).
- Smaller: image loads in flight are shared (`ImageLoader.inFlight`); grid tiles below the dock only measure banner
  brightness (no blurred copies); `Shade.row` hoists per-row maths, skips sqrt outside the ellipse and stops at the
  clear part (`ShadeTest.rowMatchesAlphaEverywhere` checks it against `alpha`); `TmdbCache.trim` drops entries older than
  30 days at start; `heroOf` / `isLowRes` stop rebuilding the installed set per element.
- Kept as is (user decision, commit 2265493): opening an app from the dock kills its background process first.
- Numbers after install: navigation 270-278 frames, 0 janky, p99 10-13 ms (first pass 2.9 % while every banner cache was
  rebuilt under the new keys); cold start 304-332 ms (before 420-608 ms); PSS before 42 MB. `spotlessApply check test
  assembleRelease` pass; HOME unchanged. Pre-review build kept in `releases/couch-20261212-204656-70af9f4.apk`.

## Round 18 (2026-12-16): recommendations that always looked the same

User report: trending and recommended titles never change. Two causes, both fixed:

- **Failed refreshes counted as good.** Out of reach, `TmdbService` serves the expired cache; `loadTmdb` only retried when
  the lists were *empty*, so old lists blocked the next try for 12 h. Happens when the TV wakes before its Wi-Fi. After a
  cold boot the clock also reads 8 April until it syncs (seen in logcat 2026-12-16). Now `TmdbService.unreachable` counts
  unanswered calls and `core/RefreshPolicy` (monotonic clock, tested) retries after 5 s, 15 s, 60 s, then every 10 min, and
  checks again every 30 min while couch is on top (before: only on resume).
- **The source hardly moves.** Weekly trending and a fixed top 8 by popularity. Now daily trending, and 24 titles kept per
  provider, of which `core/DailyMix` shows a different 8 each day (no repeat for 3 days with a full list). Providers take
  turns in the row instead of 8 in a row from the same app.
- Details (art, logo, providers) are cached 3 days instead of 12 h: most of the calls were for data that had not changed.
- `adb logcat -s couch.tmdb` prints one line per load (complete or not, titles per provider; no key, no URL).
- TV: load complete, 7 providers x 8 titles. Navigation, same key sequence: before 486 frames, 0 janky, p99 11 ms; after
  16 of 498 janky on the first pass (new art), then 1 / 0 / 1 of ~500, p99 11 ms. Cold start 332-348 ms (before 325-359).
- Not verified on the TV: the retry with Wi-Fi really down (adb runs over it; covered by JVM tests), and the change of titles
  from one day to the next (JVM tests).
- The TV's address is now 192.168.4.23 (scripts, README, CLAUDE.md).

## Round 19 (2026-12-16): recommendations that open, personal picks, shorter row, new episodes

User approved the four proposals of round 18.

- **Open the title**: matching TMDB's picks with `preview_program` links only covered 6 of 62 cards, so the titles apps
  publish themselves are now a source too (`TmdbService.published`), taking turns with the popular ones. A title only enters
  when TMDB places it in that app. Today: Apple TV 7/7, Prime 3/11, Netflix 3/11; Max publishes nothing, Atresplayer only
  clips, RTVE nothing that matched, Crunchyroll nothing: those cards still open the app. `TitleLinks` matches the same title
  (Spanish or original) without a contradicting type or year. The log line shows `linked=` per app.
- **Personal picks**: TMDB `/recommendations` of the 6 latest watched titles (not YouTube), shared ones first, only what plays
  in an installed app, 8 a day from a larger pool. First after Continue Watching, with "Porque ves X · En <app>".
- **Continue Watching**: 8 cards (was 12). At 95 % a film leaves; an episode only when it is the last one aired, so a series
  comes back when the next one is out. Unknown to TMDB = kept.
- **New episode**: "Nuevo episodio: T3 E9" on the hero line for 14 days, from the day after it aired (`core/Episodes`).
- Focus stays on its card when the row changes under it (`keepingCard`, replaces the console-only index shift).
- TV: navigation 1 / 0 / 0 janky of ~498, p99 11-13 ms, PSS 39 MB, cold start 325-332 ms: unchanged.
- Not verified on the TV: opening a recommended title (no deep links of other apps from here; the Apple TV link resolves to its
  app, the launch path is the Continue Watching one), and the new-episode line (no item had one in the captures; JVM tests).

## Round 20 (2026-12-16): Mi lista, search, seen / not interested, recommendations per app

All five proposals approved by the user. No new element on the home screen: one entry in the pill panel, more buttons in the sheet.

- **Recommendations per app** ("Ajustes de couch"): a muted app stays in the dock but recommends nothing, heads no rest hero and
  does not count as "your app" in search and Mi lista. Netflix is off on the TV (the user has no account).
- **Sheet buttons** (`SheetAction`, `core/SheetNav`): Guardar en Mi lista, Ya la he visto, No me interesa; the same button takes it
  back while the sheet is open. Settings can bring back every seen and dismissed title. On a Continue Watching card the last two
  remove it until it is watched again. Dismissed titles are no seed for the personal picks. Storage: `data/Marks` (prefs).
- **Mi lista y buscar** (pill panel, `ui/BrowsePanel`): TMDB multi search, each title with the app that plays it or "No está en tus
  apps". Saved titles that play here follow Continue Watching; one that was nowhere and arrives goes first in the row for 7 days
  or until opened ("De tu lista · Ya en X"). Saved titles are checked at most every 12 h.
- **Pictures ahead**: hero and card art of the first 60 recommendations go to disk one by one, only after 10 s without a key.
- TV (D-pad): muting Netflix, search, save, remove, dismiss and restore verified; test data removed. First walk over 35 cards with
  prepared art: 13 of 847 janky (1.5 %), against 3.2 % in round 18 (another key sequence, so indicative). Standard walk 1 / 0 / 0
  janky, p99 10-11 ms; cold start 328-336 ms; PSS 45-51 MB (38-41 MB before this round; within the budget of 60).
- Not verified on the TV: the "Ya en X" announcement (needs a title to change platform; JVM tests).

- Critique (independent reader, screenshots only): no blockers. Fixed: sheet buttons in two fixed columns with a faint body, result
  titles at full colour, focus lands on the first result. Left for the user, older than this round: hero title and cards faintly
  visible through the panels (0.96 opacity), thin title logos over bright art.

### Memory of the TV (read-only, 2026-12-16)

2.2 GB total, about 720 MB available, status "normal". "Swap full" is only 100 MB of zram (24 MB physical); load 38 is MediaTek
kernel threads in D state, not CPU (328 % of 400 % idle). Largest: Google Play services 120 MB, system 109, screensaver with its
WebView 160 (cached), Play Store 112 (cached), Netflix 90 (starts itself: `NetflixService` REFRESH_RECO_ROW, service left
running), `dtv_svc` 87, couch 50. The low-memory killer did act at 09:56 when the screensaver started. At the user's request Netflix was
force-stopped (`am force-stop com.netflix.ninja`), not disabled: it started itself at boot and from two scheduled jobs, now gone.
Still stopped after 4 min, about 70 MB more available. Opening it once makes it resident again; the same command stops it.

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
  HDMI port 3 has ARC (soundbar HT-SF150, CEC type 5).
- 2026-12-11 HDMI passthrough (user watched the screen): `ACTION_VIEW content://android.media.tv/passthrough/<url-encoded
  input id>` handled by `com.sony.dtv.tvx/.MainActivity`. With default flags tvx only came to the front and did not
  switch; with `FLAG_ACTIVITY_NEW_TASK|FLAG_ACTIVITY_CLEAR_TOP` (0x14000000) the intent reaches the running instance
  and switches. Both the CEC device input (`.../HDMI400004` -> PlayStation) and the plain port input (`.../HW3` -> HDMI 2,
  XBOX) switched correctly. Port mapping confirmed from `TvInputHardwareInfo`: HW2..HW5 = hdmi_port 1..4.
- 2026-12-11 Deep links (user watched the screen; one preview program per app, then HOME):
  - Link formats: Netflix `http://www.netflix.com/title/#Intent;...component=...` (parseUri); Prime `intent:#Intent;
    component=...;S.<deep link extra>;end` (parseUri, link in an extra); Max, RTVE, Atresplayer, Apple TV plain https
    (`ACTION_VIEW` + `setPackage`). All 14 Watch Next rows are plain https. Channel `app_link_intent_uri`: intent: for
    Netflix, tvx, Prime, RTVE; https for Apple TV, Atresplayer, Max.
  - If the target app already has a task, `NEW_TASK` alone only brings it to the front and the link is lost (filterEquals
    ignores extras; the task is restored even after its process died). `NEW_TASK|CLEAR_TOP` delivered to Netflix only.
  - Working strategy for every app tested: from HOME, `ActivityManager.killBackgroundProcesses(pkg)` (normal permission
    KILL_BACKGROUND_PROCESSES; `am kill` equivalent), then start with `FLAG_ACTIVITY_NEW_TASK|FLAG_ACTIVITY_CLEAR_TASK`.
    Results: Max -> title, Atresplayer -> trailer, Apple TV -> title, RTVE -> title (via the new app, below).
  - Prime Video crashes with `CLEAR_TASK` while its process is alive (`IllegalStateException: Expected context to be
    null` in `com.amazon.ignitionshared.MainActivity`); cold start with the link -> profile picker -> the title. Kill the
    background process first, always.
  - Netflix: the link opens the app, but the user has no Netflix account (login screen): hide the Netflix
    recommendation row by default for this user.
  - RTVE: `com.rtve.androidtv` (8.1.9) is the legacy app and now asks to install the new RTVE Play app
    `rtve.tablet.android` (installed by the user 2026-12-11, has LEANBACK_LAUNCHER). The new app resolves `play.rtve.es`
    links and opened the title. Rows and Watch Next from the legacy package must launch in `rtve.tablet.android` when it
    is installed (per-package redirect), and the legacy app should be hidden from the dock.
- 2026-12-11 Remote: Bluetooth "SONY TV VRC 001" (`/dev/input/event3`); also `mtkinp_ir_events`. A first `getevent`
  capture saw KEY_PLAY (scan 000c00b0), KEY_PLAYPAUSE (000c00cd), KEY_HOMEPAGE (000c0223) only; output was lost to
  buffering and a pty retry recorded nothing. Key routing will be measured from couch's own key log in Phase 2.
- 2026-12-11 `scripts/home.sh show|at4k|couch`: `set-home-activity` re-set AT4K and HOME resolved to it; `couch` refuses
  while couch is not installed.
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

1. tvos-glass style package from the user's Apple TV references (blocks Phase 1 visual work).
2. Phase 1: Top Shelf + app grid (tvOS layout), Continue Watching, HOME + rollback; launch via the per-app strategy above.

- 2026-12-12: backdrop luminance compression bounded the chroma offset (saturated low-luma pixels showed as blue dots on the AT4K backdrop); regression test in BoxBlurTest.

### Round 14 follow-up (2026-12-12)

- Settings panel and pill panel are now near-opaque (`surface` at 0.96 alpha, hairline rim), clipped to their
  bounds, scrolling inside; nothing from the row, dock or hero shows through. The pill panel is capped at 55% of the
  height so it ends above the first content row.
- Removed the obsolete "Launcher" section of the settings panel (row, action, strings, home.sh at4k hint). The
  crash-loop card (`card_switch_*`) still uses `Launcher.switchLauncher()`; left as is.
- Two unnamed inputs with the same label get the port appended ("Juego · HDMI 2"); `TvInput.display`, tests in
  TvInputsTest. The rename dialog still starts from the real name. Shots 10-14.
