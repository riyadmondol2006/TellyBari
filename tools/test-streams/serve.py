#!/usr/bin/env python3
"""Tiny local stream server for TellyBari playback testing (fixtures from generate.sh).

Routes (all GET):
  /vod/index.m3u8            VOD HLS (30 s, 2 s segments)
  /live/index.m3u8           live-like HLS: rolling 5-segment window over the 120 s live-src, loops forever
                             with EXT-X-DISCONTINUITY; media sequence follows wall-clock time
  /audio/index.m3u8          audio-only HLS
  /ts/stream.ts              MPEG-TS over plain HTTP (progressive)
  /dash/manifest.mpd         DASH (VOD)
  /noext/live                the live playlist without a file extension (tests the HLS re-probe)
  /error/<code>              responds with that HTTP status (404, 403, 451, 500, 503, ...)
  /slow/<ms>/<path>          waits <ms> before the first byte, then serves <path>
  /stall/<path>              serves the first quarter of <path>, then stops sending (connection held open, max 120 s)
  /garbage                   200 with random bytes (no recognisable container)
  /garbage.m3u8              200 with an HTML page where a playlist is expected
  /playlist.m3u              an M3U playlist listing every route above for --public-host

The server exits by itself after --max-minutes (default 30). Nothing is installed; no system settings are changed.
"""

import argparse
import os
import random
import re
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "out")
LIVE_WINDOW = 5
CONTENT_TYPES = {
    ".m3u8": "application/vnd.apple.mpegurl",
    ".m3u": "audio/x-mpegurl",
    ".ts": "video/mp2t",
    ".mpd": "application/dash+xml",
    ".m4s": "video/iso.segment",
    ".mp4": "video/mp4",
}
START = time.time()


def live_segments():
    """(name, duration) pairs of the looping live source, parsed from its VOD playlist."""
    path = os.path.join(OUT, "live-src", "index.m3u8")
    segments, duration = [], None
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if line.startswith("#EXTINF:"):
                duration = float(line[len("#EXTINF:"):].split(",")[0])
            elif line and not line.startswith("#"):
                segments.append((line, duration))
    return segments


def live_playlist(prefix):
    segments = live_segments()
    seg_len = max(d for _, d in segments)
    now_index = int((time.time() - START) / seg_len)  # absolute media sequence of the newest segment
    first = max(0, now_index - LIVE_WINDOW + 1)
    lines = [
        "#EXTM3U",
        "#EXT-X-VERSION:3",
        "#EXT-X-TARGETDURATION:%d" % int(round(seg_len)),
        "#EXT-X-MEDIA-SEQUENCE:%d" % first,
        "#EXT-X-DISCONTINUITY-SEQUENCE:%d" % (first // len(segments)),
    ]
    for seq in range(first, now_index + 1):
        name, duration = segments[seq % len(segments)]
        if seq % len(segments) == 0 and seq != first:
            lines.append("#EXT-X-DISCONTINUITY")
        lines.append("#EXTINF:%.6f," % duration)
        lines.append("%s/live-src/%s" % (prefix, name))
    return ("\n".join(lines) + "\n").encode()


class Handler(BaseHTTPRequestHandler):
    server_version = "TellyBariTestStreams/1"
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):  # one compact line per request
        sys.stderr.write("%s %s\n" % (self.address_string(), fmt % args))

    def send_bytes(self, body, content_type, status=200):
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-cache")
        self.end_headers()
        self.wfile.write(body)

    def serve_file(self, rel, stall=False):
        rel = rel.lstrip("/")
        full = os.path.realpath(os.path.join(OUT, rel))
        if not full.startswith(os.path.realpath(OUT) + os.sep) or not os.path.isfile(full):
            return self.send_bytes(b"not found\n", "text/plain", 404)
        with open(full, "rb") as f:
            body = f.read()
        ctype = CONTENT_TYPES.get(os.path.splitext(full)[1], "application/octet-stream")
        if not stall:
            return self.send_bytes(body, ctype)
        self.send_response(200)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body[: len(body) // 4])
        self.wfile.flush()
        time.sleep(120)  # hold the connection without sending: a mid-stream stall

    def do_GET(self):
        path = urlsplit(self.path).path
        host = self.headers.get("Host", "localhost")
        prefix = "http://%s" % host
        m = re.fullmatch(r"/error/(\d{3})", path)
        if m:
            return self.send_bytes(b"simulated error\n", "text/plain", int(m.group(1)))
        m = re.fullmatch(r"/slow/(\d+)(/.*)", path)
        if m:
            time.sleep(min(int(m.group(1)), 120_000) / 1000.0)
            path = m.group(2)
        if path.startswith("/stall/"):
            return self.serve_file(path[len("/stall"):], stall=True)
        if path == "/garbage":
            return self.send_bytes(random.Random(42).randbytes(256 * 1024), "application/octet-stream")
        if path == "/garbage.m3u8":
            return self.send_bytes(b"<html><body>Not a playlist</body></html>", "text/html")
        if path in ("/live/index.m3u8", "/noext/live"):
            return self.send_bytes(live_playlist(prefix), CONTENT_TYPES[".m3u8"])
        if path == "/playlist.m3u":
            return self.send_bytes(test_playlist(self.server.public_base).encode(), CONTENT_TYPES[".m3u"])
        return self.serve_file(path)


def test_playlist(base):
    entries = [
        ("Live HLS (rolling)", "/live/index.m3u8"),
        ("VOD HLS", "/vod/index.m3u8"),
        ("Audio-only HLS", "/audio/index.m3u8"),
        ("MPEG-TS over HTTP", "/ts/stream.ts"),
        ("DASH", "/dash/manifest.mpd"),
        ("Extension-less HLS", "/noext/live"),
        ("HTTP 404", "/error/404"),
        ("HTTP 403", "/error/403"),
        ("HTTP 500", "/error/500"),
        ("Slow first byte 5 s", "/slow/5000/live/index.m3u8"),
        ("Slow first byte 15 s", "/slow/15000/live/index.m3u8"),
        ("Stall mid-stream (TS)", "/stall/ts/stream.ts"),
        ("Garbage bytes", "/garbage"),
        ("HTML instead of playlist", "/garbage.m3u8"),
    ]
    lines = ["#EXTM3U"]
    for number, (name, path) in enumerate(entries, start=1):
        lines.append('#EXTINF:-1 tvg-id="test%d.local" tvg-chno="%d" group-title="Test",%s' % (number, number, name))
        lines.append(base + path)
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--bind", default="127.0.0.1", help="address to listen on (0.0.0.0 for a phone on the LAN)")
    parser.add_argument("--port", type=int, default=8080)
    parser.add_argument("--public-host", default=None,
                        help="host[:port] written into /playlist.m3u (e.g. 10.0.2.2:8080 for the emulator)")
    parser.add_argument("--max-minutes", type=float, default=30, help="exit automatically after this many minutes")
    parser.add_argument("--print-playlist", action="store_true", help="print the test M3U and exit")
    args = parser.parse_args()

    public = args.public_host or "%s:%d" % ("10.0.2.2" if args.bind == "127.0.0.1" else args.bind, args.port)
    base = "http://" + public
    if args.print_playlist:
        sys.stdout.write(test_playlist(base))
        return
    if not os.path.isdir(OUT):
        sys.exit("No fixtures in %s - run tools/test-streams/generate.sh first." % OUT)

    server = ThreadingHTTPServer((args.bind, args.port), Handler)
    server.daemon_threads = True
    server.public_base = base
    timer = threading.Timer(args.max_minutes * 60, server.shutdown)
    timer.daemon = True
    timer.start()
    print("Serving %s on http://%s:%d (playlist: %s/playlist.m3u); exits after %g min. Ctrl+C to stop."
          % (OUT, args.bind, args.port, base, args.max_minutes), flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
