"""Paired counts of two replays of the same split (replay.py --show files, which hold words of the data and stay out of
the repository): per language group and session half, swipes the second reads right and the first not (gain), the
reverse (loss), the same for the first three, and how often a word of the extra list stands wrong first or among the
first three. Halves: crc32("<shard>/<session>") % 2 (A = 0, used for choosing; B = 1). Only counts are written.

Usage: python paired_show.py <emit dir> <split> <base.show> <variant.show> <extra.tsv> <out.json>
"""
import collections
import json
import sys
import zlib
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from replay import target  # noqa: E402


def main():
    emit, split, base, variant, extra, out = sys.argv[1:7]
    rows = [r for r in (l.split("\t") for l in (Path(emit) / (split + ".tsv")).read_text(encoding="utf-8").split("\n") if l) if target(r[0])]
    shows = [[l.split("\t") for l in Path(f).read_text(encoding="utf-8").split("\n") if l] for f in (base, variant)]
    assert len(rows) == len(shows[0]) == len(shows[1])
    words = {l.split("\t", 1)[0] for l in Path(extra).read_text(encoding="utf-8").split("\n") if l}
    top = lambda s: [w.lower() for w in s[1].split(",")] if len(s) > 1 and s[1] else []
    c = collections.defaultdict(collections.Counter)
    for r, b, v in zip(rows, *shows):
        t = b[0].lower(); tb, tv = top(b), top(v)
        rb, rv = tb[:1] == [t], tv[:1] == [t]
        for g in ("all", ("de" if r[2] == "de" else "other") + (" A" if zlib.crc32(f"{r[3]}/{r[4]}".encode()) % 2 == 0 else " B")):
            k = c[g]; k["n"] += 1; k["gain"] += rv and not rb; k["loss"] += rb and not rv
            k["top3_gain"] += t in tv and t not in tb; k["top3_loss"] += t in tb and t not in tv
            k["extra_wrong_first"] += bool(tv) and tv[0] in words and not rv
            k["extra_wrong_in_top3"] += any(w in words and w != t for w in tv)
    Path(out).write_text(json.dumps(dict(split=split, groups={g: dict(v) for g, v in sorted(c.items())}), indent=1) + "\n", encoding="utf-8")
    print(json.dumps(c["all"]))


if __name__ == "__main__":
    main()
