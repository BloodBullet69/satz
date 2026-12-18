"""Paired replay of a frozen Satz-Tippspuren set (tipp_zwilling.py) against a named baseline commit.

Both sides decide every typed word of every sentence at Space with the tap positions, exactly as touch_space.py does
(SpaceCorrection.correct(..., taps) of the named commit and of the working tree, the true previous words of the
sentence as context). On top of the word counts of touch_space.py this reports:
  * per typist type and language: false replacements per 1,000 correctly typed words, for names (PROPN) and the
    other words apart, each with a descriptive 95 % upper bound (Wilson over words; the words are not independent,
    so it is no guarantee and no release threshold), repairs, wrong words for mistyped ones, host p95 of the Space decision;
  * per mistake kind (omit, double, swap, slip, edge; words hit by one kind only, and "several"): repair rates;
  * per sentence: sentences that are entirely right after Space, sentences with at least one false replacement,
    and sentences with mistakes that are fully repaired;
  * changes of case only (English i -> I) apart: the panel compares in lower case, so they are neither false nor repairs;
  * words where the two sides decide differently (0 when the baseline equals the working tree: a determinism check).
Only aggregate counts are written; no typed or target text is recorded.

The context is the true previous words, not what each side left on screen; a sentence-level decoder (Satz-Check, A1)
that reads its own corrections is a later extension.

Usage: python zwilling_replay.py --set zw-dev --baseline <commit> [--letters-baseline] [--neural] [--typists a,b]
       [--sentences N] results/zwilling/<name>.json
"""
import argparse
import collections
import json
import math
import subprocess
from pathlib import Path

import fuzzy_replay as base
import touch_bench as bench
import touch_space as ts
import tipp_zwilling as zw

ROOT = base.ROOT


def wilson_upper(k, n, z=1.959964):
    """Upper end of the 95 % Wilson score interval for k events in n trials (two-sided)."""
    if n == 0:
        return None
    p = k / n
    return (p + z * z / (2 * n) + z * math.sqrt(p * (1 - p) / n + z * z / (4 * n * n))) / (1 + z * z / n)


def rows_of(sentences):
    rows = []
    for index, s in enumerate(sentences):  # the index keeps repeated sentences of a source apart
        width = len(bench.Geometry(s["lang"]).rows[0])
        history = []
        for w in s["words"]:
            if not w.get("skip"):
                taps = [t if isinstance(t, str) else (t[0] * width, t[1]) for t in w["taps"]]
                rows.append(dict(lang=s["lang"], condition=s["typist"], sentence=index, target=w["target"].lower(), shift=bool(w.get("shift")),
                                 typed=w["typed"], taps=taps, kinds=w["kinds"], name=w["name"], foreign=w["foreign"], auto=bool(w.get("auto")),
                                 history=bench.context_of(" ".join(history))))
            history.append(w["target"])
    return rows


def extra(rows, before, after):
    """Kinds, sentences and disagreements; the word groups come from touch_space.aggregate."""
    kinds = collections.defaultdict(collections.Counter)
    sentences = collections.defaultdict(lambda: collections.defaultdict(collections.Counter))
    differ = collections.Counter()
    for row, b, a in zip(rows, before, after, strict=True):
        typed = row["typed"].lower()   # a Shift word is typed with its capital, the target is compared in lower case (#592)
        clean = typed == row["target"]
        key = f"{row['condition']}-{row['lang']}"
        outs = {side: (None if o[0] == "-" or o[0].lower() == typed else o[0].lower()) for side, o in (("baseline", b), ("candidate", a))}
        differ[key] += outs["baseline"] != outs["candidate"]
        differ["all"] += outs["baseline"] != outs["candidate"]
        if not clean:
            kind = row["kinds"][0] if len(row["kinds"]) == 1 else "several" if row["kinds"] else "none"
            for k in (f"{key}-{kind}", f"all-{kind}"):
                g = kinds[k]
                g["mistyped"] += 1
                for side, fixed in outs.items():
                    g[f"{side}_repaired"] += fixed == row["target"]
                    g[f"{side}_wrong_word"] += fixed is not None and fixed != row["target"]
        for side, fixed in outs.items():
            s = sentences[(key, side)][row["sentence"]]
            s["words"] += 1
            s["mistyped"] += not clean
            s["right"] += (fixed or typed) == row["target"]
            s["false"] += clean and fixed is not None
    out = {}
    for (key, side), per in sentences.items():
        for k in (key, "all"):
            g = out.setdefault(k, collections.Counter())
            if side == "baseline":
                g["sentences"] += len(per)
                g["sentences_with_mistakes"] += sum(s["mistyped"] > 0 for s in per.values())
            g[f"{side}_sentences_all_right"] += sum(s["right"] == s["words"] for s in per.values())
            g[f"{side}_sentences_with_false_replacement"] += sum(s["false"] > 0 for s in per.values())
            g[f"{side}_sentences_with_mistakes_fully_repaired"] += sum(s["mistyped"] > 0 and s["right"] == s["words"] for s in per.values())
    kinds_out = {}
    for k, g in sorted(kinds.items()):
        g = dict(g)
        for side in ("baseline", "candidate"):
            g[f"{side}_repair_share"] = round(g[f"{side}_repaired"] / g["mistyped"], 4)
        kinds_out[k] = dict(sorted(g.items()))
    return kinds_out, {k: dict(sorted(v.items())) for k, v in sorted(out.items())}, dict(sorted(differ.items()))


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--set", required=True, help="name of a frozen set (app/everyday/zwilling-sets/<name>.json)")
    parser.add_argument("--baseline", required=True)
    parser.add_argument("--letters-baseline", action="store_true", help="replay the baseline on the letters only (the rules before tap positions)")
    parser.add_argument("--neural", action="store_true", help="neural context model before each word, on both sides")
    parser.add_argument("--typists", help="only these typist types (comma separated)")
    parser.add_argument("--sentences", type=int, help="only the first N sentences per language and typist (quick runs; a partial set is reported as such)")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    manifest, sentences = zw.load(args.set)
    if args.typists:
        sentences = [s for s in sentences if s["typist"] in args.typists.split(",")]
    if args.sentences:
        seen = collections.Counter()
        kept = []
        for s in sentences:
            seen[s["lang"], s["typist"]] += 1
            if seen[s["lang"], s["typist"]] <= args.sentences:
                kept.append(s)
        sentences = kept
    rows = rows_of(sentences)
    before = ts.replay(rows, args.baseline, ts.LETTERS if args.letters_baseline else ts.TAPS, None, args.neural)
    after = ts.replay(rows, None, ts.TAPS, None, args.neural)
    # The panel is typed in lower case and compares in lower case, so a change of case only (English i -> I, the released
    # rule) is neither a false replacement nor a repair: it is counted apart and left out of the word counts.
    case_only = collections.Counter()
    for side, outs in (("baseline", before), ("candidate", after)):
        for row, out in zip(rows, outs, strict=True):
            if out[0] != "-" and out[0].lower() == row["typed"].lower():
                case_only[f"{side}-{row['condition']}-{row['lang']}"] += 1
                case_only[f"{side}-all"] += 1
                out[0] = "-"
    groups = ts.aggregate(rows, before, after)
    # Names (PROPN) separately: a good total must not hide the group the false-replacement rule protects most.
    # The Wilson bound treats words as independent; they are not (four typists per sentence, words of one sentence,
    # eight writers), so it is a descriptive word-level figure, never a release threshold (B1 needs its own method).
    for g in groups.values():
        g["clean_other"] = g.get("clean", 0) - g.get("clean_names", 0)
        for side in ("baseline", "candidate"):
            g[f"{side}_false_on_clean_other"] = g.get(f"{side}_false_on_clean", 0) - g.get(f"{side}_false_on_clean_names", 0)
            for part, k, n in (("", f"{side}_false_on_clean", "clean"), ("_names", f"{side}_false_on_clean_names", "clean_names"),
                               ("_other", f"{side}_false_on_clean_other", "clean_other")):
                if part:
                    g[f"{side}_false_per_1000_clean{part}"] = round(1000 * g.get(k, 0) / g[n], 2) if g.get(n) else None
                upper = wilson_upper(g.get(k, 0), g.get(n, 0))
                g[f"{side}_false_per_1000_clean{part}_upper95_descriptive"] = None if upper is None else round(1000 * upper, 2)
    kinds, per_sentence, differ = extra(rows, before, after)
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    dirty = bool(subprocess.check_output(["git", "status", "--porcelain", "app/src"], cwd=ROOT, text=True).strip())
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(dict(
        set=args.set, set_sha256=manifest["set_sha256"], source=manifest["source"], partial=bool(args.typists or args.sentences),
        typists=sorted({s["typist"] for s in sentences}), sentences=len(sentences),
        baseline=args.baseline, baseline_side="letters" if args.letters_baseline else "taps", candidate_parent=head, worktree_dirty=dirty,
        context="true previous words of the sentence" + (", neural context model on both sides" if args.neural else ", n-gram share only (no neural scorer)"),
        panel_sha256=ts.panel_hash(rows), words=groups, kinds=kinds, sentences_by_group=per_sentence, decided_differently=differ,
        case_only_changes=dict(sorted(case_only.items()))),
        indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
