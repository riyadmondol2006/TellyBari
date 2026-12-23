# Security

## Reporting
Please report vulnerabilities privately to the maintainer (riyadm) rather than in a public issue.
Include steps to reproduce and the app version.

## Threat model in brief
Playlists, guide data, logos and streams come from third parties and are treated as untrusted input.

- **Parsing limits.** Playlist and guide downloads have size caps, per-line and per-field length limits, and
  entry-count limits. Malformed entries are skipped, never fatal.
- **XML.** XMLTV is parsed with a streaming `XmlPullParser` with DOCTYPE processing off — no external entities,
  no entity expansion (XXE / billion-laughs safe).
- **URL schemes.** Only `http`/`https` are accepted for playlists, guides and streams. Other schemes in a
  playlist (rtmp, srt, udp, file, content, javascript …) are skipped and counted.
- **TLS.** Certificate validation is never disabled. Only system CAs are trusted (user-installed CAs are not).
- **Cleartext HTTP.** Allowed because a large share of public IPTV streams are HTTP-only (documented in
  `app/src/main/res/xml/network_security_config.xml`). Metadata downloads refuse HTTPS→HTTP redirect downgrades.
- **Redirects / timeouts.** Bounded redirects; connect/read/first-frame timeouts everywhere; bounded retries.
- **Logging.** No credentials or full stream URLs with query strings are logged; diagnostics redact them. Of every stream
  that is not from the built-in public list only the server is shown. Media3's own log goes through the same filter:
  exceptions are logged and shown by kind only, because libraries quote what a server sent, which may be a signed address.
- **Provider accounts** (Xtream, Stalker). Answers are read as bounded streams (size, nesting, string and entry limits).
  Logins, tokens and MAC addresses are kept out of logs, error texts and `toString`; links made for one viewer are shown
  with their host only. Logins are stored in the app's private database without extra encryption, and the user's own
  backup file contains them. Redirects never carry a login further than the account's own server decides (Xtream) or the
  same host (Stalker), and never from https to http.
- **No exported components** other than the launcher activity. No content providers exposed.
- **Parental PIN** is stored as a salted SHA-256 hash. It is a household convenience lock, not strong security.
- **DRM / geo-blocking / access control** are never bypassed.

## In-app updates
- Source: only this repository's GitHub Releases over HTTPS (no HTTPS→HTTP redirects). The app reads the release's
  `update.json` manifest from `github.com/<repo>/releases/latest/download/` (CDN, not rate-limited); the REST API is
  only a fallback for releases without a manifest.
- A release is used only if its tag is `v<major>.<minor>.<build>`, it is not a draft/pre-release and it has both
  `TellyBari-<version>.apk` and `<apk>.sha256` assets on https URLs.
- Before installing, the downloaded APK must match the published SHA-256, have the package name
  `com.riyadm.tellybari`, a higher version code, and **the same signing certificate as the installed app**.
  Android's package installer then asks the user to confirm (it also enforces the signature).
- Releases are built and signed only by CI from `main`; the keystore lives in GitHub Actions secrets and is never
  committed. Debug builds and builds without the release key never check for updates.

## Dependencies
All dependencies are open-source from Google Maven / Maven Central with pinned versions in
`gradle/libs.versions.toml`. See `THIRD_PARTY_NOTICES.md` and the dependency review in `TEST_REPORT.md`.
