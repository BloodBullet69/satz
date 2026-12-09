"""A gate for compounds read from the taps as two lexicon words (docs/research/komposita-korrektur.md).

A German compound the lexicon lacks cannot be the tap decoder's candidate, so a mistyped one stayed as typed
(Prüfungorogramme). SpaceCorrection.compoundTouch() reads the taps of a word begun with Shift as a lexicon word, a linking
element and a lexicon noun; CompoundGate estimates how sure that reading is the intended word. It is asked only where
the decision so far declines: a word begun with Shift by hand in mid-sentence on the German layout, 8 to 24 letters, no
lexicon word, not already two lexicon words as typed, and neither the tap decoder's own candidate nor an umlaut rule
replaced it. Every replacement the gate allows is therefore additional, and so is its harm.

Dev rows (UD German-GSD and English-EWT train, TSI writers 01-08), three parts:
  natural  touch_space.shifted(): capitalized words in mid-sentence with real tap noise, names included
  planted  touch_space.capitals(), shift-* rows: planted mistakes (three letters off, swaps, missing umlauts, clean words)
  cross    crossed(): the capitalized words of the English sentences typed on the German layout, as a bilingual writer
           does; nearly nothing to repair there, so this part only shows harm
Inputs are the 20 of compoundTouch(); the table is monotone in the tap costs, the priors, the rank, the edits, the count
of attested linking forms and the margin.

The threshold is chosen by a rule fixed before any held-out set is read: on the 5-fold cross-validation over sentences,
the lowest step of 0.005 from which upwards, on every step, the harm of all three parts together (correctly typed words
replaced, names and foreign words counted twice, plus wrong words for mistyped ones) is at most 1/40 of the repairs.
The limit is 1/20; the factor of two is the margin for a held-out set that turns out harder than dev.

heldout measures one committed candidate once against a baseline commit on a held-out split of touch_space.py, the same
three parts, every side with tap positions and the neural context. Acceptance, fixed before the files are read: over the
three parts together, with R the additional repairs and H the additional harm as above, R > 0, H <= R/20 and H <= 0.2 %
of the counted rows (the Shift rows on the German layout and the cross rows); the start-of-sentence rows of the planted
part and all rows typed on the English layout must not change at all.
Usage: python touch_space_compound.py fit results/komposita-korrektur/dev-fit.json     (writes CompoundGate.java)
       python touch_space_compound.py compare results/komposita-korrektur/dev-compare.json   (no Java written)
       python touch_space_compound.py heldout results/komposita-korrektur/<split>.json --split <split> --baseline <commit> --candidate <commit>
       python touch_space_compound.py unchanged results/komposita-korrektur/dev-unchanged.json --baseline <commit> --candidate <commit>
       python touch_space_compound.py reach results/komposita-korrektur/dev-reach.json --baseline <commit> --candidate <commit>

reach is a dev check for the review: the host time of the Space decision on the rows that reach the compound search (German
layout, Shift, eight letters or more, declined by everything before), by length, and the same counts with and without the
neural context model. The table is the written one, so these counts are in-sample; the verdict stays heldout's.
"""
import argparse
import collections
import hashlib
import json
import random
import re
import subprocess

import numpy as np
from sklearn.ensemble import HistGradientBoostingClassifier

import touch_bench as bench
import touch_space as ts
import touch_space_fit as fit

FEATURES = ("left_taps", "right_taps", "link_taps", "left_prior", "right_prior", "left_tapped", "right_tapped", "left_noun", "rank", "attested",
            "attested_other", "margin", "length", "link_length", "link_tapped", "edits", "left_delta", "right_delta", "s_ending", "wordlike")
MONOTONE = [-1, -1, -1, -1, -1, 0, 0, 0, -1, 1, 0, 1, 0, 0, 0, -1, 0, 0, 0, 0]
GRID = np.round(np.arange(.80, .9951, .005), 4)
RATIO = 40
PARTS = ("natural", "planted", "cross")
SRC = ts.ROOT / "app/src/ink/satz"
CALL = """SpaceCorrection.Trace tr=new SpaceCorrection.Trace();String fixed=model.correct(f[1],german,auto,Collections.emptySet(),f[2],tr,taps,false);
                StringBuilder b=new StringBuilder(fixed==null?"-":fixed).append('|').append(tr.reason).append('|');
                if(tr.compound==null)b.append('-');
                else{b.append(tr.compound);for(double q:tr.compoundInputs)b.append(' ').append(q);b.append(' ').append(CompoundGate.probability(tr.compoundInputs));}
                String out=b.toString();"""


def crossed(split="dev", pools=None):
    """The capitalized mid-sentence words of the English sentences, typed with Shift on the German layout (rows carry
    lang "de", which is the layout in the harness): names and English words a bilingual writer types between German ones.
    The odd sentences, so that on dev they are not the sentences of shifted()."""
    pools = pools or bench.offsets(ts.WRITERS[split])
    geo, rows, count = bench.Geometry("de"), [], 0
    for sentence in ts.sentences(split, "en")[1::2]:
        if count >= ts.WORDS_PER_LANG[split] // 2:
            break
        seed = ts.SALT + "cross" + " ".join(w[0] for w in sentence)
        writer = sorted(pools)[int(hashlib.sha256(seed.encode()).hexdigest(), 16) % len(pools)]
        history = []
        for token, upos, typo, foreign in sentence:
            word = token.lower()
            if history and not typo and re.fullmatch(r"[A-Z][a-z]+", token) and len(word) <= 24:
                for condition, scale in bench.CONDITIONS.items():
                    rng = random.Random(seed + condition + str(len(history)))
                    typed, taps = ts.type_word(word, geo, pools[writer], scale, rng)
                    if typed:
                        rows.append(dict(lang="de", condition=condition, target=word, typed=typed[0].upper() + typed[1:], taps=taps, name=upos == "PROPN",
                                         foreign=True, block=len(rows) // 800, history=bench.context_of(" ".join(history)),
                                         sentence=hashlib.sha256(seed.encode()).hexdigest()[:16]))
                count += 1
            history.append(token)
    return rows


def panel(split="dev"):
    natural = [dict(r, part="natural") for r in ts.shifted(split)]
    planted = [dict(r, part="planted") for r in ts.capitals(split)]
    cross = [dict(r, part="cross") for r in crossed(split)]
    rows = natural + planted + cross
    for r in rows:
        r["fold"] = hashlib.sha256((ts.SALT + "compound-fold" + r["sentence"]).encode()).digest()[0] % 5
    return rows


def model():
    return HistGradientBoostingClassifier(max_iter=fit.TREES, learning_rate=fit.RATE, max_depth=fit.DEPTH, min_samples_leaf=50, l2_regularization=1.,
                                          monotonic_cst=MONOTONE, early_stopping=False, random_state=0)


class Gate:
    """The rows on which CompoundGate is asked."""

    def __init__(self, rows, lines):
        cells = [line[0].split("|")[2] for line in lines]
        self.keep = [i for i, c in enumerate(cells) if c != "-"]
        parts = [cells[i].split(" ") for i in self.keep]
        self.word = [p[0] for p in parts]
        self.x = np.array([[float(v) for v in p[1:1 + len(FEATURES)]] for p in parts])
        self.app = np.array([float(p[1 + len(FEATURES)]) for p in parts])
        get = lambda key: np.array([rows[i][key] for i in self.keep])
        self.y = np.array([w == rows[i]["target"] for w, i in zip(self.word, self.keep)])
        self.clean = np.array([rows[i]["typed"].lower() == rows[i]["target"] for i in self.keep])
        self.name, self.foreign, self.fold, self.part = get("name"), get("foreign"), get("fold"), get("part")

    def cv(self):
        sure = np.zeros(len(self.y))
        for k in range(5):
            sure[self.fold == k] = model().fit(self.x[self.fold != k], self.y[self.fold != k]).predict_proba(self.x[self.fold == k])[:, 1]
        return sure

    def counts(self, taken, part=None):
        if part:
            taken = taken & (self.part == part)
        c = dict(repaired=int((taken & ~self.clean & self.y).sum()), false_on_clean=int((taken & self.clean).sum()),
                 false_on_clean_names=int((taken & self.clean & self.name).sum()), false_on_clean_foreign=int((taken & self.clean & self.foreign & ~self.name).sum()),
                 wrong_word_for_mistyped=int((taken & ~self.clean & ~self.y).sum()))
        c["harm"] = c["false_on_clean"] + c["false_on_clean_names"] + c["false_on_clean_foreign"] + c["wrong_word_for_mistyped"]
        return c

    def choose(self, sure):
        table, chosen = {}, None
        for t in GRID[::-1]:
            row = dict(all=self.counts(sure >= t), **{part: self.counts(sure >= t, part) for part in PARTS})
            table[str(t)] = row
            if row["all"]["repaired"] == 0 and row["all"]["harm"] == 0:
                continue  # nothing replaced yet at this step
            if RATIO * row["all"]["harm"] > row["all"]["repaired"]:
                break
            chosen = float(t)
        for t in GRID[::-1]:
            table.setdefault(str(t), dict(all=self.counts(sure >= t), **{part: self.counts(sure >= t, part) for part in PARTS}))
        return chosen, table


def java(feature, threshold, leaf, baseline, head, bar):
    def numbers(values, suffix):
        return ",".join("Double.POSITIVE_INFINITY" if np.isinf(v) else repr(float(v)) + suffix for v in values)
    rows = lambda table, suffix: ",\n".join("        " + numbers(row, suffix) for row in table)
    return f"""package ink.satz;

/**
 * The gate for a compound read from the taps as two lexicon words: how sure it is that SpaceCorrection.compoundTouch()'s
 * reading is the intended word (docs/research/komposita-korrektur.md).
 * Generated by app/everyday/touch_space_compound.py from the dev split only (source commit {head[:7]}); do not edit by hand.
 * {fit.TREES} complete trees of {fit.DEPTH} levels over the {len(FEATURES)} inputs of compoundTouch(), monotone in the tap costs, the priors,
 * the rank, the edits, the count of attested linking forms and the margin. Refit and re-measure whenever TouchDecoder
 * costs, the lexicon or these inputs change.
 */
final class CompoundGate {{
    static final int INPUTS={len(FEATURES)};
    /** Replace at or above this estimate. Chosen on the dev cross-validation: the lowest step from which upwards the harm is
     *  at most 1/{RATIO} of the repairs, twice as strict as the limit of 1/20. */
    static final double THRESHOLD={bar};
    private static final int TREES={fit.TREES},DEPTH={fit.DEPTH},SPLITS={2 ** fit.DEPTH - 1},LEAVES={2 ** fit.DEPTH};
    private static final float BASELINE={float(baseline)!r}f;
    private static final String FEATURE=
{chr(10).join('        "' + "".join(chr(97 + v) for v in row) + '"+' for row in feature)[:-1]};
    private static final double[] THRESHOLDS={{
{rows(threshold, '')}}};
    private static final float[] LEAF={{
{rows(leaf, 'f')}}};

    private CompoundGate() {{}}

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


def weighted(row, fixed):
    """(repaired, harm) of one output for one row."""
    target, clean = row["target"], row["typed"].lower() == row["target"]
    if fixed is None:
        return 0, 0
    if clean:
        return 0, 1 + bool(row["name"]) + bool(row.get("foreign") and not row["name"])
    return int(fixed == target), int(fixed != target)


def heldout(args):
    commit = lambda ref: subprocess.check_output(["git", "rev-parse", ref], cwd=ts.ROOT, text=True).strip()
    rows = panel(args.split)
    before, after = (ts.replay(rows, ref, ts.TAPS, None, True) for ref in (args.baseline, args.candidate))
    parts = {part: collections.Counter() for part in (*PARTS, "start", "english-layout")}
    times, slow = [], []
    for row, b, a in zip(rows, before, after, strict=True):
        key = "start" if row.get("auto") else "english-layout" if row["lang"] == "en" else row["part"]
        c = parts[key]
        fb, fa = (None if o[0] == "-" else o[0].lower() for o in (b, a))
        (rb, hb), (ra, ha) = weighted(row, fb), weighted(row, fa)
        clean = row["typed"].lower() == row["target"]
        c["rows"] += 1
        c["clean" if clean else "mistyped"] += 1
        c["differing"] += fb != fa
        c["baseline_repaired"] += rb
        c["candidate_repaired"] += ra
        c["baseline_harm"] += hb
        c["candidate_harm"] += ha
        c["new_false_on_clean"] += clean and fa is not None and fb is None
        c["new_false_on_clean_names"] += clean and fa is not None and fb is None and bool(row["name"])
        c["new_wrong_word_for_mistyped"] += (not clean) and fa is not None and fa != row["target"] and fb != fa
        times.append(int(a[1]))
        slow.append(int(b[1]))
    r = sum(parts[p]["candidate_repaired"] - parts[p]["baseline_repaired"] for p in PARTS)
    h = sum(parts[p]["candidate_harm"] - parts[p]["baseline_harm"] for p in PARTS)
    counted = sum(parts[p]["rows"] for p in PARTS)
    untouched = parts["start"]["differing"] == 0 and parts["english-layout"]["differing"] == 0
    times.sort()
    slow.sort()
    report = dict(split=args.split, baseline=commit(args.baseline), candidate=commit(args.candidate), panel_sha256=ts.panel_hash(rows), rows=len(rows),
                  sides="tap positions and neural context on both sides", writers=ts.WRITERS[args.split],
                  rule="over natural, planted (Shift rows on the German layout) and cross together: R > 0, H <= R/20, H <= 0.2 % of these rows; start rows and English-layout rows unchanged",
                  additional_repairs=r, additional_harm=h, allowed_by_ratio=r / 20, counted_rows=counted, harm_share_of_counted_rows=round(h / counted, 5),
                  allowed_by_share=round(.002 * counted, 2), start_and_english_layout_unchanged=untouched, passed=bool(r > 0 and h <= r / 20 and h <= .002 * counted and untouched),
                  baseline_space_host_p95_ms=round(slow[int(.95 * (len(slow) - 1))] / 1e6, 3), baseline_space_host_p99_ms=round(slow[int(.99 * (len(slow) - 1))] / 1e6, 3),
                  candidate_space_host_p95_ms=round(times[int(.95 * (len(times) - 1))] / 1e6, 3), candidate_space_host_p99_ms=round(times[int(.99 * (len(times) - 1))] / 1e6, 3),
                  parts={k: dict(sorted(v.items())) for k, v in parts.items()})
    with open(args.output, "w", encoding="utf-8") as stream:
        json.dump(report, stream, indent=2)
        stream.write("\n")
    print({k: report[k] for k in ("additional_repairs", "additional_harm", "allowed_by_ratio", "allowed_by_share", "harm_share_of_counted_rows", "start_and_english_layout_unchanged", "passed")})


ROWS = ('SpaceCorrection.Trace tr=new SpaceCorrection.Trace();String fixed=model.correct(f[1],german,auto,Collections.emptySet(),f[2],tr,taps,false);'
        'String out=(fixed==null?"-":fixed)+"|"+tr.reason;')


def reach(args, rows=None):
    commit = lambda ref: subprocess.check_output(["git", "rev-parse", ref], cwd=ts.ROOT, text=True).strip()
    rows = rows or panel("dev")
    out = dict(baseline=commit(args.baseline), candidate=commit(args.candidate), panel_sha256=ts.panel_hash(rows), rows=len(rows),
               note="dev, the written table (in-sample); reached = German layout, Shift, 8+ letters, reason TOUCH_DECLINED or COMPOUND_ACCEPTED on the candidate")
    pct = lambda v, q: round(sorted(v)[int(q * (len(v) - 1))] / 1e6, 3) if v else None
    for neural in (True, False):
        before, after = ts.replay(rows, args.baseline, ROWS, None, neural), ts.replay(rows, args.candidate, CALL, None, neural)
        c, buckets = collections.Counter(), collections.defaultdict(lambda: ([], []))
        for row, b, a in zip(rows, before, after, strict=True):
            fb, fa = (None if o[0].split("|")[0] == "-" else o[0].split("|")[0].lower() for o in (b, a))
            (r0, h0), (r1, h1) = weighted(row, fb), weighted(row, fa)
            clean, n = row["typed"].lower() == row["target"], len(row["typed"])
            c["rows"] += 1
            c["differing"] += fb != fa
            c["additional_repairs"] += r1 - r0
            c["additional_harm"] += h1 - h0
            c["new_false_on_clean"] += clean and fa is not None and fb is None
            c["new_wrong_word_for_mistyped"] += (not clean) and fa is not None and fa != row["target"] and fb != fa
            c["start_or_english_layout_differing"] += (bool(row.get("auto")) or row["lang"] == "en") and fb != fa
            if row["lang"] == "de" and not row.get("auto") and n >= 8 and a[0].split("|")[1] in ("TOUCH_DECLINED", "COMPOUND_ACCEPTED"):
                c["reached"] += 1
                for key in ("reached", "8-11" if n < 12 else "12-15" if n < 16 else "16-19" if n < 20 else "20-24"):
                    buckets[key][0].append(int(b[1]))
                    buckets[key][1].append(int(a[1]))
        out["with_context" if neural else "without_context"] = dict(counts=dict(sorted(c.items())), space_host_ms={
            k: dict(n=len(v[0]), baseline_p50=pct(v[0], .5), baseline_p95=pct(v[0], .95), baseline_p99=pct(v[0], .99),
                    candidate_p50=pct(v[1], .5), candidate_p95=pct(v[1], .95), candidate_p99=pct(v[1], .99), candidate_max=pct(v[1], 1)) for k, v in sorted(buckets.items())})
    with open(args.output, "w", encoding="utf-8") as stream:
        json.dump(out, stream, indent=2)
        stream.write("\n")
    print({k: out[k]["counts"] for k in ("with_context", "without_context")})


def unchanged(args):
    """The dev checks without the rows the gate can reach: output and reason of every row, baseline against candidate."""
    commit = lambda ref: subprocess.check_output(["git", "rev-parse", ref], cwd=ts.ROOT, text=True).strip()
    report = dict(baseline=commit(args.baseline), candidate=commit(args.candidate), sides="tap positions and neural context on both sides", checks={})
    for split, make in (("dev", lambda: ts.panel("dev")), ("chat", ts.chat), ("chat-context", lambda: ts.chat(context=True)), ("swap", ts.swaps),
                        ("swap-slip", ts.swap_slips), ("umlaut", ts.umlauts)):
        rows = make()
        before, after = (ts.replay(rows, ref, ROWS, None, True) for ref in (args.baseline, args.candidate))
        report["checks"][split] = dict(rows=len(rows), panel_sha256=ts.panel_hash(rows), typed_with_shift=sum(not r.get("auto") and r["typed"] != r["typed"].lower() for r in rows),
                                       differing_output_or_reason=sum(b[0] != a[0] for b, a in zip(before, after, strict=True)))
    with open(args.output, "w", encoding="utf-8") as stream:
        json.dump(report, stream, indent=2)
        stream.write("\n")
    print({k: v["differing_output_or_reason"] for k, v in report["checks"].items()})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=["fit", "compare", "heldout", "unchanged", "reach"])
    parser.add_argument("output")
    parser.add_argument("--split")
    parser.add_argument("--baseline")
    parser.add_argument("--candidate")
    args = parser.parse_args()
    if args.command == "heldout":
        return heldout(args)
    if args.command == "reach":
        return reach(args)
    if args.command == "unchanged":
        return unchanged(args)
    rows = panel()
    lines = ts.replay(rows, None, CALL, None, True)
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ts.ROOT, text=True).strip()
    gate = Gate(rows, lines)
    chosen, table = gate.choose(gate.cv())
    size = {part: dict(rows=sum(r["part"] == part for r in rows), gate_rows=int((gate.part == part).sum()), clean=int(((gate.part == part) & gate.clean).sum()),
                       mistyped=int(((gate.part == part) & ~gate.clean).sum()), reading_right_on_mistyped=int(((gate.part == part) & ~gate.clean & gate.y).sum()))
            for part in PARTS}
    times = sorted(int(line[1]) for line in lines)
    report = dict(split="dev", parts=dict(natural="touch_space.shifted()", planted="touch_space.capitals()", cross="crossed()"), panel_sha256=ts.panel_hash(rows),
                  source_commit=head, folds="sentence", features=FEATURES, monotone=MONOTONE, ratio=RATIO, rows=size,
                  model=dict(trees=fit.TREES, depth=fit.DEPTH, learning_rate=fit.RATE, min_samples_leaf=50, l2=1.), threshold=chosen,
                  chosen=table[str(chosen)] if chosen else None, space_host_p95_ms=round(times[int(.95 * (len(times) - 1))] / 1e6, 3),
                  space_host_p99_ms=round(times[int(.99 * (len(times) - 1))] / 1e6, 3), cross_validation=table)
    if args.command == "fit":
        if chosen is None:
            raise SystemExit("no threshold within the ratio")
        m = model().fit(gate.x, gate.y)
        feature, threshold, leaf, baseline = fit.tables(m)
        expected = fit.probability(gate.x, feature, threshold, leaf, baseline)
        report["table_max_drift"] = float(np.abs(expected - m.predict_proba(gate.x)[:, 1]).max())
        (SRC / "CompoundGate.java").write_text(java(feature, threshold, leaf, baseline, head, chosen), encoding="utf-8")
        again = Gate(rows, ts.replay(rows, None, CALL, None, True))  # the app's own answers for the same rows must match the table
        report["java_python_max_difference"] = float(np.abs(again.app - expected).max()) if again.keep == gate.keep else None
        in_app = again.counts(again.app >= chosen)
        report["in_sample_with_the_written_table"] = dict(all=in_app, **{part: again.counts(again.app >= chosen, part) for part in PARTS})
    with open(args.output, "w", encoding="utf-8") as stream:
        json.dump(report, stream, indent=2)
        stream.write("\n")
    print("threshold", chosen, report["chosen"] and report["chosen"]["all"], "p95 ms", report["space_host_p95_ms"])


if __name__ == "__main__":
    main()
