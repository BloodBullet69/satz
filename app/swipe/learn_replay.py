"""Learning from the strip after a swipe, replayed on real swipes (SwipeLearnReplay.java): where a swipe is read wrongly
but its word stands among the first three readings, the writer taps it, and SatzIME counts it as chosen in the memory.
Does the next swipe of that word come out right, and does the learned word take the place of other words?

Cases: every swipe of a German or English sentence of the split (layouts as in mixed_replay.py) read wrongly with an
empty memory and its word at place 2 or 3, at most --cases of them, chosen by a hash. Per case: the same swipe again,
another swipe of the same word in its own sentence (if the split has one), and up to --near swipes of other words that
had the word among their first three readings and were read right. Only counts are written.

Usage: python learn_replay.py <emit dir> <split> <packed dir> <packed split> <out.json> [--cases N] [--near N]
                              [--origin CHOSEN] [--times 1] [--background N] [--pair]
--background N: before every case the memory holds N words typed by hand, taken in order from the sentences of the
split in the language of the case that hold no case (a writer's earlier writing, one history per language);
0: an empty memory. Runs with the same --cases read the same cases (chosen with an empty memory), so they pair.
"""
import argparse
import collections
import hashlib
import json
import os
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import mixed_replay as mixed  # noqa: E402

replay, ROOT, base = mixed.replay, mixed.ROOT, mixed.base
ATOMIC = ('package android.util; public class AtomicFile {private final java.io.File f;public AtomicFile(java.io.File f){this.f=f;}'
          'public java.io.File getBaseFile(){return f;}public java.io.FileOutputStream startWrite()throws java.io.IOException{throw new java.io.IOException("not kept in the replay");}'
          'public void finishWrite(java.io.FileOutputStream o){}public void failWrite(java.io.FileOutputStream o){}'
          'public byte[] readFully()throws java.io.IOException{throw new java.io.FileNotFoundException();}public void delete(){f.delete();}}')


def h(*parts):
    return int.from_bytes(hashlib.sha256("|".join(map(str, parts)).encode()).digest()[:8], "big")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("emit"); ap.add_argument("split"); ap.add_argument("packed"); ap.add_argument("sentences"); ap.add_argument("out")
    ap.add_argument("--cases", type=int, default=1500); ap.add_argument("--near", type=int, default=8)
    ap.add_argument("--origin", default="CHOSEN"); ap.add_argument("--times", type=int, default=1)
    ap.add_argument("--background", type=int, default=0)
    ap.add_argument("--pair", action="store_true", help="also the idea of a remembered mix-up (SwipeLearnReplay.pairFrom), replay only")
    ap.add_argument("--extra-own", action="store_true", help="the memory knows the swipe-only words: chosen twice, one stays (WordMemory.extra)")
    ap.add_argument("--only-extra", action="store_true", help="only cases whose word is a swipe-only word (app/assets/swipe-extra.txt with the app's limits)")
    ap.add_argument("--near-all", action="store_true", help="near: every swipe of the case's language read right with an empty memory, not only those with the word among their first three")
    ap.add_argument("--near-label", default="", help="with --near-all: the swipes of this language (D or E) instead of the case's")
    ap.add_argument("--after", type=int, default=0, help="words of the history typed after the taps, before reading again (needs --background)")
    a = ap.parse_args()
    rows = mixed.mono(a.emit, a.split, a.packed, a.sentences, 1)
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        src = tmp / "src"; src.mkdir()
        for name in replay.CLASSES:
            (src / (name + ".java")).write_bytes((ROOT / base.SRC / (name + ".java")).read_bytes())
        for name in ("SwipeReplay", "SwipeLearnReplay"):
            (src / (name + ".java")).write_bytes((ROOT / "app/swipe/java" / (name + ".java")).read_bytes())
        base.android_stubs(src); base.memory_stubs(src)
        (src / "AtomicFile.java").write_text(ATOMIC)
        (src / "AssetManager.java").write_text(replay.ASSETS)
        jar = base.CACHE / "phase2/ort/classes.jar"
        subprocess.run(["javac", "--release", "11", "-nowarn", "-encoding", "UTF-8", "-cp", str(jar), "-d", str(tmp / "classes"), *map(str, src.glob("*.java"))], cwd=ROOT, check=True)
        cp = os.pathsep.join(map(str, [tmp / "classes", jar]))
        extra = "-Dbench.extra=app/assets/swipe-extra.txt,1.5,0.01,6"
        # 1. every swipe with an empty memory: its first three readings
        rows.sort(key=lambda r: r["row"])
        panel = tmp / "all.tsv"
        panel.write_text("".join(f"{r['row']}\t{r['layout']}\t{r['target']}\t{r['context']}\t{r['before']}\n" for r in rows), encoding="utf-8", newline="\n")
        subprocess.run(["java", "-Xmx3g", extra, "-Dbench.show=" + str(tmp / "show"), "-cp", cp, "ink.satz.SwipeReplay", str(Path(a.emit).resolve()), a.split, str(panel), "1"],
                       cwd=ROOT, check=True, capture_output=True, text=True)
        readings = [line.split("\t")[1].split(",") if "\t" in line else [] for line in (tmp / "show").read_text(encoding="utf-8").split("\n")[:len(rows)]]
        fold = lambda w: replay.target(w)
        top = [[fold(w) for w in r] for r in readings]
        # 2. the cases, the other swipe of the word, the near swipes
        by_word = collections.defaultdict(list); near_of = collections.defaultdict(list)
        for i, r in enumerate(rows):
            by_word[r["target"]].append(i)
            if top[i] and top[i][0] == r["target"]:
                for w in top[i][1:3]:
                    near_of[w].append(i)
        candidates = [i for i, r in enumerate(rows) if top[i] and top[i][0] != r["target"] and r["target"] in top[i][1:3]]
        if a.only_extra:
            swipe_only = {w for w, z in (l.split("\t") for l in (ROOT / "app/assets/swipe-extra.txt").read_text(encoding="utf-8").splitlines()) if float(z) >= 1.5 and len(w) >= 6}
            candidates = [i for i in candidates if rows[i]["target"] in swipe_only]
        right = [j for j in range(len(rows)) if top[j] and top[j][0] == rows[j]["target"]]
        candidates.sort(key=lambda i: h("learn", a.split, rows[i]["row"]))
        cases = candidates[:a.cases]
        lines, wanted = [], set()
        for i in cases:
            r = rows[i]
            others = [j for j in by_word[r["target"]] if j != i]
            other = min(others, key=lambda j: h("other", rows[i]["row"], rows[j]["row"])) if others else -1
            near = [j for j in right if j != i and rows[j]["label"] == (a.near_label or r["label"]) and rows[j]["target"] != r["target"]] if a.near_all \
                else sorted([j for j in near_of[r["target"]] if j != i], key=lambda j: h("near", rows[i]["row"], rows[j]["row"]))[:a.near]
            wanted.update([i, *near] + ([other] if other >= 0 else []))
            lines.append(f"{r['row']}\t{rows[other]['row'] if other >= 0 else -1}\t{','.join(str(rows[j]['row']) for j in near)}\t{r['label']}\n")
        (tmp / "cases.tsv").write_text("".join(lines), encoding="utf-8")
        small = tmp / "panel.tsv"
        small.write_text("".join(f"{rows[i]['row']}\t{rows[i]['layout']}\t{rows[i]['target']}\t{rows[i]['context']}\t{rows[i]['before']}\n" for i in sorted(wanted, key=lambda i: rows[i]["row"])), encoding="utf-8", newline="\n")
        flags = [extra, f"-Dlearn.origin={a.origin}", f"-Dlearn.times={a.times}"] + (["-Dlearn.pair=1"] if a.pair else []) + (["-Dlearn.extraOwn=true"] if a.extra_own else []) + ([f"-Dlearn.after={a.after}"] if a.after else [])
        if a.background:
            tables = replay.sentences(a.packed, a.sentences)
            words = []
            for lang in sorted({rows[i]["label"] for i in cases}):   # each case gets the history of its own language
                mine, seen = [], set()
                for line in (Path(a.emit) / (a.split + ".tsv")).read_text(encoding="utf-8").split("\n"):
                    f = line.split("\t")
                    if len(f) < 7 or f[2] != ("de" if lang == "D" else "en"):
                        continue
                    key = (int(f[3]), int(f[5]))
                    if key in seen:
                        continue
                    seen.add(key)
                    tokens = [t for t in (replay.target(x) for x in tables[key[0]][key[1]].split(" ")) if t.isalpha()]
                    if any(rows[i]["target"] in tokens for i in cases):   # a sentence with a case's word does not teach it beforehand
                        continue
                    for k, t in enumerate(tokens):
                        mine.append(f"{lang}\t{tokens[k - 1] if k else chr(2)}\t{t}\n")
                    if len(mine) >= a.background:
                        break
                words += mine[:a.background]
            (tmp / "background.tsv").write_text("".join(words), encoding="utf-8")
            flags.append("-Dlearn.background=" + str(tmp / "background.tsv"))
        out = subprocess.run(["java", "-Xmx4g", *flags, "-cp", cp, "ink.satz.SwipeLearnReplay", str(Path(a.emit).resolve()), a.split, str(small), str(tmp / "cases.tsv")],
                             cwd=ROOT, check=True, capture_output=True, text=True).stdout.splitlines()
    assert len(out) == len(cases), (len(out), len(cases))
    c, times = collections.Counter(), dict(before=[], after=[])
    for r, line in zip((rows[i] for i in cases), out):
        kind, *numbers = line.split("\t")
        again0, again1, other0, other1, right, still, ns0, ns1 = map(int, numbers)
        times["before"].append(ns0); times["after"].append(ns1)
        for g in ("all", r["label"], f"{r['label']} {kind}"):
            c[g, "cases"] += 1
            c[g, "again right after"] += again1 == 0
            c[g, "again top3 after"] += 0 <= again1 < 3
            if other0 != -2:
                c[g, "other swipes"] += 1; c[g, "other right before"] += other0 == 0; c[g, "other right after"] += other1 == 0
                c[g, "other won"] += other0 != 0 and other1 == 0; c[g, "other lost"] += other0 == 0 and other1 != 0
            c[g, "near right before"] += right; c[g, "near lost"] += right - still
    groups = collections.defaultdict(dict)
    for (g, k), v in sorted(c.items()):
        groups[g][k] = v
    # one reading of the same swipe before and after the tap, the same process; desktop, without the network
    latency = {k: dict(median=round(sorted(v)[len(v) // 2] / 1e6, 2), p95=round(sorted(v)[int(len(v) * .95)] / 1e6, 2)) for k, v in times.items()}
    result = dict(split=a.split, origin=a.origin, times=a.times, pair=a.pair, extra_own=a.extra_own, after=a.after, only_extra=a.only_extra, near_all=a.near_all, near_label=a.near_label, background=a.background, candidates=len(candidates), cases=len(cases), near=a.near,
                  latency_ms=latency,
                  commit=subprocess.run(["git", "rev-parse", "HEAD"], cwd=ROOT, capture_output=True, text=True).stdout.strip(), groups=groups)
    Path(a.out).write_text(json.dumps(result, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(json.dumps(result, indent=1))


if __name__ == "__main__":
    main()
