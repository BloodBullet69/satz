"""Paired desktop replay of a recorded swipe set with and without the extra words (SwipeSetReplay.java), for the
held-out of docs/research/swipe-komposita.md. Only counts are written.

Usage: python set_replay.py <set.jsonl> <from> <to> <extra file,zmin,beta,minlen,gate> <out.json> [--show-dir <dir outside the repo>]
Needs javac/java and the ONNX Runtime jar ($KEYBOARD_CACHE/phase2/ort/classes.jar).
"""
import argparse
import collections
import json
import math
import os
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "app/everyday")); sys.path.insert(0, str(ROOT / "app/swipe"))
import fuzzy_replay as base  # noqa: E402
import replay  # noqa: E402


def keys(word):
    n, last = 0, ""
    for c in word:
        if c.isalpha() and c != last:
            n += 1; last = c
    return "1-3" if n <= 3 else "4-6" if n <= 6 else "7-9" if n <= 9 else "10+"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("set"); ap.add_argument("start", type=int); ap.add_argument("end", type=int); ap.add_argument("extra"); ap.add_argument("out")
    ap.add_argument("--show-dir", default="")
    a = ap.parse_args()
    words = [json.loads(l)["word"] for l in Path(a.set).read_text(encoding="utf-8").splitlines()[a.start:a.end]]
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp); src = tmp / "src"; src.mkdir()
        for name in replay.CLASSES:
            (src / (name + ".java")).write_bytes((ROOT / base.SRC / (name + ".java")).read_bytes())
        (src / "SwipeSetReplay.java").write_bytes((ROOT / "app/swipe/java/SwipeSetReplay.java").read_bytes())
        base.android_stubs(src); base.memory_stubs(src); (src / "AssetManager.java").write_text(replay.ASSETS)
        jar = base.CACHE / "phase2/ort/classes.jar"
        cp = os.pathsep.join(map(str, [tmp / "classes", jar]))
        subprocess.run(["javac", "--release", "11", "-nowarn", "-encoding", "UTF-8", "-cp", str(jar), "-d", str(tmp / "classes"), *map(str, src.glob("*.java"))], cwd=ROOT, check=True)
        runs = {}
        for name, flags in (("base", []), ("extra", ["-Dbench.extra=" + a.extra])):
            show = ["-Dbench.show=" + str(Path(a.show_dir).resolve() / f"{name}.show")] if a.show_dir else []
            text = subprocess.run(["java", "-Xmx3g", *flags, *show, "-cp", cp, "ink.satz.SwipeSetReplay", str(Path(a.set).resolve()), str(a.start), str(a.end)],
                                  cwd=ROOT, check=True, capture_output=True, text=True).stdout
            runs[name] = [l.split("\t") for l in text.splitlines()]
    b, e = runs["base"], runs["extra"]
    assert len(b) == len(e) == len(words)
    groups = collections.defaultdict(collections.Counter)
    nanos = {"base": [], "extra": []}
    for w, rb, re_ in zip(words, b, e):
        pb, pe = int(rb[1]), int(re_[1])
        nanos["base"].append(int(rb[4])); nanos["extra"].append(int(re_[4]))
        for g in ("all", "keys " + keys(w), "in lexicon" if rb[3] == "1" else "not in lexicon"):
            c = groups[g]; c["n"] += 1
            c["base_top1"] += pb == 0; c["extra_top1"] += pe == 0; c["base_top3"] += 0 <= pb < 3; c["extra_top3"] += 0 <= pe < 3
            c["gain"] += pe == 0 and pb != 0; c["loss"] += pb == 0 and pe != 0
            c["top3_gain"] += 0 <= pe < 3 and not 0 <= pb < 3; c["top3_loss"] += 0 <= pb < 3 and not 0 <= pe < 3
            c["extra_wrong_first"] += re_[2] == "1" and pe != 0
    ms = {k: dict(median=sorted(v)[len(v) // 2] / 1e6, p95=sorted(v)[int(len(v) * .95)] / 1e6) for k, v in nanos.items()}
    g = groups["all"]
    m = g["gain"] + g["loss"]                                                # one-sided sign test on the unequal pairs
    p = sum(math.comb(m, k) for k in range(g["gain"], m + 1)) / 2 ** m if m else 1.0
    verdict = g["gain"] > g["loss"] and p < .05 and g["loss"] <= g["gain"] / 4
    result = dict(set=Path(a.set).name, cases=[a.start, a.end], extra=a.extra.split(",", 1)[1], rule="gain > loss, one-sided sign test p < 0.05, loss <= gain / 4", sign_test_p=round(p, 5), passed=verdict,
                  commit=subprocess.run(["git", "rev-parse", "HEAD"], cwd=ROOT, capture_output=True, text=True).stdout.strip(),
                  reading_ms=ms, groups={k: dict(v) for k, v in sorted(groups.items())})
    Path(a.out).write_text(json.dumps(result, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(json.dumps(result, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
