<p align="center">
  <img src="branding/exports/store-icon-512.png" width="120" alt="TellyBari – free live TV and IPTV player app icon">
</p>

<h1 align="center">TellyBari — Free Live TV &amp; IPTV Player for Android TV, Google TV and Android</h1>

<p align="center"><b>Open the app. Watch TV.</b><br>
A free, open-source, zero-setup IPTV player with 10,000+ free live TV channels, a TV-remote-first design and a big-text Simple Mode for seniors.</p>

<p align="center">
  <a href="https://github.com/riyadmondol2006/TellyBari/releases/latest"><img src="https://img.shields.io/github/v/release/riyadmondol2006/TellyBari?label=download&amp;color=19C3A6" alt="Latest release"></a>
  <a href="https://github.com/riyadmondol2006/TellyBari/releases"><img src="https://img.shields.io/github/downloads/riyadmondol2006/TellyBari/total?color=19C3A6" alt="Downloads"></a>
  <a href="https://github.com/riyadmondol2006/TellyBari/actions/workflows/release.yml"><img src="https://github.com/riyadmondol2006/TellyBari/actions/workflows/release.yml/badge.svg" alt="Build"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-blue" alt="GPL-3.0 license"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Android%20TV%20%7C%20Google%20TV-ready-19C3A6" alt="Android TV and Google TV">
</p>

**TellyBari** is a free **live TV app** and **IPTV player** for **Android TV**, **Google TV**, Android phones and
tablets. Install it, open it, and a live channel starts playing — no account, no sign-up, no playlist to type, no ads
and no tracking. It plays the community **IPTV-org** list of free public channels (news, sports, movies, kids, music,
religious and more from almost every country) and also any **M3U / M3U8 playlist**, **Xtream Codes account**,
**Stalker portal** and **XMLTV EPG** you add.

It was designed for people who just want to watch TV — including **elderly viewers** — with a basic TV remote:
**▲ ▼ change channel, ◀ channel list, ▶ options, OK to pick.** Power users still get favourite groups, custom channel
numbers, button remapping, parental PIN, audio/subtitle tracks and more.

[**⬇ Download the latest APK**](https://github.com/riyadmondol2006/TellyBari/releases/latest) — one APK works on
phones, tablets, Android TV and Google TV.

| Android TV / Google TV | Android phone |
|---|---|
| <img src="docs/screenshots/tv/banner_now_next_1080p.png" width="480" alt="TellyBari on Android TV – channel banner with now and next programme"> | <img src="docs/screenshots/mobile/02_live_tv.png" width="200" alt="TellyBari live TV on an Android phone"> |
| <img src="docs/screenshots/tv/sidebar_channels_1080p.png" width="480" alt="TellyBari IPTV channel list on Google TV"> | <img src="docs/screenshots/mobile/13_guide.png" width="200" alt="TellyBari TV guide (EPG) on Android"> |

## Features

- **Zero setup live TV** — first launch downloads the free channel list, finds a channel that actually works and
  plays it full screen. Later launches resume your last channel in about two seconds.
- **Made for a TV remote** — every function works with arrows, OK and Back. Channel buttons, number buttons and
  Bluetooth remotes work too. Number keys jump straight to a channel.
- **Simple Mode for seniors** — bigger text, high contrast, fewer menus, favourites first, longer channel info,
  automatic skipping of channels that are not working. Ideal for grandparents and anyone with weak eyesight.
- **10,000+ free channels** organised by **country and language**, with favourites, recently watched and fast search
  (Bangla / Bengali and other scripts included). Your own country's channels are numbered first.
- **Optional channel categories** — turn on Settings › Channels › *Channel categories* for 16 tidy lists such as News,
  Sports, Movies, Kids and Music (off by default). The built-in channels' categories were curated with AI help: a
  best effort, not data from the broadcasters.
- **TV guide (EPG)** — XMLTV program guide with now/next, a classic TV grid and reminders.
- **Your own sources: M3U / M3U8, Xtream Codes, Stalker, XMLTV** — add a playlist link, an Xtream account (server, user
  name, password), a Stalker portal (address, MAC address) or a guide URL. TellyBari includes no accounts.
- **Reliable streaming** with AndroidX Media3 / ExoPlayer: HLS, DASH, MPEG-TS and progressive streams, automatic retry
  and alternative streams, clear messages instead of error codes.
- **Phone & tablet** — portrait player with channel list, full screen, picture-in-picture, and swipes you choose:
  up/down or left/right to change channel, or up/down for the channel list and TV guide.
- **Parental PIN, sleep timer, backup & restore, hidden/blocked channels, custom channel numbers.**
- **Automatic in-app updates** — TellyBari tells you when a new version is out and installs it from inside the app.
- **Private by design** — no ads, no analytics, no tracking, no account, no TellyBari server.
- **English and Bangla (বাংলা)** interface.

## Download & install

1. Go to [**Releases**](https://github.com/riyadmondol2006/TellyBari/releases/latest) and download
   `TellyBari-<version>.apk`.
2. **Android phone / tablet:** open the APK and allow installing from your browser or file manager.
3. **Android TV / Google TV:** use a downloader app on the TV (open the release link) or install from a computer:
   ```bash
   adb connect <tv-ip-address>:5555
   adb install TellyBari-<version>.apk
   ```
4. Open **TellyBari** — TV starts playing. Updates are offered inside the app from then on.

Each release also has a `.sha256` checksum file. Requires Android 8.0 or newer.

## FAQ

**Is TellyBari free?** Yes. Free and open source (GPL-3.0), with no ads, subscriptions or in-app purchases.

**Which devices does it work on?** Android phones and tablets, Android TV and Google TV (Android 8.0+), from one APK.
Other Android-based TV boxes and sticks should work too; Amazon Fire TV has not been tested.

**Where do the channels come from?** From the public, community-maintained
[IPTV-org](https://github.com/iptv-org/iptv) list. TellyBari is an independent player, is not affiliated with
IPTV-org and does not host any channel. Public channels are sometimes offline or not available in every country;
TellyBari never bypasses DRM, geo-restrictions or access controls.

**Can I use my own IPTV playlist or account?** Yes: Settings › Advanced › Extra channel lists › *Add channel list or
account* — an M3U/M3U8 link, an Xtream account or a Stalker portal, with the details your own TV provider gave you. Live
channels only, no films or series. XMLTV guide URLs can be added the same way.

**Is it easy for elderly people?** That is the main goal: it opens straight into live TV, uses only a few remote
buttons, explains problems in plain words and has a Simple Mode with large text.

**How do updates work?** Once a day TellyBari checks this project's GitHub Releases. When a new version exists it asks
you; the download is checked (SHA-256 and the same signing key) before Android installs it.

**Does it collect data?** No. See [PRIVACY.md](PRIVACY.md).

## Build from source

Requirements: JDK 21+, Android SDK platform 37 (minor 2), build-tools 37.

```bash
./gradlew assembleDebug                          # debug APK → app/build/outputs/apk/debug/
./gradlew testDebugUnitTest :core:parsing:test   # 340+ unit and screenshot tests
./gradlew assembleRelease                        # R8-minified release APK
```

Release signing uses a git-ignored `keystore.properties` locally or `TELLYBARI_KEYSTORE_*` environment variables in CI.
Every push to `main` is built, tested, signed and published as a GitHub Release by
[`.github/workflows/release.yml`](.github/workflows/release.yml); `versionName` is `1.0.<build>` and `versionCode` is
the commit count.

## Project layout

```
app/                Application, MainActivity (TV vs phone), manual DI, manifest, branding resources
core/model          Domain models and repository contracts (pure Kotlin)
core/parsing        M3U and XMLTV parsing, channel identity, numbering, EPG matching, search (pure JVM)
core/data           Room, DataStore, OkHttp, WorkManager, in-app updater
core/playback       Media3 / ExoPlayer playback engine
core/designsystem   Design tokens, theme, components, original icons
core/ui             Shared ViewModels and strings (English + Bangla)
feature/tv          Android TV / Google TV interface (Compose for TV)
feature/mobile      Phone and tablet interface (Material 3)
```

More: [ARCHITECTURE.md](ARCHITECTURE.md), [DECISIONS.md](DECISIONS.md), [CONTRIBUTING.md](CONTRIBUTING.md),
[TEST_REPORT.md](TEST_REPORT.md), [KNOWN_ISSUES.md](KNOWN_ISSUES.md), [SECURITY.md](SECURITY.md).

## Contributing

Issues, translations and pull requests are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md). New languages need only a
`values-<lang>/strings.xml`.

## License

TellyBari is free software under the **GNU General Public License v3.0** ([LICENSE](LICENSE)). Third-party components
are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Developer: **riyadm**.

<sub>Keywords: free IPTV player, IPTV app for Android TV, Google TV live TV app, free live TV channels, M3U player,
M3U8 player, Xtream Codes player, Stalker portal player, EPG TV guide, XMLTV, IPTV-org player, Bangla TV app, live TV for elderly / seniors, open-source IPTV.</sub>
