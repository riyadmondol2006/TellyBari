"""Class histogram of the *app* heap from an Android hprof (raw `am dumpheap` output, not hprof-conv'ed).
Usage: python hprof_hist.py dump.hprof [top N] [class-name-substring ...]
Shallow sizes: instance = declared field bytes; arrays = element bytes (+ no header). Good enough for comparisons."""
import struct, sys, collections

PRIM_SIZE = {2: None, 4: 1, 5: 2, 6: 4, 7: 8, 8: 1, 9: 2, 10: 4, 11: 8}  # 2=object(id)
PRIM_NAME = {4: 'boolean[]', 5: 'char[]', 6: 'float[]', 7: 'double[]', 8: 'byte[]', 9: 'short[]', 10: 'int[]', 11: 'long[]'}

def main():
    path = sys.argv[1]
    top = int(sys.argv[2]) if len(sys.argv) > 2 else 40
    filters = sys.argv[3:]
    data = open(path, 'rb').read()
    end = data.index(b'\0')
    pos = end + 1
    idsize = struct.unpack('>I', data[pos:pos+4])[0]; pos += 4 + 8
    rid = (lambda b, o: struct.unpack('>I', b[o:o+4])[0]) if idsize == 4 else (lambda b, o: struct.unpack('>Q', b[o:o+8])[0])
    strings = {}
    class_name = {}   # class obj id -> name
    inst_size = {}    # class obj id -> instance field bytes
    counts = collections.Counter(); sizes = collections.Counter()
    heap = 'app'
    n = len(data)
    PS = dict(PRIM_SIZE); PS[2] = idsize
    while pos < n:
        tag = data[pos]; length = struct.unpack('>I', data[pos+5:pos+9])[0]; body = pos + 9; pos = body + length
        if tag == 0x01:
            strings[rid(data, body)] = data[body+idsize:body+length].decode('utf-8', 'replace')
        elif tag == 0x02:
            cid = rid(data, body + 4); nid = rid(data, body + 8 + idsize)
            class_name[cid] = strings.get(nid, '?')
        elif tag in (0x0C, 0x1C):
            p = body; e = body + length
            while p < e:
                st = data[p]; p += 1
                if st == 0xFF: p += idsize
                elif st in (0x01,): p += 2 * idsize
                elif st in (0x02, 0x03): p += idsize + 8
                elif st in (0x04, 0x06): p += idsize + 4
                elif st in (0x05, 0x07): p += idsize
                elif st == 0x08: p += idsize + 8
                elif st in (0x89, 0x8A, 0x8B, 0x8D, 0x8E, 0x90): p += idsize
                elif st == 0x8C: p += idsize + 8  # ? not used
                elif st == 0xC3: p += idsize + 8
                elif st == 0xFE:
                    hid = struct.unpack('>I', data[p:p+4])[0]; hname = strings.get(rid(data, p+4), '?'); p += 4 + idsize
                    heap = hname
                elif st == 0x20:
                    cid = rid(data, p); p += idsize + 4 + 6 * idsize
                    isize = struct.unpack('>I', data[p:p+4])[0]; p += 4
                    cp = struct.unpack('>H', data[p:p+2])[0]; p += 2
                    for _ in range(cp):
                        p += 2; t = data[p]; p += 1 + PS[t]
                    sf = struct.unpack('>H', data[p:p+2])[0]; p += 2
                    for _ in range(sf):
                        p += idsize; t = data[p]; p += 1 + PS[t]
                    nf = struct.unpack('>H', data[p:p+2])[0]; p += 2
                    p += nf * (idsize + 1)
                    inst_size[cid] = isize
                elif st == 0x21:
                    cid = rid(data, p + idsize + 4); ln = struct.unpack('>I', data[p+2*idsize+4:p+2*idsize+8])[0]
                    p += 2 * idsize + 8 + ln
                    if heap == 'app':
                        counts[('i', cid)] += 1; sizes[('i', cid)] += ln
                elif st == 0x22:
                    ne = struct.unpack('>I', data[p+idsize+4:p+idsize+8])[0]; acid = rid(data, p + idsize + 8)
                    p += 2 * idsize + 8 + ne * idsize
                    if heap == 'app':
                        counts[('a', acid)] += 1; sizes[('a', acid)] += ne * idsize
                elif st == 0x23:
                    ne = struct.unpack('>I', data[p+idsize+4:p+idsize+8])[0]; t = data[p+idsize+8]
                    p += idsize + 9 + ne * PRIM_SIZE[t]
                    if heap == 'app':
                        counts[('p', t)] += 1; sizes[('p', t)] += ne * PRIM_SIZE[t]
                else:
                    raise SystemExit(f'unknown subtag {st:#x} at {p-1}')
    def name(k):
        kind, v = k
        if kind == 'p': return PRIM_NAME[v]
        return class_name.get(v, hex(v))
    total = sum(sizes.values())
    print(f'app heap: {sum(counts.values())} objects, {total/1e6:.1f} MB shallow')
    rows = sorted(sizes.items(), key=lambda kv: -kv[1])
    if filters:
        rows = [kv for kv in rows if any(f in name(kv[0]) for f in filters)]
        rows.sort(key=lambda kv: name(kv[0]))
    for k, sz in rows[:top] if not filters else rows:
        print(f'{counts[k]:9d} {sz/1e6:9.2f} MB  {name(k)}')

main()
