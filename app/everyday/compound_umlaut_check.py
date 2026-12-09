"""One-way comparison of the frozen noun-pair prototype. Use --freeze before evaluation.
Requires HDT r2.17 test under KEYBOARD_CACHE. The result contains only counts and hashes.
"""
import argparse
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import Path
import re
import subprocess

import dev8_compound_umlaut as study

SOURCE = "059ba443b6d3a857e6c95ef097a0bb2f6baaac250c0313c2aa7a500034a241ac"
PROTOTYPE = "a1c5383"
CAP = 1500


def digest(data):
    return hashlib.sha256(data).hexdigest()


def make_rows(words):
    # Exclude every target or spelling used to choose the hypothesis on dev8.
    dev = {row[k].lower() for row in study.panel() for k in ("target", "typed")}
    data = (study.ctx.CACHE / "de_hdt-ud-test.conllu").read_bytes()
    if digest(data) != SOURCE:
        raise ValueError("unexpected HDT file")
    buckets = defaultdict(dict)
    geo = study.ctx.bench.Geometry("de")
    for sentence in data.decode().split("\n\n"):
        history = []
        for line in sentence.splitlines():
            fields = line.split("\t")
            if len(fields) != 10 or not fields[0].isdigit():
                continue
            target, tag = fields[1], fields[3]
            context = study.ctx.bench.context_of(" ".join(history))
            history.append(target)
            if not context or tag not in {"NOUN", "PROPN"} or not re.fullmatch("[A-ZÄÖÜ][a-zäöüß]{7,23}", target):
                continue
            folded = target.translate(study.FOLD)
            if target.lower() in words or target.lower() in dev or folded.lower() in dev:
                continue
            for kind, typed in (("clean", target), ("umlaut", folded)):
                if kind == "umlaut" and target == typed:
                    continue
                group = tag+"/"+kind
                # One context per distinct target in each group, first corpus occurrence.
                if target not in buckets[group]:
                    buckets[group][target] = dict(group=group, target=target, typed=typed, history=context,
                                                  lang="de", taps=[geo.centre.get(c, c) for c in typed.lower()])
    rows = []
    for group, bucket in sorted(buckets.items()):
        ordered = sorted(bucket, key=lambda word: digest(("satz-compound-check-v1|"+word).encode()))
        rows.extend(bucket[word] for word in ordered[:CAP])
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--freeze", action="store_true")
    parser.add_argument("--sha256")
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    file = "app/everyday/dev8_compound_umlaut.py"
    if (study.space.ROOT/file).read_bytes() != subprocess.check_output(
        ["git", "show", f"{PROTOTYPE}:{file}"], cwd=study.space.ROOT
    ):
        raise ValueError("prototype differs from its frozen version")
    words, nouns = study.lexicon()
    rows = make_rows(words)
    fingerprint = digest(json.dumps(rows, ensure_ascii=False, separators=(",", ":")).encode())
    if args.freeze:
        print(fingerprint, dict(Counter(row["group"] for row in rows)))
        return
    if fingerprint != args.sha256 or not args.out:
        parser.error("supply the pre-recorded hash and output path")
    folded = defaultdict(list)
    for word in words:
        plain = word.translate(study.FOLD)
        if plain != word:
            folded[plain].append(word)
    totals = defaultdict(Counter)
    outputs = study.space.replay(rows, study.BASE, study.space.TAPS, neural=True)
    for row, (original, _) in zip(rows, outputs, strict=True):
        candidate = original
        if original == "-":
            candidate = study.proposal(row["typed"], words, nouns, folded, True, True) or "-"
        counts = totals[row["group"]]
        counts["cases"] += 1
        for label, proposal in (("baseline", original), ("candidate", candidate)):
            actual = row["typed"] if proposal == "-" else proposal
            counts[label+"_exact"] += actual == row["target"]
            counts[label+"_wrong_change"] += actual not in (row["typed"], row["target"])
    args.out.write_text(json.dumps(dict(baseline=study.BASE, prototype=PROTOTYPE,
                                        source_sha256=SOURCE, panel_sha256=fingerprint, counts=totals), indent=2)+"\n")


if __name__ == "__main__":
    main()
