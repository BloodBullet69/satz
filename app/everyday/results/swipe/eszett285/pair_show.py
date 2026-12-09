"""Pairs two --show files of app/swipe/replay.py (same split, same order) swipe by swipe: top-1 and top-3 better or worse,
and how often a reading with ß stands among the first three. Prints counts only (the --show files hold words of the data
and stay outside the repository). Usage: python pair_show.py <before.tsv> <after.tsv>"""
import collections
import sys


def load(p):
    return [line.rstrip("\n").split("\t") for line in open(p, encoding="utf-8")]


def place(word, readings):
    a = [x.lower() for x in readings.split(",") if x]
    return a.index(word) if word in a else -1


before, after = load(sys.argv[1]), load(sys.argv[2])
assert len(before) == len(after) and all(x[0] == y[0] for x, y in zip(before, after))
c = collections.Counter()
for (w, rb), (_, ra) in zip(before, after):
    pb, pa = place(w, rb), place(w, ra)
    c["top1 better"] += pa == 0 and pb != 0; c["top1 worse"] += pb == 0 and pa != 0
    c["top3 better"] += 0 <= pa < 3 and not 0 <= pb < 3; c["top3 worse"] += 0 <= pb < 3 and not 0 <= pa < 3
    c["eszett in top3 before"] += any("ß" in x for x in rb.split(",")[:3]); c["eszett in top3 after"] += any("ß" in x for x in ra.split(",")[:3])
    c["eszett top1 before"] += "ß" in rb.split(",")[0]; c["eszett top1 after"] += "ß" in ra.split(",")[0]
    c["meant with eszett"] += "ß" in w
print(len(before), dict(c))
