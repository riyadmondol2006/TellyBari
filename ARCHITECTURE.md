# TellyBari architecture

One APK for phones, tablets, Android TV and Google TV. Native Kotlin, Jetpack Compose (Compose for TV on
television), Media3/ExoPlayer, Room, DataStore, WorkManager, OkHttp, Coil. No backend.

## Modules

```
                 ┌──────────── :app ─────────────┐
                 │ MainActivity (TV / mobile)    │
                 │ AppContainer = AppGraph (DI)  │
                 └───┬───────────┬───────────┬───┘
                     │           │           │
             :feature:tv   :feature:mobile   │
                     │           │           │
                     └─────┬─────┘           │
                       :core:ui              │   shared ViewModels, strings (en/bn), VideoSurface
                  ┌────────┼─────────┐       │
        :core:playback  :core:designsystem   │
                  │        │                 │
                  └──── :core:model ◄──── :core:data ──► :core:parsing
                       (contracts)       (Room, DataStore,     (pure JVM: M3U, XMLTV,
                                          OkHttp, WorkManager)  identity, numbering, search)
```

- `:core:model` — domain types (`Channel`, `StreamSource`, `Program`, `AppSettings` …) and repository
  interfaces. Nothing else is shared between layers.
- `:core:parsing` — pure Kotlin, unit-tested on the JVM: streaming M3U parser, name cleanup, channel identity
  keys, stable numbering, XMLTV streaming parser, EPG matching, search normalisation.
- `:core:data` — implements every repository: Room database (channels, streams, user data keyed by stable
  channel key, programs), DataStore settings (one JSON document), playlist and EPG refresh pipelines,
  WorkManager jobs, backup/restore, reminders, network monitor, stream health. Exposed to the app through
  `DataContainer`.
- `:core:playback` — `ExoPlaybackController`: one app-scoped ExoPlayer, retry/fallback state machine,
  failure classification, media session, diagnostics.
- `:core:designsystem` — tokens (colour roles, type scales, spacing, radius, motion, focus), `TellyBariTheme`,
  components (channel logo, focus surfaces, badges, buttons, chips, error/loading panels) and original icons.
- `:core:ui` — `WatchViewModel` (start-up, lineup, zapping, number entry, banner, recovery, sleep timer,
  parental lock), `GuideViewModel`, `SearchViewModel`, `HomeViewModel`, `SettingsViewModel`, label helpers,
  `VideoSurface`, lifecycle/keep-awake effects, all shared strings.
- `:feature:tv` / `:feature:mobile` — form-factor UIs only. They never touch Room, OkHttp or ExoPlayer types
  beyond the `Player` handed to `VideoSurface`.

## Key flows

### First launch (no cache)
`WatchViewModel.runStartup()` → `PlaylistRepository.refresh()` (download → stream-parse → validate →
one Room transaction) → `firstLaunchCandidates()` → try up to 6 channels, each bounded by the connect timeout →
first one that renders a frame wins → banner with remote hint. Offline → "No internet" with automatic retry
when connectivity returns. All candidates failing → "No channel is responding" with Retry / Browse.

### Later launches
Cached channels are read immediately; the last watched channel starts (or the configured start-up target).
`DataContainer.onAppStart()` refreshes the playlist / guide in the background if stale; refresh merges
transactionally and never interrupts playback.

### Zapping
D-Pad Up/Down, CH+/CH−, swipe, media-session next/previous → `WatchViewModel.zapNext/zapPrevious()` →
neighbour in the current lineup (filter = what the channel list shows) → banner updates instantly →
`PlaybackController.play()` (immediately for a single press, after a 300 ms settle during rapid presses) →
latest request wins inside the controller.

### Playback failure
Controller: retry the same stream (bounded, backoff) on retryable errors, otherwise next stream, then
`PlaybackState.Failed(kind)`. UI: plain-language message + large Retry / Next channel. Outcomes feed
`StreamHealthReporter`, which orders streams and can temporarily hide channels whose every stream failed
recently. Nothing is ever deleted because of a failure.

## Threading
Repositories are main-safe (IO dispatcher inside). Parsing and imports run on background dispatchers.
`PlaybackController` is main-thread only; ViewModels call it from `viewModelScope` (Main.immediate).

## Persistence
Room (schema exported to `core/data/schemas`, migrations tested), DataStore JSON for settings, Coil disk cache
for logos. User data (favorites, history, hidden/blocked, custom numbers, number map) is keyed by stable channel
key, so it survives playlist refreshes, channel disappearance/return and upgrades.

## Dependency injection
Manual. `AppContainer` (in `:app`) builds `DataContainer`, `ExoPlaybackController` and exposes them as
`AppGraph`. Compose obtains ViewModels through `watchViewModel()`, `settingsViewModel()` etc., Activity-scoped
where state must be shared between overlays and screens.
