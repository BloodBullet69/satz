"""Fit the Space gate on the dev split of touch_space.py and write app/src/ink/satz/SpaceGate.java.

The gate estimates how sure it is that the tap decoder's best word is the intended one. It is a small monotone
gradient-boosted model over the inputs SpaceCorrection.touchCandidate() computes (the Java code is the only
feature source, so fitting and the app see the same numbers). Monotone means: a candidate that fits the taps,
the lexicon or the context worse, or that is less clearly ahead of the typed letters and of the next candidate,
is never rated more sure.

Everything here uses dev only (UD German-GSD and English-EWT train, TSI writers 01-08). The report holds a
5-fold cross-validation over blocks of sentences; the thresholds below were read off that table (the first choice
before test6 was replayed, the stricter second choice before test7 was replayed). Needs scikit-learn; the app needs only the generated tables.
Usage: python touch_space_fit.py results/touch-space/dev-fit.json
"""
import argparse
import json
import subprocess
from pathlib import Path

import numpy as np
from sklearn.ensemble import HistGradientBoostingClassifier

import touch_space as ts

TREES, DEPTH, RATE = 120, 3, .1
# Chosen on the dev cross-validation. First choice (measured once on test6): 0.95 / 0.97, the largest steps that kept
# false replacements of correctly typed words near 0.3 per 1,000 for the gate alone, half of them at most from known
# words. The independent review then found that a rare valid short word next to a very frequent one (amd/and, yo/to)
# is replaced in up to a fifth of its correctly tapped draws, so STRICT went to 0.98: on dev that drops 1,201 of
# 32,546 repairs and halves the wrong words of this group (63 to 30); correctly tapped chat words and names were
# replaced in 24 instead of 41 of 6,587 draws.
# Recalibration after the Gboard comparison (issues #59 and #61, docs/research/leertaste-schwellen.md): the gate sits on
# its own frontier (touch_space_frontier.py: deeper trees, nine more inputs, class weights and the neural context score
# gain at most about 3 % of repairs at equal false replacements), so more repairs cost false replacements. Variants chosen
# on the dev cross-validation before test10s: 0.98 / 0.93, 0.96 / 0.94 and 0.93 / 0.90 (STRICT / THRESHOLD). The review
# showed that 0.96 buys the short swaps with exactly the rare short words of the earlier touch review (amd, msn, yo, tim), so the
# final choice, read off dev and the dev checks "chat" and "swap" and measured once on test11s, keeps 0.98 for a known
# word the lexicon writes with a capital (CAPITALIZED: names, German nouns) and takes 0.97 for the other short and known
# words. The sweep below does not model CAPITALIZED (the gate inputs do not carry the capital flag).
THRESHOLD, STRICT, CAPITALIZED = .93, .97, .98
# The released letter rules alone were right far less often than the gate on dev, so with taps they only lower the bar
# for the word the decoder names too. First choice 0.7 (kept their repairs of real misspellings tapped exactly as
# spelled within one percent of 0.6.6, touch_space.py --split crate). The review showed this branch gives a third of
# all wrong words; on dev the slice between 0.7 and 0.8 is right in only 306 of 369 replacements. 0.8 follows
# "rather missed than wrong" and costs about 4 % of those repairs of real misspellings (748 instead of 777 of 1,919).
AGREE = .8
#           spatial missing extra swap edits prior context margin known literal_margin literal_context wordlike compound length tail head first literal_spatial
MONOTONE = [-1, 0, 0, 0, 0, -1, -1, 1, 0, 1, 1, 0, 0, 0, 0, 0, 0, 0]
OUTPUT = ts.ROOT / "app/src/ink/satz/SpaceGate.java"


def model():
    return HistGradientBoostingClassifier(max_iter=TREES, learning_rate=RATE, max_depth=DEPTH, min_samples_leaf=50, l2_regularization=1.,
                                          monotonic_cst=MONOTONE, early_stopping=False, random_state=0)


def tables(fitted):
    """Complete trees of DEPTH levels: 2^DEPTH-1 splits (feature, threshold; x <= threshold goes left) and 2^DEPTH leaves."""
    splits, leaves = 2 ** DEPTH - 1, 2 ** DEPTH
    feature = np.zeros((TREES, splits), np.int8)
    threshold = np.full((TREES, splits), np.inf)
    leaf = np.zeros((TREES, leaves), np.float32)
    for t, (predictor,) in enumerate(fitted._predictors):
        nodes = predictor.nodes

        def place(node, slot, depth):
            if nodes[node]["is_leaf"]:
                if depth == DEPTH:
                    leaf[t, slot - splits] = nodes[node]["value"]
                else:  # a shallow leaf fills its whole subtree; its split slot sends everything left
                    place(node, 2 * slot + 1, depth + 1)
                    place(node, 2 * slot + 2, depth + 1)
                return
            feature[t, slot] = nodes[node]["feature_idx"]
            threshold[t, slot] = nodes[node]["num_threshold"]
            place(nodes[node]["left"], 2 * slot + 1, depth + 1)
            place(nodes[node]["right"], 2 * slot + 2, depth + 1)
        place(0, 0, 0)
    return feature, threshold, leaf, np.float32(fitted._baseline_prediction.ravel()[0])


def probability(x, feature, threshold, leaf, baseline):
    """The exported tables evaluated as SpaceGate.java does."""
    raw = np.full(len(x), float(baseline))
    for t in range(TREES):
        slot = np.zeros(len(x), int)
        for _ in range(DEPTH):
            slot = 2 * slot + 1 + (x[np.arange(len(x)), feature[t, slot]] > threshold[t, slot])
        raw += leaf[t, slot - feature.shape[1]].astype(float)
    return 1 / (1 + np.exp(-raw))


def java(feature, threshold, leaf, baseline, head):
    def numbers(values, suffix):
        return ",".join("Double.POSITIVE_INFINITY" if np.isinf(v) else repr(float(v)) + suffix for v in values)
    rows = lambda table, suffix: ",\n".join("        " + numbers(row, suffix) for row in table)
    return f"""package ink.satz;

/**
 * How sure the Space decision is that the tap decoder's best word is the intended one (Gboard plan step C).
 * Generated by app/everyday/touch_space_fit.py from the dev split only (source commit {head[:7]}); do not edit by hand.
 * {TREES} complete trees of {DEPTH} levels over the inputs of SpaceCorrection.touchCandidate(), monotone in tap cost, prior,
 * context and both margins. Refit and re-measure whenever TouchDecoder costs, the lexicon or these inputs change.
 */
final class SpaceGate {{
    /** Replace at or above this estimate; STRICT applies when the typed letters are a known word or at most three letters,
     *  CAPITALIZED instead when they are a known word the lexicon writes with a capital (names, German nouns). */
    static final double THRESHOLD={THRESHOLD},STRICT={STRICT},CAPITALIZED={CAPITALIZED};
    /** Enough when the letter rules of SpaceCorrection name the same word. */
    static final double AGREE={AGREE};
    private static final int TREES={TREES},DEPTH={DEPTH},SPLITS={2 ** DEPTH - 1},LEAVES={2 ** DEPTH};
    private static final float BASELINE={float(baseline)!r}f;
    private static final String FEATURE=
{chr(10).join('        "' + "".join(chr(97 + v) for v in row) + '"+' for row in feature)[:-1]};
    private static final double[] THRESHOLDS={{
{rows(threshold, '')}}};
    private static final float[] LEAF={{
{rows(leaf, 'f')}}};

    private SpaceGate() {{}}

    static double probability(double[] f) {{
        double raw=BASELINE;
        for(int t=0;t<TREES;t++){{
            int slot=0;
            for(int d=0;d<DEPTH;d++){{int at=t*SPLITS+slot;slot=2*slot+(f[FEATURE.charAt(at)-'a']>THRESHOLDS[at]?2:1);}}
            raw+=LEAF[t*LEAVES+slot-SPLITS];
        }}
        return 1/(1+Math.exp(-raw));
    }}
}}
"""


def load(rows, inputs):
    keep = [i for i, out in enumerate(inputs) if out[0] != "-"]
    x = np.array([[float(v) for v in inputs[i][0].split(" ")[1:]] for i in keep])
    word = [inputs[i][0].split(" ")[0] for i in keep]
    return keep, x, word


def sweep(rows, keep, x, word, sure, letters):
    clean = np.array([rows[i]["typed"] == rows[i]["target"] for i in keep])
    right = np.array([w == rows[i]["target"] for w, i in zip(word, keep)])
    strict = (x[:, ts.FEATURES.index("known")] > 0) | (x[:, ts.FEATURES.index("length")] <= 3)
    all_clean = sum(r["typed"] == r["target"] for r in rows)
    mistyped = len(rows) - all_clean
    table = {}
    for name, part in (("strict", strict), ("other", ~strict)):
        for step in (.9, .93, .95, .96, .97, .98, .99):
            taken = part & (sure >= step)
            table[f"{name}>={step}"] = dict(false_on_clean=int((taken & clean).sum()), false_per_1000_clean=round(1000 * (taken & clean).sum() / all_clean, 3),
                                            repaired=int((taken & ~clean & right).sum()), repaired_share=round((taken & ~clean & right).sum() / mistyped, 4),
                                            wrong_word_for_mistyped=int((taken & ~clean & ~right).sum()))
    taken = sure >= np.where(strict, STRICT, THRESHOLD)
    same = np.array([letters[i][0].lower() == w for w, i in zip(word, keep)])
    for step in (.9, .8, .7, .6, .5, 0.):  # the letter rules name the decoder's word: what a lower bar adds to the chosen thresholds
        more = ~taken & ~strict & same & (sure >= step)
        table[f"agree>={step}"] = dict(added_false_on_clean=int((more & clean).sum()), added_repaired=int((more & ~clean & right).sum()),
                                       added_wrong_word_for_mistyped=int((more & ~clean & ~right).sum()))
    final = taken | ~strict & same & (sure >= AGREE)
    chosen = dict(false_on_clean=int((final & clean).sum()), false_per_1000_clean=round(1000 * (final & clean).sum() / all_clean, 3),
                  repaired=int((final & ~clean & right).sum()), repaired_share=round((final & ~clean & right).sum() / mistyped, 4),
                  wrong_word_for_mistyped=int((final & ~clean & ~right).sum()))
    return dict(clean=all_clean, mistyped=mistyped, gate_rows=len(keep), chosen=chosen, steps=table)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    rows = ts.panel("dev")
    keep, x, word = load(rows, ts.replay(rows, None, ts.INPUTS))
    y = np.array([w == rows[i]["target"] for w, i in zip(word, keep)])
    fold = np.array([rows[i]["block"] % 5 for i in keep])
    sure = np.zeros(len(keep))
    for k in range(5):
        sure[fold == k] = model().fit(x[fold != k], y[fold != k]).predict_proba(x[fold == k])[:, 1]
    fitted = model().fit(x, y)
    feature, threshold, leaf, baseline = tables(fitted)
    drift = float(np.abs(probability(x, feature, threshold, leaf, baseline) - fitted.predict_proba(x)[:, 1]).max())
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ts.ROOT, text=True).strip()
    OUTPUT.write_text(java(feature, threshold, leaf, baseline, head), encoding="utf-8")
    # The app's own answers for the same rows must match the tables evaluated here.
    again = ts.replay(rows, None, ts.INPUTS.replace('out=b.toString();', 'out=b.toString()+" "+SpaceGate.probability(v);'))
    app = np.array([float(again[i][0].split(" ")[-1]) for i in keep])
    parity = float(np.abs(app - probability(x, feature, threshold, leaf, baseline)).max())
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(dict(
        split="dev", panel_sha256=ts.panel_hash(rows), source_commit=head, features=ts.FEATURES, monotone=MONOTONE,
        model=dict(trees=TREES, depth=DEPTH, learning_rate=RATE, min_samples_leaf=50, l2=1.),
        chosen=dict(threshold=THRESHOLD, strict=STRICT, agree=AGREE),
        cross_validation=sweep(rows, keep, x, word, sure, ts.replay(rows, None, ts.LETTERS)),
        table_max_drift=drift, java_python_max_difference=parity), indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
