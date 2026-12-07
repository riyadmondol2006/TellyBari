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
- **Logging.** No credentials or full stream URLs with query strings are logged; diagnostics redact them.
- **No exported components** other than the launcher activity. No content providers exposed.
- **Parental PIN** is stored as a salted SHA-256 hash. It is a household convenience lock, not strong security.
- **DRM / geo-blocking / access control** are never bypassed.

## Dependencies
All dependencies are open-source from Google Maven / Maven Central with pinned versions in
`gradle/libs.versions.toml`. See `THIRD_PARTY_NOTICES.md` and the dependency review in `TEST_REPORT.md`.
