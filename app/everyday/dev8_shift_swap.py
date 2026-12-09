"""Development-only paired probe of one adjacent transposition on dev8, with clean controls.
Use --freeze before running a candidate. Nothing from gbv1/gbv2 is used here.
"""
import argparse
import collections
import hashlib
import json
import random
import re
from pathlib import Path

import context_bench as ctx
import touch_space as space


def panel():
    rows = []
    for group in ("de", "en", "chat"):
        seen = 0
        geo = ctx.bench.Geometry("de")
        for sent in ctx.sentences("dev8", group):
            for i, target in enumerate(sent):
                if not i or not re.fullmatch("[A-Z][a-z]{3,19}", target):
                    continue
                choices = [j for j in range(len(target)-1) if target[j].lower() != target[j+1].lower()]
                if not choices:
                    continue
                history = ctx.bench.context_of(" ".join(sent[:i]))
                j = random.Random("dev8-shift-swap|" + group + history + target).choice(choices)
                chars = list(target.lower())
                chars[j], chars[j+1] = chars[j+1], chars[j]
                typo = "".join(chars).capitalize()
                for typed in (target, typo):
                    taps = [geo.centre[c] for c in typed.lower()]
                    rows.append(dict(group=group, lang="de", history=history, target=target, typed=typed, taps=taps))
                seen += 1
                if seen == 1500:
                    break
            if seen == 1500:
                break
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--freeze", action="store_true")
    parser.add_argument("--ref")
    parser.add_argument("--sha256")
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    rows = panel()
    digest = hashlib.sha256(json.dumps(rows, ensure_ascii=False, separators=(",", ":")).encode()).hexdigest()
    if args.freeze:
        print(len(rows), digest)
        return
    if not args.ref or not args.out or args.sha256 != digest:
        parser.error("supply --ref, --out and the pre-recorded --sha256")
    outs = space.replay(rows, args.ref, space.TAPS, neural=True)
    by = collections.defaultdict(collections.Counter)
    nanos = []
    for row, (replacement, ns) in zip(rows, outs, strict=True):
        c = by[row["group"]]
        clean = row["target"] == row["typed"]
        c["controls" if clean else "typos"] += 1
        if replacement != "-" and replacement != row["typed"]:
            c["clean_replaced" if clean else "repaired" if replacement == row["target"] else "wrong_repair"] += 1
        nanos.append(int(ns))
    report = dict(ref=args.ref, sha256=digest, counts=by, p95_ns=sorted(nanos)[(95*len(nanos)-1)//100])
    args.out.write_text(json.dumps(report, indent=2)+"\n", encoding="utf-8")


if __name__ == "__main__":
    main()
