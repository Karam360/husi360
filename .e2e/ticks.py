import sys, collections
def load(f):
    d = {}
    for l in open(f, errors="replace"):
        p = l.rstrip("\n").split("|")
        if len(p) >= 6: d[p[0], p[1]] = (p[2], int(p[3]), int(p[4]), p[5].strip())
    return d
a, b, secs, name = load(sys.argv[1]), load(sys.argv[2]), float(sys.argv[3]), sys.argv[4]
procs = collections.defaultdict(list)
for k, (c, t, v, n) in b.items():
    o = a.get(k, (c, 0, 0, n))
    procs[n.split(".")[-1] or n].append((v - o[2], t - o[1], c))
for n, ts in sorted(procs.items()):
    w, t = sum(x[0] for x in ts), sum(x[1] for x in ts)
    print(f"MEASURED {name} | {n}: cpu {t * 10 / secs * 60 / 1000:.2f} s/min... {t*10} ms in {secs:.0f} s, wake-ups {w / secs:.2f}/s, threads {len(ts)}")
    print("   top: " + ", ".join(f"{c} {v / secs:.2f}/s {t*10}ms" for v, t, c in sorted(ts, reverse=True)[:6] if v))
