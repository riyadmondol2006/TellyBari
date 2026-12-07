<p align="center">
  <img src="branding/exports/store-icon-512.png" width="112" alt="TellyBari logo">
</p>

<h1 align="center">TellyBari: Live TV &amp; IPTV</h1>
<p align="center"><b>Open the app. Watch TV.</b></p>

TellyBari is a free, open-source, zero-configuration live TV and IPTV player for Android phones, tablets,
Android TV and Google TV, designed for simplicity, smooth remote navigation, accessibility and modern streaming.

Install it, open it, and a live channel starts playing. No account, no sign-up, no playlist to type in, no ads,
no tracking.

| Android TV | Phone |
|---|---|
| <img src="docs/screenshots/tv/banner_now_next_1080p.png" width="480" alt="Channel banner on TV"> | <img src="docs/screenshots/mobile/02_live_tv.png" width="200" alt="Live TV on a phone"> |
| <img src="docs/screenshots/tv/sidebar_channels_1080p.png" width="480" alt="Channel list on TV"> | <img src="docs/screenshots/mobile/13_guide.png" width="200" alt="Program guide on a phone"> |

All screenshots are of the real app (Google TV emulator and a Pixel 6), see `docs/screenshots/`.

> **Status:** local release candidate `1.0.0-rc.1`. Not published. See `TEST_REPORT.md` for exactly what was tested
> and `KNOWN_ISSUES.md` for what is not.

## Features

- **Zero configuration.** First launch downloads the public [IPTV-org](https://github.com/iptv-org/iptv) channel
  list, picks a channel that is actually working and plays it full screen. Later launches resume the last channel in
  about two seconds.
- **Works like a TV.** Up/Down (or CH+/CH−) change channel, Left opens the channel list, Right opens options, number
  keys jump to a channel. Everything works with a basic D-pad remote: arrows, OK and Back.
- **Channel list** of 11,000+ channels with favorites (several groups), recently watched, categories, countries,
  languages and fast local search (Bengali and other scripts included).
- **Program guide** (XMLTV) with now/next, a TV-style grid and reminders, when guide data exists. Channels without
  data simply say so; nothing is invented.
- **Reliable playback** on Media3/ExoPlayer: HLS, DASH, progressive and MPEG-TS over HTTP(S); bounded automatic retries
  and alternative streams; plain-language messages with big *Try again* / *Next channel* buttons.
- **Simple Mode** for elderly viewers: bigger text, high contrast, fewer menus, favorites first, longer info, reduced
  motion. English and Bengali (বাংলা).
- **Phone and tablet:** portrait player with channel list, immersive full screen, swipe to change channel,
  picture-in-picture, touch-friendly guide.
- **Your data stays on your device:** favorites, history and settings are local; optional backup file you control.
- Optional extras: parental PIN with locked categories, sleep timer, custom channel numbers, hidden/blocked channels,
  extra M3U playlists and XMLTV guides, audio/subtitle track choice, picture size (fit/fill/stretch/zoom).

## Install (for testing)

TellyBari is not in any store yet. To try the local build:

**Phone (USB debugging on):**
```bash
adb install app/build/outputs/apk/release/app-release.apk
```

**Android TV / Google TV:** enable *Developer options* → *USB/Network debugging*, then
```bash
adb connect <tv-ip-address>:5555
adb install app/build/outputs/apk/release/app-release.apk
```
TellyBari then appears in the TV's app row. The release candidate is **signed with the local debug key** (no release key
exists yet), so a future store version will not install over it — uninstall it first.

## Build

Requirements: JDK 21+, Android SDK with platform 37 (minor 2) and build-tools 37.

```bash
./gradlew assembleDebug                 # debug APK: app/build/outputs/apk/debug/
./gradlew assembleRelease               # R8-minified release APK (debug-signed unless keystore.properties exists)
./gradlew testDebugUnitTest :core:parsing:test   # unit + screenshot tests
./gradlew lintDebug
```

To sign with your own key, create a git-ignored `keystore.properties` with `storeFile`, `storePassword`, `keyAlias`,
`keyPassword`.

## Project layout

```
app/                Application, MainActivity (TV vs phone), manual DI, manifest, branding resources
core/model          Domain models and repository contracts (pure Kotlin)
core/parsing        M3U and XMLTV parsing, channel identity, numbering, EPG matching, search (pure JVM)
core/data           Room, DataStore, OkHttp, WorkManager: every repository implementation
core/playback       Media3 playback engine (retry/fallback, media session, diagnostics)
core/designsystem   Design tokens, theme, components, original icons
core/ui             Shared ViewModels and strings (English + Bengali)
feature/tv          Android TV / Google TV interface
feature/mobile      Phone and tablet interface
tools/test-streams  Local HLS/DASH/TS fixtures and a failure-simulating test server
branding/           Editable logo sources and exports
docs/               Design system, data layer, playback, TV and mobile notes, screenshots
```

More: `ARCHITECTURE.md`, `DECISIONS.md`, `AGENTS.md` (contributor rules), `CONTRIBUTING.md`.

## Privacy

No ads, analytics, telemetry, accounts or TellyBari servers. Watching a channel connects your device directly to that
channel's provider, which can see your IP address. Details: `PRIVACY.md`. Security notes: `SECURITY.md`.

## Channels and attribution

Channels come from the community-maintained [IPTV-org](https://github.com/iptv-org/iptv) project (released under The
Unlicense). **TellyBari is an independent player and is not affiliated with IPTV-org.** TellyBari does not host,
control or vouch for any channel, and never bypasses DRM, geo-restrictions or access controls. Public channels can be
offline or unavailable in some countries.

## License

TellyBari is free software: GNU General Public License v3.0 (`LICENSE`). Third-party components are listed in
`THIRD_PARTY_NOTICES.md`. Developer: **riyadm**.
