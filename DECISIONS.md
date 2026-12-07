# Architecture & product decisions

Each entry: decision, why, trade-off. Newest last.

### D1 — Native Kotlin + Jetpack Compose, one APK for phone and TV
One `MainActivity` chooses the TV or mobile UI at runtime (`UiModeManager` television mode or the
`android.software.leanback` feature). Both share data, playback, settings and ViewModels.
*Trade-off:* one APK carries both UIs (larger than a split build), but users install one thing and
F-Droid/GitHub distribution stays simple.

### D2 — Manual dependency injection instead of Hilt
`AppGraph` (interface in `:core:ui`) is implemented by `AppContainer` in `:app`. About ten singletons;
explicit construction is easy to read and keeps build time, method count and AGP-9 compatibility risk low.
*Trade-off:* no compile-time graph validation; mitigated by the graph being small.

### D3 — Modules
`:core:model` (pure contracts), `:core:parsing` (pure JVM logic, fast tests), `:core:data`, `:core:playback`,
`:core:designsystem`, `:core:ui` (shared ViewModels + strings), `:feature:tv`, `:feature:mobile`, `:app`.
Split where it buys testability or parallel development; no deeper layering.

### D4 — Toolchain
AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21, KSP 2.3.14, Gradle 9.9.3, compileSdk 37.2 / targetSdk 37 / minSdk 26.
Kotlin 2.5.0 was available but brand new; 2.4.21 + KSP 2.3.x is a combination already proven on this machine.
compileSdk minor 2 is required by Compose 1.13 (BOM 2026.12.00).

### D5 — Settings as one JSON document in DataStore
`AppSettings` is a `@Serializable` data class with defaults for every field. Unknown keys are ignored, so
backups from other versions and app upgrades deserialize safely; backups reuse the same serializer.

### D6 — The zapping lineup lives in the shared WatchViewModel
The channel list filter (All / Favorites / Category / Country / Language / Recent) *is* the Up/Down lineup, so
"what the list shows" and "where Up/Down goes" can never disagree. Picking a channel from a filtered list
switches the lineup to that filter; a channel tuned from search/number zaps to the nearest number in the lineup.

### D7 — Rapid zapping: instant feedback, delayed start
The banner/state change instantly on every press. A single press starts the stream immediately; presses within
450 ms of the previous one stop the old stream at once and start the newest channel after a 300 ms settle,
so holding Up does not open dozens of network connections. The playback engine is additionally
latest-request-wins.

### D8 — First launch picks from a ranked, verified candidate list
`firstLaunchCandidates()` ranks a short curated list of widely available channels plus device-country channels,
and the ViewModel tries at most 6 (each bounded by the connect timeout), then shows a clear
"no channel is responding" state with Retry / Browse. Never an infinite loading screen.

### D9 — History is recorded after 4 s of real playback
Zapping through channels does not pollute "Recently watched", and resume-on-launch only returns to channels
that actually played.

### D10 — Brand name stays in Latin script in every language
"TellyBari" is not transliterated in Bengali strings, keeping one consistent identity.

### D11 — Cleartext HTTP allowed for streams; TLS never weakened
~20% of IPTV-org streams are plain HTTP. `network_security_config.xml` permits cleartext but trusts only
system CAs. Playlist/EPG metadata downloads refuse HTTPS→HTTP redirects. See SECURITY.md.

### D12 — No Android auto-backup
`allowBackup=false`; favorites/settings move between devices via the explicit, local backup file only.
Nothing is sent to Google Drive.

### D13 — Naming check (2026-12-07)
Web search found no existing product named "TellyBari". Adjacent names exist: *Telebari* (Italian broadcaster
in Bari with an iOS app), *Telly* (US free smart-TV company; Czech IPTV service Telly s.r.o.). "Telly" is a
common English word for television. Not judged a blocking conflict; a formal trademark search is on the
release checklist before any public release.

### D14 — In-app updates from GitHub Releases
Sideloaded users (TV boxes especially) would otherwise never update. TellyBari checks the project's GitHub Releases
once a day (setting, on by default), shows a two-button popup, downloads the APK, verifies SHA-256 + package + version
+ signing certificate and installs through `PackageInstaller` (one system confirmation; later updates can be silent on
Android 12+ once TellyBari is the installer of record).
*Trade-off:* `REQUEST_INSTALL_PACKAGES` is not allowed for this purpose on Google Play; a Play/F-Droid build would need
a flavor without the updater.

### D15 — Versioning and releases
`versionName = <major>.<minor>.<build>`, `versionCode = <build>` = commit count on `main` (monotonic as long as `main` is
never rewritten). Every push to `main` is tested, signed with the release key from GitHub secrets and published as a
release `v<versionName>`. One universal APK (no ABI or density splits) serves phones, tablets and TVs.

### D16 — A failed channel keeps the fullscreen remote (2026-12-07)
The "channel not working" panel has no buttons. Up/Down change channel, Left/Right/Menu do what they do in
fullscreen, OK means Try again, digits type a number, Back leaves a small status strip. The panel shows the keys
as large chips instead. Reason: elderly-viewer reviews found focusable Try again / Next channel buttons created a
second remote model (Left/Right moved between buttons instead of opening the list/options). The "nothing playing"
panel keeps its two buttons (it has no channel to retry).

### D17 — Simple Mode zaps once per physical press (2026-12-07)
In Simple Mode every channel key (D-pad Up/Down, CH+/CH−, Page Up/Down) acts on the first KEY_DOWN only; auto-repeat
is ignored so a key held by a trembling hand changes one channel. Normal mode keeps auto-repeat zapping (D7).

### D18 — The guide starts on the viewer's own channels (2026-12-07)
The guide opens on Favorites when there are any, else Recently watched, else the current Up/Down list, and offers a
list button to switch. `GuideUiState.channelsFilter` (additive) says which list the loaded rows belong to so the
guide can position itself on the right rows.

### D19 — Baseline Profile generated on a low-end TV emulator and committed by hand
`:baselineprofile` (androidx.baselineprofile / Macrobenchmark 1.5.0, works with AGP 9.5.3) records rules from
remote-control journeys: cold start to live video, channel list, zapping, quick actions, guide, Home. They are generated
with `adb -s <device> shell am instrument …` and merged into `app/src/release/generated/baselineProfiles/baseline-prof.txt`
by hand (docs/performance.md), not with the Gradle task, because that task installs on every connected device.
R8 dex layout from a separate start-up profile was measured and not adopted: no clear gain over the profile alone, and
+0.18 MB APK (two dex files). *Trade-off:* the profile must be regenerated after large UI or library changes.

### D20 — Low-RAM devices get smaller buffers and image caches, nothing else changes
`DeviceMemory.isLowRam`: Android's low-RAM flag, a per-app heap ≤ 128 MB, or < 1.5 GiB RAM. Such devices cap buffered
media at 12/16/24 MiB (instead of 24/40/64 MiB) per buffer profile, keep 6 % of the heap for decoded logos (instead of
12 %), decode JPEG logos as RGB_565 and use ordinary (not hardware) bitmaps for logos. Buffer durations, features and
visuals are unchanged. *Trade-off:* at high bitrates (> ~8 Mbit/s) a low-RAM device holds fewer seconds of video.

### D21 — The lineup is re-evaluated when an unavailability expires, not on a timer
Temporary unavailability is the only time-dependent part of a lineup. Instead of re-querying all channels every five
minutes (also in the background), the repository waits for the next stored `unavailable_until` (re-checked at least
every 30 minutes while one is pending). *Trade-off:* a wall-clock change is noticed within 30 minutes, not 5.

### D22 — Parsing runs at background thread priority
Playlist and guide parsing and the guide's bulk insert run at `THREAD_PRIORITY_BACKGROUND` (restored afterwards), so on
2-core boxes the UI thread and the player win the CPU. Refresh work keeps its WorkManager constraints (network
connected; no idle/charging constraint, which on TV boxes either always holds or would postpone updates indefinitely).

### D23 — No tunneled playback; video size follows the display
Tunneling is not enabled: support is device-specific and often broken on cheap boxes (black video, A/V sync, HLS
discontinuities), first-frame and dropped-frame reporting differ, and it cannot be verified without hardware. Adaptive
video selection is already limited to the display size by Media3's default
(`isViewportSizeLimitedByPhysicalDisplaySize = true`), verified on the 720p emulator (a 240p–1080p HLS channel decoded at
432p/720p only); a hard `maxVideoSize` is not set, so single-rendition 1080p channels still play.
