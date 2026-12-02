"""Does the Space gate sit on its own frontier? Dev cross-validation behind docs/research/leertaste-schwellen.md.

For the gate rows of the dev panel of touch_space.py (the words the fixed rules leave to the gate), every model below is
fitted with the 5-fold cross-validation over blocks of sentences of touch_space_fit.py. Each model may pick its own two
thresholds (strict: known word or at most three letters; other) on a grid; reported is the largest number of repaired
mistyped words while it replaces at most as many correctly typed words and gives at most as many mistyped words a
wrong word as the released gate with 0.98 / 0.95. The budget ignores the AGREE branch (letter rules naming the same
word), so it is 14 / 209 here and not the 18 / 319 of the "chosen" line in dev-fit.json.

Models: the released configuration, more and deeper trees, class weights, the neural context cost of the candidate and
of the typed letters (Predictor.scores[] after context(history), read by reflection; the app's Space decision does not
see it), and three separate thresholds (known from four letters, up to three letters, unknown from four letters).
The run with nine further gate inputs reported in the research note patched SpaceCorrection by hand and is not
repeated here. Dev only; no held-out set is read. Only aggregate counts are written.
Usage: python touch_space_frontier.py results/touch-space/recal/frontier.json   (about 20 minutes, needs scikit-learn)
"""
import argparse
import itertools
import json

import numpy as np
from sklearn.ensemble import HistGradientBoostingClassifier

import touch_space as ts
import touch_space_fit as fit

NEURAL = ts.HARNESS.replace("SpaceCorrection model=predictor.spellModel();", """predictor.enableNeural(new android.content.Context());
            if(!predictor.neural())throw new IllegalStateException("neural context model did not load");
            SpaceCorrection model=predictor.spellModel();
            java.lang.reflect.Field fs=Predictor.class.getDeclaredField("scores");fs.setAccessible(true);
            java.lang.reflect.Field fw=Predictor.class.getDeclaredField("words");fw.setAccessible(true);
            String[] W=(String[])fw.get(predictor);""")
CALL = """double[] v=new double[SpaceCorrection.FEATURES];String w=model.gateInputs(f[1],german,false,taps,f[2],v);String out="-";
                if(w!=null){predictor.context(f[2]);float[] sc=(float[])fs.get(predictor);double tot=0;for(float q:sc)tot+=q;
                int ci=Arrays.binarySearch(W,w),li=Arrays.binarySearch(W,f[1]);
                double nc=-Math.log(Math.max(sc[ci],1e-12f)/tot),nl=li<0?30:-Math.log(Math.max(sc[li],1e-12f)/tot);
                StringBuilder b=new StringBuilder(w);for(double x:v)b.append(' ').append(x);b.append(' ').append(nc).append(' ').append(nl);out=b.toString();}"""
GRID = np.round(np.arange(.80, .9975, .0025), 4)


def model(trees=120, depth=3, mono=fit.MONOTONE):
    return HistGradientBoostingClassifier(max_iter=trees, learning_rate=fit.RATE, max_depth=depth, min_samples_leaf=50, l2_regularization=1.,
                                          monotonic_cst=mono, early_stopping=False, random_state=0)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output")
    args = parser.parse_args()
    rows = ts.panel("dev")
    harness = ts.HARNESS
    ts.HARNESS = NEURAL
    try:
        inputs = ts.replay(rows, None, CALL)
    finally:
        ts.HARNESS = harness
    keep = [i for i, out in enumerate(inputs) if out[0] != "-"]
    x = np.array([[float(v) for v in inputs[i][0].split(" ")[1:]] for i in keep])
    y = np.array([inputs[i][0].split(" ")[0] == rows[i]["target"] for i in keep])
    clean = np.array([rows[i]["typed"] == rows[i]["target"] for i in keep])
    fold = np.array([rows[i]["block"] % 5 for i in keep])
    known, length = x[:, ts.FEATURES.index("known")] > 0, x[:, ts.FEATURES.index("length")]
    strict = known | (length <= 3)
    base, neural = x[:, :len(ts.FEATURES)], np.column_stack([x[:, :len(ts.FEATURES)], x[:, -2], np.minimum(x[:, -1], 30)])

    def cv(make, features, weight=1.):
        sure = np.zeros(len(y))
        for k in range(5):
            w = np.where(y[fold != k], 1., weight)
            sure[fold == k] = make().fit(features[fold != k], y[fold != k], sample_weight=w).predict_proba(features[fold == k])[:, 1]
        return sure

    def counts(taken):
        return int((taken & clean).sum()), int((taken & ~clean & y).sum()), int((taken & ~clean & ~y).sum())

    def best(sure, budget, groups=None):
        found = None
        if groups is None:
            for a, b in itertools.product(GRID, GRID):
                f, r, w = counts(sure >= np.where(strict, a, b))
                if f <= budget[0] and w <= budget[2] and (found is None or r > found["repaired"]):
                    found = dict(false_on_clean=f, repaired=r, wrong_word_for_mistyped=w, thresholds=[float(a), float(b)])
            return found
        steps = GRID[GRID >= .9]
        table = [{t: counts(g & (sure >= t)) for t in steps} for g in groups]
        for chosen in itertools.product(steps, repeat=len(groups)):
            f, r, w = (sum(table[i][t][j] for i, t in enumerate(chosen)) for j in range(3))
            if f <= budget[0] and w <= budget[2] and (found is None or r > found["repaired"]):
                found = dict(false_on_clean=f, repaired=r, wrong_word_for_mistyped=w, thresholds=[float(t) for t in chosen])
        return found

    released = cv(model, base)
    budget = counts(released >= np.where(strict, .98, .95))
    result = {"released 120 trees depth 3 at 0.98 / 0.95": dict(zip(("false_on_clean", "repaired", "wrong_word_for_mistyped"), budget))}
    for name, sure in (("300 trees depth 4", cv(lambda: model(300, 4), base)), ("300 trees depth 5", cv(lambda: model(300, 5), base)),
                       ("class weight 3 on wrong candidates", cv(model, base, 3.)),
                       ("neural context of candidate and typed letters", cv(lambda: model(mono=fit.MONOTONE + [-1, 1]), neural))):
        result[name] = best(sure, budget)
    result["three thresholds: known from 4, up to 3, unknown from 4 letters"] = best(released, budget, [known & (length > 3), length <= 3, ~known & (length > 3)])
    with open(args.output, "w", encoding="utf-8") as stream:
        json.dump(dict(split="dev", panel_sha256=ts.panel_hash(rows), gate_rows=len(keep), budget_without_agree=budget, results=result), stream, indent=2)
        stream.write("\n")


if __name__ == "__main__":
    main()
