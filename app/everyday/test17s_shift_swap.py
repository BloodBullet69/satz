"""Held-out test17s for PR #259 (Shift word, one adjacent transposition, second question). Measured once, then consumed.

Sources (counted only, never in the repo; fetched 07.12.2026 from raw.githubusercontent.com):
  de: germeval2021toxic/SharedTask main "Data Sets/GermEval21_TestData.csv" (comment_text), SHA-256 below
  en: google-research-datasets/Taskmaster master TM-3-2020/data/data_02.json, user turns, SHA-256 below
Panel as dev8_shift_swap.py (same rule, same QWERTZ key centres, lang de), but words with umlauts are included too.
Fixed before the first run (07.12.2026): baseline 35046cd9 (main), candidate 5d48e3d (head of PR #259). Acceptance (07.12.):
new wrong edits <= 1 per 20 extra repairs and <= 0.2 % of the cases; every change of a clean capitalized word counts double
(it may be a name), and every wrong edit in the English group counts double.
"""
import argparse
import collections
import csv
import hashlib
import json
import os
import random
import re
from pathlib import Path

import context_bench as ctx
import touch_space as space

CACHE = Path(os.environ.get("KEYBOARD_CACHE", "work"))
FILES = {"de": ("held17/germeval21-test.csv", "3831535f1bdd95ad61929976a267fe274c15e7486aad564279ebd5de9e4df89f"),
         "en": ("held17/tm3-02.json", "25cb4788c4c857740152612397b0e687dfeade14c7dbfeed501a53290725aedf")}
WORD = re.compile("[A-ZÄÖÜ][a-zäöüß]{3,19}")
PER_GROUP = 1500


def texts(group):
    name, digest = FILES[group]
    data = (CACHE / name).read_bytes()
    if hashlib.sha256(data).hexdigest() != digest:
        raise ValueError("unexpected digest: " + name)
    if group == "de":
        return [row["comment_text"] for row in csv.DictReader(data.decode("utf-8").splitlines())]
    return [u["text"] for dialog in json.loads(data) for u in dialog["utterances"] if u["speaker"].upper() == "USER"]


def panel():
    rows = []
    geo = ctx.bench.Geometry("de")
    for group in ("de", "en"):
        seen = 0
        unique = {" ".join(s): s for s in ctx.plain(texts(group))}
        for sent in sorted(unique.values(), key=lambda s: hashlib.sha256(("test17s|" + " ".join(s)).encode()).digest()):
            for i, target in enumerate(sent):
                if not i or not WORD.fullmatch(target) or any(c not in geo.centre for c in target.lower()):
                    continue
                choices = [j for j in range(len(target)-1) if target[j].lower() != target[j+1].lower()]
                if not choices:
                    continue
                history = ctx.bench.context_of(" ".join(sent[:i]))
                j = random.Random("test17s|" + group + history + target).choice(choices)
                chars = list(target.lower())
                chars[j], chars[j+1] = chars[j+1], chars[j]
                typo = "".join(chars).capitalize()
                for typed in (target, typo):
                    rows.append(dict(group=group, lang="de", history=history, target=target, typed=typed,
                                     taps=[geo.centre[c] for c in typed.lower()]))
                seen += 1
                if seen == PER_GROUP:
                    break
            if seen == PER_GROUP:
                break
    return rows


def count(rows, outs):
    by = collections.defaultdict(collections.Counter)
    for row, (replacement, ns) in zip(rows, outs, strict=True):
        c = by[row["group"]]
        clean = row["target"] == row["typed"]
        c["controls" if clean else "typos"] += 1
        if replacement != "-" and replacement != row["typed"]:
            c["clean_replaced" if clean else "repaired" if replacement == row["target"] else "wrong_repair"] += 1
    return by


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--freeze", action="store_true")
    parser.add_argument("--sha256")
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    rows = panel()
    digest = hashlib.sha256(json.dumps(rows, ensure_ascii=False, separators=(",", ":")).encode()).hexdigest()
    if args.freeze:
        print(len(rows), digest, collections.Counter(r["group"] for r in rows))
        return
    if args.sha256 != digest or not args.out:
        parser.error("supply --out and the pre-recorded --sha256")
    report = dict(panel_sha256=digest, cases=len(rows))
    for side, ref in (("baseline", "35046cd9"), ("candidate", "5d48e3d")):
        outs = space.replay(rows, ref, space.TAPS, neural=True)
        nanos = sorted(int(ns) for _, ns in outs)
        report[side] = dict(ref=ref, counts=count(rows, outs), p95_ns=nanos[(95*len(nanos)-1)//100])
    weighted = {}
    for side in ("baseline", "candidate"):
        w = 0
        for group, c in report[side]["counts"].items():
            w += 2 * c["clean_replaced"] + (2 if group == "en" else 1) * c["wrong_repair"]
        weighted[side] = w
    gained = sum(c["repaired"] for c in report["candidate"]["counts"].values()) - sum(c["repaired"] for c in report["baseline"]["counts"].values())
    new_wrong = weighted["candidate"] - weighted["baseline"]
    report["acceptance"] = dict(extra_repairs=gained, new_wrong_weighted=new_wrong, limit_ratio=gained / 20,
                                limit_share=0.002 * len(rows),
                                passed=gained > 0 and new_wrong <= gained / 20 and new_wrong <= 0.002 * len(rows))
    args.out.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
