# AGENTS.md — rules for every contributor (human or AI agent)

TellyBari is a free, open-source (GPL-3.0), zero-configuration live TV / IPTV player for Android phones,
tablets, Android TV and Google TV. Tagline: **Open the app. Watch TV.**

- App name: **TellyBari** · Store name: *TellyBari: Live TV & IPTV* · Developer: **riyadm**
- Application ID / namespace root: **`com.riyadm.tellybari`** (never change)
- Default channel source: `https://iptv-org.github.io/iptv/index.m3u` (IPTV-org). TellyBari is independent,
  not an official IPTV-org app.

## Non-negotiables

1. **Zero configuration.** First launch: splash → auto-download playlist → auto-play a channel. No welcome
   screens, sign-in, wizards, playlist forms or permission prompts on launch.
2. **Remote first.** Every TV function works with D-Pad + OK + Back only. No focus traps, no lost focus,
   no action fired twice by one press. When an overlay is open, the D-Pad navigates it and never zaps.
3. **Never fabricate.** No invented channel metadata, EPG data, performance numbers or test results.
   Unknown = null/empty, shown as "unavailable". Test reports state exactly what ran and where
   (JVM test, emulator, Pixel 6).
4. **Privacy.** No ads, analytics, telemetry, tracking, accounts or TellyBari servers. No logging of URLs with
   credentials. Do not add any SDK that phones home.
5. **Security.** Treat playlists/EPG as untrusted: size limits, scheme allowlist (http/https for media and
   metadata), XXE-safe XML (XmlPullParser, DOCDECL off), no TLS bypass, bounded concurrency, timeouts.
   Never bypass DRM, geo-restrictions or access controls.
6. **No nonfunctional UI.** If a feature is not reliable, do not show its control — record it in
   KNOWN_ISSUES.md instead.
7. **No publishing.** Never push, create remotes/repos/releases, or upload anything. Local git only.

## Architecture (see ARCHITECTURE.md)

```
:app                  Application, MainActivity (TV vs mobile switch), AppContainer (manual DI), manifest, branding
:core:model           Pure Kotlin. Domain models, AppSettings, repository interfaces. THE CONTRACT.
:core:parsing         Pure Kotlin/JVM. M3U + XMLTV parsing, channel identity, numbering, EPG matching, search folding.
:core:data            Room, DataStore, OkHttp, WorkManager. Implements every repository in :core:model.
:core:playback        Media3/ExoPlayer engine implementing PlaybackController.
:core:designsystem    Tokens (Tokens.kt, Type.kt), TellyBariTheme, shared components, original icons.
:core:ui              Shared ViewModels/UI state for TV and mobile; shared strings (English; translations optional); AppGraph.
:feature:tv           10-foot UI (Compose for TV).
:feature:mobile       Phone/tablet UI (Material 3).
```

Dependency direction: feature → core:ui → (core:playback, core:designsystem) → core:model.
`:core:data` is only referenced by `:app`. Feature modules must never import `:core:data` or Room/OkHttp types.

### Contract changes

`core/model/**`, `core/playback/.../PlaybackController.kt` and `core/ui/.../AppGraph.kt` are shared contracts
owned by the lead. If you need a change, make the smallest additive change (new optional parameter with default,
new method with default implementation where possible), and call it out explicitly in your final report.

## Conventions

- Kotlin official style, 4-space indent, max line 140. No wildcard imports.
- Coroutines + Flow/StateFlow; no RxJava, no LiveData. Never block the main thread; no network/disk on main.
- Manual DI via `AppGraph` (no Hilt). Construct dependencies explicitly.
- Compose: hoist state, keep composables stateless where practical, stable/immutable params, `key` in lazy lists.
- All colours/sizes/durations from `Telly.*` tokens. No hard-coded colours in feature modules.
- All user-visible strings in `strings.xml` in **English** (required). Translations — Bengali (`values-bn`) and any other
  language — are welcome but optional: a missing translation falls back to English and never blocks a change. Shared
  strings live in `:core:ui`; feature-specific strings in the feature module.
- Accessibility: every interactive element has a content description or text; state is never conveyed by colour
  alone (use icon + label); min touch target 48dp on mobile.
- Motion: 150–250 ms, `Telly.motion` durations (they collapse to 0 under reduced motion). No blur on TV.
- Logging: `android.util.Log` with tag `TellyBari/<Area>`; no stream URLs with query strings at INFO level or above.

## Build & test

```bash
./gradlew :core:parsing:test                  # pure JVM, fast
./gradlew :core:data:testDebugUnitTest        # Robolectric
./gradlew :core:playback:testDebugUnitTest
./gradlew assembleDebug                       # whole app
./gradlew lintDebug
```

Scope your Gradle invocations to the modules you touch while iterating; several worktrees may be building
concurrently on the same machine. Do not run `./gradlew --stop` (it kills other agents' daemons).

## Definition of done for any task

- Builds without new warnings in the touched modules; unit tests for the logic you wrote pass.
- No TODO/placeholder UI left reachable by users.
- Docs touched where behaviour changed (TASKS.md / KNOWN_ISSUES.md / DECISIONS.md as appropriate).
- Commit on your branch with clear messages (`area: summary`). Author is the configured git user only;
  no AI co-author trailers or "generated with" lines.
