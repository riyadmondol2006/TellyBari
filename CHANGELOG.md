# Changelog

All notable changes are listed here. Format: [Keep a Changelog](https://keepachangelog.com/); versions follow
semantic versioning.

## [Unreleased]

### Changed (performance, `feature/performance`; measured on a 1 GB / 2-core TV emulator, docs/performance.md)
- Baseline Profile for the TV journeys: far fewer JIT compilations at start-up and while browsing.
- Low-RAM devices (≤ 1.5 GB RAM, small heap or Android low-RAM flag): smaller media buffers and logo cache; logos as
  ordinary bitmaps (cheaper to decode).
- Playlist and guide parsing run at background thread priority.
- The channel lineup is re-evaluated when a temporary unavailability ends instead of every five minutes.

### Fixed
- The media buffer memory caps (24/40/64 MiB per buffer profile) were not applied with Media3 1.11; they are now.

## [1.0.0-rc.1] — 2026-12-07 (local release candidate, not published, debug-signed)

### Added
- One APK for Android phones, tablets, Android TV and Google TV (Android 8.0+).
- Zero-configuration start: downloads the IPTV-org channel list, picks a working channel and plays it full screen;
  later launches resume the last channel.
- Android TV interface: full-screen player, channel banner with now/next, channel sidebar with filters (favorites,
  recent, categories, countries, languages, search), quick actions, playback controls, home screen, program guide
  grid, settings, channel info, numeric channel entry, remote-key mapping with configurable buttons.
- Phone/tablet interface: Live TV with channel list, immersive full screen, swipe gestures, picture-in-picture,
  Channels, Favorites (groups, reorder), Guide, More/Settings; adaptive layouts for tablets and landscape.
- Program guide from XMLTV (playlist-declared and user sources), now/next, reminders.
- Favorites with multiple groups, recently watched, hidden/blocked channels, stable and custom channel numbers.
- Media3 playback: HLS, DASH, progressive and MPEG-TS over HTTP(S); bounded retries, alternative streams, mid-stream
  reconnection, failure classification, media session (remote/Bluetooth/PiP next-previous), playback details.
- Simple Mode, high contrast, reduced motion, text sizes; English and Bengali.
- Parental PIN with locked categories; sleep timer; backup/restore of favorites and settings.
- Original TellyBari branding: logo, adaptive/themed launcher icon, TV banner, icon set.

### Security & privacy
- No ads, analytics, telemetry or accounts. Untrusted-input limits for playlists and guides, XML DOCTYPE rejected,
  http/https only, TLS never weakened, URLs redacted from logs.
