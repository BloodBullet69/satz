"""Top-3 agreement of two context models ("familiarity"): do both show the same three suggestions on the same panel?

Plan section 7.1 (C1 milestone 1). Replays the context_bench panel twice, once per side (a commit and/or a model directory
with context.onnx and lex.pack), and compares the strip after the same input. Reported per condition and group, for the strip
before the first letter and after k taps: same set of three, same order, same first slot, mean overlap (shared words / 3).
Strips where both sides show nothing are left out. A probe against itself must give 100 % everywhere (--self-check).
Only aggregate counts are written; no typed or target text is recorded.
Usage: python top3_overlap.py --split dev8|test27c [--a-ref <commit>] [--a-assets <dir>] [--b-ref <commit>] [--b-assets <dir>]
                             [--b-no-neural] [--words N] [--groups g1,g2] [--self-check] out.json
       no ref: the working tree; no assets: app/assets.
"""
import argparse
import collections
import hashlib
import json
import subprocess
from pathlib import Path

import context_bench as cb

BUCKETS = ("start", "after_1", "after_2", "after_3", "after_4_plus", "all")


def bucket(k, history):
    if k == 0:
        return "start" if history else None  # SatzIME shows nothing before the first letter of a sentence
    return f"after_{k}" if k < 4 else "after_4_plus"


def compare(rows, a, b):
    g = collections.defaultdict(collections.Counter)
    for row, x, y in zip(rows, a, b, strict=True):
        key = f"{row['condition']}-{row['group']}"
        for k, (sa, sb) in enumerate(zip(x[1:-1], y[1:-1])):
            la, lb = (sa.split("|")[:3] if sa else []), (sb.split("|")[:3] if sb else [])
            if not la and not lb:
                continue
            for name in (bucket(k, row["history"]), "all"):
                if name is None:
                    continue
                c = g[key, name]
                c["strips"] += 1
                c["same_set"] += set(la) == set(lb)
                c["same_order"] += la == lb
                c["same_first"] += bool(la) and bool(lb) and la[0] == lb[0]
                c["shared_words"] += len(set(la) & set(lb))
                c["slots"] += max(len(la), len(lb), 1)
    out = {}
    for (key, name), c in sorted(g.items()):
        n = c["strips"]
        out.setdefault(key, {})[name] = dict(strips=n, same_set=c["same_set"], same_order=c["same_order"], same_first=c["same_first"],
                                             same_set_pct=round(100 * c["same_set"] / n, 2), same_order_pct=round(100 * c["same_order"] / n, 2),
                                             same_first_pct=round(100 * c["same_first"] / n, 2),
                                             mean_overlap_pct=round(100 * c["shared_words"] / c["slots"], 2))
    return out


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--split", choices=cb.SOURCES, required=True)
    p.add_argument("--a-ref"); p.add_argument("--a-assets"); p.add_argument("--b-ref"); p.add_argument("--b-assets")
    p.add_argument("--b-no-neural", action="store_true", help="side b without the neural model (negative control: must fall below 100 %%)")
    p.add_argument("--words", type=int, default=cb.WORDS_PER_GROUP)
    p.add_argument("--groups")
    p.add_argument("--self-check", action="store_true", help="side b = side a, every value must be 100")
    p.add_argument("output", type=Path)
    args = p.parse_args()
    if args.split != "dev8" and args.words != cb.WORDS_PER_GROUP:
        raise SystemExit("the held-out split is measured whole")
    if args.self_check:
        args.b_ref, args.b_assets = args.a_ref, args.a_assets
    rows = cb.panel(args.split, cb.bench.offsets(cb.WRITERS[args.split]), args.words, args.groups.split(",") if args.groups else None)
    a = cb.replay(rows, args.a_ref, True, args.a_assets)
    b = cb.replay(rows, args.b_ref, not args.b_no_neural, args.b_assets)
    groups = compare(rows, a, b)
    if args.self_check:
        bad = [(k, n) for k, v in groups.items() for n, m in v.items() if m["same_order"] != m["strips"]]
        if bad:
            raise SystemExit(f"self-check failed (not 100 %): {bad[:5]}")
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=cb.ROOT, text=True).strip()
    panel_text = "".join(f"{r['group']}\t{r['condition']}\t{r['typed']}\t{r['target']}\t{r['history']}\n" for r in rows)
    result = dict(split=args.split, head=head, a=dict(ref=args.a_ref, assets=args.a_assets), b=dict(ref=args.b_ref, assets=args.b_assets),
                  self_check=args.self_check, b_no_neural=args.b_no_neural, writers=cb.WRITERS[args.split], words_per_group=args.words, groups=args.groups or "all",
                  panel_sha256=hashlib.sha256(panel_text.encode()).hexdigest(), agreement=groups)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
