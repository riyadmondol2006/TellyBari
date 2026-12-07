# Tasks

Status: ✅ done · 🔄 in progress · ⏳ pending · ⚠️ needs attention

## Foundation
- ✅ Multi-module Gradle project (AGP 9.5.3, Kotlin 2.4.21, compileSdk 37.2, minSdk 26)
- ✅ Domain contracts (`:core:model`), playback contract, AppGraph
- ✅ Design tokens, theme, components, original icons, branding assets
- ✅ Shared ViewModels (watch, guide, search, home, settings) + en/bn strings
- ✅ Data layer: M3U/XMLTV parsing, Room, refresh pipelines, repositories, WorkManager, backup, reminders
- ✅ Playback engine: Media3, retry/fallback state machine, media session, diagnostics, local test streams
- ✅ App wiring: AppContainer, WorkManager config, Coil, per-app language, deep links

## Interfaces
- ✅ Android TV interface (`feature/tv-ui`) — docs/tv-ui.md, screenshots in docs/screenshots/tv/
- ✅ Phone/tablet interface (`feature/mobile-ui`) — docs/mobile-ui.md, screenshots in docs/screenshots/mobile/

## Integration & quality
- ⏳ Merge UI branches, full build, lint review
- 🔄 Google TV emulator test pass (remote keys only), screenshots (TV UI pass done on `feature/tv-ui`; elderly-friendliness pass on `feature/tv-ux-fixes`, see docs/tv-ui.md › Testing; full pass after the UI merge)
- 🔄 Pixel 6 test pass, screenshots (mobile UI pass done on `feature/mobile-ui`; full pass after the UI merge)
- ⏳ Extended stability / rapid zapping sessions, memory/CPU measurements
- ✅ TV review 2 fixes (`feature/tv-review2-fixes`): focus after the last favourite, controls timing, dead channels while zapping, exit default, Simple Mode tip, key hints, safe-area lists, language change, Bengali wording — docs/tv-ui.md › Testing
- ✅ TV review 3 fixes (`feature/tv-review3-fixes`): Up/Down never stuck on a dead single favourite (all-channels fallback), Simple Mode guide, per-section Settings scroll, Options opening row, LIVE only while playing, held Up/Down speed-up and list position, Latin digits helper, status rows, guide/dialog focus rings, update result line, key-hint grid, toasts beside panels, search guidance and order, plain section name and Bengali wording — docs/tv-ui.md › Testing, DECISIONS D31–D36 (phone adopts the shared helpers/strings separately)
- ✅ Curated channel categories, off by default (`feature/channel-categories`): 16 categories for the built-in list, re-import on a new version, Settings › Channels switch on TV and phone, fallback to All channels; also Back from TV Search to the search bar and the phone guide keeping the channel-change list — DECISIONS D42, docs/tv-ui.md › Testing
- ✅ TV review 5 fixes (`feature/tv-review5-fixes`): focus after removing a favourite, Simple Mode favourites added later, guide Back to days/lists, whole guide rows and readable cells, looking at a list keeps Up/Down, harmless opening rows (Options, Channel info), safer exit dialog and countdown, Lists column at large text, row position only while scrolling fast, Search Back, parental texts, matching category counts — DECISIONS D43–D47 (D6, D33, D34, D41 updated), docs/tv-ui.md › Testing
- 🔄 Low-end TV performance (`feature/performance`): Baseline Profile, benchmarks, low-RAM settings, buffer-cap fix — docs/performance.md (1 GB emulator only; real TV stick pending)
- ⏳ Release-candidate build (R8), startup measurements on the RC
- ⏳ Independent review (code, security, privacy, licences)
- ⏳ README, TEST_REPORT, KNOWN_ISSUES, RELEASE_CHECKLIST, THIRD_PARTY_NOTICES

## Optional / later (see KNOWN_ISSUES.md for what is not implemented)
- ⏳ Android TV home-screen channel (Watch Next / preview channel)
- ⏳ Recording, timeshift, Chromecast, Dispatcharr/Jellyfin helpers — not planned for 1.0
