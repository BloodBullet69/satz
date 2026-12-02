"""Paired held-out replay of manual whole-word repair (FuzzyRepair) against a baseline commit.

Words come from the public UD test treebanks in the development cache and are disjoint from the
panel in fuzzy_replay.py. Only aggregate counts are written; no typed or target text is recorded.
Usage: python fuzzy_heldout.py --baseline <commit> results/fuzzy-heldout/<name>.json
"""
import argparse
import collections
import hashlib
import json
import os
import random
import re
import subprocess
import tempfile
from pathlib import Path

import fuzzy_replay as base

ROOT = base.ROOT
CACHE = base.CACHE
LAYOUT = ["qwertzuiop", "asdfghjkl", "yxcvbnm"]
SALT = "satz-fuzzy-heldout-2026-11-29:"
HARNESS = base.HARNESS.replace('System.out.println(rank+" "+elapsed);',
                               'System.out.println(rank+" "+elapsed+" "+String.join("|",strip));')


def words(lang, used):
    text = (CACHE / f"{lang}-test.conllu").read_text(encoding="utf-8")
    tokens = {line.split("\t")[1].lower() for line in text.splitlines()
              if re.match(r"^\d+\t", line) and re.fullmatch(r"[a-zA-Z]{5,18}", line.split("\t")[1])}
    key = lambda w: hashlib.sha256((SALT + w).encode()).digest()
    return [w for w in sorted(tokens - used, key=key)]


def damage(word, edits, rng):
    chars = list(word)
    for index in sorted(rng.sample(range(1, len(word)), edits), reverse=True):
        index = min(index, len(chars) - 1)
        letter = chars[index]
        row = next(row for row in LAYOUT if letter in row)
        col = row.index(letter)
        neighbor = rng.choice([row[j] for j in (col - 1, col + 1) if 0 <= j < len(row)])
        op = rng.choice(["drop", "insert", "neighbor"])
        if op == "drop": chars.pop(index)
        elif op == "insert": chars.insert(index, neighbor)
        else: chars[index] = neighbor
    return "".join(chars)


def panel():
    rows = []
    for lang in ("de", "en"):
        used = {target for _, l, _, target in base.simulated_panel(lang) if l == lang}
        pool = words(lang, used)
        long_words = [w for w in pool if len(w) >= 7]
        for word in long_words[:250]:
            rows.append((f"three-{lang}", lang, damage(word, 3, random.Random(SALT + word)), word))
        for word in long_words[250:500]:
            rng = random.Random(SALT + "two" + word)
            rows.append((f"one-two-{lang}", lang, damage(word, rng.choice([1, 2]), rng), word))
        seven = [w for w in pool if len(w) == 7]
        for word in seven[:150]:
            rows.append((f"seven-three-{lang}", lang, damage(word, 3, random.Random(SALT + "seven" + word)), word))
        for word in pool[500:900]:
            rows.append((f"clean-{lang}", lang, word, word))
    return rows


def run(tmp, rows, ref):
    sub = tmp / ("baseline" if ref else "candidate")
    sub.mkdir()
    path = sub / "panel.tsv"
    path.write_text("".join(f"{lang}\t{typed}\t{target}\n" for _, lang, typed, target in rows), encoding="utf-8")
    lines = base.run_panel(sub, path, HARNESS, ref)
    out = []
    for line in lines:
        rank, ns, *strip = line.split(" ", 2)
        out.append((int(rank), int(ns), strip[0] if strip else ""))
    return out


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", required=True)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    rows = panel()
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        before = run(tmp, rows, args.baseline)
        after = run(tmp, rows, None)
    groups = collections.defaultdict(lambda: collections.Counter())
    times = collections.defaultdict(lambda: ([], []))
    for (group, _, _, _), (rb, tb, sb), (ra, ta, sa) in zip(rows, before, after, strict=True):
        g = groups[group]
        g["n"] += 1
        g["baseline_top1"] += rb == 1; g["candidate_top1"] += ra == 1
        g["baseline_top3"] += rb > 0; g["candidate_top3"] += ra > 0
        g["gained"] += rb == 0 and ra > 0; g["lost"] += rb > 0 and ra == 0
        g["strip_changed"] += sb != sa
        times[group][0].append(tb); times[group][1].append(ta)
    p95 = lambda values: round(sorted(values)[int(.95 * (len(values) - 1))] / 1e6, 3)
    results = {name: dict(counts, baseline_host_p95_ms=p95(times[name][0]), candidate_host_p95_ms=p95(times[name][1]))
               for name, counts in sorted(groups.items())}
    digest = hashlib.sha256("".join(f"{r[1]}\t{r[2]}\t{r[3]}\n" for r in rows).encode()).hexdigest()
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(dict(layout="QWERTZ neighbor edits", baseline=args.baseline, candidate_parent=head,
                                           worktree_dirty=bool(subprocess.check_output(["git", "status", "--porcelain", "app/src"], cwd=ROOT)),
                                           panel_sha256=digest, groups=results), indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
