"""Desktop simulation of the daily practice focus (Issue #121) with synthetic writers.

Compiles the real PracticeSet.java with PracticeFocusSim.java (a Predictor stub supplies Predictor.norm only) and
compares, paired per writer, random daily sentences (before) with the focused choice (after).
Seeds 0-49 were the dev writers while the code was written; the report uses the held-out seeds given here
(default 1000 on). No constant was tuned on them.

    python app/everyday/practice_focus.py app/everyday/results/practice-focus/practice_focus.json
"""
import argparse, json, statistics, subprocess, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
STUB = """package ink.satz;
final class Predictor { static String norm(String text){return java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFC).toLowerCase(java.util.Locale.ROOT);} }
"""
FIELDS = ["seed", "group", "arm", "meetings", "slip_fixes", "key_bias_day", "pattern_day", "letters", "sentences",
          "focus_days", "targets", "false_targets", "nanos_per_day", "slip_meetings", "key_meetings"]


def run(first, writers, controls):
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        (tmp / "Predictor.java").write_text(STUB, encoding="utf-8")
        for name in ["app/src/ink/satz/PracticeSet.java", "app/everyday/PracticeFocusSim.java"]:
            (tmp / Path(name).name).write_bytes((ROOT / name).read_bytes())
        subprocess.run(["javac", "--release", "11", "-encoding", "UTF-8", "-d", tmp, *tmp.glob("*.java")], check=True)
        text = subprocess.check_output(["java", "-cp", tmp, "ink.satz.PracticeFocusSim", str(first), str(writers), str(controls)], text=True)
    rows = []
    for line in text.splitlines():
        values = line.split("\t")
        row = dict(zip(FIELDS, values))
        for key in FIELDS[3:]:
            row[key] = int(row[key])
        rows.append(row)
    return rows


def days(values, never):
    reached = [v for v in values if v >= 0]
    return {"reached": len(reached), "of": len(values), "median_day": statistics.median([v if v >= 0 else never for v in values]),
            "mean_day_reached": round(statistics.mean(reached), 2) if reached else None}


def summary(rows, group, arm, other):
    mine = [r for r in rows if r["group"] == group and r["arm"] == arm]
    paired = {r["seed"]: r for r in rows if r["group"] == group and r["arm"] == other}
    out = {"n": len(mine),
           "weak_spot_meetings_mean": round(statistics.mean(r["meetings"] for r in mine), 1),
           "slip_meetings_mean": round(statistics.mean(r["slip_meetings"] for r in mine), 1),
           "weak_key_taps_mean": round(statistics.mean(r["key_meetings"] for r in mine), 1),
           "slips_fixed_in_practice_mean": round(statistics.mean(r["slip_fixes"] for r in mine), 1),
           "letters_covered_min": min(r["letters"] for r in mine), "letters_covered_mean": round(statistics.mean(r["letters"] for r in mine), 2),
           "distinct_sentences_mean": round(statistics.mean(r["sentences"] for r in mine), 1),
           "focus_days_mean": round(statistics.mean(r["focus_days"] for r in mine), 2),
           "targets": sum(r["targets"] for r in mine), "false_targets": sum(r["false_targets"] for r in mine),
           "choice_ms_per_day_p95": round(sorted(r["nanos_per_day"] for r in mine)[int(.95 * (len(mine) - 1))] / 1e6, 3)}
    if group == "writer":
        out["key_bias_active"] = days([r["key_bias_day"] for r in mine], 14)
        out["slip_pattern_active"] = days([r["pattern_day"] for r in mine], 14)
        if arm == "focus":
            out["paired"] = {
                "meetings_ratio_median": round(statistics.median(r["meetings"] / max(1, paired[r["seed"]]["meetings"]) for r in mine), 3),
                "slip_meetings_ratio_median": round(statistics.median(r["slip_meetings"] / max(1, paired[r["seed"]]["slip_meetings"]) for r in mine), 3),
                "slip_meetings_ratio_max": round(max(r["slip_meetings"] / max(1, paired[r["seed"]]["slip_meetings"]) for r in mine), 3),
                "key_taps_ratio_median": round(statistics.median(r["key_meetings"] / max(1, paired[r["seed"]]["key_meetings"]) for r in mine), 3),
                "more_meetings": sum(r["meetings"] > paired[r["seed"]]["meetings"] for r in mine),
                "fewer_meetings": sum(r["meetings"] < paired[r["seed"]]["meetings"] for r in mine),
                "key_bias_earlier": sum(0 <= r["key_bias_day"] < (paired[r["seed"]]["key_bias_day"] if paired[r["seed"]]["key_bias_day"] >= 0 else 99) for r in mine),
                "key_bias_later": sum((r["key_bias_day"] if r["key_bias_day"] >= 0 else 99) > paired[r["seed"]]["key_bias_day"] >= 0 for r in mine),
                "pattern_earlier": sum(0 <= r["pattern_day"] < (paired[r["seed"]]["pattern_day"] if paired[r["seed"]]["pattern_day"] >= 0 else 99) for r in mine),
                "pattern_later": sum((r["pattern_day"] if r["pattern_day"] >= 0 else 99) > paired[r["seed"]]["pattern_day"] >= 0 for r in mine)}
    return out


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("output", type=Path)
    parser.add_argument("--first", type=int, default=1000)
    parser.add_argument("--writers", type=int, default=160)
    parser.add_argument("--controls", type=int, default=40)
    args = parser.parse_args()
    rows = run(args.first, args.writers, args.controls)
    commit = subprocess.check_output(["git", "rev-parse", "--short", "HEAD"], cwd=ROOT, text=True).strip()
    report = {"what": "Daily practice: random sentences (before) vs focus on own weak spots (after), synthetic writers, 14 days x 10 sentences",
              "evidence": "R (desktop simulation, synthetic writers; not measured on a phone)",
              "commit": commit, "seeds": [args.first, args.first + args.writers + args.controls - 1],
              "writers_with_weak_spots": args.writers, "control_writers_without": args.controls,
              "model": "slips 1-2 per writer at 8-20 % per chance, weak keys 1-2 with 0.22-0.34 key widths offset and wider scatter; "
                       "400 everyday taps and a 25 % chance per slip and day of an everyday fix in both arms",
              "writer": {arm: summary(rows, "writer", arm, other) for arm, other in [("random", "focus"), ("focus", "random")]},
              "control": {arm: summary(rows, "control", arm, other) for arm, other in [("random", "focus"), ("focus", "random")]}}
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
