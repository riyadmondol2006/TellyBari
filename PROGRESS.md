# Progress log

## 2026-12-07
- Environment: JDK 21/25, Android SDK 37.2, Gradle 9.9.1, Pixel 6 (Android 17) over USB, Google TV API 36
  emulator image installed and AVD `TellyBari_GoogleTV_1080p` created.
- Scaffolded the project, contracts and tokens; lead wrote the shared presentation layer (31 unit tests).
- Parallel agents in git worktrees: data layer (103 tests), playback engine (62 tests + 4 on Pixel 6),
  design system & branding (29 tests incl. 22 screenshot tests). Agents were interrupted once by an account
  usage limit and resumed in place.
- Merged phase 1 into `develop`, wired the app graph.
- First real run on the Pixel 6 (debug build, placeholder UI): first launch downloaded and imported 11,423
  channels and started a live channel (audio) ~10 s after launch. Found and fixed: per-row database writes
  (35k DAO calls) during import → bulk statements; background refreshes competing with the first channel start;
  no automatic retry when DNS fails while Android still reports a connection.
- Measurement note: an earlier 70 s import was an artefact of the phone dozing (screen off) during the test.
