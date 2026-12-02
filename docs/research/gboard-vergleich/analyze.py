"""Evaluate harness runs of the Gboard comparison.

usage: python analyze.py gbv1.jsonl NAME=run1.jsonl[,run1b.jsonl] NAME=... > summary.json
Prints a JSON summary; tables for the report come from report_tables.py.
"""
import json, re, statistics, sys
from collections import defaultdict

GBOARD_CONTROLS = {"Funktionsmenü öffnen", "Spracheingabe verwenden", "Sticker-Tastatur", "GIF-Tastatur", "Zwischenablage",
                   "Einstellungen", "Design-Einstellungen", "Open features menu", "Use voice typing", "Emoji-Taste"}

def slots(strip):
    """The three word slots of the suggestion strip, left to right."""
    if any(s.startswith("Suggest ") for s in strip):
        return [s[len("Suggest "):] for s in strip if s.startswith("Suggest ")][:3]
    words = []
    for s in strip:
        if s in GBOARD_CONTROLS or s.startswith("emoji ") or not re.search(r"\w", s): continue
        if s in ("Tools", "Clipboard", "Emoji", "Snippets", "Layout", "Cursor", "Settings", "Private", "Microphone"): continue
        words.append(s)
    return words[:3]

def load_run(paths):
    recs = {}; heads = []
    for p in paths:
        for line in open(p, encoding="utf-8"):
            if not line.strip(): continue
            r = json.loads(line)
            if "geometry" in r: heads.append(r); continue
            recs[r["id"]] = r          # a later chunk overrides an earlier attempt of the same item
    return recs, heads

def pct(xs, q):
    xs = sorted(xs)
    if not xs: return None
    k = max(0, min(len(xs) - 1, int(round(q / 100 * (len(xs) - 1)))))
    return xs[k]

def outcome(item, rec):
    ctx = item["context"]; text = rec.get("text", ""); before = rec.get("before", "")
    res = text[len(ctx):] if text.startswith(ctx) else (text.split() or [""])[-1]
    shown = before[len(ctx):] if before.startswith(ctx) else (before.split() or [""])[-1]
    res = res.strip(); shown = shown.strip()
    return res, shown

def main():
    sys.stdout.reconfigure(encoding="utf-8")
    items = {}
    for line in open(sys.argv[1], encoding="utf-8"):
        it = json.loads(line); items[it["id"]] = it
    runs = {}
    for arg in sys.argv[2:]:
        name, paths = arg.split("=", 1); runs[name] = load_run(paths.split(","))
    summary = {"items": len(items), "runs": {}}
    per_item = defaultdict(dict)
    for name, (recs, heads) in runs.items():
        g = defaultdict(lambda: defaultdict(int)); lat = defaultdict(list); strip_at = defaultdict(lambda: defaultdict(lambda: [0, 0]))
        saved = defaultdict(lambda: [0, 0]); errors = 0; missing = 0
        for iid, it in items.items():
            r = recs.get(iid)
            if r is None: missing += 1; continue
            if "error" in r: errors += 1; continue
            res, shown = outcome(it, r)
            tgt = it["target"]; grp = it["group"]
            keys = [grp, grp + ":" + it["lang"]] + ([grp + ":umlaut"] if it["umlaut"] else [])
            exact = res == tgt; ci = res.lower() == tgt.lower()
            # What a keyboard without any correction would have produced: the letters the taps landed on.
            literal = it["landed"]
            if exact: cls = "richtig"
            elif ci: cls = "nur_gross_klein"
            elif grp in ("tippfehler", "dreher"): cls = "stehen_gelassen" if res.lower() == literal else "falsches_wort"
            elif it["umlaut"] and res.lower() == literal: cls = "umlaut_nicht_ergaenzt"
            else: cls = "falsch_ersetzt"      # a correctly typed word came out as a different word
            per_item[iid][name] = {"res": res, "shown": shown, "cls": cls}
            for k in keys:
                g[k]["n"] += 1; g[k][cls] += 1
                if res != shown: g[k]["leertaste_aendert"] += 1
            letters = [t for t in r["taps"] if not t.get("shift")]
            for t in letters:
                if t.get("ms", -1) >= 0: lat["tap_field"].append(t["ms"])
                if "stripMs" in t: lat["tap_strip"].append(t["stripMs"])
            if r.get("spaceMs", -1) >= 0: lat["space_field"].append(r["spaceMs"]); lat["space_final"].append(r["spaceFinalMs"])
            # strip: target among the three slots after n letters (n counts letter taps, Shift excluded)
            first = None
            for n, t in enumerate(letters, 1):
                s = slots(t.get("strip", []))
                hit = tgt in s
                if hit and first is None: first = n
                for k in keys:
                    if n < len(letters):
                        strip_at[k][n][0] += 1; strip_at[k][n][1] += hit
                    if n == len(letters):
                        strip_at[k]["ende"][0] += 1; strip_at[k]["ende"][1] += hit
            for k in keys:
                # letters saved if the word is tapped in the strip as soon as it appears (plus the space it brings)
                saved[k][0] += len(letters); saved[k][1] += (len(letters) - first) if first is not None else 0
        out = {"errors": errors, "missing": missing, "groups": {}, "latency_ms": {}, "heads": [{k: h[k] for k in ("ime", "sdk", "from", "to", "settle")} for h in heads]}
        for k, v in sorted(g.items()):
            d = dict(v); n = d["n"]
            d["anteil_richtig"] = round(d.get("richtig", 0) / n, 4)
            d["strip_top3"] = {str(m): {"n": a, "treffer": b, "anteil": round(b / a, 4) if a else None} for m, (a, b) in sorted(strip_at[k].items(), key=lambda x: (str(x[0]) == "ende", x[0] if x[0] != "ende" else 0)) if m == "ende" or m <= 5}
            d["buchstaben_gespart"] = round(saved[k][1] / saved[k][0], 4) if saved[k][0] else None
            out["groups"][k] = d
        for k, xs in lat.items():
            out["latency_ms"][k] = {"n": len(xs), "p50": pct(xs, 50), "p95": pct(xs, 95), "max": max(xs) if xs else None}
        summary["runs"][name] = out
    names = list(runs)
    if len(names) >= 2:
        a, b = names[0], names[1]; pair = defaultdict(lambda: defaultdict(int))
        for iid, d in per_item.items():
            if a in d and b in d:
                grp = items[iid]["group"]
                ra, rb = d[a]["cls"] == "richtig", d[b]["cls"] == "richtig"
                pair[grp]["beide" if ra and rb else a + "_allein" if ra else b + "_allein" if rb else "keiner"] += 1
        summary["paarweise_richtig"] = {k: dict(v) for k, v in pair.items()}
    summary["examples"] = {iid: {"group": items[iid]["group"], "target": items[iid]["target"], "typed": items[iid]["landed"], **d} for iid, d in list(per_item.items())}
    json.dump(summary, sys.stdout, ensure_ascii=False, indent=1)

if __name__ == "__main__":
    main()
