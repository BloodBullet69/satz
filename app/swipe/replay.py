"""Swiped words in their sentences through SwipeWords.read: the step probabilities of train.py --emit, the words
before each swipe as context, as the keyboard calls it. Answers how much the context should count against the fit
of the keys (weights compared on the same swipes) and what the whole chain reaches on a split.

The sentence of a swipe comes from the packed shards (futo_pack.py); a swipe whose word is not the word_idx-th
word of its sentence is counted under "no_sentence" and replayed without context. Only counts are written.

Usage: python replay.py <emit dir> <split> <packed dir> <out.json> [--weights 0,0.5,...] [--bonus B] [--shape S] [--square] [--wide 0|1] [--language L[,floor[,words]]] [--show <file>] [--every N] [--english] [--no-neural]
                                                                       [--sentences <packed split>] [--only <set.jsonl> [--raw <out.jsonl> --raw-weight W]]
Needs javac/java and the ONNX Runtime jar of the other replays ($KEYBOARD_CACHE/phase2/ort/classes.jar).
"""
import argparse
import collections
import json
import os
import re
import subprocess
import sys
import tempfile
import unicodedata
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "app/everyday"))
import fuzzy_replay as base  # noqa: E402

ASSETS = ('package android.content.res; public class AssetManager {public java.io.InputStream open(String name)throws java.io.IOException{'
          'return new java.io.FileInputStream(new java.io.File("app/assets",name));}}')
CLASSES = ("Predictor", "EditorMemory", "SpaceCorrection", "SpaceGate", "SpaceGateContext", "SpaceGateClean", "SpaceGateCleanContext", "ShiftGate", "ShiftGateContext", "CompoundGate",
           "FuzzyRepair", "TouchDecoder", "TouchModel", "LetterGeometry", "WordMemory", "PracticeSet", "SwipeDecoder", "SwipeWords", "SwipeExtra", "SwipeTrace", "SwipeKeys", "SwipeModel")


def target(word):
    """SwipeBench.target: lower case, without the punctuation around the word."""
    w = unicodedata.normalize("NFC", word).lower().replace("’", "'")
    if any(ord(c) > 0xFFFF for c in w):                                       # as in Java, where such letters are surrogate pairs and no letter:
        return ""                                                             # SwipeBench skips them (Shavian), Predictor.swipe cannot take them
    return re.sub(r"^[\W_]+|[\W_]+$", "", w)


def context_of(before):
    """SatzIME.contextOf: words of the current sentence only, normalized, at most Predictor.WINDOW."""
    words = re.findall(r"[^\W\d_]+(?:['’][^\W\d_]+)*", re.split(r"[.!?\n]", before)[-1])
    return " ".join(unicodedata.normalize("NFC", w).lower() for w in words[-12:])


def span(word):
    """The word's length in keys (a double letter is one key), in four classes."""
    n, last = 0, ""
    for c in word:
        if c.isalpha() and c != last:
            n += 1; last = c
    return "1-3" if n <= 3 else "4-6" if n <= 6 else "7-9" if n <= 9 else "10+"


def sentences(packed, split):
    tables = []
    for p in sorted(Path(packed).glob(split + "-*.npz")):
        with np.load(p) as z:
            tables.append(bytes(z["sentences"]).decode("utf-8").split("\n"))
    return tables


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("emit"); ap.add_argument("split"); ap.add_argument("packed"); ap.add_argument("out")
    ap.add_argument("--weights", default="0,0.25,0.5,0.75,1,1.25,1.5")
    ap.add_argument("--every", type=int, default=1, help="replay every N-th swipe")
    ap.add_argument("--english", action="store_true"); ap.add_argument("--no-neural", action="store_true")
    ap.add_argument("--bonus", default="", help="bonus per key of a word instead of SwipeWords.KEYS")
    ap.add_argument("--shape", default="", help="weight of the geometry instead of SwipeWords.SHAPE (needs <split>.trace and centres.tsv)")
    ap.add_argument("--square", action="store_true", help="with --shape: mean of the squared distances")
    ap.add_argument("--wide", default="", help="1: also the words the lexicon has only from its sentences (with ß), 0: without; default SwipeWords.WIDE")
    ap.add_argument("--language", default="", help="L[,floor[,words]]: weight of the sentence's language instead of SwipeWords.LANGUAGE, the least a word of the other language keeps, and how many words back count")
    ap.add_argument("--show", default="", help="a file outside the repository for the meant word and the first three readings of every swipe (words of the data: for looking only)")
    ap.add_argument("--sentences", default="", help="the packed split the swipes came from, when the split was cut from it (tools/split.py)")
    ap.add_argument("--only", default="", help="replay just the swipes of this comparison set (tools/gbswipe.py)")
    ap.add_argument("--raw", default="", help="with --only: records like the emulator harness writes, at the weight --raw-weight, for gb_analyze.py")
    ap.add_argument("--raw-weight", type=float, default=.75)
    ap.add_argument("--extra", default="", help="file,zmin,beta,minlen[,English share] of extra German words (SwipeExtra); the app ships app/assets/swipe-extra.txt,1.5,0.01,6 (without: none)")
    a = ap.parse_args()
    tables = sentences(a.packed, a.sentences or a.split)
    only = None
    if a.only:                                                                # the same swipes the emulator comparison injects
        only = collections.defaultdict(list)
        for item in Path(a.only).read_text(encoding="utf-8").splitlines():
            if item:
                r = json.loads(item)
                only[(*r["at"][:3], r["word_idx"], r["at"][3], r["word"])].append(r["id"])
        wanted = sum(len(v) for v in only.values())
    rows, lost = [], 0
    for number, line in enumerate((Path(a.emit) / (a.split + ".tsv")).read_text(encoding="utf-8").split("\n")):
        if not line or number % a.every:
            continue
        word, layout, language, shard, session, sentence, word_idx = line.split("\t")[:7]
        want = target(word)
        if not want:
            continue
        if only is not None:
            key = (int(shard), int(session), int(sentence), int(word_idx), int(line.split("\t")[9]), want)
            if not only.get(key):
                continue
            item_id = only[key].pop(0)
        tokens = tables[int(shard)][int(sentence)].split(" ") if tables and 0 <= int(sentence) < len(tables[int(shard)]) else []
        i = int(word_idx)
        known = 0 <= i < len(tokens) and target(tokens[i]) == want
        lost += not known
        rows.append(dict(row=number, id=item_id if only is not None else "", layout=layout, language=language, target=want, first=known and not context_of(" ".join(tokens[:i]) + " "),
                         context=context_of(" ".join(tokens[:i]) + " ") if known else "", known=known))
    weights = [float(w) for w in a.weights.split(",")]
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        (tmp / "panel.tsv").write_text("".join(f"{r['row']}\t{r['layout']}\t{r['target']}\t{r['context']}\n" for r in rows), encoding="utf-8", newline="\n")
        src = tmp / "src"; src.mkdir()
        for name in CLASSES:
            (src / (name + ".java")).write_bytes((ROOT / base.SRC / (name + ".java")).read_bytes())
        (src / "SwipeReplay.java").write_bytes((ROOT / "app/swipe/java/SwipeReplay.java").read_bytes())
        base.android_stubs(src); base.memory_stubs(src)
        (src / "AssetManager.java").write_text(ASSETS)
        jar = base.CACHE / "phase2/ort/classes.jar"
        cp = os.pathsep.join(map(str, [tmp / "classes", jar]))
        subprocess.run(["javac", "--release", "11", "-nowarn", "-encoding", "UTF-8", "-cp", str(jar), "-d", str(tmp / "classes"), *map(str, src.glob("*.java"))], cwd=ROOT, check=True)
        flags = ["-Xmx3g"] + (["-Dbench.english=1"] if a.english else []) + (["-Dbench.neural=0"] if a.no_neural else []) + (["-Dbench.bonus=" + a.bonus] if a.bonus else []) + (["-Dbench.shape=" + a.shape, "-Dbench.square=" + ("1" if a.square else "0")] if a.shape else [])
        flags += ["-Dbench.%s=%s" % (k, v) for k, v in (("wide", a.wide), ("language", a.language), ("extra", a.extra), ("show", str(Path(a.show).resolve()) if a.show else "")) if v]
        lines = subprocess.run(["java", *flags, "-cp", cp, "ink.satz.SwipeReplay", str(Path(a.emit).resolve()), a.split, str(tmp / "panel.tsv"), a.weights],
                               cwd=ROOT, check=True, capture_output=True, text=True).stdout.splitlines()
    assert len(lines) == len(rows), (len(lines), len(rows))
    groups = collections.defaultdict(lambda: dict(n=0, not_in_lexicon=0, top1=[0] * len(weights), top3=[0] * len(weights), found=[0] * len(weights)))
    nanos = []
    for r, line in zip(rows, lines):
        f = line.split("\t")
        places = [int(x) for x in f[:len(weights)]]
        nanos.append(int(f[len(weights) + 1]))
        place = "first word" if r["first"] else "with words before" if r["known"] else "no sentence"
        names = ["all", f"lang {r['language']} layout {r['layout']}", place]
        if r["language"] in ("de", "en"):                                     # where a language loses: by length and by place in the sentence
            names += [f"lang {r['language']} keys {span(r['target'])}", f"lang {r['language']} {place}"]
        for g in names:
            c = groups[g]
            c["n"] += 1; c["not_in_lexicon"] += f[len(weights)] == "0"
            for w, p in enumerate(places):
                c["top1"][w] += p == 0; c["top3"][w] += 0 <= p < 3; c["found"][w] += p >= 0
    if a.raw:                                                                 # the meant word where the replay put it first, a mark where not
        w = weights.index(a.raw_weight)
        with open(a.raw, "w", encoding="utf-8", newline="\n") as f:
            f.write(json.dumps(dict(ime="satz-replay", weight=a.raw_weight)) + "\n")
            for r, line in zip(rows, lines):
                place = int(line.split("\t")[w])
                f.write(json.dumps(dict(id=r["id"], text=r["target"] if place == 0 else "", strip=[r["target"]] if 0 <= place < 3 else []), ensure_ascii=False) + "\n")
    for c in groups.values():
        for k in ("top1", "top3", "found"):
            c[k] = [round(v / c["n"], 4) for v in c[k]]
    nanos.sort()
    result = dict(split=a.split, weights=weights, bonus=a.bonus or "SwipeWords.KEYS", shape=a.shape or "SwipeWords.SHAPE", shape_square=a.square, wide=a.wide or "SwipeWords.WIDE", language=a.language or "SwipeWords.LANGUAGE,LANGUAGE_FLOOR,LANGUAGE_WORDS", every=a.every, english_only=a.english, neural=not a.no_neural, no_sentence=lost,
                  **({"only": Path(a.only).name, "only_items": wanted, "only_found": len(rows)} if a.only else {}),
                  commit=subprocess.run(["git", "rev-parse", "HEAD"], cwd=ROOT, capture_output=True, text=True).stdout.strip(),
                  swipe_ms=dict(median=nanos[len(nanos) // 2] / 1e6, p95=nanos[int(len(nanos) * .95)] / 1e6) if nanos else {},
                  groups=dict(sorted(groups.items())))
    text = re.sub(r"\[\s+([^\[\]]*?)\s+\]", lambda m: "[" + re.sub(r"\s+", " ", m.group(1)) + "]", json.dumps(result, ensure_ascii=False, indent=1))
    Path(a.out).write_text(text + "\n", encoding="utf-8")
    print(text)


if __name__ == "__main__":
    main()
