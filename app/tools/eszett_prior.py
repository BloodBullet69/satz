"""Move the wordfreq weight of German ss spellings to their ß form in lex.pack and lang.share (Issue #279).

wordfreq folds every ß to ss (casefold), so lex.pack's prior (the wordfreq frequency summed over German and English,
app/engine2/pack.py) gives every word with ß the weight 0 and its whole weight to the ss spelling: "ausserdem" carries the
weight of "außerdem", "strasse" that of "straße". The training counts (base) have the ß forms right. lang.share
(app/tools/language_share.py) also reads the casefolded entry, so a ß form gets the English share of its ss spelling.

For every lexicon word with ß whose ss spelling is a lexicon word too (spellings that fold to the same ss word form one
group), the German part of the group's prior is split by the training counts, but only where the ß forms are at least
RATIO times as frequent there as the ss spelling (straße/strasse; not dass/daß, muss/muß, Masse/Maße, Ass/aß):

    E = prior[ss] * share[ss]            the English part stays with the ss spelling (gross, miss, pass)
    G = prior[ss] - E                    the German part
    move = G * b / (b + base[ss] + eps)  b = summed base of the ß forms, eps = the smallest positive base (one count)
    prior[ß form] = move * base[ß form] / b,  prior[ss] = prior[ss] - move
    share[ß form] = 0,  share[ss] = E / prior[ss]

The ss spelling is never removed and keeps a weight above 0 (eps), so it stays a known word, in the touch index and in the
strip for writers who use it; the prior's sum is unchanged. With "English only" the prior stays exactly the English part:
a ß form is German only (share 0), the ss spelling keeps E. Words, order, capital flags, base and n-grams stay byte for
byte the same, so lex.pack ids (lang.share, SwipeWords, WordMemory) do not move.

Run once on the lex.pack and lang.share that app/engine2/pack.py and language_share.py wrote; a lex.pack where a ß form
already has weight is refused. Nothing here reads a test set.
Usage: python eszett_prior.py [lex.pack] [lang.share] [--report out.json]   (pip install numpy)
"""
import json
import math
import struct
import sys
from collections import defaultdict
from pathlib import Path

import numpy as np

APP = Path(__file__).resolve().parents[1]
RATIO = 3.0
# Predictor.ENGLISH_MIN: below this English share the app treats a word as German only (no weight with "English only").
ENGLISH_MIN = 0.002
# Old spellings the rule below cannot see because their reform word is short or also English ("muss" has 4 letters but
# "gemußt" is not "ge"+"muss"; "stress" is mostly English): checked by hand in the review of PR #281.
OLD = {"gemußt", "gräßlich", "streßsituationen"}


def layout(data):
    """Words and the byte offsets of the base and prior arrays."""
    n = struct.unpack_from(">i", data, 0)[0]
    at, words = 4, []
    for _ in range(n):
        size = struct.unpack_from(">H", data, at)[0]
        words.append(data[at + 3:at + 3 + size].decode())
        at += 3 + size
    return words, at, at + 4 * n


def share_of(b):
    return 0.0 if b == 0 else 2 ** ((b - 255) / 16)


def share_byte(share):
    return 0 if share < 2 ** -15.9 else max(1, min(255, round(255 + 16 * math.log2(share))))


def contains(word, part):
    """Whether part stands in word as a whole start of a syllable: not right after a vowel ("heißt" does not hold "ißt")."""
    at = word.find(part)
    while at >= 0:
        if at == 0 or word[at - 1] not in "aeiouäöüy":
            return True
        at = word.find(part, at + 1)
    return False


def shift(words, base, prior, shares):
    """New prior (float64) and share bytes, and one report row per moved group."""
    prior, shares = prior.astype(np.float64), bytearray(shares)
    ids = {w: i for i, w in enumerate(words)}
    groups = defaultdict(list)
    for i, w in enumerate(words):
        if "ß" in w:
            groups[w.replace("ß", "ss")].append(i)
    eps = float(base[base > 0].min())
    # Old spellings (before 1996) of reform ss words: a German group whose ss spelling the sentences use at least RATIO times
    # as often ("muss", "Schluss", "Genuss", "Stress") marks its ß form as old, and so every ß form that contains it
    # ("gemußt", "Schlußwort", "Alkoholgenuß", "Streßsituationen"); those keep their prior 0 (the training sentences hold
    # some older text, so the ratio alone lets a few through). English words ("mass", "pass") mark nothing ("Maßnahme", "Spaß").
    old = set()
    for ss, forms in groups.items():
        s = ids.get(ss)
        if s is not None and share_of(shares[s]) < .5 and base[s] >= RATIO * sum(base[i] for i in forms) and base[s] > 0:
            old.update(words[i] for i in forms if len(words[i]) >= 4)
    rows, kept_old = [], []
    for ss, forms in sorted(groups.items()):
        s = ids.get(ss)
        if s is None:
            continue
        if any(prior[i] > 0 for i in forms):
            raise SystemExit(f"already applied: {words[forms[0]]} has a prior")
        b = float(sum(base[i] for i in forms))
        if b < RATIO * base[s] or b <= 0 or prior[s] <= 0:
            continue
        marked = [i for i in forms if words[i] in OLD or any(o != words[i] and contains(words[i], o) for o in old)]
        if marked:
            kept_old += [words[i] for i in marked]
            forms = [i for i in forms if i not in marked]
            b = float(sum(base[i] for i in forms))
            if b < RATIO * base[s] or b <= 0:
                continue
        english = prior[s] * share_of(shares[s]) if share_of(shares[s]) >= ENGLISH_MIN else 0.0
        move = (prior[s] - english) * b / (b + base[s] + eps)
        for i in forms:
            prior[i] = move * base[i] / b
            shares[i] = 0
        prior[s] -= move
        shares[s] = share_byte(english / prior[s]) if english > 0 else 0
        rows.append({"ss": ss, "forms": [words[i] for i in forms], "moved": move, "kept": prior[s]})
    shift.kept_old = kept_old
    return prior, shares, rows


def main(argv):
    report = None
    if "--report" in argv:
        k = argv.index("--report")
        report = argv[k + 1]
        argv = argv[:k] + argv[k + 2:]
    pack = Path(argv[0]) if argv else APP / "assets" / "lex.pack"
    share = Path(argv[1]) if len(argv) > 1 else APP / "assets" / "lang.share"
    data, sdata = bytearray(pack.read_bytes()), bytearray(share.read_bytes())
    words, b0, p0 = layout(data)
    n = len(words)
    if struct.unpack_from(">i", sdata, 0)[0] != n:
        raise SystemExit("lang.share does not belong to this lex.pack")
    base = np.frombuffer(bytes(data[b0:b0 + 4 * n]), ">f4").astype(np.float64)
    prior = np.frombuffer(bytes(data[p0:p0 + 4 * n]), ">f4")
    new, shares, rows = shift(words, base, prior, sdata[4:4 + n])
    data[p0:p0 + 4 * n] = new.astype(">f4").tobytes()
    sdata[4:4 + n] = shares
    pack.write_bytes(bytes(data))
    share.write_bytes(bytes(sdata))
    print("groups moved", len(rows), "old spellings kept at 0:", len(shift.kept_old), "prior sum", f"{prior.astype(np.float64).sum():.6f}", "->", f"{new.sum():.6f}")
    if report:
        Path(report).write_text(json.dumps({"ratio": RATIO, "groups": len(rows), "moved": sum(r["moved"] for r in rows),
                                            "old_spellings_kept": sorted(shift.kept_old), "rows": rows}, ensure_ascii=False, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main(sys.argv[1:])
