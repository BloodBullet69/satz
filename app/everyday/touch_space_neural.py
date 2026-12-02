"""The neural context model at the Space decision (issues #59 and #61, follow-up of docs/research/leertaste-schwellen.md).

The Space gate (SpaceGate, fitted by touch_space_fit.py) sees the n-gram share of the context only. The neural context
model (context.onnx) already runs on the prediction worker for every new history, before the first letter of the next
word; SpaceCorrection now keeps its word shares (Predictor.neural -> SpaceCorrection.neural) and can read them for
exactly the history of the word in hand. Two ways to use them are compared here on the dev split of touch_space.py
(UD German-GSD train, UD English-EWT train, TSI writers 01-08), each with the 5-fold cross-validation over blocks of
sentences of touch_space_fit.py:

  A "inputs":  the decoder's candidate stays as today; the gate gets two more inputs, the context cost of the candidate
               and of the typed letters with the neural shares mixed in as Predictor.context() does (monotone: a
               candidate the context likes less is never rated more sure, typed letters it likes less never less sure).
  B "ranking": the mixed context replaces the n-gram share inside SpaceCorrection.touchCandidate, so it can change the
               candidate itself and every context input of the gate (same 18 inputs, refitted).

Only words with at least one word of history are compared and fitted: at the start of a sentence SpaceCorrection does
not use the neural shares, so the released gate decides there as before. Both are compared with today's gate (released tables, cross-validated the same way) under the full decision of the app:
THRESHOLD for unknown words from four letters, STRICT for known or short words, CAPITALIZED for known words the lexicon
writes with a capital, AGREE when the letter rules name the same word. Thresholds are chosen on the cross-validated
estimates: the most repairs while neither correctly typed words replaced nor wrong words for mistyped ones exceed
today's numbers. Dev only; no held-out set is read. Only aggregate counts are written.

Usage: python touch_space_neural.py compare results/touch-space/neural/dev-compare.json
       python touch_space_neural.py fit A|B results/touch-space/neural/dev-fit.json   (writes SpaceGateContext.java)
"""
import argparse
import itertools
import json
import subprocess

import numpy as np
from sklearn.ensemble import HistGradientBoostingClassifier

import touch_space as ts
import touch_space_fit as fit

HARNESS = ts.HARNESS.replace("SpaceCorrection model=predictor.spellModel();", """SpaceCorrection model=predictor.spellModel();
            predictor.enableNeural(new android.content.Context());
            if(!predictor.neural())throw new IllegalStateException("neural context model did not load");""")
# One line per row: today's inputs plus the two neural costs (A), the inputs with the mixed context (B), the capital flag
# of the typed letters, and today's released gate on today's inputs (for the parity check).
CALL = """predictor.context(f[2]);float[] share=model.neuralShares(f[2]);
                if(share==null&&!f[2].isEmpty())throw new IllegalStateException("no neural shares for the history");
                double[] v=new double[SpaceCorrection.FEATURES],u=new double[SpaceCorrection.FEATURES];
                String w=model.gateInputs(f[1],german,false,taps,null,f[2],null,v),x=model.gateInputs(f[1],german,false,taps,null,f[2],share,u);
                String p=f[1].toLowerCase(java.util.Locale.ROOT);
                StringBuilder b=new StringBuilder();
                if(w==null)b.append('-');else{double[] c=share==null?new double[2]:model.contextCosts(p,w,f[2],share);b.append(w);for(double q:v)b.append(' ').append(q);
                    b.append(' ').append(c[0]).append(' ').append(c[1]).append(' ').append(SpaceGate.probability(v));}
                b.append('|');
                if(x==null)b.append('-');else{b.append(x);for(double q:u)b.append(' ').append(q);}
                b.append('|').append(model.known(p)&&!model.display(p,false).equals(p)?1:0);
                String out=b.toString();"""
GRID = np.round(np.arange(.85, .9951, .005), 4)
RELEASED = dict(threshold=fit.THRESHOLD, strict=fit.STRICT, capitalized=fit.CAPITALIZED, agree=fit.AGREE)
MONOTONE_A = fit.MONOTONE + [-1, 1]
# Known words the lexicon writes with a capital (names, German nouns) keep the bar the maintainer chose for them with F: the
# dev panel holds too few correctly typed names to choose it, and the review of the combined thresholds found "tim" -> "tom" in the chat check.
CAPITALIZED_FLOOR = fit.CAPITALIZED


def model(monotone):
    return HistGradientBoostingClassifier(max_iter=fit.TREES, learning_rate=fit.RATE, max_depth=fit.DEPTH, min_samples_leaf=50, l2_regularization=1.,
                                          monotonic_cst=monotone, early_stopping=False, random_state=0)


def inputs(rows):
    harness = ts.HARNESS
    ts.HARNESS = HARNESS
    try:
        lines = ts.replay(rows, None, CALL)
    finally:
        ts.HARNESS = harness
    letters = ts.replay(rows, None, ts.LETTERS)
    out = []
    for row, (line, _), (rule, _) in zip(rows, lines, letters, strict=True):
        a, b, capital = line.split("|")
        context = row["history"] != ""  # at the start of a sentence the neural shares are not used (SpaceCorrection.neuralShares)
        out.append(dict(a=None if a == "-" or not context else a.split(" "), b=None if b == "-" or not context else b.split(" "),
                        capital=capital == "1", rule=rule.lower()))
    return out


class Side:
    """The gate rows of one approach: candidate word, inputs, and what the decision needs per row."""

    def __init__(self, rows, data, key, width):
        self.keep = [i for i, d in enumerate(data) if d[key] is not None]
        self.word = [data[i][key][0] for i in self.keep]
        self.x = np.array([[float(v) for v in data[i][key][1:1 + width]] for i in self.keep])
        self.extra = np.array([[float(v) for v in data[i][key][1 + width:]] for i in self.keep]) if key == "a" else None
        self.y = np.array([w == rows[i]["target"] for w, i in zip(self.word, self.keep)])
        self.clean = np.array([rows[i]["typed"] == rows[i]["target"] for i in self.keep])
        self.fold = np.array([rows[i]["block"] % 5 for i in self.keep])
        known, length = self.x[:, ts.FEATURES.index("known")] > 0, self.x[:, ts.FEATURES.index("length")]
        self.strict = known | (length <= 3)
        self.capital = np.array([data[i]["capital"] for i in self.keep]) & known
        self.same = np.array([data[i]["rule"] == w for w, i in zip(self.word, self.keep)])

    def cv(self, features, monotone):
        sure = np.zeros(len(self.y))
        for k in range(5):
            sure[self.fold == k] = model(monotone).fit(features[self.fold != k], self.y[self.fold != k]).predict_proba(features[self.fold == k])[:, 1]
        return sure

    def taken(self, sure, threshold, strict, capitalized, agree=fit.AGREE):
        bar = np.where(~self.strict, threshold, np.where(self.capital, capitalized, strict))
        return (sure >= bar) | ~self.strict & self.same & (sure >= agree)

    def counts(self, taken):
        return dict(false_on_clean=int((taken & self.clean).sum()), repaired=int((taken & ~self.clean & self.y).sum()),
                    wrong_word_for_mistyped=int((taken & ~self.clean & ~self.y).sum()))

    def best(self, sure, budget):
        """The most repairs within the budget over THRESHOLD, STRICT and CAPITALIZED >= max(STRICT, CAPITALIZED_FLOOR) on GRID (AGREE stays)."""
        groups = (~self.strict, self.strict & ~self.capital, self.capital)
        table = [{t: self.counts(g & (sure >= t)) for t in GRID} for g in groups]
        agreed = ~self.strict & self.same & (sure >= fit.AGREE)
        found = None
        for t, s, c in itertools.product(GRID, GRID, GRID):
            if c < s or c < CAPITALIZED_FLOOR:
                continue
            taken = agreed & (sure < t)  # the AGREE rows below THRESHOLD
            extra = self.counts(taken)
            total = {k: table[0][t][k] + table[1][s][k] + table[2][c][k] + extra[k] for k in extra}
            if total["false_on_clean"] <= budget["false_on_clean"] and total["wrong_word_for_mistyped"] <= budget["wrong_word_for_mistyped"] \
                    and (found is None or total["repaired"] > found["repaired"]):
                found = dict(total, threshold=float(t), strict=float(s), capitalized=float(c))
        return found


def compare(rows, data):
    a, b = Side(rows, data, "a", len(ts.FEATURES)), Side(rows, data, "b", len(ts.FEATURES))
    mistyped = sum(r["typed"] != r["target"] and r["history"] != "" for r in rows)
    released = a.extra[:, 2]
    in_sample = a.counts(a.taken(released, RELEASED["threshold"], RELEASED["strict"], RELEASED["capitalized"]))
    today = a.cv(a.x, fit.MONOTONE)
    budget = a.counts(a.taken(today, RELEASED["threshold"], RELEASED["strict"], RELEASED["capitalized"]))
    neural_a = np.column_stack([a.x, a.extra[:, 0], np.minimum(a.extra[:, 1], 30)])
    result = dict(
        rows_with_history=sum(r["history"] != "" for r in rows), mistyped_with_history=mistyped, gate_rows=dict(A=len(a.keep), B=len(b.keep)),
        candidate_right=dict(A=int(a.y.sum()), B=int(b.y.sum()), A_on_mistyped=int((a.y & ~a.clean).sum()), B_on_mistyped=int((b.y & ~b.clean).sum())),
        released_in_sample=in_sample,
        today_cv_at_released_thresholds=budget,
        today_cv_best_within_budget=a.best(today, budget),
        A_inputs=a.best(a.cv(neural_a, MONOTONE_A), budget),
        B_ranking=b.best(b.cv(b.x, fit.MONOTONE), budget),
    )
    return result


OUTPUT = ts.ROOT / "app/src/ink/satz/SpaceGateContext.java"


def features(side, approach):
    if approach == "A":
        return np.column_stack([side.x, side.extra[:, 0], np.minimum(side.extra[:, 1], 30)]), MONOTONE_A
    return side.x, fit.MONOTONE


def write_gate(rows, data, approach, head):
    """Fit the chosen approach on all of dev, choose its thresholds on the cross-validation, write SpaceGateContext.java."""
    a = Side(rows, data, "a", len(ts.FEATURES))
    side = a if approach == "A" else Side(rows, data, "b", len(ts.FEATURES))
    budget = a.counts(a.taken(a.cv(a.x, fit.MONOTONE), RELEASED["threshold"], RELEASED["strict"], RELEASED["capitalized"]))
    x, monotone = features(side, approach)
    chosen = side.best(side.cv(x, monotone), budget)
    fitted = model(monotone).fit(x, side.y)
    feature, threshold, leaf, baseline = fit.tables(fitted)
    drift = float(np.abs(fit.probability(x, feature, threshold, leaf, baseline) - fitted.predict_proba(x)[:, 1]).max())
    code = fit.java(feature, threshold, leaf, baseline, head)
    inputs_text = ("the inputs of SpaceCorrection.touchCandidate() plus the context costs of the candidate and of the typed letters"
                   if approach == "A" else "the inputs of SpaceCorrection.touchCandidate() with the neural shares in its context")
    code = code.replace("final class SpaceGate {", "final class SpaceGateContext {").replace("private SpaceGate() {}", "private SpaceGateContext() {}")
    code = code.replace(" * How sure the Space decision is that the tap decoder's best word is the intended one (Gboard plan step C).\n"
                        " * Generated by app/everyday/touch_space_fit.py",
                        " * SpaceGate for a word whose history the neural context model has scored (issues #59 and #61, approach "
                        + approach + ").\n * Generated by app/everyday/touch_space_neural.py")
    code = code.replace("over the inputs of SpaceCorrection.touchCandidate(), monotone in tap cost, prior,\n * context and both margins.",
                        "over " + inputs_text + ",\n * monotone in tap cost, prior, context and both margins.")
    code, n = __import__("re").subn(r"static final double THRESHOLD=[0-9.]+,STRICT=[0-9.]+,CAPITALIZED=[0-9.]+;",
                                    f"static final double THRESHOLD={chosen['threshold']},STRICT={chosen['strict']},CAPITALIZED={chosen['capitalized']};", code)
    assert n == 1 and "class SpaceGateContext" in code and "touch_space_neural.py" in code
    OUTPUT.write_text(code, encoding="utf-8")
    return dict(approach=approach, model_monotone=monotone, budget_today_cv=budget, chosen_cv=chosen, table_max_drift=drift,
                tables=dict(baseline=float(baseline)))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    c = sub.add_parser("compare")
    c.add_argument("output")
    f = sub.add_parser("fit")
    f.add_argument("approach", choices=["A", "B"])
    f.add_argument("output")
    args = parser.parse_args()
    rows = ts.panel("dev")
    data = inputs(rows)
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ts.ROOT, text=True).strip()
    if args.command == "fit":
        report = write_gate(rows, data, args.approach, head)
    else:
        report = compare(rows, data)
    result = dict(split="dev", panel_sha256=ts.panel_hash(rows), source_commit=head, released=RELEASED, **report)
    with open(args.output, "w", encoding="utf-8") as stream:
        json.dump(result, stream, indent=2)
        stream.write("\n")


if __name__ == "__main__":
    main()
