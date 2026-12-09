"""Why does Satz miss repairs that Gboard 17 makes on gbv2? Desktop replay of the Space decision with a trace per case.

Analysis only. gbv2 is comparison-only: nothing here is tuned on it, and the counterfactual bar sweep at the end only sizes a lever.
Fetch refs/pull/161/head once for the frozen fixture and the recorded Gboard run (as gbv2_space.py), set KEYBOARD_CACHE as for
touch_space.py. Usage: python gbv2_diag.py --ref <commit> out.json   (a few seconds; only aggregate counts are written).

Every faulty case (groups stark, dreher, dreher_slip, umlaut) gets one cause, in this order:
  OK                  Satz repaired it
  A_lexikon_fehlt     the target is no lexicon word (compound, inflection, name)
  B_realwort          the typed letters are a lexicon word (real-word error, umlaut twin of a known word, known misspelling)
  D_gate_lehnt_ab     the decoder's best word is the target, but the gate or the umlaut margin declined it
  E_falscher_kandidat the decoder's best word is another one (or none)
  D2_ausgabe          best word is the target, replaced, but written with another capital than the target
Gboard's outcome per case comes from the recorded strips (analyze.py of the fixture, class "richtig").
"""
import argparse
import collections
import importlib.util
import json
import os
import subprocess
import tempfile
from pathlib import Path

import gbv2_space as g
import touch_space as space

FAULTY = g.ERROR_GROUPS
CALL = '''String tg=T.next();SpaceCorrection.Trace tr=new SpaceCorrection.Trace();
String fixed=model.correct(f[1],german,auto,Collections.emptySet(),f[2],tr,taps,false);String out0=fixed==null?"-":fixed;
String c=tr.first==null?"":tr.first.word;String sc=tr.first==null||tr.first.score==null?"":String.format(java.util.Locale.ROOT,"%.4f",tr.first.score);
String tl=tg.toLowerCase(java.util.Locale.ROOT);
String out=out0+"|"+tr.reason+"|"+c+"|"+sc+"|"+(model.known(f[1])?1:0)+"|"+(model.known(tl)?1:0);'''


def analyze_module():
    code = g.fixture("analyze.py").decode("utf-8")
    spec = importlib.util.spec_from_loader("gbv_analyze", loader=None)
    module = importlib.util.module_from_spec(spec)
    exec(compile(code, "analyze.py", "exec"), module.__dict__)
    return module


def gboard_right(items):
    """Per id: did Gboard 17 leave exactly the target in the field after Space (recorded run of PR #161)."""
    analyze = analyze_module()
    recs = {}
    with tempfile.TemporaryDirectory() as temp:
        paths = []
        for start in range(0, len(items), 160):
            path = Path(temp) / f"gb{start}.jsonl"
            path.write_bytes(g.fixture(f"results/raw/gboard17-gbv2-{start:04d}.jsonl"))
            paths.append(path)
        recs, _ = analyze.load_run(paths)
    right = {}
    for item in items:
        rec = recs.get(item["id"])
        right[item["id"]] = rec is not None and "error" not in rec and analyze.outcome(item, rec)[0] == item["target"]
    return right


def diagnose(ref):
    items, panel = g.rows()
    with tempfile.TemporaryDirectory() as temp:
        targets = Path(temp) / "targets.txt"
        targets.write_text("\n".join(i["target"] for i in items) + "\n", encoding="utf-8")
        os.environ["TARGETS"] = str(targets)
        harness = space.NEURAL_HARNESS.replace("public static void main", "static java.util.Scanner T;public static void main").replace(
            "try(Predictor", 'T=new java.util.Scanner(new java.io.File(System.getenv("TARGETS")),"UTF-8");try(Predictor', 1)
        saved, space.NEURAL_HARNESS = space.NEURAL_HARNESS, harness
        try:
            out = space.replay(panel, ref, CALL, neural=True)
        finally:
            space.NEURAL_HARNESS = saved
    rows = []
    for item, row, o in zip(items, panel, out, strict=True):
        rep, reason, cand, sure, typed_known, target_known = o[0].split("|")
        got = row["typed"] if rep == "-" else rep
        rows.append(dict(item=item, typed=row["typed"], rep=rep, got=got, reason=reason, cand=cand,
                         sure=float(sure) if sure else None, typed_known=typed_known == "1", target_known=target_known == "1"))
    return items, rows


def cause(r):
    target = r["item"]["target"]
    if r["got"] == target:
        return "OK"
    if not r["target_known"]:
        return "A_lexikon_fehlt"
    if r["typed_known"]:
        return "B_realwort"
    if r["cand"] and r["cand"].lower() == target.lower():
        return "D_gate_lehnt_ab" if r["rep"] == "-" else "D2_ausgabe"
    return "E_falscher_kandidat"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ref", required=True)
    parser.add_argument("out", type=Path)
    args = parser.parse_args()
    ref = subprocess.check_output(["git", "rev-parse", "--verify", args.ref + "^{commit}"], cwd=space.ROOT, text=True).strip()
    items, rows = diagnose(ref)
    gb = gboard_right(items)
    table = collections.defaultdict(collections.Counter)
    summary = collections.defaultdict(collections.Counter)
    sure_bins = collections.Counter()
    sweep = []
    for r in rows:
        item = r["item"]
        if item["group"] not in FAULTY:
            continue
        c = cause(r)
        capital = "capitalized" if item["target"][0].isupper() else "lowercase"
        for key in ("all", item["lang"], capital):
            s = summary[key]
            s["cases"] += 1
            s["satz_right"] += c == "OK"
            s["gboard_right"] += gb[item["id"]]
            s["only_gboard"] += c != "OK" and gb[item["id"]]
            s["only_satz"] += c == "OK" and not gb[item["id"]]
        table[c][item["group"]] += 1
        table[c]["all"] += 1
        table[c]["gboard_right"] += gb[item["id"]]
        if c == "D_gate_lehnt_ab" and r["sure"] is not None:
            b = [.5, .8, .9, .935, .97, .98]
            label = "<0.5" if r["sure"] < .5 else next(f"{lo}-{hi}" for lo, hi in zip(b, b[1:] + [1.0]) if lo <= r["sure"] < hi)
            sure_bins[(capital, label)] += 1
    # Counterfactual sizing only (not a measurement of a variant): Shift words whose best word the gate declined between a lower bar and 0.98.
    for bar in (.97, .95, .935, .90):
        gained = wrong = controls = 0
        for r in rows:
            item = r["item"]
            if not r["typed"][:1].isupper() or r["reason"] != "TOUCH_DECLINED" or r["sure"] is None or not bar <= r["sure"] < .98:
                continue
            if item["group"] in FAULTY:
                if r["cand"].lower() == item["target"].lower():
                    gained += 1
                else:
                    wrong += 1
            elif r["cand"].lower() != r["typed"].lower():
                controls += 1
        sweep.append(dict(bar=bar, newly_right=gained, wrong_word_for_typo=wrong, changed_controls=controls))
    report = dict(commit=ref, fixture=g.FIXTURE, sha256=g.DIGEST,
                  summary={k: dict(v) for k, v in summary.items()},
                  cause={k: dict(v) for k, v in sorted(table.items())},
                  declined_by_sure={f"{k[0]} {k[1]}": v for k, v in sorted(sure_bins.items())},
                  counterfactual_shift_bar=sweep)
    args.out.write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
