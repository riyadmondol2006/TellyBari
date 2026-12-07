"""Start-up work metrics from Macrobenchmark cold-start traces (docs/performance.md).
Usage: python startup_metrics.py <directory with *.perfetto-trace>   (needs `pip install perfetto`)
For each trace: launch duration (system 'launching:' slice), app main-thread CPU (Running) until launch end,
all app threads' CPU until launch end, JIT compilations (count, ms) until launch end and within 10 s.
JIT counts do not depend on host load; CPU times on an emulator still include host steal time."""
import sys, glob, statistics, os
from perfetto.trace_processor import TraceProcessor
PKG = 'com.riyadm.tellybari'
rows = []
for path in sorted(glob.glob(os.path.join(sys.argv[1], '*.perfetto-trace'))):
    tp = TraceProcessor(trace=path)
    q = lambda s: list(tp.query(s))
    launch = q(f"select ts, dur from slice where name = 'launching: {PKG}' order by ts limit 1")
    proc = q(f"select upid, start_ts from process where name = '{PKG}' order by start_ts desc limit 1")
    if not launch or not proc:
        tp.close(); continue
    lts, ldur = launch[0].ts, launch[0].dur
    upid = proc[0].upid
    end = lts + ldur
    def cpu(main_only, until):
        cond = "and t.tid = p.pid" if main_only else ""
        r = q(f"""select sum(min(ts.ts+ts.dur, {until}) - max(ts.ts, {lts})) as v from thread_state ts
                 join thread t using(utid) join process p using(upid)
                 where p.upid = {upid} {cond} and ts.state = 'Running' and ts.ts < {until} and ts.ts + ts.dur > {lts}""")
        return (r[0].v or 0) / 1e6
    def jit(until):
        r = q(f"""select count(*) as n, coalesce(sum(s.dur),0) as d from slice s join thread_track tt on s.track_id = tt.id
                 join thread t using(utid) where t.upid = {upid} and s.name like 'JIT compiling%' and s.ts < {until} and s.ts >= {lts}""")
        return r[0].n, r[0].d / 1e6
    jn, jd = jit(end); jn10, jd10 = jit(lts + 10_000_000_000)
    rows.append(dict(launch=ldur/1e6, main_cpu=cpu(True, end), all_cpu=cpu(False, end), jit_n=jn, jit_ms=jd, jit10_n=jn10, jit10_ms=jd10,
                     all_cpu10=cpu(False, lts + 10_000_000_000)))
    tp.close()
if not rows:
    print('no traces'); sys.exit()
keys = ['launch', 'main_cpu', 'all_cpu', 'jit_n', 'jit_ms', 'jit10_n', 'jit10_ms', 'all_cpu10']
for r in rows: print("   ", "  ".join(f"{k}={r[k]:.0f}" for k in ["launch","main_cpu","all_cpu","jit_n"]))
print(f"{os.path.basename(sys.argv[1].rstrip('/'))}: {len(rows)} traces (medians)")
print('  ' + '  '.join(f"{k}={statistics.median(r[k] for r in rows):.0f}" for k in keys))
