"""The second question of the Space decision: were the typed letters meant as they stand? (docs/research/starke-vertipper.md)

SpaceGate and SpaceGateContext estimate how sure it is that the tap decoder's best word is the intended one, and Space
replaces at 0.93 to 0.98. One bar on that estimate treats two different mistakes alike: replacing a word that was typed
as meant, and putting a wrong word where the typed letters were a slip anyway. The first destroys correct text, the
second leaves a mistake where one was. Gboard separates the two by comparing its best word with the typed letters
(Ouyang et al. 2017: it corrects when the best word beats the literal by a margin, with a character model for a literal
outside the lexicon), and repairs far more heavy slips for it.

This script fits the missing estimate over the same 18 inputs of SpaceCorrection.touchCandidate(): the chance that the
typed letters are exactly what the writer meant ("clean"). It is monotone where the direction is plain: taps closer to
the typed letters' keys and a candidate that fits taps, lexicon or context worse never make "meant as typed" less
likely. The decision becomes

    replace when today's rule does, or when   sure - FALSE_COST * clean - WRONG_COST * max(0, 1 - sure - clean) >= 0

in units of one repair: FALSE_COST is what a replaced word that was meant as typed costs, WRONG_COST what a wrong word
for a slip costs (1 - sure - clean is the chance that the letters are a slip and the candidate is not the word). Today's
rule stays, so every replacement of today stays.

The new rule applies only where the typed letters are no word of the lexicon and have at least four letters (the group
that has THRESHOLD today), and never to a word begun with Shift. A first version applied it to known words too and was
dropped on the dev check "chat": correctly tapped rare short words (msn, yo, amd, sus) were replaced by their frequent
neighbours two to six times as often as today (results/touch-space/clean/first-run-known-words/). A typed word the lexicon
knows stays under STRICT and CAPITALIZED as before. Unknown letters of up to three stay under STRICT as well: the
dev panel holds 20 such words typed as meant, too few to judge. The estimate is fitted on the rows the rule applies to.

Two sides, as in the app: "context" for a word with history when the neural context model has run on it
(SpaceGateContext, rows with at least one word of history, inputs with the mixed context) and "plain" otherwise
(SpaceGate, all rows, n-gram share only). Everything is dev (UD German-GSD train, English-EWT train, TSI writers 01-08);
both estimates are cross-validated over blocks of sentences as in touch_space_fit.py. The pairs of costs offered to the
maintainer (STEPS) were fixed on this table and on the dev checks before test14s was read. Only aggregate counts are written.

Usage: python touch_space_clean.py results/touch-space/clean/dev-fit.json   (writes SpaceGateClean.java and SpaceGateCleanContext.java)
"""
import argparse
import json
import subprocess
from pathlib import Path

import numpy as np

import touch_space as ts
import touch_space_fit as fit
import touch_space_neural as tn

# In units of one repair. STEPS were fixed on the dev cross-validation below; "bold" is the step in use since 0.8.3.
FALSE_COST, WRONG_COST = 30, 1
STEPS = {"careful": (100, 4), "middle": (50, 2), "bold": (30, 1)}
GRID = ((200, 4), (100, 4), (100, 2), (50, 4), (50, 2), (30, 2), (30, 1), (20, 1), (10, 1))
ONE_SCORE = ((.9, .95), (.85, .93), (.8, .9), (.7, .85), (.6, .8), (.5, .7))  # THRESHOLD, STRICT of a single lowered bar, for comparison
#            spatial missing extra swap edits prior context margin known literal_margin literal_context wordlike compound length tail head first literal_spatial
MONOTONE = [1, 0, 0, 0, 0, 1, 1, 0, 0, -1, -1, 0, 0, 0, 0, 0, 0, -1]
BARS = {"plain": (fit.THRESHOLD, fit.STRICT, fit.CAPITALIZED), "context": (.935, .97, .98)}  # as in SpaceGate.java and SpaceGateContext.java
CLASSES = {"plain": "SpaceGateClean", "context": "SpaceGateCleanContext"}
PARITY = """predictor.context(f[2]);float[] share=model.neuralShares(f[2]);
                double[] v=new double[SpaceCorrection.FEATURES],u=new double[SpaceCorrection.FEATURES];
                String w=model.gateInputs(f[1],german,false,taps,null,f[2],null,v),x=model.gateInputs(f[1],german,false,taps,null,f[2],share,u);
                String out=(w==null?"-":""+SpaceGateClean.probability(v))+"|"+(x==null?"-":""+SpaceGateCleanContext.probability(u));"""


def inputs(rows):
    """Per row the gate's word and inputs of both sides, as touch_space_neural.inputs(), but "plain" for every row."""
    harness = ts.HARNESS
    ts.HARNESS = tn.HARNESS
    try:
        lines = ts.replay(rows, None, tn.CALL)
    finally:
        ts.HARNESS = harness
    letters = ts.replay(rows, None, ts.LETTERS)
    out = []
    for row, (line, _), (rule, _) in zip(rows, lines, letters, strict=True):
        a, b, capital = line.split("|")
        out.append(dict(plain=None if a == "-" else a.split(" "), context=None if b == "-" or row["history"] == "" else b.split(" "),
                        capital=capital == "1", rule=rule.lower()))
    return out


def estimates(side):
    """Cross-validated: how sure the candidate is (today's kind of gate) and, for the rows the new rule applies to
    (typed letters outside the lexicon, from four letters), how likely the letters were meant as typed; 1 elsewhere."""
    sure, clean, open_ = side.cv(side.x, fit.MONOTONE), np.ones(len(side.y)), ~side.strict
    for k in range(5):
        train, test = open_ & (side.fold != k), open_ & (side.fold == k)
        clean[test] = tn.model(MONOTONE).fit(side.x[train], side.clean[train]).predict_proba(side.x[test])[:, 1]
    return sure, clean


def pays(sure, clean, false_cost, wrong_cost):
    return sure - false_cost * clean - wrong_cost * np.maximum(0, 1 - sure - clean) >= 0


def table(rows, side, name, sure, clean):
    """The decision at every pair of costs next to a single lowered bar, with what the new rule adds per kind of typed word."""
    today = side.taken(sure, *BARS[name])
    mistyped = sum(r["typed"] != r["target"] and (name == "plain" or r["history"] != "") for r in rows)
    open_, length = ~side.strict, side.x[:, ts.FEATURES.index("length")]
    names = np.array([rows[i]["name"] for i in side.keep])
    edits = side.x[:, ts.FEATURES.index("edits")]
    kinds = {"candidate_1_edit": edits == 1, "candidate_2_edits": edits == 2, "candidate_3_or_more_edits": edits >= 3,
             "typed_4_to_5_letters": length <= 5, "typed_6_to_8_letters": (length >= 6) & (length <= 8), "typed_from_9_letters": length >= 9}

    def counts(taken):
        c = side.counts(taken)
        return dict(c, repaired_share=round(c["repaired"] / mistyped, 4), false_on_clean_names=int((taken & side.clean & names).sum()))
    out = dict(mistyped=mistyped, clean=int(side.clean.sum()), gate_rows=len(side.keep), candidate_right_on_mistyped=int((side.y & ~side.clean).sum()),
               unknown_from_4_letters=dict(mistyped=int((open_ & ~side.clean).sum()), clean=int((open_ & side.clean).sum()), clean_names=int((open_ & side.clean & names).sum()),
                                           candidate_right_on_mistyped=int((open_ & side.y & ~side.clean).sum()), today=side.counts(today & open_)),
               today=counts(today), one_score={}, two_questions={})
    for threshold, strict in ONE_SCORE:
        out["one_score"][f"{threshold}/{strict}"] = counts(side.taken(sure, threshold, strict, max(strict, BARS[name][2])))
    for false_cost, wrong_cost in GRID:
        new = pays(sure, clean, false_cost, wrong_cost) & open_ & ~today
        out["two_questions"][f"{false_cost}/{wrong_cost}"] = dict(counts(today | new), added={k: side.counts(new & g) for k, g in kinds.items()})
    return out


def java(name, feature, threshold, leaf, baseline, head, costs):
    def numbers(values, suffix):
        return ",".join("Double.POSITIVE_INFINITY" if np.isinf(v) else repr(float(v)) + suffix for v in values)
    rows = lambda values, suffix: ",\n".join("        " + numbers(row, suffix) for row in values)
    side = ("typed letters outside the lexicon whose history the neural context model has scored (the inputs of SpaceGateContext)" if name == "context"
            else "typed letters outside the lexicon without the neural context (the inputs of SpaceGate)")
    decision = "" if not costs else f"""    /** In units of one repair: what a replaced word that was meant as typed costs, and a wrong word for a slip. */
    static final double FALSE_COST={costs[0]},WRONG_COST={costs[1]};
"""
    rule = "" if not costs else """
    /** Whether replacing pays for a candidate the gate rates {@code sure} when the typed letters are {@code clean} likely meant. */
    static boolean pays(double sure,double clean) {
        return sure-FALSE_COST*clean-WRONG_COST*Math.max(0,1-sure-clean)>=0;
    }
"""
    return f"""package ink.satz;

/**
 * The second question of the Space decision: how likely the typed letters are exactly what the writer meant, for
 * {side}.
 * Generated by app/everyday/touch_space_clean.py from the dev split only (source commit {head[:7]}); do not edit by hand.
 * {fit.TREES} complete trees of {fit.DEPTH} levels over the inputs of SpaceCorrection.touchCandidate(), fitted on typed letters of four or more
 * that are no word of the lexicon, monotone in the tap cost of the typed letters and of the candidate and in prior and
 * context of the candidate. Refit together with SpaceGate whenever TouchDecoder costs, the lexicon or these inputs change.
 */
final class {CLASSES[name]} {{
{decision}    private static final int TREES={fit.TREES},DEPTH={fit.DEPTH},SPLITS={2 ** fit.DEPTH - 1},LEAVES={2 ** fit.DEPTH};
    private static final float BASELINE={float(baseline)!r}f;
    private static final String FEATURE=
{chr(10).join('        "' + "".join(chr(97 + v) for v in row) + '"+' for row in feature)[:-1]};
    private static final double[] THRESHOLDS={{
{rows(threshold, '')}}};
    private static final float[] LEAF={{
{rows(leaf, 'f')}}};

    private {CLASSES[name]}() {{}}

    static double probability(double[] f) {{
        double raw=BASELINE;
        for(int t=0;t<TREES;t++){{
            int slot=0;
            for(int d=0;d<DEPTH;d++){{int at=t*SPLITS+slot;slot=2*slot+(f[FEATURE.charAt(at)-'a']>THRESHOLDS[at]?2:1);}}
            raw+=LEAF[t*LEAVES+slot-SPLITS];
        }}
        return 1/(1+Math.exp(-raw));
    }}
{rule}}}
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    rows = ts.panel("dev")
    data = inputs(rows)
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ts.ROOT, text=True).strip()
    report, tables, sides = {}, {}, {}
    for name in ("plain", "context"):
        side = sides[name] = tn.Side(rows, data, name, len(ts.FEATURES))
        sure, clean = estimates(side)
        report[name] = table(rows, side, name, sure, clean)
        open_ = ~side.strict
        fitted = tn.model(MONOTONE).fit(side.x[open_], side.clean[open_])
        tables[name] = fit.tables(fitted)
        report[name]["table_max_drift"] = float(np.abs(fit.probability(side.x[open_], *tables[name]) - fitted.predict_proba(side.x[open_])[:, 1]).max())
        (ts.ROOT / f"app/src/ink/satz/{CLASSES[name]}.java").write_text(
            java(name, *tables[name], head, (FALSE_COST, WRONG_COST) if name == "plain" else None), encoding="utf-8")
    # The app's own answers for the same rows must match the tables evaluated here.
    harness = ts.HARNESS
    ts.HARNESS = tn.HARNESS
    try:
        again = ts.replay(rows, None, PARITY)
    finally:
        ts.HARNESS = harness
    for at, name in enumerate(("plain", "context")):
        side = sides[name]
        app = np.array([float(again[i][0].split("|")[at]) for i in side.keep])
        report[name]["java_python_max_difference"] = float(np.abs(app - fit.probability(side.x, *tables[name])).max())
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(dict(
        split="dev", panel_sha256=ts.panel_hash(rows), source_commit=head, features=ts.FEATURES, monotone_clean=MONOTONE, monotone_sure=fit.MONOTONE,
        model=dict(trees=fit.TREES, depth=fit.DEPTH, learning_rate=fit.RATE, min_samples_leaf=50, l2=1.), bars_today=BARS,
        costs=dict(false_cost=FALSE_COST, wrong_cost=WRONG_COST), steps=STEPS, **report), indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
