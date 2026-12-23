# Test report — TellyBari 1.0.0-rc.1 (local release candidate)

Date: 2026-12-07. Everything below was actually run; where it ran is stated for every item.
Nothing here was tested on physical Android TV hardware, on Android 8–12, or with TalkBack.

Devices used:
- **Pixel 6** (oriole), Android 17 / API 37, Wi-Fi, gesture navigation — the maintainer's phone over USB.
- **Google TV emulator** `TellyBari_GoogleTV_1080p` — API 36 Google TV x86_64 image, 1920×1080 @ 320 dpi, software
  rendering (`-gpu guest`), host network. Emulator results are **not** physical-TV results.
- **JVM / Robolectric** on the development machine (Fedora, 16 cores).

## 1. Automated tests

Command: `./gradlew clean testDebugUnitTest :core:parsing:test lintDebug assembleDebug assembleRelease` on `develop` (final run). All pass.

| Module | Tests | Result | Notes |
|---|---:|---|---|
| `:core:parsing` | 61 | pass (1 skipped) | M3U (malformed, Unicode/Bengali, real excerpt), names, identity/grouping, numbering, XMLTV, EPG matching, search folding. Skipped test needs the real playlist via env var (run once by the data engineer: passed). |
| `:core:data` | 45 | pass (1 skipped) | Room (in-memory), refresh incl. 304 / oversized / invalid / empty, merge preserving favorites & numbers, disappearing/returning channels, search & facets, stream health, settings persistence & corruption, backup round-trip & rejection, EPG import & atomicity, parental-lock regressions. Skipped: real-guide test (env var). |
| `:core:playback` | 64 | pass | Failure classification, retry/recovery policy, MIME inference, URL redaction, buffer profiles, latest-request-wins, health reporting; 19 tests drive a real ExoPlayer against MockWebServer + committed HLS/TS fixtures; redirect regression. |
| `:core:designsystem` | 29 | pass | 7 logic tests + 22 Roborazzi screenshot tests (TV + phone) verified against baselines. |
| `:core:ui` | 36 | pass | WatchViewModel: first launch, fallback, offline/online, resume, start-up modes, zapping (wrap, rapid, filters), numeric entry, background/foreground, history, sleep timer, favorites, parental PIN, media-session skip, recovery retries, background-playback regressions. |
| `:feature:tv` | 50 | pass | TvKeyMapper (26: click vs long-press, repeats, overlays never zap, Up/Down zap on the error panel, Back), guide layout (12), 12 Roborazzi screenshots. |
| `:feature:mobile` | 48 | pass | Layout geometry, gesture classification, guide timeline, reorder logic, formatting (37) + 11 Roborazzi screenshots. |
| **Total** | **333** | **all pass** (2 skipped: need real-data env vars) | |

Instrumented: `:core:playback:connectedDebugAndroidTest` — 4 tests, all pass, on the **Pixel 6** (local fixture
streams over USB-forwarded HTTP).

Lint (`lintDebug`): 0 errors in every module. Remaining warnings: dependency-version notices (Kotlin 2.5.0 deliberately
not adopted, DECISIONS.md D4; test-only libraries) and the xhdpi-only TV banner (Android TV convention).

## 2. Device tests

### Google TV emulator — release build, remote keys only (`adb shell input keyevent`)
Acceptance flow from the product brief (§43), all passed:
1. Install → 2. open from the TV launcher (`LEANBACK_LAUNCHER`) → 3. a live channel played automatically
   (first launch ≈6.1 s from launch to first frame, including download and import of 11,423 channels)
   → 4. Up/Down changed channels (banner instantly, black shutter + "Connecting…", no frozen frame)
   → 5. Left opened the channel list focused on the playing channel → 6. D-pad moved without changing the channel
   → 7. OK selected → 8. back to full screen with banner → 9. long-press OK → "Added to Favorites"
   → 10. Back twice → TV home; reopen → resumed the same channel (first frame 1.6 s).
- Home pressed one second into first launch: the playlist finished importing in the background, **no stream started**
  until the app was reopened (review fix H2).
- The TV engineer's broader emulator pass (sidebar filters, quick actions, guide, home/browse, search, settings, PIN,
  backup to Downloads and restore, numeric entry, sleep/wake, Bengali, Simple Mode, 720p tvdpi): docs/tv-ui.md.

### Google TV emulator — TV review 2 fixes (debug build `1.0.121-debug`, branch `feature/tv-review2-fixes`, 2026-12-07)
Remote keys only (`adb -s emulator-5554 shell input keyevent`, `--longpress` for hold OK), real IPTV-org list, logcat for
playback. Full list of what was pressed and seen: docs/tv-ui.md › Testing › "TV review 2 fixes". In short, verified:
H1 (last favourite removed inside Favorites → focus on the Lists column, Down works), H2 (controls still open at ~9 s,
gone by ~10.5 s; Right ~0.5 s after the hide ignored, later Right opens Options; new legend), H3 (zap onto dead channel 17
→ countdown → logcat `play: ch 18`; typed "17" → panel without countdown; setting Off → no skip; back On → skips;
fresh install → Back opens "Exit TellyBari?" on *Keep watching*, Back stays; Simple Mode tip on the first banner of three
launches, not the fourth), M1/L2 (footer and star texts follow the row, undo toast), M2, M3 (Simple Mode list wraps
"NBC Sports NOW"), M4 (Options' last row and Settings › General clear of the bottom edge, fades), M5 (language change
returns to Settings › General › App language with a toast, both directions), M7 (keycap hints), L1 (guide ring at once),
L3 (Bengali PIN title with Latin "4", section names, Latin digits in counts), L4 (Simple Mode banner on a solid scrim),
L5 (Back strip shows [OK] Try again; OK → logcat `retry: ch 17`). Note: Back on live TV now asks before exiting by
default on TV (step 10 of the acceptance flow above was run before this change).
New real-app screenshots in docs/screenshots/tv/: `first_launch_simple_mode_tip_1080p`, `playback_controls_1080p`,
`channel_error_1080p`, `channel_error_zap_countdown_1080p`, `channel_error_back_strip_1080p`, `exit_confirm_default_1080p`,
`settings_skip_failed_channels_1080p`, `sidebar_footer_remove_hint_1080p`, `sidebar_star_focused_1080p`,
`sidebar_last_favorite_removed_1080p`, `quick_actions_bottom_1080p`, `settings_general_bottom_1080p`,
`settings_language_changed_bengali_1080p`, `pin_set_bengali_1080p`, `banner_simple_mode_1080p`,
`sidebar_simple_mode_1080p`, `guide_initial_focus_simple_mode_1080p`.
Not run on the emulator for these changes: 640 × 360 dp and 720p tvdpi canvases, CH+/CH− and media keys, a non-default
button mapped to Favorite, TalkBack.

Automated (JVM, this machine, same date): `./gradlew testDebugUnitTest :core:parsing:test -Proborazzi.verify=true` —
:core:parsing 61 (1 skipped), :core:data 53 (1 skipped), :core:playback 73, :core:designsystem 29, :core:ui 54,
:feature:tv 82 (incl. 28 Roborazzi renders: 4 new, 18 re-recorded for the intended changes — keycap hints, two-line
names, list padding and fades, the controls' legend — and 6 unchanged),
:feature:mobile 91 with **3 failures**: `guide_phone_font13`, `guide_phone_font15`, `guide_phoneLandscape_font20` differ
only in the programme times drawn from the device clock (time-of-day dependent; phone UI not touched by this branch).

### Google TV emulator — TV review 3 fixes (debug build, branch `feature/tv-review3-fixes`, 2026-12-07)
Remote keys only (`adb -s emulator-5554 shell input keyevent`, `--longpress` for hold OK); held Up/Down through a virtual
USB keyboard registered with the device's `uinput` tool, so Android generated real auto-repeats. Real IPTV-org list,
logcat for playback. Full list of what was pressed and seen: docs/tv-ui.md › Testing › "TV review 3 fixes". In short,
verified: H1 (Bengali, Simple Mode, dead channel 17 as the only favourite: [▲][▼] still shown, Up → logcat `play: ch 19`
with the one-time message, Up again → 20 without it, no Favorites chip; Simple Mode off → All channels), M1/L2 (Simple
Mode guide: one button row, one summary line naming "Tomorrow", four full rows, All channels opened on the playing 1180,
rings not clipped), M2, M3/L1, M4 (Bengali "আর 10 মিনিট", "4 সেকেন্ডে", "20 / 11423"), M5, M6 (press = one row; ~3.5 s
hold moved 1181 → 1595, header followed), L4, L5, L6, L8 and the Bengali wording. Not verifiable on a debug build: L3 (the
update row is hidden when the build cannot update itself; unit-tested). The emulator once stopped delivering D-pad
arrows to all apps during the run; a cold boot fixed it (KNOWN_ISSUES).
New real-app screenshots in docs/screenshots/tv/: `simple_mode_dead_favorite_hints_bengali_1080p`,
`simple_mode_dead_favorite_all_channels_bengali_1080p`, `guide_simple_mode_all_channels_1080p`,
`guide_simple_mode_tomorrow_1080p`, `channel_error_grid_bengali_1080p`, `banner_connecting_no_live_1080p`,
`banner_bengali_latin_minutes_1080p`, `quick_actions_status_rows_1080p`, `sidebar_held_down_position_1080p`,
`sidebar_toast_beside_list_bengali_1080p`, `search_typing_bengali_1080p`, `settings_easier_section_1080p`,
`settings_easier_simple_mode_1080p` (four screenshots with video are stored with a 256-colour palette to keep them small).
Not run on the emulator for these changes: 640 × 360 dp and 720p tvdpi canvases, CH+/CH−, physical remotes, TalkBack.

Automated (JVM, this machine, same branch): `./gradlew testDebugUnitTest :core:parsing:test -Proborazzi.verify=true` —
all pass, 538 tests: :core:parsing 61 (1 skipped), :core:data 56 (1 skipped), :core:playback 73, :core:designsystem 29,
:core:ui 67, :feature:tv 96 (incl. Roborazzi: 9 baselines re-recorded on purpose — error panel ×5 for the two-by-two
hints, the connecting banner without LIVE, Options ×3 for the status lines and the edge fade), :feature:mobile 156
(phone baselines unchanged; the clock-dependent guide renders happened to pass at this time of day).
`./gradlew :feature:tv:lintDebug :core:ui:lintDebug :core:designsystem:lintDebug`: no issues. Recompiling every touched
module (main and unit-test sources): no compiler warnings.

### Google TV emulator — TV review 4 fixes (debug build `1.0.181-debug`, branch `feature/tv-review4-fixes`, 2026-12-07)
Remote keys only (`adb -s emulator-5554 shell input keyevent`, `--longpress` for hold OK), text via `input text`; a fresh
install of the debug app (first launch auto-played 1180), real IPTV-org list, logcat for playback. Full list of what was
pressed and seen: docs/tv-ui.md › Testing › "TV review 4 fixes". In short, verified: M1 (moving onto the star then
reopening → Pause; Next activated → reopens on Next; star activated → reopens on Pause; Simple Mode → Pause), M2 (guide on
Favorites, OK on 1180 with All channels as the list → no message, Down → logcat `play: ch 1179`; News as the list, OK on
1181 → "Up/Down now goes through: Favorites" + "Showing: ★ Favorites"; Settings › General shows the list in use and "When
TellyBari starts: All channels"; choosing All channels applies), M3 (Text size Normal / Large / Extra large; Extra large
and Simple Mode + Extra large, also in Bengali: Settings, channel list, Options, guide, Search, number entry, failed
panel; Simple Mode offers Large / Extra large only), M5 / L11 (header, footer "[OK] … · [Back] Search", search bar "[Back]
Close", whole rows; Bengali too), L6, L7 (Bengali summary in full at Extra large), L8, L9, L10, L12, About logo (scrolled to
the last row). Not verifiable on a debug build: M4 (update row hidden; the Bengali strings were checked in the APK with
`aapt2 dump resources`). The emulator stopped moving focus on D-pad arrows in every app right after the in-app switch to
Bengali (Back still worked; dumps in docs/tv-ui.md); `adb reboot` fixed it (KNOWN_ISSUES).
New real-app screenshots in docs/screenshots/tv/: `controls_moved_onto_star_1080p`, `controls_reopen_on_pause_1080p`,
`guide_tune_updown_now_favorites_1080p`, `settings_updown_list_in_use_1080p`, `settings_text_size_choices_1080p`,
`sidebar_header_footer_back_search_1080p`, `sidebar_search_bar_back_close_1080p`,
`quick_actions_first_row_status_lines_1080p`, `channel_error_countdown_xl_simple_1080p`, `sidebar_xl_whole_rows_1080p`,
`guide_xl_simple_compact_1080p`, `search_xl_whole_rows_1080p`, `settings_about_logo_xl_1080p`,
`sidebar_xl_simple_bengali_1080p`, `settings_skip_failed_bengali_xl_simple_1080p`,
`settings_text_size_simple_bengali_1080p` (stored with a 256-colour palette).
Not run on the emulator for these changes: 640 × 360 dp and 720p tvdpi canvases, physical remotes, TalkBack, a release build.

Automated (JVM, this machine, same branch): `./gradlew testDebugUnitTest :core:parsing:test -Proborazzi.verify=true` —
all pass, 580 tests: :core:parsing 61 (1 skipped), :core:data 56 (1 skipped), :core:playback 73, :core:designsystem 29,
:core:ui 72, :feature:tv 126 (incl. Roborazzi: 18 new Extra large renders `xl_*` — banner, channel list, Lists column,
error panel, Options, controls, channel info, Home, number entry, start-up, exit, PIN, update popup; Bengali and Simple
Mode among them — and 11 baselines re-recorded on purpose: the channel list ×5 for the header / footer, the error panel ×3
for the countdown, Options ×2 for the status lines, channel info for the scrolling dialog), :feature:mobile 163 (phone
baselines unchanged; the clock-dependent guide renders happened to pass at this time of day). New unit tests:
`ControlsStartTest` 7, `TextSizeChoiceTest` 3, `WholeRowsTest` 3 (Robolectric; fails without `WholeRows`),
`LineupsTest` +2, `WatchViewModelTest` +3; `QuickActionsStartTest` rewritten (4).
`./gradlew :feature:tv:lintDebug :core:ui:lintDebug :core:designsystem:lintDebug`: no issues. Recompiling every touched
module (`:core:model`, `:core:designsystem`, `:core:ui`, `:feature:tv` main and unit-test sources, `:feature:mobile` main;
`--rerun-tasks`): no compiler warnings.

### Google TV emulator — channel categories and Search Back (debug build `1.0.205-debug`, branch `feature/channel-categories`, 2026-12-08)
Remote keys only (`adb -s emulator-5554 shell input keyevent`), real IPTV-org list, the app's database pulled with
`run-as … cat` and read with sqlite on the host. Full list: docs/tv-ui.md › Testing › "Channel categories and Search
Back". In short, verified: the **upgrade** from `1.0.181-debug` (installed with `install -r` over its data) re-imported
the built-in list ~10 s after the first start (logcat `Updated(itemCount=11423)`) and the database then held exactly the
16 curated ids, e.g. `20minutestv.fr` general → news, `2x2.ru` entertainment → kids, `48hours.us@us` series →
documentary, as in the asset; the switch is **off by default** (Settings › Channels, Lists column, channel info, Home);
**on** shows the 16 categories in display order with General last and channel 2144 "20 Minutes TV" as News; turning it
**off while News was the Up/Down list** showed "Channel categories are off — showing all channels" and Down went to 2143
(entertainment) — All channels; **Back from Search** returns to the search bar (or the Lists column's "Search channels");
a **fresh install** imported once and auto-played. Found and fixed during the run: "Parliament & government" was cut in
the Lists column. New screenshots in docs/screenshots/tv/: `sidebar_lists_categories_off_1080p`,
`settings_channel_categories_off_1080p`, `sidebar_categories_curated_1080p`, `channel_info_curated_news_1080p`,
`settings_categories_turned_off_toast_1080p`, `search_back_to_search_bar_1080p`, `search_back_to_lists_column_1080p`
(256-colour palette). Not run on the emulator: Bengali / Simple Mode / Extra large with the new switch, 640 × 360 dp and
720p tvdpi, the parental-lock carry-over (unit-tested), a release build. The phone was not used (Robolectric only).

Automated (JVM, this machine, same branch): `./gradlew testDebugUnitTest :core:parsing:test -Proborazzi.verify=true` —
all pass, 619 tests: :core:parsing 67 (1 skipped), :core:data 62 (1 skipped), :core:playback 73, :core:designsystem 29,
:core:ui 80, :feature:tv 133, :feature:mobile 175. New: `CategoryTaxonomyTest` 6, `CuratedCategoriesTest` 6,
`CategoryListsTest` 4, `WatchViewModelTest` +4, `ChannelSidebarFocusTest` +4, `TvNavigatorTest` +1,
`CategoriesPhoneTest` 5 (the guide test fails without the change). Existing tests updated: `PlaylistRefreshTest` (the
built-in list's categories are now folded: "General;News" → news, "Undefined" → general), `LineupsTest` (display order),
four `WatchViewModelTest` cases that use a category list turn the switch on, `bengali_numbersUseLatinDigits` turns it on.
Roborazzi: TV +2 renders (`sidebar_filters_categories_off`, `channel_info_categories_off`), no TV baseline changed;
phone +1 render (`category_picker_phone`) and 3 baselines re-recorded on purpose (`channel_info_sheet_phone_font20`,
`settings_channels_phone_font20`, `home_phone`); the clock-dependent phone guide renders passed at this time of day.
`./gradlew :core:data:lintDebug :core:ui:lintDebug :feature:tv:lintDebug :feature:mobile:lintDebug :app:lintDebug`: no
issues in `:core:ui`, `:feature:tv`, `:feature:mobile`; the 5 warnings in `:core:data` (the update repository's
SharedPreferences) and 8 in `:app` (dependency versions, icon density folders) are in files this branch does not touch. Recompiling every
touched module's main and unit-test sources (`--rerun`): no compiler warnings.

### Google TV emulators — TV review 5 fixes (debug build `1.0.218-debug`, branch `feature/tv-review5-fixes`, 2026-12-08)
Two emulators, remote keys only (`adb -s <serial> shell input keyevent`, `--longpress` for hold OK): `emulator-5554`
(`TellyBari_GoogleTV_1080p`, 1920 × 1080 @ 320 dpi) and `emulator-5556` (`TellyBari_TV_LowEnd`, 1280 × 720 @ 213 dpi,
1 GB, 2 cores); real IPTV-org list; screenshots and `uiautomator dump`. Full list: docs/tv-ui.md › Testing › "TV review
5 fixes". In short, verified on the emulator: removing the top, bottom and last favourite inside Favorites keeps focus
on the list (A); Simple Mode switches Up/Down to favourites at the second working favourite and says so once, Settings ›
General then reads Favorites (B); Back in the guide's grid → "Now", Down → the same programme, Back again closes (C);
the focused grid node is clickable and described with channel, programme and time (D, text from `uiautomator dump`);
looking at Favorites does not change Up/Down, OK in Recently watched does, with the message and chip (E); Options opens
on Program guide and Channel info on Close (F, both emulators); the Lists column at Extra large (1080p) and Simple Mode
(720p) (G); guide rows 4 / 4 / 4 / 3 (1080p Normal, 720p Normal, 1080p Simple Mode, 1080p Extra large + Simple Mode),
none in the overscan band (H); a narrow cell drops its time and the compact summary has "1:33 AM – 3:40 AM · You Call It
Passion · 1192 NEW K.MOVIES" (I, 720p Simple Mode); dark caret while typing in Simple Mode (J); Right during the
countdown on channel 17 only cancels it (K); exit dialog stacked, an immediate arrow ignored, Keep watching outlined when
Exit is focused in high contrast (L, M); "11423 channels" at rest (N); Search left with two Back presses after typing
(L1); the Simple-Mode-included switches explain themselves (L2); no sliced section row at the end of Settings' section
list (L3); parental-control texts and "None" (L4); no quality badge in Simple Mode (L5); spoken key hints in words (L7);
aligned search numbers (L8). Found and fixed during the run: Search's field was focused without a ring after the keyboard
closed (TV surfaces now also follow the focus system's state); a cut section row remained under Settings' title at the
end of the list. The 1080p emulator had the known arrow fault at the start (KNOWN_ISSUES); `adb reboot` fixed it. Not run
on the emulator: the held-key row position (N), the facet counts (L6), TalkBack, Bengali, 640 × 360 dp, a release build.
The phone was not used.

Automated (JVM, this machine, same branch): `./gradlew testDebugUnitTest :core:parsing:test -Proborazzi.verify=true` —
637 tests: :core:parsing 67 (1 skipped), :core:data 63 (1 skipped), :core:playback 73, :core:designsystem 29, :core:ui 85,
:feature:tv 145, :feature:mobile 175 — all pass except the phone render `liveTv_simpleMode_phone_font15`, whose diff is
only the clock-dependent programme time ("9:30 PM – 10:30 PM · 48 min left" wrapping one word more than the baseline's
"5:30 PM", KNOWN_ISSUES). New: `WatchViewModelTest` +5, `ChannelSidebarFocusTest` +4 (the three A tests run in non-touch
mode and fail without the fix), `GuideLayoutTest` +2, `OpeningFocusTest` 6, `ChannelRepositoryTest` +1. Roborazzi: 14 TV
baselines re-recorded on purpose (Options ×5, Channel info ×3, Lists column ×4, exit dialog, Simple Mode banner); no other
TV, design-system or phone baseline changed. `./gradlew :feature:tv:lintDebug :core:ui:lintDebug
:core:designsystem:lintDebug :core:data:lintDebug`: no issues in `:feature:tv`, `:core:ui`, `:core:designsystem`; the 5
warnings in `:core:data` are in the update repository, which this branch does not touch. Recompiling the touched
modules (`--rerun-tasks`): no compiler warnings.

### Google TV emulator — provider accounts and the database update (debug builds, `develop`, 2026-12-23, issue #1)
Remote keys only; text typed through `adb shell input text` into the real on-screen keyboard. The provider was a **local
imitation** (Xtream panel and Stalker portal in one script, one-time links, tokens that expire). **No real provider was
used**, so this shows that the app does what the protocols say, not that it works with every server.

| Checked | Result |
|---|---|
| Update from the code of release 1.0.232 (database 1) to the new version (database 2) over real data | Pass: 11,330 channels and numbers, 2 favorites, 10,504 guide entries identical before and after; integrity check ok |
| Xtream: wrong password | Pass: refused with a message at the password, everything typed kept, nothing saved |
| Xtream: right password with `&`, a space and `/` in it | Pass: 6 channels (headline row skipped), guide requested, 3 channels played, Up/Down changes channel |
| Stalker: address with `/c`, MAC typed as `001a79aabbcc` | Pass: 6 channels; every start asked for a new link; 4 of 4 one-time links played |
| Stalker: the portal forgets the login | Pass: signed in again by itself, channel started |
| 8 fast channel changes across both kinds | Pass: ended on the right channel, nothing stale played |
| Stalker portal that also needs a user name and password | **Found by review**: no message and no focus. Fixed; now the fields open, focused, with an explanation; login then works |
| Two quick OK presses on Add | **Found by review**: cancelled the sign-in. Fixed and checked |
| On-screen keyboard | **Found here**: it covered the field being typed in when it floats. Fixed and checked |
| A channel the portal marks as censored, with the same guide id as an ordinary one | **Found here**: merged, category lost. Fixed; covered by a unit test only |
| Deleting an account | Pass: login, streams and guide address gone from the database, favorites untouched |
| App log of the whole session | No password, user name, MAC address, token or link in it; no crash |
| Fast typing into a TV field | **Found here**: characters lost or repeated (`10.0.2.2:8765` arrived as `1010.0.2.2:8`), also in 1.0.232. Fixed: 9 of 9 attempts right (fast, slow, keyboard hidden); a test that types faster than frames fails on the old code and passes now. Once, text sent while the keyboard was still opening got one extra first character; not seen again in 9 attempts |
| Release build (R8, signed with a local key), fresh install | Pass: 11,330 channels, first channel plays, both accounts added, one channel of each played (first frame 0.9 s after tuning), no crash, no login in the log |

**Release 1.0.288 (official build from GitHub, same emulator):** updated from inside the official 1.0.232 (Settings › About ›
Check for updates; Android asked once for the permission to install). Afterwards: 11,330 channels, the favorite, the guide
and the last channel as before, no crash. Both accounts added, a channel of each played. With the Xtream account switched
off (checked with the debug build of `81582bc`) its server got no request at all, and a channel both providers have played
through the other one.

Not checked on a device: the phone screens and the new swipes, exporting and restoring a backup with accounts (unit tests
only), any real provider, a physical TV.

### Pixel 6 — release and debug builds
- Mobile engineer's full pass (tabs, portrait/landscape/fullscreen without interruption, swipe zapping, slide-in panel,
  PiP auto-enter / next / close, search, filters, favorites incl. drag reorder persisted across restart, long-press
  actions, guide + reminder permission prompt, quick-action sheets, sleep timer, Simple Mode, Bengali, parental PIN,
  exit confirmation, airplane-mode recovery, resume after restart): docs/mobile-ui.md. Device settings restored.
- Lead: release build first launch, Home during first launch (no background playback), cached launches (below).
- Lead, in-app update end to end (Pixel 6, Android 17, CI-signed releases): installed `v1.0.104` from GitHub, opened
  More › About › Check for updates → popup "A new TellyBari is ready · Version 1.0.105" with release notes →
  Update now → download + SHA-256 + signing-certificate check → Android "Permission required" (Install unknown apps)
  → allowed in Settings → Play Protect "App scan recommended" → Install without scanning → app replaced and restarted
  itself as `1.0.105` (dumpsys: versionName 1.0.105, versionCode 105) and resumed the same channel (1180, first frame
  1.98 s after open), so the database and settings survived the update. Earlier, `v1.0.76 → v1.0.104` was installed with
  `adb install -r` over the same signing key, proving key continuity.
  Found during this test: after the permission step Android aborted the session (status 3) and the app said "could not
  be installed" until Try again was tapped. Fixed afterwards: the updater now resumes by itself once the permission is
  granted and the user is back in TellyBari, and Try again reuses the verified download. Verified on the Pixel 6 with
  `1.0.106 → 1.0.118` (permission switched off first): Update now → "Permission required" → Settings → Allow from this
  source → back arrow → TellyBari logged "install permission granted; resuming installation" and went on to the
  install by itself (no error, no extra tap) → Play Protect → installed, restarted on the same channel (first frame
  2.2 s). Note: an injected `adb shell input keyevent KEYCODE_BACK` did not leave the Settings page on this Android 17
  build (twice); the on-screen back arrow did. A real back gesture was not tried.
- Lead, second in-app update (Pixel 6): `1.0.105 → 1.0.106`. TellyBari was now the installer of record, so Android
  showed no confirmation of its own; only Play Protect asked again ("App scan recommended"). Installed and restarted
  itself on the same channel (first frame 2.2 s after open).

- Lead, in-app update on TV with the remote only (Google TV emulator, Android 16): `1.0.118 → 1.0.140`. Options ›
  Settings › About › Check for updates → popup with focus on "Update now" → OK → Android TV "isn't allowed to install
  unknown apps … Settings" (focus on Settings) → OK → Install unknown apps › TellyBari → OK (Allowed) → Back →
  TellyBari logged "install permission granted; resuming installation" and the update installed by itself
  (versionName 1.0.140) without a further confirmation. TellyBari was then closed by Android and not reopened (see
  KNOWN_ISSUES › In-app updates). The first injected Back did not leave the TV Settings page; the second did.
  Found: "What's new" showed raw commit subjects ("tv: screenshot tests … re-recorded baselines") — replaced by
  plain-language notes from `Release-note:` / `Release-note-bn:` commit trailers (CONTRIBUTING.md).
- Lead, release 1.0.142 (first release with plain-language notes): Pixel 6 `1.0.118 → 1.0.142` — popup "What's new"
  showed the three viewer sentences (no commit subjects); Play Protect as before; reopened by itself on the same
  channel (first frame 2.2 s). Google TV emulator `1.0.140 → 1.0.142` with the remote — same notes; TellyBari was now
  the installer of record, so the update installed silently in ~6 s; Android then left the launcher on screen.
- Lead, TV channel-list search bar (D30) on the Google TV emulator, release 1.0.145, remote keys only: Left opened the
  list on channel 14; Back → focus on "Search channels" with the footer "[Back] Close"; Down → back on channel 14; Back →
  search bar; OK → Search screen with the system keyboard shown (`mInputShown=true`); Back, Back → player with the list
  still open and the search bar focused; one more Back → list closed.
- Lead, release 1.0.176 (review 3 fixes): Pixel 6 `1.0.142 → 1.0.176` in the app — popup listed the 8 curated viewer
  notes, Simple Mode fix first; reopened on the same channel (first frame 1.9 s). Google TV emulator `1.0.145 → 1.0.176`
  with the remote (silent install). On the release build, Settings › About › Check for updates now keeps
  "Up to date · checked at 10:22 PM" under the row (L3, which debug builds cannot show).
- Review 5 re-checks on the debug build of the same code (1.0.230-debug), each by the original reviewer on its own
  emulator: **Opus 5.5** (1080p) — all 16 of its findings PASS (H1 favourite removal tried 8 times: focus never went to
  Search; H2, M1–M7, L1–L5, L7, L8), 9 new findings (2 medium, rest low); scores 8 overall / 7 elderly / 8 navigation.
  **GPT-6.2** (720p low-end) — 8 PASS, 1 PARTIAL (the guide's semantic click action: the dump shows clickable and the
  named programme but not action labels; the code sets `onClick(label = activateLabel)`); 2 new low findings; scores
  8 overall / 8 elderly / 9 navigation / 8 low-end-720p.
- Lead, the two new medium findings, fixed and checked on emulator-5554 with the remote: the exit dialog in normal
  contrast now fills only the focused button (Keep watching focused: filled + ring, Exit quiet; Exit focused: Exit ringed,
  Keep watching quiet — D48); Channel info at Extra large + Simple Mode: focusing "Hide channel" brings its explanation
  ("Removes the channel from lists. Search can still find it.") fully into view. Remaining lows: KNOWN_ISSUES.
- **Final release 1.0.232** (2026-12-08): CI built, tested, signed and published it. Pixel 6 `1.0.211 → 1.0.232` in the
  app — popup with the 8 curated viewer notes, Play Protect as before, reopened on the same channel (first frame 2.8 s).

## 3. Measurements (actual, with context)

| What | Where | Result |
|---|---|---|
| First launch: tap → live first frame (download 2.7 MB + import 11,423 channels + stream start) | Pixel 6, release | 4.85 s |
| First launch, same | Google TV emulator, release | ≈6.1 s |
| Cached launch: activity displayed | Pixel 6, release | 184, 194, 195, 202, 230 ms |
| Cached launch: tap → live first frame | Pixel 6, release | 1.75, 2.08, 2.59, 2.18, 1.77 s (one further run: stream slow, >8 s — network) |
| …of which stream open → first frame (network + decoder) | Pixel 6, release | 1.56–2.38 s |
| Playlist import (merge into Room) | Pixel 6 | release ≈1.5 s; debug 3.8 s |
| Guide import (4.8 MB gz → 38.7 MB XML, 453 channels matched) | Pixel 6, debug | ≈4 s, in background |
| Channel switch, local fixtures (no internet), live ↔ VOD HLS | Pixel 6 | median 195 ms (165–252), 10 switches |
| Startup per format, local fixtures | Pixel 6 | live HLS 135–142 ms, DASH 154–340 ms, MPEG-TS 439–501 ms |
| Public-stream switch: stream open → first frame (35 starts, 59 channels) | Google TV emulator, release | median 1.80 s, p90 3.05 s |
| Memory (PSS) while playing 1080p HLS | Pixel 6, release | ≈131 MB |
| Search over 20,000 channels | JVM/Robolectric | 21–39 ms |
| Parse real playlist | JVM | 85–154 ms |
| Release APK size | — | 3.3 MB (R8) |

Public-stream timings depend on each broadcaster's servers and on this network (Bangladesh); local fixtures separate
the app's own latency from the network's (method: docs/playback.md).

### Low-end emulator measurements (branch `feature/performance`, 2026-12-07)

Separate AVD `TellyBari_TV_LowEnd`: Google TV API 36 x86_64, 1280×720, `-memory 1024 -cores 2 -gpu guest`
(988 MB RAM, software rendering). **Emulator only — approximates, but is not, a 1 GB TV stick.** The host was shared
(load average 5–37), so wall-clock numbers move with host load; see docs/performance.md for method, raw tables and
what was not established.

| What | Build / method | Before → after |
| --- | --- | --- |
| Cached cold start, JIT compilations before first frame | benchmarkRelease, Macrobenchmark, 2×10 interleaved runs | 16 → 2 (Baseline Profile) |
| Cached cold start, main-thread CPU to first frame | same | 101/104 → 78/79 ms |
| Cached cold start, time to initial display (median) | same, host load 5–12 | 590/603 → 541/532 ms |
| JIT compilations while using sidebar / guide / Home / quick actions | FrameBenchmark, 5 iterations | 175→15 / 65→13 / 34→2 / 75→5 |
| Logo decode while scrolling the sidebar (median per logo) | FrameBenchmark traces, low-RAM device | 25.5 → 5.5 ms (no hardware-bitmap allocation) |
| First launch to first video frame | release, fresh install, 1 run each | 5.63 s → 5.35 s (network-dominated; no meaningful change) |
| PSS, 60 zaps + 5 min on one channel | release-like, `dumpsys meminfo` | 89–116 MB before, 80–111 MB after: same within noise; no trend, no OOM |
| Leak check after 0/60/120 zaps | debug build heap dumps | no leaked activity / player / session / listeners / coroutines |
| Idle redraws, channel list open on the playing channel | `dumpsys gfxinfo`, 10 s | 519 frames (now-playing bars; not changed) |
| Video variant on a 720p display (HLS 240p–1080p) | codec logs | only 432p and 720p decoded (Media3 default) |
| Release APK | R8 full mode + resource shrinking | 3,323,829 bytes before and after |

Found and fixed while measuring: the media buffer memory caps (24/40/64 MiB) had never been enforced with Media3 1.11
(unit-tested now; not observable with the live channels used).

## 4. Extended stability (Google TV emulator, release build)

**Run 1 (12:31–12:45) found a real defect.** After 20 zaps, channel 6180 failed with HTTP 403; the TV error panel then
swallowed D-pad Up/Down (treated like an open menu), so every later zap press did nothing and the "continuous" phase
measured an error screen. This run is **not** counted as a stability result. Fix: on the error panel Up/Down now change
channel (Left/Right still move between *Try again* / *Next channel*); regression test in `TvKeyMapperTest`.

**Run 2 — zapping stress (12:48–12:52), 16 MB log buffer:** 60 single D-pad Up presses 3 s apart, then 12 bursts of
5 rapid Down presses. Results from the full log:

| Measure | Value |
|---|---|
| Key presses | 120 |
| Stream starts issued | 83 (rapid presses inside a burst only start the last channel, by design) |
| Distinct channels | 59 |
| Started (first frame) | 35 — stream open → first frame median 1.80 s, p90 3.05 s, min 0.81 s, max 4.75 s |
| Failed (handled, zapping continued) | 8 — NOT_FOUND 4, FORBIDDEN 3, SERVER_ERROR 1 |
| Superseded before starting | 40 (expected when presses come faster than public streams start) |
| Old stream stopped immediately on a rapid press | 47 times (no overlapping audio) |
| Crashes / ANRs | 0 |
| Memory (PSS) | 70 MB at start → 92 MB after the singles → 100 MB at the end |

**Run 3 — continuous playback (12:53–13:03):** channel 6153 tuned by typing "6153" + OK on the remote; first frame
3.45 s after the request; then 10 minutes of playback sampled every minute: the screen content changed at every
sample (video moving), same process, no playback errors, reconnects, crashes or ANRs. PSS 95–120 MB, fluctuating
with the player buffer.

Not established: absence of slow memory growth over hours (no multi-hour soak or heap-dump analysis was done); behaviour
on low-RAM physical TV boxes.

## 5. Independent review

An independent reviewer (separate agent, code-only, no access to the lead's conclusions) reviewed `develop` at
`b827598`: 2 high, 4 medium, 4 low findings. All fixed with regression tests where feasible:

| Id | Finding | Fix | Verified by |
|---|---|---|---|
| H1 | http↔https redirects made such channels fail (metadata client's policy inherited by media/logo clients) | Media and logo clients follow redirects in both directions | `MediaRedirectTest` (unit) |
| H2 | Streams could start while the app was in the background (during first download, startup search, zap settle, offline retry, media keys) | ViewModel tracks foreground; nothing starts a stream in background; resumes on return | 4 unit regressions + emulator + Pixel 6 |
| M1 | Parental lock removable without PIN (TV unblock, restore defaults, backup import) | PIN before TV unblock; reset keeps PIN/locks; import keeps PIN, locks and blocks while a PIN is set | 2 data tests; TV flow code |
| M2 | Android 13+ system "App languages" choice reverted at every launch | System choice copied into the setting at start; only in-app changes are pushed | code review |
| M3 | Saved decoder mode / PIN check could read defaults before settings loaded | Settings repo publishes before "loaded"; player built with awaited settings (bounded); deep links await settings | data tests |
| M4 | Reminder deep link re-applied on activity re-creation | Handled only on fresh launch, then consumed | code review |
| L1 | TV: OK/Back on the error panel ignored typed digits | Number entry takes priority over the error layer | code review |
| L2 | Blocking the playing channel could leave it playing | ViewModel leaves a channel that becomes blocked (next or stop) | unit test |
| L3 | Guide import could leave a half-written guide after a dropped connection | Programmes buffered and committed atomically after a complete parse | data test |
| L4 | Guide matching ran on the main thread | Data layer gets a background scope | emulator log (import on worker thread) |

### UI/UX reviews (independent agents; scores out of 10, as given)

| Review | Build | Overall | Elderly | Notes |
|---|---|---|---|---|
| Fable 5.2, first review | pre-release develop | 7 | 6 | findings fixed in the TV/mobile UX passes (D16–D18) |
| GPT, second opinion | pre-release develop | 8 | 7 | findings merged into the same passes |
| GPT-6.2 Sol (xhigh), issue #1 only: correctness and security, code only, nothing run | `develop` c03cebe | – | – | "would hold": 3 blockers (tickets in the log; login over http after a redirect; a censored channel merged into an ordinary one by name), 8 to fix before release, 2 minor. All 13 checked in the code and fixed, two of them more narrowly than proposed (D50: streams may go from https to http with a ticket but not with the login; another port of a portal's host stays allowed). Writing a very large guide in batches while it is parsed was left as it is |
| GPT-6.2 Sol (xhigh), re-check of those fixes, code only | `develop` 946848c | – | – | "hold": 2 fixed, 11 partly; it found a user called "live", requests that a playlist leads to, too long portal ids, an error in place of the genres, exception texts in diagnostics, two races of the repair after a deletion, and a guide that stayed empty after switching an account on again (brought in by the first fix). Fixed with tests, except the rare cases now listed in KNOWN_ISSUES |
| GPT-6.2 Sol (xhigh), final release check, code only | `develop` 81582bc | – | – | "hold": 7 more (a MAC address in an http link of an https portal; two texts that could quote a ticket, one of them brought in by the fixes; a censored genre without a name; a retry after a channel moved behind the lock; an account and a guide that stayed empty after switching them on again). All fixed with tests |
| GPT-6.2 Sol (xhigh), check of those seven fixes, code only | `develop` 59ff856 | – | – | "hold": 4 fixed, 3 partly. Fixed since: a MAC address as part of a file name; the check after the portal has answered; guides switched off with an older version. Not changed (lead's decision, the reviewer called it a blocker): the player's own second request for an account's HLS playlist within a second of a failed one is not checked against the lineup again. No regression found for public channels and playlist links. Not reviewed again |
| Opus 5.5 (xhigh), issue #1 only (adding accounts, source lists, phone swipes): code and 30 renders, nothing run | `develop` 6159fa5 | 7 | 6 | 1 blocker on TV (portal that needs a login: no message, no focus), 1 to fix before release (double OK cancels), 5 minor. Fixed: the blocker, the double OK, 3 of the texts; left: a port number that wraps at the largest phone text, and the form's address not carried over to another kind. The reviewer expected about 8 / 7.5 after the first two fixes; not re-reviewed |
| Opus 5.5 (xhigh), review 5 on emulator-5554 (1080p) after a cleared-data first launch, remote keys only + renders + code | release 1.0.211 | 7.5 | 7.5 | power users 8, TV navigation 7, readability 8, phone 7, accessibility 7.5, Bengali 8 (limited); 2 high (removing a favourite inside Favorites sends focus to the search bar; Simple Mode ignores favourites added after it was turned on), 7 medium, 9 low — fixed on `feature/tv-review5-fixes` (D43–D47, D6 / D33 / D34 / D41 updated), not yet re-reviewed |
| GPT-6.2 Sol (xhigh), review 5 on emulator-5556 (720p low-end AVD: 1 GB, 2 cores) after a cleared-data first launch, remote keys only + renders + code | release 1.0.211 | 8 | 8.5 | power users 8.5, TV navigation 7.5, readability 8, phone 8, accessibility 7, Bengali 8.5, low-end/720p 8; 2 high (guide: no route from deep rows back to the day/list controls; focused programme has no accessibility action), 3 medium, 2 low — fixed on `feature/tv-review5-fixes`, not yet re-reviewed |
| Fable 5.2, review 4 on emulator-5554 after a cleared-data first launch (remote keys only) + screenshots + code + DECISIONS | release 1.0.176 | 8 | 8 | power users 8, TV navigation 8.5, readability 8.5, phone 7.5, accessibility 7.5, Bengali 8; no blocker or high; 5 medium (controls may open on the Favorite button, tuning from the guide narrows Up/Down, text tops out at 1.15× on TV, Bengali "up to date" reads as "update available", Back depth in the list — disagrees with D30), 9 low — fixed on `feature/tv-review4-fixes` (D33 updated, D38–D41; D30 kept with a "[Back] Search" footer), not yet re-reviewed. It also saw the emulator's arrows and OK stop in every app after a language switch; the lead could not reproduce it (switched to Bengali and back, arrows/OK/Back worked in Settings, live TV and the exit dialog; no IME shown) |
| Fable 5.2, review 3 on emulator-5554 after a cleared-data first launch (remote keys only) + screenshots + code | release 1.0.142 | 8 | 7.5 | power users 8.5, TV navigation 8.5, readability 8, phone 7.5, accessibility 7.5, Bengali 8; 1 high (Simple Mode with one dead favourite leaves Up/Down doing nothing), 6 medium, 8 low — fixed on `feature/tv-review3-fixes` (D31–D36), not yet re-reviewed |
| Fable 5.2, re-review on emulator-5554 (remote keys only) + screenshots + code | release 1.0.118 | 7.5 | 7 | power users 8, TV navigation 7.5, readability 8, phone 7, accessibility 8, Bengali 7.5 (limited judgement); 3 high, 7 medium, 5 low findings (focus lost after removing the last favourite, controls auto-hide changing what Right does, dead channels outside Simple Mode, clipping at the bottom edge, phone layout at font scale 2.0, …) — being fixed |

## 6. Security, privacy, licences
- No secrets, keystores, local paths or AI attribution in the tree or git history (checked with `git grep` / `git log`).
- Release runtime classpath (209 artifacts) all Apache-2.0 → GPL-3.0 compatible (THIRD_PARTY_NOTICES.md).
- Network destinations and permissions match PRIVACY.md (reviewed by the independent reviewer).

## 7. Not tested (honest list)
Physical Android TV / Google TV devices and remotes; Android 8–12; 4K output; TalkBack; tablets/foldables on hardware;
multi-window; a real backup file written/restored on the phone; the reminder notification firing; the sleep timer
running out on TV; multi-hour sessions / memory soak (§4 covers ~25 minutes); low-RAM TV boxes; continuous live MPEG-TS, live DASH,
multi-bitrate HLS switching, HEVC/AC-3 and subtitles with real streams.
