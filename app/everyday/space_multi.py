"""Paired replay of the Space decision for words with several typing errors, without sentence context.

Compares SpaceCorrection.correct() of a baseline commit with the working tree on identical inputs.
  dev:  UD German-GSD and English-EWT dev treebanks (thresholds were chosen here).
  test2: UD German-HDT and English-GUM test, crate-ci pairs 6000-8000 (after the PR #34 review).
  test3: UD German-LIT and English-LinES test, crate-ci pairs 8000-10000 (Issue #35).
  test4: UD German-HDT dev and English-Atis test, crate-ci pairs 10000-12000 (after the PR #36 review).
  test: UD German-PUD and English-PUD, held-out crate-ci typo pairs and the owner's five brief examples.
Clean controls are every distinct word type of 5-24 letters, lowercased, and separately the capitalized
types as typed at a sentence start (automatic capital, the least protected case). Damaged inputs use
QWERTZ/QWERTY neighbor substitutions, omissions, neighbor insertions and swaps on held-out types.
Only aggregate counts are written; no typed or target text is recorded.
Usage: python space_multi.py --split dev|test --baseline <commit> results/space-multi/<name>.json
"""
import argparse
import collections
import csv
import hashlib
import json
import random
import re
import subprocess
import sys
import tempfile
from pathlib import Path

import fuzzy_replay as base

ROOT, CACHE = base.ROOT, base.CACHE
SOURCES = {
    "dev": {"de": ("de-dev.conllu", "39c7b34178ca9f339422640ca9373c88a1b7a94b0eacc7fa8ec247587550853b"),
            "en": ("en-dev.conllu", "de507882611c54f19934f9a65d654b37f55a5c315da1794b9f13348b28b39c12")},
    # https://github.com/UniversalDependencies/UD_German-PUD/tree/r2.17 and UD_English-PUD/tree/r2.17
    "test": {"de": ("de-pud.conllu", "a530bdb50349bbd7c13706b6a759a9d73e8f514fff41fbf27149e914b0c3e723"),
             "en": ("en-pud.conllu", "d6dfadd37e944baad72cec02020c177a5b8f13f0451a16137cb1885e8813aa1f")},
    # Fresh held-out set after the review of PR #34 (test is used up):
    # https://github.com/UniversalDependencies/UD_German-HDT/tree/r2.17 (test) and UD_English-GUM/tree/r2.17 (test)
    "test2": {"de": ("de-hdt.conllu", "059ba443b6d3a857e6c95ef097a0bb2f6baaac250c0313c2aa7a500034a241ac"),
              "en": ("en-gum.conllu", "b878a09cd66bac2a714cd15bc3d5eb81bfcb6f2f35c414168b161b029d31435b")},
    # Fresh held-out set for the inflection-aware margin (Issue #35):
    # https://github.com/UniversalDependencies/UD_German-LIT/tree/r2.17 (test) and UD_English-LinES/tree/r2.17 (test)
    "test3": {"de": ("de-lit.conllu", "b28e14cb80b64b2ebfa04b478a245af14523cb71c41fd68bf8e5cf6310f42256"),
              "en": ("en-lines.conllu", "14c56b50da6d8876ce1fdaa9b19c2845dfff73ff57766ddc2f812d88612ce3a8")},
    # Fresh held-out set for the budget-only variant after the review of PR #36. HDT dev shares
    # vocabulary with HDT test (test2), which only matters for the 6000-8000 crate pairs being disjoint.
    # https://github.com/UniversalDependencies/UD_German-HDT/tree/r2.17 (dev) and UD_English-Atis/tree/r2.17 (test)
    "test4": {"de": ("de-hdt-dev.conllu", "49ab7625258e208dcd7881602d38215c68eec1b79bb99de74330a0027029b077"),
              "en": ("en-atis.conllu", "5d076b73ee57d30170f8e43434e14012f472d3af323b4f04d49a57d44c38b59a")},
}
CRATE = ("042/words.csv", "9f527a304e4ea717a4dc1b6fc5f3a4d50b8c872f17792097e28422bb595226db")
ROWS = {"de": ["qwertzuiop", "asdfghjkl", "yxcvbnm"], "en": ["qwertyuiop", "asdfghjkl", "zxcvbnm"]}
OFFSETS = [0, 50, 145]
SALT = "satz-gate-dev-2026-11-29:"

HARNESS = """package ink.satz;
import java.nio.file.*;
import java.util.*;
public class RepairReplay {
    public static void main(String[] args) throws Exception {
        try(Predictor predictor=new Predictor(new android.content.Context())){
            long built=System.nanoTime();
            SpaceCorrection model=predictor.spellModel();
            System.err.println("spell model ms "+(System.nanoTime()-built)/1e6);
            for(String row:Files.readAllLines(Path.of(args[0]))){
                String[] f=row.split("\\t");
                long start=System.nanoTime();
                String fixed=model.correct(f[1],f[0].equals("de"),f[2].equals("1"),Collections.emptySet(),"");
                long elapsed=System.nanoTime()-start;
                System.out.println((fixed==null?"-":fixed)+" "+elapsed);
            }
        }
    }
}
"""


def read(name, digest):
    path = CACHE / name
    if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
        raise ValueError(f"unexpected contents of {path}")
    return path.read_text(encoding="utf-8")


def neighbors(lang, ch):
    keys = {c: (i * 100 + OFFSETS[r], r) for r, row in enumerate(ROWS[lang]) for i, c in enumerate(row)}
    if ch not in keys:
        return [ch]
    x, y = keys[ch]
    return [o for o, (a, b) in keys.items() if o != ch and abs(b - y) <= 1
            and ((b == y and abs(a - x) == 100) or (b != y and abs(a - x) <= 100))]


def damage(word, edits, rng, lang, first):
    chars = list(word)
    low = 0 if first else 1
    for i in sorted(rng.sample(range(low, len(word)), min(edits, len(word) - low)), reverse=True):
        i = min(i, len(chars) - 1)
        near = neighbors(lang, chars[i])
        op = rng.choices(["sub", "drop", "ins", "swap"], [55, 20, 15, 10])[0]
        if op == "drop" and len(chars) > 3: chars.pop(i)
        elif op == "ins": chars.insert(i + rng.choice([0, 1]), rng.choice(near))
        elif op == "swap" and i + 1 < len(chars): chars[i], chars[i + 1] = chars[i + 1], chars[i]
        else: chars[i] = rng.choice(near)
    return "".join(chars)


def types(text):
    seen = collections.defaultdict(collections.Counter)
    for line in text.splitlines():
        c = line.split("\t")
        if len(c) < 10 or not c[0].isdigit() or "Typo=Yes" in c[5] or "CorrectForm=" in c[9]:
            continue
        if re.fullmatch(r"[a-zA-ZäöüÄÖÜß]{5,24}", c[1]):
            seen[c[1].lower()][c[1]] += 1
    return seen


def panel(split):
    rows = []
    key = lambda w: hashlib.sha256((SALT + w).encode()).digest()
    for lang, (name, digest) in SOURCES[split].items():
        seen = types(read(name, digest))
        pool = sorted(seen, key=key)
        for word in pool[:3000]:
            rows.append(("clean", lang, word, word, "0"))
            form = seen[word].most_common(1)[0][0]
            if form[0].isupper() and form[1:].islower():
                rows.append(("clean-capital", lang, form, form, "1"))
        for word in [w for w in pool if len(w) >= 7][:600]:
            rng = random.Random(SALT + "d" + word)
            edits = rng.choice([1, 2, 2, 3, 3, 4] if len(word) >= 9 else [1, 2, 2, 3])
            typed = damage(word, edits, rng, lang, rng.random() < .12)
            if typed != word:
                rows.append((f"damaged-{edits}", lang, typed, word, "0"))
    if split != "dev":
        # Human typos from the pinned crate-ci list, disjoint from the 4,000 pairs scored since 0.4.2
        # and from the LibreOffice evaluation.
        with tempfile.TemporaryDirectory() as temp:
            reference = Path(temp) / "reference.tsv"
            subprocess.run([sys.executable, ROOT / "app/everyday/spelling_reference.py", CACHE / "phone-feedback", reference], check=True)
            excluded = {line.split("\t")[1] for line in reference.read_text(encoding="utf-8").splitlines()}
        read(*CRATE)
        pairs = []
        with (CACHE / CRATE[0]).open(encoding="utf-8", newline="") as stream:
            for row in csv.reader(stream):
                if len(row) == 2 and all(re.fullmatch(r"[a-z]{3,24}", w) for w in row) and row[0] != row[1] and row[0] not in excluded:
                    pairs.append((hashlib.sha256(row[0].encode()).digest(), row[0], row[1]))
        start = {"test": 4000, "test2": 6000, "test3": 8000, "test4": 10000}[split]
        for _, typo, target in sorted(pairs)[start:start + 2000]:
            rows.append(("crate-human", "en", typo, target, "0"))
        for line in (ROOT / "docs/design/BRIEF-2026-11.md").read_text(encoding="utf-8").splitlines():
            if line.startswith("* ") and " → " in line:
                typed, target = line[2:].strip().split(" → ")
                rows.append(("owner-brief", "de", typed.lower(), target, "0"))
                rows.append(("owner-brief-capital", "de", typed, target, "1"))
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--split", choices=SOURCES, required=True)
    parser.add_argument("--baseline", required=True)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    rows = panel(args.split)
    outputs = {}
    with tempfile.TemporaryDirectory() as temp:
        for name, ref in (("baseline", args.baseline), ("candidate", None)):
            tmp = Path(temp) / name
            tmp.mkdir()
            path = tmp / "panel.tsv"
            path.write_text("".join(f"{lang}\t{typed}\t{cap}\n" for _, lang, typed, _, cap in rows), encoding="utf-8")
            outputs[name] = [line.rsplit(" ", 1) for line in base.run_panel(tmp, path, HARNESS, ref)]
    groups = collections.defaultdict(collections.Counter)
    times = collections.defaultdict(list)
    for row, before, after in zip(rows, outputs["baseline"], outputs["candidate"], strict=True):
        group, lang, typed, target, _ = row
        name = f"{group}-{lang}"
        count = groups[name]
        count["n"] += 1
        for side, (fixed, ns) in (("baseline", before), ("candidate", after)):
            times[side, name].append(int(ns))
            if fixed == "-":
                continue
            ok = fixed.lower() == target.lower()
            count[f"{side}_{'fixed' if ok and typed != target else 'changed_valid' if typed == target else 'wrong'}"] += 1
        b_ok, a_ok = before[0].lower() == target.lower(), after[0].lower() == target.lower()
        if typed != target:
            count["gained"] += a_ok and not b_ok
            count["lost"] += b_ok and not a_ok
        count["decision_changed"] += before[0] != after[0]
    result = {}
    for name in sorted(groups):
        entry = dict(sorted(groups[name].items()))
        for side in ("baseline", "candidate"):
            ts = sorted(times[side, name])
            entry[f"{side}_host_p95_ms"] = round(ts[int(.95 * (len(ts) - 1))] / 1e6, 3)
        result[name] = entry
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    dirty = bool(subprocess.check_output(["git", "status", "--porcelain", "app/src"], cwd=ROOT, text=True).strip())
    panel_text = "".join("\t".join(r) + "\n" for r in rows)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(dict(split=args.split, baseline=args.baseline, candidate_parent=head, worktree_dirty=dirty,
                                           layout="QWERTZ (de) / QWERTY (en), no sentence context, no personalization",
                                           panel_sha256=hashlib.sha256(panel_text.encode()).hexdigest(), groups=result),
                                      indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
