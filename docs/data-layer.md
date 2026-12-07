# Data layer (`:core:parsing`, `:core:data`)

How TellyBari turns a public M3U playlist and XMLTV guide into a fast local catalog, and how user data survives
everything. Every number in this file was measured as described in [Measurements](#measurements); nothing is estimated.

## Modules

| Module | What it contains | Android? |
|---|---|---|
| `:core:parsing` (`com.riyadm.tellybari.core.parsing`) | `M3uParser`, `ChannelNames`, `Countries`, `Categories`, `Languages`, `ChannelKeys`, `PlaylistAssembler`, `StableNumbering`, `XmltvParser`, `EpgMatcher`, `SearchText`/`SearchQuery`, `UrlRules` | No (pure Kotlin/JVM; XmlPullParser API only) |
| `:core:data` (`com.riyadm.tellybari.core.data`) | Room database, every repository in `core/model/Repositories.kt`, `StreamHealthReporter`, downloader, WorkManager workers, `DataContainer` | Yes |

## Channel identity and numbering

- **Key** (`ChannelKeys`): the tvg-id lowercased (`BBCNews.uk@Africa` → `bbcnews.uk@africa`). A feed that only names a
  quality (`@SD`, `@HD`, `@FHD`, `@UHD`, `@4K`, or such a suffix like `@EnglishHD`) is removed, so quality variants share
  one key and become alternative streams of one channel (`ArirangTV.kr@SD` + `@HD` → `arirangtv.kr`). Regional or
  language feeds (`@Africa`, `@East`, `@English`) stay separate channels. Without a tvg-id the key is
  `name:<folded name>|<country>`.
- **Country**: the part of the tvg-id after the last `.` before `@`, validated against the ISO 3166 list (+ `XK`);
  IPTV-org's `uk` becomes `GB`. Falls back to a `tvg-country` attribute. Unknown → null.
- **Name cleanup**: `(720p)`/`(576i)`/`(4K)` → `qualityLabel`; `[Geo-blocked]`, `[Not 24/7]` and the combined
  `[Not 24/7;Geo-blocked]` → flags. Other parentheses, such as `(United States)`, are part of the name.
- **Categories**: `group-title` split on `;`, lowercased, `undefined` dropped.
- **Numbers** (`StableNumbering`, table `channel_numbers`): a key keeps its automatic number forever, including after
  it leaves the playlist and returns. New keys continue after the highest automatic number, in playlist order, skipping
  custom numbers. Custom numbers live in `channel_prefs`; the effective number is `custom ?: automatic`.

## Schema (Room v1, exported to `core/data/schemas/…/1.json`)

The catalog is rebuilt from downloads. User data is keyed by **channel key**, never by row id, so it survives refreshes,
a channel disappearing and returning, purges and restores from backup.

| Table | Purpose | Keys / indexes |
|---|---|---|
| `channels` | Catalog plus denormalised hidden/blocked/custom/effective number for single-scan lineups | `key` unique; `number`, `name_sort`, `country_code`, `playlist_order`, `tvg_id` |
| `streams` | URLs per channel with UA/referrer and health stats | `(channel_id, url)` unique; `source_id`; FK → channels (cascade) |
| `channel_categories`, `channel_languages` | Join tables for filters and facets | PK `(channel_id, value)`; index on value |
| `channel_numbers` | key → automatic number, never purged | `number` unique |
| `channel_prefs` | key → hidden, blocked, custom number | `custom_number` unique |
| `favorite_groups`, `favorite_items` | Groups (id 1 = default, always seeded) and ordered keys | `(group_id, channel_key)`; `channel_key` |
| `history` | One row per key, last watch time | `last_watched_at` |
| `programs` | Guide entries; id = `(channelId shl 32) or startSeconds`, stable across refreshes | `(channel_id, start_ms)`, `stop_ms`, `epg_source_id` |
| `reminders` | Program reminders (keep title, start and channel key) | `start_ms` |
| `playlist_sources`, `epg_sources` | Sources, ETag/Last-Modified/SHA-256, status | `url` unique |
| `meta` | Bookkeeping (language-enrichment ETag/time) | — |

Rules:

- A channel that leaves the playlist is kept with `in_playlist = 0` (and its streams). It is purged after 30 days
  only if no favorite, history, pref or reminder references its key. Its number stays reserved.
- The All/Category/Country/Language lineups show only `in_playlist = 1`; Favorites and Recent also show kept channels.
- The database runs in WAL mode, so the UI keeps reading while an import transaction runs.

## Playlist refresh pipeline

1. **Download** (`MetadataDownloader`, one shared `OkHttpClient`: connect 15 s, read 30 s, per-call timeout 180 s).
   http/https only. Redirects are followed manually, at most 5, and an https → http downgrade is refused. Conditional
   GET with the stored ETag/Last-Modified (304 → `NotModified`). Caps: 40 MB on the wire, 80 MB after decompression.
   Gzip is detected by magic bytes. The body is streamed into the parser and never buffered whole.
2. **Parse** (`M3uParser`, line-based): BOM, CRLF/CR/LF, blank and garbage lines, quoted/unquoted attributes, commas
   inside quotes, `#EXTVLCOPT` UA/referrer (including the doubled `#EXTVLCOPT:http-user-agent=#EXTVLCOPT:…` form),
   `#EXTGRP`. Limits: 16 KiB per line, 100,000 entries. Values with control characters are rejected as headers.
   Non-http(s) entries (rtmp, srt, udp…) are skipped and counted by scheme; broken entries are skipped and counted.
3. **Assemble** (`PlaylistAssembler`): group by key, drop exact duplicate URLs, at most 32 streams per channel.
4. **Sanity check**: zero channels, or fewer than 50 % of the previous import once that had ≥ 50 channels →
   `Failed(INVALID_CONTENT)`. Old data is kept, and validators are not stored, so the next attempt downloads again.
   Unchanged bytes (same SHA-256) → `NotModified` without a merge.
5. **Merge** (`PlaylistMerger`, one Room transaction): upsert channels by key (row ids stay stable), upsert streams by
   `(channel, url)` so health stats survive, write only changed metadata, re-derive presence and stream counts, re-apply
   prefs and numbers, purge, and sync guide sources from `x-tvg-url`/`url-tvg` (`fromPlaylist = true`).
   Several playlists share one numbering space. The lowest source id provides a shared channel's metadata; the other
   sources add streams.
6. **Language enrichment** (`LanguageEnricher`, best effort, after a successful built-in import, at most every 20 h):
   `index.language.m3u` is matched by the same key. Group titles (English language names) are mapped to ISO 639-3 by a
   table generated from IPTV-org's `languages.json` for all 210 names used on 2026-12-07, with the platform locale data
   as fallback. Any failure changes nothing.
7. `refreshState` reports `Running(progress)` (download 0–0.7, merge from 0.8) and then `Done(result, time)`.
   Concurrent `refresh()` calls share one run. The run executes in the app scope, so closing a screen does not abort it.

## Guide (EPG) pipeline

- Sources: playlist-declared URLs (auto) plus user URLs (http/https only). Disabling or removing a source deletes its
  programmes.
- Download caps: 60 MB on the wire, 400 MB of XML, 600 s per call; gzip by magic bytes.
- Parsing (`XmltvParser` on `android.util.Xml.newPullParser()`): DOCDECL processing off; a document with an inline DTD
  (`<!DOCTYPE … [ … ]>`) or `ENTITY` is rejected before its content is read; truncated documents are rejected; text is
  length-limited (title 300, description 2,000). Times are `yyyyMMddHHmmss ±hhmm`; a missing offset means UTC. A
  missing `stop` takes the next programme's start on the same channel, otherwise the programme is dropped (never invented).
- Matching (`EpgMatcher`, strict): exact id (case-insensitive) → quality variant → feed-less guide id vs our id without
  its feed → normalised display name **and** the same country on both sides (the guide id must carry a country). No
  fuzzy matching. A name claimed by two guide channels is ambiguous and unused. Each of our channels takes its strongest
  match only.
- Storage: only programmes overlapping now − 6 h … now + 3 days, for matched channels, inserted in 2,000-row
  transactions. Programmes of the same source not seen in a successful run are deleted; ended programmes (< now − 6 h)
  are deleted on every refresh. An empty, broken or truncated guide is `Failed(INVALID_CONTENT)` and changes nothing.

## Lineup and search

- Lineups are single SQL queries on indexed columns and join tables (`ChannelQueries`). Sort NUMBER / NAME (folded
  name); PLAYLIST uses the filter's natural order (playlist order, the favorites order, or most recent first).
  Hidden and blocked channels are excluded. With `hideUnavailableChannels`, channels whose streams all failed recently
  are excluded; the flow re-evaluates when a stored `unavailable_until` passes (checked at least every 30 minutes while
  one is pending; no timer otherwise) and emits only on change.
- Search folds the query and every channel's `search_text` (name, tvg-id, country code, English and Bengali country
  names, categories, languages) with `SearchText.fold`: lowercase, Latin diacritics removed, Bengali and other scripts
  kept, punctuation-insensitive, Unicode digits → ASCII. A row matches when the query is its number, when every token
  prefixes a word, or when the whole query occurs inside the name. Ranking: exact number, exact name, name prefix,
  word prefix, contains. LIKE wildcards in queries are escaped.
- **LIKE scan vs FTS4 (measured, see below):** FTS4 answered the prefix queries in 0–3 ms against 21–39 ms for the LIKE
  scan over 20,000 rows. LIKE was kept for v1 because it gives exactly the documented semantics: infix "contains"
  matching, which FTS cannot do, and the same folding for Bengali. FTS4's unicode61 tokenizer was not verified on
  Bengali. Revisit if on-device search over 20k channels turns out too slow.

## Stream health and first launch

- `StreamHealthReporter.reportSuccess/Failure` update the stream (never delete). Failure windows: FORBIDDEN and
  NOT_FOUND 6 h; UNSUPPORTED 24 h; DECODER 1 h; TIMEOUT, SERVER_ERROR and UNKNOWN 30 min; NO_NETWORK is ignored. A
  channel is temporarily unavailable only while **all** of its listed streams are inside a failure window.
- `getStreams()` order: listed, not failing, success in the last 7 days, fewest consecutive failures in the last
  24 h, latest success, source, playlist order.
- `firstLaunchCandidates()`: pool = curated keys ∪ news/general channels of the preferred country (settings, else the
  device locale's country) ∪ channels with a success in the last 7 days. Score: curated 100 − 2·rank, country +70,
  any https stream +15, declared ≥ 720p +15 (< 720p −20), geo-blocked −60, not 24/7 −60, recent success +200,
  currently failing stream −30. Hidden, blocked, not listed and temporarily unavailable channels are excluded.

### Curated first-channel list and how it was verified

All keys were checked in `index.m3u` downloaded 2026-12-07. The listed stream of each was probed once on 2026-12-07
around 01:02 UTC from the development machine's network with `ffmpeg 9.0.2` decoding the first 4 s of video
(`ffmpeg -i URL -map 0:v:0? -t 4 -f null -`). A result is only a snapshot from one network: geo-blocking and
uptime differ by region and time, which is why ranking also uses each device's own success history.

| Order | Key (tvg-id) | Probe result |
|---|---|---|
| 1 | `aljazeera.qa@english` (AlJazeera.qa@English) | 100 frames / 4 s decoded (official CDN) |
| 2 | `nbcnewsnow.us` (NBCNewsNOW.us@SD) | 120 frames / 4 s |
| 3 | `cbsnews247.us` (CBSNews247.us@SD) | 120 frames / 4 s |
| 4 | `abcnewslive.us` (ABCNewsLive.us@SD) | 120 frames / 4 s |
| 5 | `euronewsenglish.fr` (EuronewsEnglish.fr@SD) | 120 frames / 4 s |
| 6 | `africanewsenglish.fr` (AfricanewsEnglish.fr@SD) | 100 frames / 4 s (official CDN) |
| 7 | `trtworld.tr` (TRTWorld.tr@SD) | 100 frames / 4 s |
| 8 | `nhkworldjapan.jp` (NHKWorldJapan.jp@SD) | 100 frames / 4 s |
| 9 | `cgtn.cn` (CGTN.cn@SD) | 120 frames / 4 s |
| 10 | `arirangtv.kr` (ArirangTV.kr@SD) | 120 frames / 4 s |
| 11 | `i24newsenglishworld.il` (i24NEWSEnglishWorld.il@SD) | 100 frames / 4 s |
| 12 | `livenowfromfox.us` (LiveNOWfromFOX.us@SD) | 120 frames / 4 s |
| 13 | `redbulltv.at` (RedBullTV.at@SD) | 120 frames / 4 s (official CDN) |

Probed but **not** curated:

- DW English: no video stream opened (an earlier attempt returned HTTP 403).
- GB News: HTTP 403.
- France 24 English and CNA International: decoded, but only via a third-party relay (`freem3u.xyz`) whose playlist
  referenced a "no-signal" placeholder segment.
- CNN, Sky News (IE), TVP World and NDTV 24x7: decoded, but via third-party relays or test endpoints rather than the
  broadcaster's distribution.
- Bloomberg TV+: decoded, but declares 2160p, which is heavy for low-end boxes.
- France 24 Spanish and DW Español: decoded, but not English-language defaults.
- NASA TV is not in today's playlist; `NasaTV.mk` is an unrelated channel.

## Settings, backup, reminders, connectivity, background work

- **Settings**: DataStore file `files/datastore/settings.json` holding the JSON of `AppSettings`
  (`ignoreUnknownKeys`, `coerceInputValues` for unknown enum values, defaults encoded). A corrupt file is replaced by
  defaults. Values are sanitised (refresh intervals 6–168 h, timeouts, country/language codes, time zone).
- **Backup**: `{"format":"tellybari-backup","version":1,…}` with settings, favorite groups (keys and order),
  hidden/blocked keys, custom numbers, the built-in playlist's enabled flag, and user playlists and guide sources.
  Import validates everything first (format, version ≤ 1, sizes, keys, http(s) URLs, unique numbers 1–99,999). Database
  changes apply in one transaction; settings are written after it commits. Favorites and prefs are replaced; sources
  are only added. Choices for channels that are not downloaded yet apply when they arrive.
- **Reminders**: WorkManager one-time work 2 min before the start. The notification (channel `program_reminders`)
  opens the app's launch intent (leanback launch intent as fallback) with action
  `com.riyadm.tellybari.action.PLAY_CHANNEL` and string extra `channel_key`. Nothing is posted when
  `POST_NOTIFICATIONS` is not granted or notifications are disabled; the reminder is consumed either way.
- **NetworkMonitor**: default-network callback; online = INTERNET capability (VALIDATED deliberately not required).
- **Work**: unique periodic `tellybari-playlist-refresh` (every `playlistRefreshHours`) and `tellybari-epg-refresh`
  (every `epgRefreshHours`; cancelled when the guide is off), both with a CONNECTED constraint, and
  `tellybari-reminder-<programId>`. Transient failures are retried up to 3 times.

### Wiring (for `:app`)

```kotlin
class TellyBariApplication : Application(), AppGraphOwner, Configuration.Provider {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val data by lazy { DataContainer(this, appScope) }
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(data.workerFactory).build()
    override fun onCreate() { super.onCreate(); data.onAppStart() }
}
```

`onAppStart()` schedules periodic work, re-schedules it when intervals change, and refreshes the playlist and guide in
the background when they are stale. On first launch that is immediate. The guide refresh after a playlist update
waits 20 s so the first channel can start before a large XML is parsed. `DataContainer` also exposes `okHttpClient`,
`streamHealthReporter`, `networkMonitor` and `database`.

## Privacy and security summary

No analytics and no TellyBari servers. Downloads send `User-Agent: TellyBari/1.0 (Android)`, no cookies and no
cache. Logs name hosts only, never paths or queries (`UrlRules.hostForLog`). Untrusted input is always size-capped
(see above), http/https only, XXE-safe, and never allowed to replace good data with empty or broken data.

## Measurements

All numbers below come from this repository's tests, which print lines tagged `[JVM measurement]` or
`[JVM/Robolectric measurement]` and assert no timing thresholds. Three runs were done (the last is the final
verification run of the brief's command); where they differ the range is given. They ran on the development machine (16 cores, OpenJDK 25) on 2026-12-07. They are not
emulator or device numbers. Robolectric uses its own SQLite in a JVM, which says little about a low-end
Android TV box.

Real data (downloaded 2026-12-07): `index.m3u` 2,668,117 bytes (ETag and Last-Modified present); `index.language.m3u`
2,951,597 bytes; guide `https://epg.kanya.io/us/guide.xml.gz` 4,786,398 bytes gzip → 38,748,704 bytes XML with 1,401
channels and 63,838 programmes. One curl download of the guide took 0.90 s.

| What | Result |
|---|---|
| Parse real `index.m3u` (`:core:parsing`, plain JVM) | 11,608 `#EXTINF`; 11,595 accepted; unsupported rtmp 12, srt 1; malformed 0; 11,423 channels, 171 with > 1 stream; parse 85–154 ms, assemble 8–10 ms |
| Parse + assemble 20,000 synthetic entries (plain JVM, warm run) | parse 207–332 ms, assemble 36–49 ms |
| `SearchText.fold` × 20,000 names (cold) | 131–169 ms |
| Import 20,000 synthetic channels (Robolectric: local MockWebServer + parse + merge) | first import 3,492–4,147 ms; re-import with every row changed 1,416–1,677 ms |
| Lineup over 20,000 (Robolectric, incl. mapping to `Channel`) | by number 169–228 ms, by name 250–325 ms, one category (3,334 rows) 28–36 ms |
| Search over 20,000, limit 200, warm (LIKE) | 21–39 ms per query |
| Same token-prefix queries via an FTS4 index (comparison only) | index build 83–108 ms; 0–3 ms per query |
| Import real `index.m3u` (Robolectric) | 11,423 channels in 3,002–3,090 ms; search 11–17 ms |
| Import real kanya.io guide with the real playlist loaded (Robolectric: local server + gunzip + parse + match + store) | 729–891 ms; 23,481 programmes delivered after the window/channel filter, 40,357 filtered, 0 invalid; 453 of our channels matched; 23,678 rows stored (a guide channel can map to more than one of our rows) |

How to reproduce the real-data lines:
`TELLYBARI_REAL_M3U=/path/index.m3u TELLYBARI_REAL_EPG=/path/guide.xml.gz ./gradlew :core:parsing:test :core:data:testDebugUnitTest -i`.

## Known gaps

- No emulator or device measurements yet. All timings above are JVM/Robolectric.
- Search is a LIKE scan (see the measured trade-off above). Consider FTS4 plus a contains fallback if on-device
  search is too slow.
- Guides with opaque channel ids (e.g. 24-hex ids in kanya.io) can only match by exact id; name matching needs a country
  in the guide id.
- When two guide sources cover the same channel, their programmes can overlap; there is no source priority.
- `isTemporarilyUnavailable` is evaluated when a flow emits; lineups re-check when an unavailability expires.
- Parsing (playlists, guides) and the guide's bulk insert run at background thread priority (docs/performance.md).
- Settings from a backup are written after, not inside, the database transaction.
- The 30-day purge runs during playlist merges only.
- Parental `restrictedCategories` are not applied in the data layer (PIN flow belongs to the UI).
- The built-in favorites group is stored as "Favorites"; the UI should show its own localised label for id 1.
