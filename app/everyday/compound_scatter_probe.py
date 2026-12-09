"""How often does the compound rule repair a one-letter slip when the taps scatter like real writers' (TSI dev writers 01-08)?
Two ways to make the wrong letter: slip = aimed at the right key, landed on the neighbour; wrongkey = aimed at the neighbour."""
import collections, random, sys
sys.path.insert(0, __import__("os").path.dirname(__import__("os").path.abspath(__file__)))
import touch_space as ts, touch_bench as bench, touch_space_compound as tc
geo = bench.Geometry("de")
pools = bench.offsets(ts.WRITERS["dev"])
TARGETS = [("Morgen ist mein", "zahnarzttermin", 8), ("Der nächste", "kundentermin", 6), ("Das ist der", "katzenbaum", 6), ("Ich brauche", "hausaufgabenhilfe", 12), ("Morgen ist die", "wohnungsbesichtigung", 8)]
NAMED = {"zahnarzttermun", "kundentermim", "katzenbaun", "zahnarzttermum"}

def row_of(c): return [r for r, row in enumerate(geo.rows) if c in row][0]
def neighbours(c):
    row = geo.rows[row_of(c)]; i = row.index(c)
    return [row[j] for j in (i - 1, i + 1) if 0 <= j < len(row) and row[j].isalpha() and row[j] in geo.centre and row[j] not in "äöüß"]

def draw(target, typed, mode, pool, rng):
    taps = []
    for t, c in zip(target, typed):
        aim = c if (mode == "wrongkey" and c != t) else t
        cx, cy = geo.centre[aim]; unit = geo.unit[row_of(aim)]
        for _ in range(2000):
            dx, dy = rng.choice(pool); x, y = cx + dx * unit, cy + dy
            if geo.hit(x, y) == c: taps.append((x, y)); break
        else: return None
    return taps

rows = []
for history, target, cut in TARGETS:
    variants = [(target[:i] + w + target[i + 1:], i) for i in range(1, len(target)) for w in neighbours(target[i])]
    variants.append(("zahnarzttermum", 12)) if target == "zahnarzttermin" else None
    for typed, pos in variants:
        if len(typed) != len(target): continue
        for mode in ("slip", "wrongkey"):
            for writer in sorted(pools):
                for k in range(5 if typed in NAMED else 2):
                    rng = random.Random(f"{typed}{mode}{writer}{k}")
                    taps = draw(target, typed, mode, pools[writer], rng)
                    if taps is None: continue
                    rows.append(dict(lang="de", condition=mode, target=target, typed=typed[0].upper() + typed[1:], taps=taps, name=False, foreign=False, history=bench.context_of(history),
                                     where="head" if pos >= cut else "first", errors=sum(a != b for a, b in zip(typed, target))))
print(len(rows), "rows")
c = collections.Counter(); named = collections.Counter()
for r, line in zip(rows, ts.replay(rows, "a5e2544", tc.CALL, None, True)):
    fixed, reason = line[0].split("|")[:2]
    fixed = None if fixed == "-" else fixed.lower()
    key = (r["target"], r["condition"], r["where"]) if r["errors"] == 1 else (r["target"], r["condition"], "two")
    c[key, "n"] += 1; c[key, "right"] += fixed == r["target"]; c[key, "wrong"] += fixed is not None and fixed != r["target"]; c[key, reason] += 1
    t = r["typed"].lower()
    if t in NAMED:
        named[t, r["condition"], "n"] += 1; named[t, r["condition"], "right"] += fixed == r["target"]; named[t, r["condition"], "wrong"] += fixed is not None and fixed != r["target"]
for key in sorted({k for k, _ in c}):
    print(key, "n", c[key, "n"], "right", c[key, "right"], f"{100*c[key,'right']/c[key,'n']:.0f}%", "wrong", c[key, "wrong"], {k: v for (kk, k), v in c.items() if kk == key and k.isupper()})
for key in sorted({k[:2] for k in named}):
    print(key, "n", named[key + ("n",)], "right", named[key + ("right",)], "wrong", named[key + ("wrong",)])
