# Test report — TellyBari 1.0.0-rc.1 (local release candidate)

Date: 2026-12-07. Everything below was actually run; where it ran is stated for every item.
Nothing here was tested on physical Android TV hardware, on Android 8–12, or with TalkBack.

Devices used:
- **Pixel 6** (oriole), Android 17 / API 37, Wi-Fi, gesture navigation — the maintainer's phone over USB.
- **Google TV emulator** `TellyBari_GoogleTV_1080p` — API 36 Google TV x86_64 image, 1920×1080 @ 320 dpi, software
  rendering (`-gpu guest`), host network. Emulator results are **not** physical-TV results.
- **JVM / Robolectric** on the development machine (Fedora, 16 cores).

## 1. Automated tests

Command: `./gradlew testDebugUnitTest :core:parsing:test` on `develop`. All pass.

| Module | Tests | Result | Notes |
|---|---:|---|---|
| `:core:parsing` | 61 | pass (1 skipped) | M3U (malformed, Unicode/Bengali, real excerpt), names, identity/grouping, numbering, XMLTV, EPG matching, search folding. Skipped test needs the real playlist via env var (run once by the data engineer: passed). |
| `:core:data` | 45 | pass (1 skipped) | Room (in-memory), refresh incl. 304 / oversized / invalid / empty, merge preserving favorites & numbers, disappearing/returning channels, search & facets, stream health, settings persistence & corruption, backup round-trip & rejection, EPG import & atomicity, parental-lock regressions. Skipped: real-guide test (env var). |
| `:core:playback` | 64 | pass | Failure classification, retry/recovery policy, MIME inference, URL redaction, buffer profiles, latest-request-wins, health reporting; 19 tests drive a real ExoPlayer against MockWebServer + committed HLS/TS fixtures; redirect regression. |
| `:core:designsystem` | 29 | pass | 7 logic tests + 22 Roborazzi screenshot tests (TV + phone) verified against baselines. |
| `:core:ui` | 36 | pass | WatchViewModel: first launch, fallback, offline/online, resume, start-up modes, zapping (wrap, rapid, filters), numeric entry, background/foreground, history, sleep timer, favorites, parental PIN, media-session skip, recovery retries, background-playback regressions. |
| `:feature:tv` | 49 | pass | TvKeyMapper (25: click vs long-press, repeats, overlays never zap, Back), guide layout (12), 12 Roborazzi screenshots. |
| `:feature:mobile` | 48 | pass | Layout geometry, gesture classification, guide timeline, reorder logic, formatting (37) + 11 Roborazzi screenshots. |
| **Total** | **332** | **all pass** | |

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

### Pixel 6 — release and debug builds
- Mobile engineer's full pass (tabs, portrait/landscape/fullscreen without interruption, swipe zapping, slide-in panel,
  PiP auto-enter / next / close, search, filters, favorites incl. drag reorder persisted across restart, long-press
  actions, guide + reminder permission prompt, quick-action sheets, sleep timer, Simple Mode, Bengali, parental PIN,
  exit confirmation, airplane-mode recovery, resume after restart): docs/mobile-ui.md. Device settings restored.
- Lead: release build first launch, Home during first launch (no background playback), cached launches (below).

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
| Public-stream switch: stream open → first frame | Google TV emulator | see §4 |
| Memory (PSS) while playing 1080p HLS | Pixel 6, release | ≈131 MB |
| Search over 20,000 channels | JVM/Robolectric | 21–39 ms |
| Parse real playlist | JVM | 85–154 ms |
| Release APK size | — | 3.3 MB (R8) |

Public-stream timings depend on each broadcaster's servers and on this network (Bangladesh); local fixtures separate
the app's own latency from the network's (method: docs/playback.md).

## 4. Extended stability (Google TV emulator, release build)

_Filled in below after the runs completed._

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

## 6. Security, privacy, licences
- No secrets, keystores, local paths or AI attribution in the tree or git history (checked with `git grep` / `git log`).
- Release runtime classpath (209 artifacts) all Apache-2.0 → GPL-3.0 compatible (THIRD_PARTY_NOTICES.md).
- Network destinations and permissions match PRIVACY.md (reviewed by the independent reviewer).

## 7. Not tested (honest list)
Physical Android TV / Google TV devices and remotes; Android 8–12; 4K output; TalkBack; tablets/foldables on hardware;
multi-window; a real backup file written/restored on the phone; the reminder notification firing; the sleep timer
running out on TV; long sessions beyond those in §4; low-RAM TV boxes; continuous live MPEG-TS, live DASH,
multi-bitrate HLS switching, HEVC/AC-3 and subtitles with real streams.
