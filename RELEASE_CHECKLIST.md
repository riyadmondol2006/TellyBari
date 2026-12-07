# Release checklist

Tick each item for every release. ✅ = done for `1.0.0-rc.1` (local candidate), ⬜ = still to do before a public
release. Nothing may be published without the maintainer's explicit approval.

## Build
- ✅ `./gradlew assembleDebug` succeeds
- ✅ `./gradlew assembleRelease` succeeds (R8 minify + resource shrinking)
- ⬜ Release signed with the maintainer's own release key (`keystore.properties`, never committed).
  The RC is **debug-signed** for local testing only.
- ⬜ `versionCode` / `versionName` bumped (`app/build.gradle.kts`); CHANGELOG updated
- ⬜ Reproducible-build check for F-Droid (two clean builds → identical unsigned APKs)

## Tests
- ✅ All unit / Robolectric / screenshot tests pass (`testDebugUnitTest :core:parsing:test`)
- ✅ Lint reviewed (`lintDebug`): no errors; remaining warnings are version notices and the xhdpi-only TV banner
- ✅ Instrumented playback tests on a phone (`:core:playback:connectedDebugAndroidTest`, Pixel 6)
- ✅ First launch, cached launch, zapping, sidebar, favorites, settings, resume — Google TV emulator (remote keys only)
- ✅ Mobile pass on Pixel 6 (see docs/mobile-ui.md)
- ⬜ Real Android TV / Google TV hardware with a physical remote (at least one cheap box and one Google TV device)
- ⬜ Android 8–12 devices (only API 36 emulator and API 37 phone were tested)
- ⬜ TalkBack pass on TV and phone

## Security, privacy, licences
- ✅ Independent review done; all findings fixed (TEST_REPORT.md › Review)
- ✅ No analytics/ads/tracking dependencies (THIRD_PARTY_NOTICES.md reviewed against the release classpath)
- ✅ Only http/https accepted; XML DOCTYPE rejected; size limits; TLS untouched; cleartext documented
- ✅ `git log` and tree checked for secrets, keystores, local paths (`.gitignore` covers them)
- ⬜ Dependency vulnerability scan (e.g. OSV-Scanner on `gradle/libs.versions.toml`) right before release
- ⬜ Formal trademark search for "TellyBari" (docs/NAMING.md)

## Store / distribution (only after approval)
- ⬜ Repository created and pushed (maintainer)
- ⬜ GitHub release with signed APK + checksums
- ⬜ F-Droid metadata (no proprietary dependencies; anti-features: NonFreeNet? — review IPTV-org content policy)
- ⬜ Screenshots and listing text (store name "TellyBari: Live TV & IPTV")
