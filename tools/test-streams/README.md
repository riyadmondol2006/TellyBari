# Local test streams

Small, deterministic stream fixtures and a tiny HTTP server for testing TellyBari playback without depending on
public IPTV streams. Needs `ffmpeg` and `python3` only. Nothing is installed and no system or network settings are
changed.

## Generate

```bash
tools/test-streams/generate.sh                  # -> tools/test-streams/out/ (git-ignored, ~13 MB, ~6 s)
tools/test-streams/generate.sh --unit-fixtures  # -> core/playback/src/test/resources/streams/ (committed, ~250 KB)
```

Content: `testsrc2` pattern with a running clock and a sine tone, H.264 Constrained Baseline + AAC-LC.

| Output | What |
| --- | --- |
| `out/live-src/` | 120 s of 2 s TS segments, served as a rolling live playlist |
| `out/vod/` | 30 s VOD HLS |
| `out/audio/` | 30 s audio-only HLS |
| `out/ts/stream.ts` | 60 s MPEG-TS file |
| `out/dash/` | 30 s DASH (fMP4, SegmentTemplate) |

## Serve

```bash
python3 tools/test-streams/serve.py                       # 127.0.0.1:8080, exits after 30 min
python3 tools/test-streams/serve.py --max-minutes 10      # shorter
python3 tools/test-streams/serve.py --print-playlist      # print the test M3U and exit
```

The server always exits by itself after `--max-minutes`; Ctrl+C stops it earlier.

| Route | Behaviour |
| --- | --- |
| `/live/index.m3u8` | live HLS: 5-segment window over `live-src`, media sequence follows wall-clock time, loops with `EXT-X-DISCONTINUITY` |
| `/vod/index.m3u8`, `/audio/index.m3u8` | VOD / audio-only HLS |
| `/ts/stream.ts` | MPEG-TS over plain HTTP |
| `/dash/manifest.mpd` | DASH |
| `/noext/live` | the live playlist at a URL without extension (exercises the HLS re-probe) |
| `/error/<code>` | that HTTP status (404, 403, 451, 500, 503 …) |
| `/slow/<ms>/<route>` | waits `<ms>` before the first byte, then serves `<route>` |
| `/stall/<route>` | sends the first quarter of the file, then nothing (connection held up to 120 s) |
| `/garbage` | 200 with random bytes |
| `/garbage.m3u8` | 200 with an HTML page where a playlist is expected |
| `/playlist.m3u` | an M3U listing all of the above, with `--public-host` in the URLs |

## Reaching it from a device

- **Android emulator:** the emulator sees the host's loopback as `10.0.2.2`. Default bind (127.0.0.1) works:
  `http://10.0.2.2:8080/playlist.m3u`.
- **USB-connected phone/TV box (recommended):** `adb reverse tcp:8080 tcp:8080`, then use
  `http://127.0.0.1:8080/…` on the device. Remove it afterwards with `adb reverse --remove tcp:8080`.
- **Phone on the same LAN:** `python3 tools/test-streams/serve.py --bind 0.0.0.0 --public-host <host-LAN-IP>:8080`,
  then open `http://<host-LAN-IP>:8080/playlist.m3u` on the phone. This exposes the server to your LAN for its
  lifetime; a host firewall may block it (this tool does not change firewall settings — use `adb reverse` instead).

The release app permits cleartext HTTP (about 20% of IPTV-org streams need it), so the playlist can be added as a
custom playlist in the app. The playback module's instrumented test allows cleartext to `127.0.0.1` only.

## On-device measurements

See `docs/playback.md` → "Measuring channel-switch latency" (`LocalFixtureDeviceTest`).
