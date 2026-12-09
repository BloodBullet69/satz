"""Error picture of the word search on a split, for one language: why the meant word was not put first.

Runs SwipeErrors (same search and score as SwipeBench, one prior weight) and sorts every swipe of the language
into: correct, (a) not in the lexicon, (b) the word put first lies on the same keys as the meant word (same key
sequence after folding umlauts and repeated letters), (c) meant word on rank 2-3, (d) rank 4-64, (e) not among
the 64 best fits. Also the top-1 rate per third of the trace quality (field "distance", lower thirds first;
swipes without a distance are counted apart). Only counts go to the JSON; with --examples the words not in the
lexicon and examples of b, d and e are printed (they are words of the public FUTO dataset; keep them out of the repo).

Usage: python errors.py <emit dir> <split> <out.json> [--weight 0.75] [--language de] [--compare "en qwerty"] [--examples 15]
"""
import argparse
import collections
import json
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
FOLD = str.maketrans({"ä": "a", "ö": "o", "ü": "u", "ß": "s"})


def keys(word):
    out = ""
    for c in word.translate(FOLD):
        if c.isalpha() and (not out or out[-1] != c):
            out += c
    return out


def run(emit, split, weight):
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run(["javac", "--release", "11", "-encoding", "UTF-8", "-d", tmp, str(ROOT / "app/src/ink/satz/SwipeDecoder.java"), str(ROOT / "app/src/ink/satz/SwipeTrace.java"),
                        str(ROOT / "app/swipe/java/SwipeBench.java"), str(ROOT / "app/swipe/java/SwipeErrors.java")], check=True)
        rows = Path(tmp) / "rows.tsv"
        subprocess.run(["java", "-Xmx2g", "-cp", tmp, "ink.satz.SwipeErrors", str(ROOT / "app/assets/lex.pack"), str(emit), split, str(rows), str(weight)], check=True)
        return [line.split("\t") for line in rows.read_text(encoding="utf-8").splitlines() if line]


def category(r):
    _, target, _, _, known, rank, chosen, _ = r
    rank = int(rank)
    if known == "0":
        return "a_not_in_lexicon"
    if rank == 1:
        return "correct"
    if chosen and keys(chosen) == keys(target):
        return "b_same_keys"
    if 2 <= rank <= 3:
        return "c_rank_2_3"
    if rank >= 4:
        return "d_rank_4_64"
    return "e_not_among_64"


def thirds(rows):
    with_d = sorted((float(r[7]), r) for r in rows if float(r[7]) < 1e5)
    out = {"without_distance": {"n": len(rows) - len(with_d), "top1": round(sum(r[5] == "1" for r in rows if float(r[7]) >= 1e5) / max(1, len(rows) - len(with_d)), 4)}}
    for t in range(3):
        part = with_d[t * len(with_d) // 3:(t + 1) * len(with_d) // 3]
        if part:
            out["third %d" % (t + 1)] = {"n": len(part), "distance": [round(part[0][0], 2), round(part[-1][0], 2)],
                                         "top1": round(sum(r[5] == "1" for _, r in part) / len(part), 4)}
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("emit"); ap.add_argument("split"); ap.add_argument("out")
    ap.add_argument("--weight", type=float, default=0.75); ap.add_argument("--language", default="de")
    ap.add_argument("--compare", default="en qwerty"); ap.add_argument("--examples", type=int, default=0)
    a = ap.parse_args()
    rows = run(a.emit, a.split, a.weight)
    mine = [r for r in rows if r[3] == a.language]
    result = {"split": a.split, "weight": a.weight, "language": a.language, "layouts": {}, "quality_thirds": {}}
    for layout in sorted({r[2] for r in mine}):
        part = [r for r in mine if r[2] == layout]
        c = collections.Counter(category(r) for r in part)
        result["layouts"][layout] = {"n": len(part), **{k: c[k] for k in ("correct", "a_not_in_lexicon", "b_same_keys", "c_rank_2_3", "d_rank_4_64", "e_not_among_64")}}
    result["quality_thirds"][a.language] = thirds(mine)
    lang, layout = a.compare.split()
    result["quality_thirds"][a.compare] = thirds([r for r in rows if r[3] == lang and r[2] == layout])
    Path(a.out).write_text(json.dumps(result, indent=1) + "\n", encoding="utf-8")
    print(json.dumps(result, indent=1))
    if a.examples:
        missing = collections.Counter(r[1] for r in mine if r[4] == "0")
        print("not in lexicon (%d words, %d swipes):" % (len(missing), sum(missing.values())))
        print(", ".join("%s %d" % (w, n) for w, n in missing.most_common()))
        for cat in ("b_same_keys", "d_rank_4_64", "e_not_among_64"):
            seen = collections.Counter((r[1], r[6]) for r in mine if category(r) == cat)
            print(cat + ":", "; ".join("%s → %s%s" % (t, c or "–", " ×%d" % n if n > 1 else "") for (t, c), n in seen.most_common(a.examples)))


if __name__ == "__main__":
    sys.exit(main())
