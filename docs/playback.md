# Playback engine (`:core:playback`)

One ExoPlayer for the whole app lifetime, a bounded start/retry/fallback state machine on top of it, and a Media3
`MediaSession` so remotes, Bluetooth and Picture-in-Picture can zap channels. Implements the
`PlaybackController` contract (owned by the lead; unchanged by this work).

## Wiring (for `:app`)

```kotlin
// Main thread, once per process.
val playback: PlaybackController = ExoPlaybackController(
    context = application,
    okHttpClient = sharedOkHttpClient,      // the app's client; a derived client with media timeouts is built from it
    healthReporter = streamHealthReporter,  // from :core:data
    scope = appScope,                       // app lifetime, e.g. SupervisorJob() + Dispatchers.Main.immediate
    config = playbackConfigFrom(settings),  // map AppSettings -> PlaybackConfig; later: playback.updateConfig(...)
    streamResolver = streamResolver,        // from :core:data; default: every stream is playable as stored
)
playback.setSessionActivity(pendingIntentForMainActivity)
```

Integrator responsibilities (UI / app):

- Attach `playback.player` to a surface. The instance never changes.
- **Cover the surface while `Connecting` / `Buffering`.** `stop()` keeps the last decoded frame of the previous
  channel on the surface until the new first frame arrives (Media3 behaviour). Use an overlay, or
  media3-ui-compose's presentation state (`coverSurface`).
- Keep the screen on while playing (`keepScreenOn` on the player view); the engine only holds a CPU/Wi-Fi wake lock.
- Register the zap handler: `setChannelSkipHandler { direction -> … }` (+1 next, −1 previous).
- Call `retry()` when connectivity returns while the state is `Failed(NO_NETWORK)`.
- Call `release()` only at process end.

## Files

| File | Role | Android/ExoPlayer dependency |
| --- | --- | --- |
| `ExoPlaybackController.kt` | Owns the player, executes the state machine, publishes `state` / `tracks` / `diagnostics`. | yes |
| `RecoveryPolicy.kt` | Pure retry / reconnect / fallback decisions. | none |
| `FailureClassifier.kt` | Exception → `FailureKind` + retryable flag + redacted detail. | Media3 exception types only |
| `StreamTypes.kt` | MIME inference from the URL, scheme allowlist. | none |
| `UrlRedactor.kt` | Strips credentials/query/middle path from URLs in logs and diagnostics. | none |
| `BufferProfiles.kt` | `BufferProfile` → `DefaultLoadControl` values; `SwitchableLoadControl`. | Media3 |
| `FastFailLoadErrorPolicy.kt` | Loader-level retries inside Media3 (below our policy). | Media3 |
| `SessionPlayer.kt` | `ForwardingPlayer` given to the media session (next/previous = zap). | Media3 |
| `PlaybackSupport.kt` | Diagnostics ring buffer, connectivity check, default User-Agent, test seams. | Android |

## State machine

Every `play()` / `retry()` starts a new *session* with a new generation id; every stream open is an *attempt*
whose token is stored as the `MediaItem.mediaId`. Every timer and player callback checks
`session === current && attempt === session.attempt && !attempt.finished` and that the player's current
`mediaId` is the attempt token, so anything from a superseded request is ignored. A new `play()` cancels all timers
of the previous session at once (`sessionJob.cancel()`), and every open calls `player.stop()` first, so audio never
overlaps.

```
                 play(request) / retry()
                          │
                          ▼
   ┌──────────────► Connecting(streamIndex, attempt) ◄───────────────────────────────┐
   │                      │                                                          │
   │   first frame, or audio playing (onAudioPositionAdvancing / audio-clock         │
   │   progress); video track but no frame 2 s after audio starts → counts too       │
   │                      ▼                                                          │
   │                 Playing(isPaused, video) ◄──── READY ────┐                      │
   │                      │   ▲                               │                      │
   │            BUFFERING │   │ READY                         │                      │
   │                      ▼   │                               │                      │
   │                   Buffering ── no buffered progress for  │                      │
   │                      │         connect timeout + 5 s ────┤ (stall = TIMEOUT)    │
   │                      │                                   │                      │
   │       error / stall / stream ENDED while started         │                      │
   │                      ▼                                   │                      │
   │      behind live window (≤3) → seek to live edge + prepare (not a failure) ─────┘
   │      else reconnect same stream after 1 s, 3 s, 6 s (shows Buffering) ──► first frame → Playing
   │      reconnects used up / UNSUPPORTED → next stream ──────────────────────────────┤
   │                                                                                    │
   │  start failure (error, or no first frame within connect timeout = watchdog):       │
   │      unrecognised container on PROGRESSIVE/UNKNOWN URL → same URL as HLS (once)    │
   │      NO_NETWORK → Failed(NO_NETWORK) at once, nothing reported                     │
   │      retryable and retries < maxAutoRetries → same stream after 0.5 s / 1.5 s / 3 s┘
   │      otherwise → next stream (failure reported) ──────────────────────────────────┐
   │                                                                                    │
   └──────────────────────────── more streams ◄────────────────────────────────────────┘
                                 none left → Failed(kind, detail)   (UI: Retry / Next channel)

   stop() → Idle      release() → Idle (final)
```

Budgets: start retries per stream = `maxAutoRetries` (clamped 0..5). Reconnects (3) and live-window recoveries (3)
per stream are refilled only after 60 s of uninterrupted playback. Each open has a watchdog, each loader has at
most 2 retries, so every path terminates (`RecoveryPolicyTest` walks the worst case).

### Links that expire

Some accounts (Stalker portals) store no playable address: `StreamResolver.needsResolving(stream)` is true for them, and
the link must be asked for again on every open. All other streams go straight to the player inside the `play()` call, with
no extra coroutine.

For a stream that needs it, an attempt starts with `StreamResolver.resolve()`:

- State is `Connecting` (`Buffering` on a reconnect). The player is stopped and emptied first, so the previous channel is
  neither heard nor restarted by a media key.
- The time it takes counts against the attempt's connect timeout; the first-frame watchdog gets what is left.
- `play()`, `retry()` and `stop()` cancel it. An answer that arrives anyway is ignored (the attempt is no longer live).
- Every start, retry, reconnect and HLS probe asks for a new link; a link is never used twice.
- `StreamResolveException.kind` goes through the same rules as a failed open (table below): `TIMEOUT`, `SERVER_ERROR` and
  `UNKNOWN` are tried again, `FORBIDDEN`, `NOT_FOUND` and `UNSUPPORTED` move to the next stream, `NO_NETWORK` stops.
- Logs and diagnostics show only the host of a resolved link: even its last path segment may be the secret.

### Timeouts and delays

| What | Value | Where |
| --- | --- | --- |
| HTTP connect + read timeout (OkHttp, derived client) | `connectTimeoutSeconds` (clamped 1–120 s) | applies on next stream start |
| First-frame / first-audio watchdog | `connectTimeoutSeconds` | per open; paused while `playWhenReady == false` |
| Video track present, audio playing, no frame | 2 s grace, then counts as started | `AUDIO_START_GRACE_MS` |
| Audio-clock progress that counts as "audio playing" (fallback signal) | 500 ms | `AUDIO_PROGRESS_START_MS` |
| Rebuffer stall (no buffered-position progress while buffering) | connect timeout + 5 s | checked at 1 Hz |
| Start retry backoff | 0.5 s, 1.5 s, 3 s (then 3 s) | `RecoveryPolicy` |
| Mid-playback reconnect backoff | 1 s, 3 s, 6 s | `RecoveryPolicy` |
| Budget refill | 60 s stable playback | `STABLE_PLAYBACK_MS` |
| Media3 loader retries per request | ≤ 2, 500 ms / 1000 ms apart; none for HTTP 4xx except 408/429 | `FastFailLoadErrorPolicy` |

Example (measured, see below): an HTTP 500 stream with `maxAutoRetries = 1` reaches `Failed` after 6 requests
in 3.8 s: 3 requests per attempt (1 + 2 loader retries) and a 0.5 s backoff between attempts.

### Failure classification

`NO_NETWORK` is decided with `ConnectivityManager` at failure time (active network with `NET_CAPABILITY_INTERNET`;
`VALIDATED` is deliberately not required). It applies only to network-level failures; an HTTP response proves the
network works.

| Cause | FailureKind | Retry same stream? |
| --- | --- | --- |
| HTTP 404, 410, DNS failure (UnknownHost) | NOT_FOUND | no |
| HTTP 401, 403, 451 | FORBIDDEN | no (never bypassed) |
| HTTP 5xx, 429, connection refused, broken/empty manifest, HLS playlist stuck/reset, malformed container | SERVER_ERROR | yes |
| Other HTTP 4xx | SERVER_ERROR | no |
| TLS failure | SERVER_ERROR | no (TLS is never weakened) |
| Socket timeout, HTTP 408, watchdog, stall | TIMEOUT | yes |
| Unrecognised container, unsupported manifest/container feature, wrong content type, cleartext blocked, DRM, codec unsupported / exceeds capabilities, disallowed scheme | UNSUPPORTED | no |
| Unrecognised URL whose HLS re-probe also does not parse (e.g. an HTML page) | UNSUPPORTED | no |
| Decoder init/query/decode failure, decoder resources reclaimed, AudioTrack init/write | DECODER | yes |
| Any of the network-level causes above while the device is offline | NO_NETWORK | no; never reported |
| Anything else | UNKNOWN | yes |

`BehindLiveWindowException` is not a failure: seek to the default (live) position and `prepare()`, at most 3 times
per stable period; after that it is handled as a retryable SERVER_ERROR.

### Health reporting

- `reportSuccess(streamId)` when an attempt reaches its first frame / audio (also after a successful reconnect).
- `reportFailure(streamId, kind)` once, when a stream is abandoned (moving to the next stream, or `Failed`).
- Never for `NO_NETWORK`, never for requests superseded by a newer `play()` / `stop()`.

## Media sources

- `OkHttpDataSource` on a client derived from the shared one (`newBuilder()`: shared pool and dispatcher).
- User-Agent: the stream's own (`StreamSource.userAgent`) or `TellyBari/<versionName> (Android) Media3/<version>`.
  `Referer` from `StreamSource.referrer`. Header values outside printable ASCII are dropped (OkHttp would throw).
- Only `http`/`https` URLs reach the player; anything else fails the attempt as UNSUPPORTED.
- Type by URL (`StreamTypes.infer`): `.m3u8`/`.m3u` → HLS; `.mpd` → DASH; `.ts .mp4 .mkv .mp3 .aac .flv …` →
  progressive; `format=` / `output=` / `type=` / `ext=` hints (`output=m3u8`, `manifest(format=m3u8-aapl)`);
  otherwise UNKNOWN → progressive with container sniffing, and if no extractor recognises the bytes the same URL is
  retried once as HLS. A successful probe is remembered in memory (LRU, 128 entries, by stored address and by what the
  opened link looked like) for later retries.
- HLS: chunkless preparation on. Live: Media3 target offset from the playlist; playback speed correction limited to
  0.98–1.02 (Media3 default 0.97–1.03).

### Formats as tested

| Format | Robolectric (JVM) | Pixel 6 (Android 17) |
| --- | --- | --- |
| HLS VOD, TS segments, H.264 Constrained Baseline + AAC-LC | plays | plays |
| HLS live (rolling 5-segment window, looping with discontinuities) | — | plays |
| HLS audio-only (AAC in TS) | starts via audio-clock fallback | starts via `onAudioPositionAdvancing` |
| MPEG-TS over HTTP (finite file with Content-Length) | plays; feed end → reconnect | plays |
| DASH VOD (fMP4, SegmentTemplate) | — | plays |
| Extension-less URL serving HLS (probe) | plays | plays |

Not tested (no claim either way): continuous live MPEG-TS without Content-Length, live DASH, multi-variant HLS / ABR,
fMP4 HLS, HEVC, AC-3/E-AC-3, subtitles (WebVTT / CEA-608), streams with several audio tracks.

Not supported: RTMP, RTSP, SRT, UDP/RTP (rejected by the scheme allowlist; the data layer filters them too), DRM
(classified UNSUPPORTED; protection is never bypassed), Smooth Streaming (module not included).

## Buffer profiles

`DefaultLoadControl` values (design choices, not measurements). Media3 1.11 streaming defaults for comparison:
min 50 s, max 50 s, start 1 s, after rebuffer 2 s, target bytes computed (≈131 MB for video).

| Profile | min buffer | max buffer | start after | resume after rebuffer | memory cap | memory cap, low-RAM device |
| --- | --- | --- | --- | --- | --- | --- |
| FAST_START | 8 s | 25 s | 0.5 s | 1.5 s | 24 MiB | 12 MiB |
| BALANCED (default) | 15 s | 40 s | 1.0 s | 2.5 s | 40 MiB | 16 MiB |
| STABLE | 30 s | 60 s | 2.5 s | 5.0 s | 64 MiB | 24 MiB |

No back buffer; time is not prioritised over the memory cap (protects low-RAM TV boxes): at the cap loading stops,
and playback may start even below "start after". Live HLS rarely reaches max buffer because the playlist window is
shorter. Low-RAM device = `DeviceMemory.isLowRam` (Android low-RAM flag, per-app heap ≤ 128 MB, or < 1.5 GiB RAM);
the controller logs `low-RAM device: media buffer capped at N MiB` at start.

The memory cap is enforced by `SwitchableLoadControl` itself: Media3 1.11's DefaultLoadControl counts bytes per player
through the allocator it hands out, which this player does not use (it uses the one allocator shared by all profiles),
so before December 2026 the caps above were not applied at all and only the durations bounded the buffer
(`BufferProfilesTest` covers the cap; docs/performance.md).

Changing the profile at runtime: `SwitchableLoadControl` keeps one `DefaultLoadControl` per profile with a shared
allocator and switches only in `onPrepared`, i.e. when the player leaves IDLE. Every stream open calls
`player.stop()` first, so **a new profile applies on the next channel start** (or retry/reconnect).

## Decoders, tracks, audio

- `DecoderMode.ALLOW_FALLBACK` → `DefaultRenderersFactory.setEnableDecoderFallback(true)`; `HARDWARE_PREFERRED` →
  Media3 default ordering. Renderers are created with the player, which must stay the same instance, so
  **a decoder-mode change applies after app restart** (logged in diagnostics).
- Audio attributes `USAGE_MEDIA` / `CONTENT_TYPE_MOVIE`, audio focus handled by Media3, pause on becoming noisy.
- Wake mode `NETWORK` (CPU + Wi-Fi lock only while playing; `WAKE_LOCK` declared by this library's manifest).
- Track selection: preferred audio language and subtitle language from config; subtitles disabled unless
  `subtitlesEnabled`. Per-channel choices (`selectAudioTrack`, `selectSubtitleTrack`, overrides) reset on every
  `play()`; `setAudioOnly` disables the video track type and persists across channels.
- `TrackOptions` ids are `a:<group>:<track>` / `t:<group>:<track>` into the current `Tracks`; labels come from the
  stream label, else the language's display name, else an ordinal ("1", "2"); duplicates get " (n)".
- `VideoInfo` comes from the decoded format and `videoSize`, never from playlist claims.

## Media session

`MediaSession` (id `TellyBari`) over `SessionPlayer`, a `ForwardingPlayer` that always advertises
next/previous and routes them to the skip handler; play/pause/prepare go through the controller (play restarts a
`Failed` channel; while `Idle` after `stop()` it is ignored so a Bluetooth device sending PLAY on connect cannot start
audio in the background). External controllers get only: play/pause, prepare, next/previous, read metadata /
timeline / tracks / audio attributes / volume, and device volume. They cannot set media items, URIs or track
parameters. Every `Player.Listener` callback is forwarded explicitly (Kotlin delegation does not forward Java
default methods; `SessionPlayerTest` guards this).

## Diagnostics and privacy

`diagnostics` (StateFlow): stream index/count, attempt, `lastStartupLatencyMs` (`play()` → first frame/audio,
`SystemClock.elapsedRealtime`, includes retries/fallbacks), buffered ms, bitrate estimate (only after a real
transfer sample; the bandwidth meter's table-based initial guess is never shown), dropped frames, codecs,
resolution, last error kind/detail, and a 60-line log. URLs are reduced to `scheme://host[:port]/…/<last segment>`
(no credentials, query, fragment or middle path segments) in diagnostics, the log and logcat. Error details are
built from error codes and exception class names; exception messages pass through the same redaction.

## Tests

```bash
./gradlew :core:playback:testDebugUnitTest :core:playback:assembleDebug
```

- Pure JVM: `RecoveryPolicyTest`, `StreamTypesTest`, `UrlRedactorTest`, `SessionPlayerTest`.
- Robolectric: `FailureClassifierTest`, `BufferProfilesTest`, `FastFailLoadErrorPolicyTest`, and
  `ExoPlaybackControllerTest`, which drives the real controller and a real ExoPlayer (Media3 shadow codecs,
  `FakeClock`) against MockWebServer serving the committed fixtures in `src/test/resources/streams`
  (`tools/test-streams/generate.sh --unit-fixtures`). The controller's clock and timers run on a
  `TestCoroutineScheduler`, so the watchdog and backoffs fire only when a test advances time.
- Device: `LocalFixtureDeviceTest` (androidTest), see below. Skipped when the fixture server is unreachable.

Not exercised end-to-end by any test yet: behind-live-window recovery, the rebuffer stall detector, decoder
errors, selection among several audio/subtitle tracks. Their decisions are unit-tested (`RecoveryPolicyTest`,
`FailureClassifierTest`); the player-side paths are not.

## Measuring channel-switch latency

`lastStartupLatencyMs` is measured inside the app. To separate network time from app/player/decoder time, use the
local fixtures (network ≈ 0) and the device test's per-request timeline:

```bash
tools/test-streams/generate.sh
python3 tools/test-streams/serve.py --port 18080 --max-minutes 15 &   # exits by itself
adb reverse tcp:18080 tcp:18080                                        # device 127.0.0.1:18080 -> host
adb logcat -c && adb logcat -v brief -s TellyBari/Measure:I > measure.txt &
./gradlew :core:playback:connectedDebugAndroidTest
adb reverse --remove tcp:18080
```

Each line reports `startup` (controller: `play()` → first frame/audio), `observed` (test thread: `play()` call →
it saw `Playing`) and `net=` (OkHttp network interceptor: when each request was sent and when its response headers
arrived, relative to `play()`). App time ≈ startup − network waiting on the critical path. To see how a slow
network adds to it, use `/slow/<ms>/…` routes: they delay only the first byte of the manifest.

Run the device's log reader while the test runs; a single `adb logcat -d` afterwards may have lost early lines
(ExoPlayer logs a lot and the device buffer is small).

### Results — Pixel 6, 2026-12-07

Context: Google Pixel 6, Android 17 (API 37); host server over USB `adb reverse` (loopback, so network time is
near zero and these numbers are **not** representative of internet IPTV); fixtures 640×360 H.264 Constrained
Baseline 25 fps ≈300 kbit/s + AAC-LC 64 kbit/s, 2 s segments; default `PlaybackConfig` (BALANCED, 10 s timeout,
1 retry); video output to an `ImageReader` surface (no UI, no SurfaceView). One run of `LocalFixtureDeviceTest`
(4/4 passed); startup values in ms, 3 runs each:

| Fixture | startup (run 1 / 2 / 3) | started via |
| --- | --- | --- |
| Live HLS (rolling) | 135 / 137 / 142 | first frame |
| VOD HLS | 133 / 130 / 195 | first frame |
| Audio-only HLS | 389 / 498 / 464 | audio (`onAudioPositionAdvancing`) |
| MPEG-TS over HTTP | 501 / 439 / 447 | first frame |
| DASH | 154 / 183 / 340 | first frame |
| Extension-less HLS (probe + HLS) | 173 / 132 / 191 | first frame |

- Zapping live ↔ VOD HLS, 10 switches 3 s apart: min 165 ms, median 195 ms, max 252 ms.
- Example timeline, VOD HLS run 1: manifest sent +28 ms / headers +31 ms, first segment sent +41 ms / headers
  +44 ms, first frame +133 ms.
- MPEG-TS: the log shows three requests for the same file before the first frame (+30, +155, +344 ms). Cause not
  verified; likely Media3's duration search on a file with known length, which a continuous live TS stream would
  not trigger.
- Slow first byte 5 s (`/slow/5000/live/index.m3u8`): manifest headers at +5042 ms, first frame at 5316 ms.
- Simulated failures (time until `Failed`): 404 → NOT_FOUND in 72 ms, 403 → FORBIDDEN in 27 ms,
  500 → SERVER_ERROR in 3800 ms (6 requests), garbage bytes → UNSUPPORTED in 604 ms (progressive attempt + HLS probe).
- Five `play()` calls in one main-thread turn: only the last channel played and only it was reported (`success`).

## Known limitations

- Decoder-mode changes apply after app restart; buffer-profile and timeout changes on the next stream start.
- The previous channel's last frame stays on the surface while connecting (UI must cover it).
- If audio focus is lost while `Connecting`, the watchdog pauses with the player; the state stays `Connecting`
  until playback resumes or a first frame arrives.
- No `MediaSessionService` / media notification: the session lives while the app process does.
- Captive portals look "online", so their failures count against streams.
- The HLS-probe memory and all learned state are in memory only.
- In our Robolectric runs `onAudioPositionAdvancing` never fired; that path is verified on the Pixel 6 only.
- The media client follows redirects in both directions between HTTP and HTTPS (OkHttp default; `OkHttpDataSource` does not follow redirects itself, so refusing them made such channels fail). Only playlist/EPG metadata downloads refuse HTTPS → HTTP downgrades.
