"""A Space gate of its own for words begun with Shift (docs/research/korrektur-sprung.md).

A word the writer capitalizes by hand in mid-sentence is a German noun or a name. When its letters are no lexicon word,
it is far more often a name or a compound the lexicon lacks than an unknown word typed in lower case is, so the gate
fitted on running lower-case words (SpaceGate, SpaceGateContext) is not calibrated for it; until now such a word was
only replaced at 0.98 of that gate. ShiftGate estimates the same thing, how sure the decoder's best word is the
intended one, but is fitted on Shift words: the natural Shift check of touch_space.py (real tap noise on capitalized
words of the even dev sentences, names included) and the Shift rows of its capitals check (planted mistakes on the odd
dev sentences: three letters off, swaps, swap plus slip, missing umlauts, clean words). Inputs are the 18 of
SpaceCorrection.touchCandidate() plus whether the lexicon writes the candidate with a capital; monotone like SpaceGate.
Two tables: ShiftGateContext for a history the neural context model has scored, ShiftGate without it.

The threshold is chosen by a rule fixed before any held-out set is read: on the 5-fold cross-validation over sentences,
the lowest step of 0.005 at which, on each of the two dev parts, the harm (correctly typed words replaced, names counted
twice, plus wrong words for mistyped ones) is not above the harm of the released gate at 0.95 on the same rows, the
lowering of the old bar the maintainer's go of 08.12.2026 covers.

fit and compare read dev only (UD German-GSD and English-EWT train, TSI writers 01-08). Only aggregate counts are written.

heldout measures committed variants once on the held-out Shift panels of touch_space.py (test20s: natural Shift words on
the even sentences, test20s-capitals: planted mistakes on the odd ones) against a baseline commit, every side with tap
positions and the neural context, and applies the acceptance rule fixed before the files were read: per panel, with R the
net additional repairs and H the additional harm (correctly typed words replaced, names and foreign words counted twice,
plus wrong words for mistyped ones), H <= R/20 and H <= 0.2 % of the panel's rows; in the capitals panel the shift groups
count and the start groups must not change. A later variant is judged on its increment over the first one, over both
panels together (R > 0 and H <= R/20).
Usage: python touch_space_shift.py fit results/korrektur-sprung/dev-shift-fit.json   (writes ShiftGate.java, ShiftGateContext.java)
       python touch_space_shift.py compare [--folds sentence] results/korrektur-sprung/dev-shift-sentence-folds.json   (no Java written)
       python touch_space_shift.py heldout results/korrektur-sprung/test20s.json --baseline <commit> --variant A=<commit> [--variant B=<commit>]
       python touch_space_shift.py rows results/korrektur-sprung/rows.json --baseline <commit> --variant A=<commit>

rows compares the baseline and one variant row by row (the output and the reason of the Space decision): on the checks without
Shift words nothing may differ; on the Shift panels (dev and test20s) it counts harm that is new and harm that went away
separately, since heldout's H is their difference. Reading test20s again here decides nothing; the verdict is heldout's.
"""
import argparse
import collections
import hashlib
import json
import subprocess

import numpy as np
from sklearn.ensemble import HistGradientBoostingClassifier

import touch_space as ts
import touch_space_fit as fit

FEATURES = ts.FEATURES + ("capital",)
MONOTONE = fit.MONOTONE + [0]
GRID = np.round(np.arange(.80, .9951, .005), 4)
REFERENCE = .95  # the released gate at this bar sets the harm budget
SRC = ts.ROOT / "app/src/ink/satz"
# One line per row: the gate inputs with the neural shares and without them, each with the candidate, its capital flag and the
# released gate's estimate on the same inputs.
CALL = """predictor.context(f[2]);float[] share=model.neuralShares(f[2]);
                StringBuilder b=new StringBuilder();
                for(int side=0;side<2;side++){
                    double[] v=new double[SpaceCorrection.FEATURES];boolean[] c=new boolean[1];
                    String w=side==0&&share==null?null:model.shiftInputs(f[1],german,false,taps,null,f[2],side==0?share:null,v,c);
                    if(side==1)b.append('|');
                    if(w==null){b.append('-');continue;}
                    b.append(w);for(double q:v)b.append(' ').append(q);
                    b.append(' ').append(c[0]?1:0).append(' ').append(side==0?SpaceGateContext.probability(v):SpaceGate.probability(v));
                }
                String out=b.toString();"""
PARITY = """predictor.context(f[2]);float[] share=model.neuralShares(f[2]);
                StringBuilder b=new StringBuilder();
                for(int side=0;side<2;side++){
                    double[] v=new double[SpaceCorrection.FEATURES];boolean[] c=new boolean[1];
                    String w=side==0&&share==null?null:model.shiftInputs(f[1],german,false,taps,null,f[2],side==0?share:null,v,c);
                    if(side==1)b.append('|');
                    b.append(w==null?"-":String.valueOf(side==0?ShiftGateContext.probability(v,c[0]):ShiftGate.probability(v,c[0])));
                }
                String out=b.toString();"""


def panel(folds="context"):
    """The two dev parts: natural Shift words (even sentences) and planted mistakes on Shift words (odd sentences).

    folds "context" (the tables in the app were chosen with it): a row's fold comes from its language and the first two
    words of its context. That was meant to keep a sentence together but does not always: the context holds the last
    twelve words and starts anew after sentence punctuation, so about half the sentences lie in more than one fold
    (review of PR #275). folds "sentence" keeps every sentence in one fold; `compare --folds sentence` shows what the
    rule reads off then (the same threshold or one step of 0.005 higher, depending on the fold draw)."""
    natural = [dict(r, part="natural") for r in ts.shifted()]
    planted = [dict(r, part="planted") for r in ts.capitals() if r["condition"].startswith("shift-")]
    rows = natural + planted
    for r in rows:
        key = r["sentence"] if folds == "sentence" else r["lang"] + " " + " ".join(r["history"].split(" ")[:2])
        r["fold"] = hashlib.sha256((ts.SALT + "shift-fold" + key).encode()).digest()[0] % 5
    return rows


def model():
    return HistGradientBoostingClassifier(max_iter=fit.TREES, learning_rate=fit.RATE, max_depth=fit.DEPTH, min_samples_leaf=50, l2_regularization=1.,
                                          monotonic_cst=MONOTONE, early_stopping=False, random_state=0)


def replay(rows, call):
    harness = ts.NEURAL_HARNESS
    ts.NEURAL_HARNESS = harness.replace("predictor.context(f[2]);\n", "")  # the call runs the model itself
    try:
        return ts.replay(rows, None, call, neural=True)
    finally:
        ts.NEURAL_HARNESS = harness


class Side:
    """The gate rows of one table: with the neural context (0) or without it (1)."""

    def __init__(self, rows, lines, side):
        cells = [line[0].split("|")[side] for line in lines]
        self.keep = [i for i, c in enumerate(cells) if c != "-"]
        parts = [cells[i].split(" ") for i in self.keep]
        self.word = [p[0] for p in parts]
        self.x = np.array([[float(v) for v in p[1:1 + len(FEATURES)]] for p in parts])
        self.released = np.array([float(p[1 + len(FEATURES)]) for p in parts])
        get = lambda key: np.array([rows[i][key] for i in self.keep])
        self.y = np.array([w == rows[i]["target"] for w, i in zip(self.word, self.keep)])
        self.clean = np.array([rows[i]["typed"].lower() == rows[i]["target"] for i in self.keep])
        self.name, self.fold, self.part, self.lang = get("name"), get("fold"), get("part"), get("lang")
        # A final s is never dropped (SpaceCorrection.correct), whatever the gate says.
        self.barred = np.array([rows[i]["typed"].lower() == w + "s" for w, i in zip(self.word, self.keep)])

    def cv(self):
        sure = np.zeros(len(self.y))
        for k in range(5):
            sure[self.fold == k] = model().fit(self.x[self.fold != k], self.y[self.fold != k]).predict_proba(self.x[self.fold == k])[:, 1]
        return sure

    def counts(self, taken, part=None):
        taken = taken & ~self.barred
        if part:
            taken = taken & (self.part == part)
        return dict(repaired=int((taken & ~self.clean & self.y).sum()), false_on_clean=int((taken & self.clean).sum()),
                    false_on_clean_names=int((taken & self.clean & self.name).sum()), wrong_word_for_mistyped=int((taken & ~self.clean & ~self.y).sum()))

    @staticmethod
    def harm(c):
        return c["false_on_clean"] + c["false_on_clean_names"] + c["wrong_word_for_mistyped"]

    def choose(self, sure):
        """The rule of the module text. Returns the threshold and the table it was read off."""
        budget = {part: self.counts(self.released >= REFERENCE, part) for part in ("natural", "planted")}
        table, chosen = {}, None
        for t in GRID[::-1]:
            row = {part: self.counts(sure >= t, part) for part in ("natural", "planted")}
            table[str(t)] = row
            if all(self.harm(row[part]) <= self.harm(budget[part]) for part in row):
                chosen = float(t)
        return chosen, budget, table


def summary(side, sure):
    chosen, budget, table = side.choose(sure)
    released = {str(t): {part: side.counts(side.released >= t, part) for part in ("natural", "planted")} for t in (.98, .97, .95, .935, .9)}
    size = {part: dict(gate_rows=int((side.part == part).sum()), clean=int(((side.part == part) & side.clean).sum()),
                       clean_names=int(((side.part == part) & side.clean & side.name).sum()),
                       mistyped=int(((side.part == part) & ~side.clean).sum()), candidate_right_on_mistyped=int(((side.part == part) & ~side.clean & side.y).sum()))
            for part in ("natural", "planted")}
    return chosen, dict(rows=size, released_gate_at=released, budget_released_at_reference=budget, threshold=chosen,
                        chosen=table[str(chosen)] if chosen else None, cross_validation=table)


def java(name, feature, threshold, leaf, baseline, head, bar, what):
    def numbers(values, suffix):
        return ",".join("Double.POSITIVE_INFINITY" if np.isinf(v) else repr(float(v)) + suffix for v in values)
    rows = lambda table, suffix: ",\n".join("        " + numbers(row, suffix) for row in table)
    return f"""package ink.satz;

/**
 * The Space gate for a word begun with Shift: how sure it is that the tap decoder's best word is the intended one, {what}.
 * Generated by app/everyday/touch_space_shift.py from the dev split only (source commit {head[:7]}); do not edit by hand.
 * {fit.TREES} complete trees of {fit.DEPTH} levels over the inputs of SpaceCorrection.touchCandidate() and the candidate's capital flag
 * (input s), fitted on Shift words, monotone in tap cost, prior, context and both margins. Refit and re-measure whenever
 * TouchDecoder costs, the lexicon or these inputs change.
 */
final class {name} {{
    /** Replace at or above this estimate. Chosen on the dev cross-validation: the lowest step whose harm is not above that of
     *  the released gate at {REFERENCE} (docs/research/korrektur-sprung.md). */
    static final double THRESHOLD={bar};
    private static final int TREES={fit.TREES},DEPTH={fit.DEPTH},SPLITS={2 ** fit.DEPTH - 1},LEAVES={2 ** fit.DEPTH},CAPITAL={len(FEATURES) - 1};
    private static final float BASELINE={float(baseline)!r}f;
    private static final String FEATURE=
{chr(10).join('        "' + "".join(chr(97 + v) for v in row) + '"+' for row in feature)[:-1]};
    private static final double[] THRESHOLDS={{
{rows(threshold, '')}}};
    private static final float[] LEAF={{
{rows(leaf, 'f')}}};

    private {name}() {{}}

    static double probability(double[] f,boolean capital) {{
        double raw=BASELINE;
        for(int t=0;t<TREES;t++){{
            int slot=0;
            for(int d=0;d<DEPTH;d++){{int at=t*SPLITS+slot,i=FEATURE.charAt(at)-'a';slot=2*slot+((i==CAPITAL?capital?1:0:f[i])>THRESHOLDS[at]?2:1);}}
            raw+=LEAF[t*LEAVES+slot-SPLITS];
        }}
        return 1/(1+Math.exp(-raw));
    }}
}}
"""


def harm(g, side):
    return (g.get(f"{side}_false_on_clean", 0) + g.get(f"{side}_false_on_clean_names", 0) + g.get(f"{side}_false_on_clean_foreign", 0)
            + g.get(f"{side}_wrong_word_for_mistyped", 0))


def heldout(args):
    """Each panel once per commit; the rule of the module text."""
    commit = lambda ref: subprocess.check_output(["git", "rev-parse", ref], cwd=ts.ROOT, text=True).strip()
    variants = [v.split("=", 1) for v in args.variant]
    report = dict(baseline=commit(args.baseline), variants={name: commit(ref) for name, ref in variants}, sides="tap positions and neural context on every side",
                  writers="list8 (TSI writers 09-16)", rule="per panel H <= R/20 and H <= 0.2 % of rows; later variants on their increment over the first, both panels together", panels={})
    totals = {name: [0, 0] for name, _ in variants}
    for split, rows in (("test20s", ts.shifted("test20s")), ("test20s-capitals", ts.capitals("test20s"))):
        before = ts.replay(rows, args.baseline, ts.TAPS, None, True)
        entry = dict(rows=len(rows), panel_sha256=ts.panel_hash(rows), variants={})
        for name, ref in variants:
            groups = ts.aggregate(rows, before, ts.replay(rows, ref, ts.TAPS, None, True))
            if split == "test20s":
                counted, size, unchanged = [groups["all"]], len(rows), True
            else:
                counted = [g for key, g in groups.items() if key.startswith("shift-") and key.endswith("-all")]
                size = sum(g["words"] for g in counted)
                unchanged = all(g.get("gained", 0) == 0 and g.get("lost", 0) == 0 and harm(g, "baseline") == harm(g, "candidate")
                                and g.get("baseline_false_on_clean", 0) == g.get("candidate_false_on_clean", 0)
                                for key, g in groups.items() if key.startswith("start-"))
            r = sum(g.get("candidate_repaired", 0) - g.get("baseline_repaired", 0) for g in counted)
            h = sum(harm(g, "candidate") - harm(g, "baseline") for g in counted)
            totals[name][0] += r
            totals[name][1] += h
            entry["variants"][name] = dict(additional_repairs=r, additional_harm=h, allowed_by_ratio=r / 20, allowed_by_share=.002 * size, counted_rows=size,
                                           start_groups_unchanged=unchanged, passed=bool(h <= r / 20 and h <= .002 * size and unchanged), groups=groups)
        report["panels"][split] = entry
    first = variants[0][0]
    report["verdict"] = {first: all(p["variants"][first]["passed"] for p in report["panels"].values())}
    for name, _ in variants[1:]:
        r, h = totals[name][0] - totals[first][0], totals[name][1] - totals[first][1]
        report["verdict"][name] = dict(additional_repairs_over_first=r, additional_harm_over_first=h, passed=bool(report["verdict"][first] and r > 0 and h <= r / 20))
    with open(args.output, "w", encoding="utf-8") as stream:
        json.dump(report, stream, indent=2)
        stream.write("\n")
    for split, entry in report["panels"].items():
        for name, v in entry["variants"].items():
            print(split, name, {k: v[k] for k in ("additional_repairs", "additional_harm", "allowed_by_ratio", "allowed_by_share", "start_groups_unchanged", "passed")})
    print("verdict", report["verdict"])


ROWS = ('SpaceCorrection.Trace tr=new SpaceCorrection.Trace();String fixed=model.correct(f[1],german,auto,Collections.emptySet(),f[2],tr,taps,false);'
        'String out=(fixed==null?"-":fixed)+"|"+tr.reason;')


def by_row(args):
    """Row-by-row differences between the baseline and one variant, see the module text."""
    commit = lambda ref: subprocess.check_output(["git", "rev-parse", ref], cwd=ts.ROOT, text=True).strip()
    name, ref = args.variant[0].split("=", 1)
    report = dict(baseline=commit(args.baseline), variant={name: commit(ref)}, sides="tap positions and neural context on both sides", unchanged={}, shift={})
    for split, make in (("dev", lambda: ts.panel("dev")), ("chat", ts.chat), ("chat-context", lambda: ts.chat(context=True)), ("swap", ts.swaps),
                        ("swap-slip", ts.swap_slips), ("umlaut", ts.umlauts)):
        rows = make()
        before, after = (ts.replay(rows, r, ROWS, None, True) for r in (args.baseline, ref))
        report["unchanged"][split] = dict(rows=len(rows), panel_sha256=ts.panel_hash(rows), typed_with_shift=sum(not r.get("auto") and r["typed"] != r["typed"].lower() for r in rows),
                                          differing_output_or_reason=sum(b[0] != a[0] for b, a in zip(before, after, strict=True)))
    for split, make in (("shift", ts.shifted), ("capitals", ts.capitals), ("test20s", lambda: ts.shifted("test20s")), ("test20s-capitals", lambda: ts.capitals("test20s"))):
        rows = make()
        before, after = (ts.replay(rows, r, ROWS, None, True) for r in (args.baseline, ref))
        c = collections.Counter()
        for row, b, a in zip(rows, before, after, strict=True):
            if row.get("auto"):  # start of a sentence: not a Shift word
                c["start_rows"] += 1
                c["start_rows_differing"] += b[0] != a[0]
                continue
            target, clean = row["target"], row["typed"].lower() == row["target"]
            fb, fa = (None if o[0].split("|")[0] == "-" else o[0].split("|")[0].lower() for o in (b, a))
            hb, ha = ((f is not None) if clean else (f is not None and f != target) for f in (fb, fa))
            weight = 2 if clean and (row["name"] or row["foreign"]) else 1
            c["shift_rows"] += 1
            if not clean:
                c["gained"] += fa == target and fb != target
                c["lost"] += fb == target and fa != target
                c["lost_to_a_wrong_word"] += fb == target and fa is not None and fa != target
            if ha and not hb:
                c["new_harm_rows"] += 1
                c["new_harm_weighted"] += weight
                c["new_correctly_typed_replaced" if clean else "new_wrong_word_for_mistyped"] += 1
            if hb and not ha:
                c["removed_harm_rows"] += 1
                c["removed_harm_weighted"] += weight
        c["net_harm_weighted"] = c["new_harm_weighted"] - c["removed_harm_weighted"]
        report["shift"][split] = dict(panel_sha256=ts.panel_hash(rows), **dict(sorted(c.items())), share_limit=round(.002 * c["shift_rows"], 2),
                                      ratio_limit=(c["gained"] - c["lost"]) / 20)
    with open(args.output, "w", encoding="utf-8") as stream:
        json.dump(report, stream, indent=2)
        stream.write("\n")
    print(json.dumps({k: v["differing_output_or_reason"] for k, v in report["unchanged"].items()}))
    for split, v in report["shift"].items():
        print(split, {k: v.get(k, 0) for k in ("gained", "lost", "new_harm_weighted", "removed_harm_weighted", "net_harm_weighted", "share_limit", "start_rows_differing")})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=["fit", "compare", "heldout", "rows"])
    parser.add_argument("output")
    parser.add_argument("--baseline")
    parser.add_argument("--variant", action="append", default=[])
    parser.add_argument("--folds", choices=["context", "sentence"], default="context", help="how the cross-validation folds are drawn, see panel(); fit uses context")
    args = parser.parse_args()
    if args.command == "heldout":
        return heldout(args)
    if args.command == "rows":
        return by_row(args)
    if args.command == "fit" and args.folds != "context":
        raise SystemExit("the tables in the app were chosen with --folds context")
    rows = panel(args.folds)
    lines = replay(rows, CALL)
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ts.ROOT, text=True).strip()
    report = dict(split="dev", parts=dict(natural="touch_space.shifted()", planted="touch_space.capitals(), shift-* rows"), panel_sha256=ts.panel_hash(rows),
                  source_commit=head, folds=args.folds, features=FEATURES, monotone=MONOTONE, reference_bar_of_released_gate=REFERENCE,
                  model=dict(trees=fit.TREES, depth=fit.DEPTH, learning_rate=fit.RATE, min_samples_leaf=50, l2=1.))
    fitted = {}
    for index, name, what in ((0, "ShiftGateContext", "for a history the neural context model has scored"),
                              (1, "ShiftGate", "without the neural context (model off, not yet run, or no word before it)")):
        side = Side(rows, lines, index)
        chosen, table = summary(side, side.cv())
        report[name] = table
        if args.command == "fit":
            if chosen is None:
                raise SystemExit(f"{name}: no threshold within the budget")
            m = model().fit(side.x, side.y)
            feature, threshold, leaf, baseline = fit.tables(m)
            table["table_max_drift"] = float(np.abs(fit.probability(side.x, feature, threshold, leaf, baseline) - m.predict_proba(side.x)[:, 1]).max())
            (SRC / f"{name}.java").write_text(java(name, feature, threshold, leaf, baseline, head, chosen, what), encoding="utf-8")
            fitted[name] = (side, fit.probability(side.x, feature, threshold, leaf, baseline))
    if args.command == "fit":  # the app's own answers for the same rows must match the tables evaluated here
        again = replay(rows, PARITY)
        for index, name in ((0, "ShiftGateContext"), (1, "ShiftGate")):
            side, expected = fitted[name]
            app = np.array([float(again[i][0].split("|")[index]) for i in side.keep])
            report[name]["java_python_max_difference"] = float(np.abs(app - expected).max())
    with open(args.output, "w", encoding="utf-8") as stream:
        json.dump(report, stream, indent=2)
        stream.write("\n")


if __name__ == "__main__":
    main()
