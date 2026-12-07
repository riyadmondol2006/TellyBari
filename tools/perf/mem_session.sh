#!/usr/bin/env bash
# Memory over a zapping session (docs/performance.md).
# Usage: ANDROID_SERIAL=<device> tools/perf/mem_session.sh <out.csv> [package] [zaps] [idle_minutes]
# The app must already have its channel list. Starts it, presses D-pad Up <zaps> times 3 s apart, tunes 6153 with
# the number keys, then stays on that channel. Samples dumpsys meminfo after start, every 10 zaps and every 30 s.
set -euo pipefail
out=$1; pkg=${2:-com.riyadm.tellybari}; zaps=${3:-60}; idle=${4:-5}
adb() { command adb ${ANDROID_SERIAL:+-s "$ANDROID_SERIAL"} "$@"; }
echo "t_s,phase,zaps,pss_kb,java_kb,native_kb,graphics_kb,code_kb,rss_kb" > "$out"
t0=$(date +%s)
sample() {
  local m; m=$(adb shell dumpsys meminfo "$pkg")
  local pss java nat gfx code rss
  pss=$(awk '/TOTAL PSS:/{print $3}' <<< "$m"); java=$(awk '/Java Heap:/{print $3}' <<< "$m")
  nat=$(awk '/Native Heap:/{print $3}' <<< "$m"); gfx=$(awk '/Graphics:/{print $2}' <<< "$m")
  code=$(awk '/ Code:/{print $2}' <<< "$m"); rss=$(awk '/TOTAL RSS:/{print $6}' <<< "$m")
  echo "$(( $(date +%s) - t0 )),$1,$2,$pss,$java,$nat,$gfx,$code,$rss" >> "$out"
}
adb shell am force-stop "$pkg"
adb shell am start -n "$pkg/com.riyadm.tellybari.MainActivity" > /dev/null
sleep 20; sample start 0
for i in $(seq 1 "$zaps"); do
  adb shell input keyevent DPAD_UP; sleep 3
  if (( i % 10 == 0 )); then sample zap "$i"; fi
done
for k in 6 1 5 3; do adb shell input keyevent "KEYCODE_$k"; done
adb shell input keyevent DPAD_CENTER
for _ in $(seq 1 $(( idle * 2 ))); do sleep 30; sample idle "$zaps"; done
