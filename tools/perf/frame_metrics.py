"""Per-iteration work inside the benchmark's measureBlock: JIT compilations in the app, Compose recomposition time
and frame (doFrame) durations on the app main thread. Usage: python frame_metrics.py <directory with *.perfetto-trace>   (needs `pip install perfetto`)"""
import sys, glob, os, statistics
from perfetto.trace_processor import TraceProcessor
PKG = 'com.riyadm.tellybari'
rows = []
for path in sorted(glob.glob(os.path.join(sys.argv[1], '*.perfetto-trace'))):
    tp = TraceProcessor(trace=path)
    q = lambda s: list(tp.query(s))
    mb = q("select ts, dur from slice where name = 'measureBlock' order by ts limit 1")
    proc = q(f"select upid, pid from process where name = '{PKG}' order by start_ts desc limit 1")
    if not mb or not proc:
        tp.close(); continue
    a, b = mb[0].ts, mb[0].ts + mb[0].dur
    upid, pid = proc[0].upid, proc[0].pid
    jit = q(f"""select count(*) n, coalesce(sum(s.dur),0)/1e6 d from slice s join thread_track tt on s.track_id=tt.id join thread t using(utid)
               where t.upid={upid} and s.name like 'JIT compiling%' and s.ts between {a} and {b}""")[0]
    main = f"join thread_track tt on s.track_id=tt.id join thread t using(utid) where t.upid={upid} and t.tid={pid} and s.ts between {a} and {b}"
    rec = q(f"select coalesce(sum(s.dur),0)/1e6 d, count(*) n from slice s {main} and s.name = 'Compose:recompose'")[0]
    frames = [r.d for r in q(f"select s.dur/1e6 d from slice s {main} and s.name like 'Choreographer#doFrame %' and s.depth = 0")]
    rows.append(dict(jit_n=jit.n, jit_ms=jit.d, recompose_ms=rec.d, frames=len(frames),
                     doframe_p50=statistics.median(frames) if frames else 0,
                     doframe_p90=sorted(frames)[int(len(frames)*0.9)] if frames else 0))
    tp.close()
name = os.path.basename(sys.argv[1].rstrip('/'))
if not rows:
    print(name, 'no traces'); sys.exit()
keys = ['jit_n', 'jit_ms', 'recompose_ms', 'frames', 'doframe_p50', 'doframe_p90']
print(f"{name}: {len(rows)} iterations, medians: " + '  '.join(f"{k}={statistics.median(r[k] for r in rows):.1f}" for k in keys))
