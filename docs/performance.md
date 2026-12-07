# Performance on low-end Android TV

What was measured, how, what changed and what was **not** established. Every number below comes from a run on the
device named next to it; nothing is extrapolated to hardware. Branch `feature/performance`, December 2026.

## Test target and method

**Low-end target (emulator only).** AVD `TellyBari_TV_LowEnd`: Google TV image `android-36;google-tv;x86_64`, device
profile `tv_720p` (1280×720, 213 dpi), started with `-memory 1024 -cores 2 -gpu guest -no-window -audio none
-no-snapshot-save -port 5556`. The guest reports 988 MB RAM, ~200 MB available after boot, `dalvik.vm.heapgrowthlimit`
192 MB, not `ro.config.low_ram`. `-gpu guest` renders the UI in software on the guest's two CPUs.

**This only approximates a real 1 GB / 2-core TV stick.** The host cores (x86, Fedora, 16 cores) are much faster than a
Cortex-A53/A55, storage is the host disk, video decoding goes to the host, and software GPU rendering is far slower than
a Mali/PowerVR GPU. The host was shared with other builds and emulators: load average 5–37 during the runs. Wall-clock
times on this emulator moved by more than 2× with host load alone (the same "before" APK: cold start 3.29 s median at
load ≈30, 0.59 s at load ≈8). Therefore:

- before/after start-up numbers come from **interleaved runs in the same session** (A, B, C, A, B, C);
- the main evidence is **work that does not depend on host load**: JIT compilations, instance counts in heap dumps,
  and which code ran (traces);
- frame timings are reported, but they are dominated by software rendering and host load and are not used to claim
  improvements.

**Builds.** `benchmarkRelease` (created by the Baseline Profile plugin: release + R8 + `profileable`, debug-signed).
A = `develop` at `fcf7cb7` (before); B = A + app Baseline Profile + low-RAM buffer/cache settings + background parsing
priority (the last two do not run before the first frame of a cached start); C = B + R8 dex layout from a start-up
profile; E = commit `dab5ac0` + software logo bitmaps + the
`SidebarRow` experiment (memory session, sidebar decode runs); F = the final code (`a48ee30`: release smoke test, first
launch, idle redraws). Heap dumps used the debug build (debuggable; same code paths).

**Tools** (all in the repo):

| What | Where |
| --- | --- |
| Baseline Profile generator, start-up and frame benchmarks | `baselineprofile/` (Macrobenchmark 1.5.0, UiAutomator 2.3.0) |
| Start-up work from traces (JIT, CPU until first frame) | `tools/perf/startup_metrics.py` (`pip install perfetto`) |
| Work per frame inside the measured block | `tools/perf/frame_metrics.py` |
| Class histogram of an `am dumpheap` file | `tools/perf/hprof_hist.py` |
| PSS during a zapping session | `tools/perf/mem_session.sh` |

### Running the benchmarks on one chosen device

The Gradle connected-test tasks install on **every** attached device, so on a shared machine install and run by hand:

```bash
./gradlew :app:assembleBenchmarkRelease :baselineprofile:assembleBenchmarkRelease
adb -s emulator-5556 install -r app/build/outputs/apk/benchmarkRelease/app-benchmarkRelease.apk
adb -s emulator-5556 install -r -t baselineprofile/build/outputs/apk/benchmarkRelease/baselineprofile-benchmarkRelease.apk
# open the app once so the channel list is cached, then:
adb -s emulator-5556 shell am instrument -w -r \
  -e class com.riyadm.tellybari.baselineprofile.StartupBenchmark \
  -e androidx.benchmark.suppressErrors EMULATOR \
  com.riyadm.tellybari.baselineprofile/androidx.test.runner.AndroidJUnitRunner
adb -s emulator-5556 pull /storage/emulated/0/Android/media/com.riyadm.tellybari.baselineprofile/ traces/
python3 tools/perf/startup_metrics.py traces/
```

Do not run `uiautomator dump` (or anything else that takes the UiAutomation connection) while a benchmark runs: it kills
the test's connection.

### Regenerating the Baseline Profile

```bash
./gradlew :app:assembleNonMinifiedRelease :baselineprofile:assembleNonMinifiedRelease
adb -s <device> install -r app/build/outputs/apk/nonMinifiedRelease/app-nonMinifiedRelease.apk
adb -s <device> install -r -t baselineprofile/build/outputs/apk/nonMinifiedRelease/baselineprofile-nonMinifiedRelease.apk
adb -s <device> shell am instrument -w -r -e class com.riyadm.tellybari.baselineprofile.BaselineProfileGenerator \
  -e androidx.benchmark.suppressErrors EMULATOR com.riyadm.tellybari.baselineprofile/androidx.test.runner.AndroidJUnitRunner
# pull BaselineProfileGenerator_startup-startup-prof.txt and BaselineProfileGenerator_journeys-baseline-prof.txt, then
sort -u <both files> > app/src/release/generated/baselineProfiles/baseline-prof.txt
```

Do not commit a `startup-prof.txt` there: AGP then splits the dex for start-up layout, which was measured and not adopted.

## Results

All on the low-end emulator above unless stated. "Before" = A (`develop` `fcf7cb7`).

### What changed and what it did

| Change | Before → after | How measured |
| --- | --- | --- |
| **Baseline Profile** for the TV journeys (`app/src/release/generated/baselineProfiles/baseline-prof.txt`) | Cached cold start: JIT compilations before the first frame **16 → 2**; main-thread CPU to first frame **101/104 → 78/79 ms**; all app threads **304/302 → 244/234 ms**; time to initial display median **590/603 → 541/532 ms** | StartupBenchmark `coldProfile`, 10 iterations, two interleaved rounds (A, B, C, A, B, C), host load 5–12; `tools/perf/startup_metrics.py` on the traces |
| Same profile, during use | JIT compilations inside the measured block: sidebar hold-Down **175 → 15**, guide **65 → 13** (before: only 2 of 5 iterations completed), Home rows **34 → 2**, quick actions **75 → 5** | FrameBenchmark, 5 iterations, medians, `tools/perf/frame_metrics.py` |
| R8 dex layout from a start-up profile — **not adopted** | TTID 555/507 ms, main-thread CPU 77/82 ms, JIT 0 — no clear gain over the profile alone; APK +0.18 MB (two dex files) | Same interleaved runs (build C) |
| **Logos as ordinary bitmaps on low-RAM devices** | Logo decode while holding Down through the sidebar: median **25.5 → 5.5 ms**, total **3,053 → 1,074 ms** per 5 iterations; hardware-bitmap allocation **2,038 → 0 ms**. Logos were already decoded at display size (e.g. 512×298 → 41×24 px) | FrameBenchmark `sidebarScroll`, same session (host load 11 vs 7), `ImageDecoder#decodeBitmap` / `allocateHardwareBitmap` trace sections |
| **Buffer memory cap actually enforced** (pre-existing bug) | The 24/40/64 MiB caps were never applied (Media3 1.11 counts bytes per player through an allocator this player did not use); now enforced, and 12/16/24 MiB on low-RAM devices | Unit tests (`BufferProfilesTest`: 17 MiB → keeps loading, 41 MiB → stops; low-RAM stops at 16 MiB; full buffer allows start). **Not observed on device**: the live HLS channels used never buffered more than the low-RAM cap |
| Smaller logo memory cache on low-RAM devices (6 % instead of 12 % of the heap), RGB_565 for JPEG logos | Not measured separately (the cap only matters after thousands of logos) | — |
| **Lineup re-query on unavailability expiry** instead of every 5 minutes | Removes a full lineup query (11,423 rows mapped to `Channel`) every 5 minutes, also while the app is in the background; no timer at all while no channel is temporarily unavailable | Unit test (`lineupReturnsWhenTemporaryUnavailabilityExpires`); CPU effect on device not measured |
| **Parsing at background thread priority** | Not measured separately (no frame comparison during a guide import was made) | — |

### Start-up

Cached cold start = channel list already stored, the splash stays only while it is read; TTID = first frame after that.

| Build | Host load | TTID median | Main-thread CPU to first frame | JIT before first frame |
| --- | --- | --- | --- | --- |
| A before | 5–12 | 590 / 603 ms | 101 / 104 ms | 16 / 16 |
| B + Baseline Profile (= what ships) | 5–12 | 541 / 532 ms | 78 / 79 ms | 2 / 2 |
| C + profile + dex layout | 5–12 | 555 / 507 ms | 77 / 82 ms | 0 / 0 |
| A before | ≈21 | 1,912 ms | 319 ms | 18 |
| B | ≈21 | 1,709 ms | 218 ms | 2 |
| C | ≈21 | 857 ms | 132 ms | 0 |
| A before, first session | ≈30 | 3,290 ms | — | — |

Without any ahead-of-time compilation (`CompilationMode.None`, the state right after a sideload until background dexopt
runs): A 1,598 ms vs C 1,793 ms at load ≈21 — within noise, no conclusion. Warm start (load 9–15): A 173/182 ms,
B 148 ms, C 122 ms medians with overlapping ranges — no conclusion.

First launch after a fresh install (release builds, single run each, host load ≈7): before 5.63 s from launch to the
first video frame (download + parse 1.11 s, import 1.43 s, stream 3.04 s); after 5.35 s (1.40 s, 1.36 s, 2.55 s). No
meaningful difference; the stream part is network. (Earlier run of the before build at load ≈30: 7.86 s.)

Where cold-start time goes (before, trace): the main thread is mostly waiting on page faults ("D" state) and on runnable
queues with only two cores ("R"), plus binder calls while the player and media session are created; the 11k-row lineup
query was JIT-compiled during start-up (780 ms OSR compile) before the profile.

### Smoothness (D-pad)

Frame times on this emulator measure software rendering and host load, not the app: the RenderThread used 13–42 ms of
CPU per frame (software GL), the main thread 2–8 ms. The same build's sidebar P50 frame CPU time ranged from 43 to
168 ms between sessions. Reported for completeness (FrameTimingMetric `frameDurationCpuMs`, P50 / P90, 5 iterations):

| Journey | Before (A) | After (C or E) | Host load |
| --- | --- | --- | --- |
| Hold Down 30× and Up 30× in the channel sidebar | 76.6 / 195.9 ms | 167.6 / 323.3 ms (C) | 24 vs 23–37 |
| Same, later session | — | 43.4 / 53.6 ms (C), 44.5 / 55.5 ms (E) | 11 / 7 |
| Guide: Down 15×, Right 6×, Up 15× | run failed (see below) | 101.1 / 377.5 ms (C) | 26 |
| Home: rows down/right | 80.7 / 225.9 ms | 49.5 / 155.7 ms (C) | 28 / 25 |
| Quick actions: Down 8×, Up 8× | 49.0 / 70.5 ms | 44.5 / 57.4 ms (C) | 20 / 19 |

Idle redraws (`dumpsys gfxinfo`, frames rendered in 10 s with no key pressed, final build): full screen **0**; channel
sidebar open on the playing channel **519**; sidebar open with the playing row scrolled away **0**. The animated
now-playing bars alone keep the whole window redrawing at ~52 frames/s while visible. Changed after this pass by the
UI owner (recommendation 2): on TV the bars now step every 166 ms (~6 redraws/s instead of ~52); not re-measured.

Compose: compiler reports (strong skipping on) show the hot rows (`TvChannelRow`, `SidebarRow`, `GuideRow`,
`GuideCellView`) as skippable; `Channel` is unstable (from `:core:model`, compared by instance), which is fine because
lineup lists keep their instances unless the data changes. `SidebarRow` passes `channel.copy(isFavorite = false)` to
`TvChannelRow`, a new instance on every recomposition, so that row cannot skip when focus moves. Replacing it with a
flag was tried: no measurable difference in recomposition time (183 vs 178 ms per scroll) or frames on the emulator,
so it was **not** committed (left to the UI owners, see recommendations).

### Memory (1 GB emulator)

PSS while playing one 720p channel right after first launch, before: 86.9 MB (Java heap 15.2, native 21.7, code 21.9;
swap PSS 9.7 MB).

Zapping session (`tools/perf/mem_session.sh`: 60× D-pad Up 3 s apart, then 5 minutes on channel 6153), release-like
builds, PSS in MB:

| Build | Start | During the 60 zaps | 5 minutes on one channel | End | Streams started / failed (HTTP 403, 404, 5xx) |
| --- | --- | --- | --- | --- | --- |
| Before (A) | 89.1 | 92.3–115.8 | 95.7–111.0 | 96.5 | 28 / 9 |
| After (E) | 95.7 | 80.4–110.1 | 96.6–110.8 | 106.1 | 27 / 9 |

Both fluctuate with garbage collection and the stream; no upward trend, no OOM. During the run lmkd killed other apps'
cached processes ("low watermark breached"), never TellyBari.

**Leak check** — heap dumps (`am dumpheap -g`, debug build, `tools/perf/hprof_hist.py`) after first launch and guide
import, after 60 and after 120 channel changes (each followed by 1 minute on channel 6153):

| Class / measure | 0 | 60 | 120 |
| --- | --- | --- | --- |
| App heap, shallow | 15.3 MB | 19.6 MB | 18.7 MB |
| `MainActivity`, `WatchViewModel`, `ExoPlayerImpl`, `ExoPlaybackController`, `MediaSession`, `AndroidComposeView` | 1 each | 1 each | 1 each |
| Player listener holders (`ListenerSet$ListenerHolder`) | 10 | 10 | 10 |
| `StandaloneCoroutine` | 93 | 94 | 94 |
| `Channel` (one lineup) | 11,425 | 11,426 | 11,425 |
| Buffer allocations (64 KiB each) | 100 | 142 | 120 |
| `Bitmap` (Coil memory cache, bounded) | 2 | 51 | 101 |
| `okio.Path` (Coil disk-cache index, bounded by the 64 MB cache) | 10 | 206 | 406 |
| `X509CertImpl` (TLS trust anchors loaded on demand) | 11 | 72 | 111 |

No leak of the activity, player, session, listeners or coroutines. The growth seen in earlier sessions is the playing
stream's buffer plus bounded caches. One lineup is 11,425 `Channel` objects = 0.81 MB shallow plus strings; repeated
category/language strings would save at most ~1.5 MB per lineup copy if interned — not done.

### Playback on weak decoders

- Video size: Media3 1.11 already limits adaptive selection to the display (`isViewportSizeLimitedByPhysicalDisplaySize`
  defaults to true). Checked on the 720p emulator with NBC News NOW (HLS, variants 240p–1080p): the decoder was
  configured at 768×432 and 1280×720 only (CCodec logs), never 1920×1080. No code change; no hard `maxVideoSize`
  (single-rendition 1080p channels must still play).
- Tunneled playback: not enabled (DECISIONS.md D23). Decoder fallback stays the user setting (default: hardware
  preferred). Dropped frames are already in the playback details.

### APK / R8

R8 full mode is on (AGP 9 default; not disabled in `gradle.properties`), resource shrinking on. Release APK 3,323,829
bytes before and after (one 5.70 MB dex; `assets/dexopt/baseline.prof` grows from 11.4 KB, library rules only, to
13.6 KB). No dependency added to
the app at runtime (`:baselineprofile` is a test module). Release build installed and used on the low-end emulator:
channel list, quick actions → guide, zapping; no crash or ANR.

## Not measured / not established

- Anything on real TV hardware (Cortex-A53/A55, Mali/PowerVR, eMMC). All numbers here are emulator numbers.
- Frame-time improvements: on this host they cannot be separated from software rendering and host load.
- The effect of background priority on UI smoothness during a guide import, and of the lineup timer change on CPU use.
- The buffer cap on device (needs a stream with a long buffer window or > ~8 Mbit/s).
- Multi-hour soak; Android 9–12 (the emulator is Android 16).
- The guide FrameBenchmark for the before build completed only 2 of 5 iterations: the test's UiAutomation connection
  died while lmkd was killing processes (the 1 GB image runs out of memory with the test harness attached).

## Recommendations for low-end TV boxes

1. Keep the Baseline Profile current: regenerate after UI or library upgrades (commands above).
2. Now-playing bars (`NowPlayingIndicator`): ~52 full-window redraws per second whenever visible. Options for the UI
   owners: draw them static on TV, animate them at a low frame rate, or only for a few seconds after the list opens.
   **Done:** low frame rate on TV (one step every 166 ms; phones keep the smooth animation; static under reduced motion).
3. `SidebarRow`: pass the lineup's `Channel` instance and a "hide favourite mark" flag instead of `copy()`; no
   measurable gain on the emulator, but it removes needless recomposition on slower CPUs.
4. First launch: the language pass (`index.language.m3u`, 2.7 MB download + 11k-row update) runs while the first channel
   starts. Deferring it by ~15 s like the guide would take a competing download off the critical path on slow
   networks; not done because the effect could not be measured here (the emulator's network is fast).
5. Logo crossfade on TV: `ChannelLogo` sets a 200 ms crossfade (`Telly.motion.medium`) on every request although the
   TV image loader disables crossfade; every logo loaded from disk or network then animates while the list scrolls
   (memory-cache hits do not). A visual decision for the UI owners; not measured separately.
   **Done:** `ChannelLogo` no longer sets a crossfade on TV; phones keep it.
