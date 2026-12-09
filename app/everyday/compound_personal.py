"""The compound rule with personal key centres (TouchModel), dev only: German Shift words of the even dev sentences, each
sentence typed by one TSI dev writer with that writer's later taps per key (tasks 3 and 4); the model comes from the same
writer's earlier taps (tasks 1 and 2) through the port of the capture path in touch_personal.py. Three sides on identical
rows: no model (as fitted and measured), the writer's own model, another writer's model. Aggregate counts only."""
import collections, hashlib, json, random, re, subprocess, sys, tempfile
from pathlib import Path
sys.path.insert(0, __import__("os").path.dirname(__import__("os").path.abspath(__file__)))
import fuzzy_replay as base, touch_bench as bench, touch_personal as tp, touch_space as ts, touch_space_compound as tc

REF = sys.argv[1]
writers = tp.WRITERS["dev"]
trials = tp.taps(writers)
future = {w: tp.pools(trials[w], tp.FUTURE) for w in writers}
models = {(w, "de", condition): tp.learn(trials[w], "de", scale, tp.SALT + w + "de" + condition) for w in writers for condition, scale in bench.CONDITIONS.items()}
geo, rows, count = bench.Geometry("de"), [], 0
for sentence in ts.sentences("dev", "de")[::2]:
    if count >= 15000: break
    seed = "personal-compound" + " ".join(w[0] for w in sentence)
    writer = sorted(future)[int(hashlib.sha256(seed.encode()).hexdigest(), 16) % len(future)]
    history = []
    for token, upos, typo, foreign in sentence:
        word = token.lower()
        if history and not typo and re.fullmatch(r"[A-ZÄÖÜ][a-zäöüß]+", token) and len(word) <= 24:
            for condition, scale in bench.CONDITIONS.items():
                typed, points = tp.type_word(word, "de", geo, future[writer], scale, random.Random(seed + condition + str(len(history))))
                if typed:
                    rows.append(dict(lang="de", condition=condition, writer=writer, target=word, typed=typed[0].upper() + typed[1:], taps=points, name=upos == "PROPN",
                                     foreign=foreign, history=bench.context_of(" ".join(history))))
            count += 1
        history.append(token)
other = {w: writers[(i + len(writers) // 2) % len(writers)] for i, w in enumerate(writers)}
HARNESS = ts.NEURAL_HARNESS.replace("SpaceCorrection model=predictor.spellModel();", """SpaceCorrection model=predictor.spellModel();
            Map<String,Map<String,float[]>> histograms=new TreeMap<>();
            for(String row:Files.readAllLines(Path.of(args[0]).resolveSibling("models.tsv"))){
                String[] m=row.split("\\t");float[] bins=new float[m.length-2];
                for(int i=0;i<bins.length;i++)bins[i]=Float.parseFloat(m[i+2]);
                histograms.computeIfAbsent(m[0],k->new HashMap<>()).put(m[1],bins);
            }
            Map<String,TouchModel> models=new HashMap<>();
            for(Map.Entry<String,Map<String,float[]>> e:histograms.entrySet())
                models.put(e.getKey(),TouchModel.of(e.getValue(),%d,%d,%sf,true,false));""" % (tp.COLS, tp.ROWS, tp.EXTENT), 1)
CALL = tc.CALL.replace("taps,false);", "taps,false,f.length>5&&!f[5].isEmpty()?models.get(f[5]):null);")
assert CALL != tc.CALL

def replay(assign):
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp); path = tmp / "panel.tsv"
        path.write_text("".join(f"de\t{r['typed']}\t{r['history']}\t{ts.serialize(r)}\t\t{'/'.join(assign(r)) if assign else ''}\n" for r in rows), encoding="utf-8")
        (tmp / "models.tsv").write_text("".join(f"{'/'.join(key)}\t{letter}\t" + "\t".join(map(str, bins)) + "\n" for key, capture in sorted(models.items()) for letter, bins in sorted(capture.bins.items())), encoding="utf-8")
        for name in ("TouchDecoder", "LetterGeometry", "SpaceGate", "SpaceGateContext", "SpaceGateClean", "SpaceGateCleanContext", "ShiftGate", "ShiftGateContext", "CompoundGate", "TouchModel"):
            code = subprocess.run(["git", "show", f"{REF}:{(base.SRC / (name + '.java')).as_posix()}"], cwd=ts.ROOT, capture_output=True).stdout
            if code: (tmp / (name + ".java")).write_bytes(code)
        return [line.split("\t") for line in base.run_panel(tmp, path, HARNESS.replace("CALL", CALL), REF)]

def parse(line):
    c = line[0].split("|"); fixed = None if c[0] == "-" else c[0].lower()
    if c[2] == "-": return fixed, c[1], None, None
    p = c[2].split(" "); return fixed, c[1], p[0], float(p[-1])

sides = dict(none=replay(None), own=replay(lambda r: (r["writer"], "de", r["condition"])), foreign=replay(lambda r: (other[r["writer"]], "de", r["condition"])))
out = dict(commit=REF, rows=len(rows), mistyped=sum(r["typed"].lower() != r["target"] for r in rows), writers=writers,
           note="dev, German Shift words, written table; compound_* are the rows CompoundGate accepted on that side")
for name, lines in sides.items():
    c = collections.Counter()
    for r, line in zip(rows, lines, strict=True):
        fixed, reason, reading, sure = parse(line); rep, harm = tc.weighted(r, fixed)
        c["all_repaired"] += rep; c["all_harm"] += harm; c["compound_readings"] += reading is not None
        if reason == "COMPOUND_ACCEPTED":
            c["compound_accepted"] += 1; c["compound_repaired"] += rep; c["compound_harm"] += harm
    out[name] = dict(sorted(c.items()))
for name in ("own", "foreign"):
    p = collections.Counter(); diffs = []
    for r, a, b in zip(rows, sides["none"], sides[name], strict=True):
        fa, ra, wa, sa = parse(a); fb, rb, wb, sb = parse(b)
        ca, cb = ra == "COMPOUND_ACCEPTED", rb == "COMPOUND_ACCEPTED"
        if wa is not None and wa == wb: diffs.append(sb - sa)
        if ca and not cb:
            p["lost"] += 1; p["lost_right"] += fa == r["target"]; p["lost_then_other_output"] += fb is not None
            p["lost_same_reading_below_threshold"] += wb == wa and sb is not None and sb < .945; p["lost_no_or_other_reading"] += wb != wa
        if cb and not ca: p["gained"] += 1; p["gained_right"] += fb == r["target"]; p["gained_harm"] += tc.weighted(r, fb)[1]
        if ca and cb and fa != fb: p["other_word"] += 1
    diffs.sort()
    p = dict(sorted(p.items()))
    if diffs: p.update(same_reading_rows=len(diffs), probability_change_p05=round(diffs[len(diffs) // 20], 4), probability_change_median=round(diffs[len(diffs) // 2], 4), probability_change_p95=round(diffs[19 * len(diffs) // 20], 4))
    out["none_to_" + name] = p
json.dump(out, open(sys.argv[2], "w", encoding="utf-8"), indent=2); open(sys.argv[2], "a").write("\n")
print(json.dumps(out, indent=1))
