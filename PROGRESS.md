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
- Merged the phone/tablet UI (`feature/mobile-ui`): 48 tests; full Pixel 6 pass by the mobile engineer.
- Fixed slow logo hosts holding 30 s timeouts: dedicated short-timeout logo client; monogram after 1.2 s.
- First R8 release build (3.1 MB APK, debug-signed) installed on the Pixel 6, clean install:
  launch → live first frame 4.85 s on first launch (download + import of 11,423 channels + stream start);
  cached launches: activity displayed 184/194/195 ms, launch → live first frame 1.75/2.08/2.59 s, of which
  1.56–2.38 s was the stream's own start (network). PSS ~131 MB while playing 1080p HLS.
- Licence review of the release runtime classpath (209 artifacts): all Apache-2.0 → THIRD_PARTY_NOTICES.md.
- Merged the TV UI (`feature/tv-ui`). Lead's remote-only acceptance pass on the Google TV emulator: all 10 steps of
  the brief's §43 passed.
- Independent review: 2 high / 4 medium / 4 low findings, all fixed with regression tests (TEST_REPORT.md §5).
- Extended stability on the emulator found that a failed channel trapped Up/Down on TV; fixed. Re-run: 120 zaps over
  59 channels and 10 minutes of continuous playback without crashes or ANRs (TEST_REPORT.md §4).
- Release candidate packaged in `dist/` (debug-signed), lint clean, 333 tests passing.
