"""Rest of the gap to Gboard on capitalized words (docs/research/grossschreibung-rest.md): measure the two rules for Shift words.

A  compoundUmlaut: two lexicon words as typed only block an umlaut compound when the head is a noun, English or ends in -en/-er/-ern.
B  umlaut(): a Shift word typed as a lower-case-only German lexicon word costs LOWER_SHIFT more (Kurze → Kürze).
Both act only on words begun with Shift in mid-sentence. Paired replay of the Space decision, tap positions and the neural
context on both sides, baseline commit against candidate commit. Only aggregate counts are written.

Panels (touch_space.py): "planted" = capitals(split) without a cap per kind, the kinds clean, umlaut and umlaut-meant at both
places (the start-* rows are controls and must not change); "natural" = shifted(split), capitalized words with real tap noise.
Counting, fixed before test23u was read (registry satz-heldout-registry, 09.12.2026): over the shift rows of both panels
R = repairs the candidate gains minus those it loses; H = new harm only, not offset by harm that went away: every correctly typed
word the candidate newly replaces counts twice (the held-out has no name tags, so every one may be a name), every mistyped
word the candidate newly turns into a wrong word once (also a repair the baseline made, which then counts in R as lost too,
and a wrong word swapped for another wrong word: both on the safe side). Passed when R > 0, H <= R/20 and no start row changes.
Usage: python grossschreibung_rest.py <dev|test23u> out.json --baseline <commit> --candidate <commit>
"""
import argparse
import collections
import hashlib
import json

import touch_space as ts

KINDS = ("clean", "umlaut", "umlaut-meant")


def panels(split):
    planted = [r for r in ts.capitals(split, per_group=10 ** 6) if r["condition"].split("-", 1)[1] in KINDS]
    return dict(planted=planted, natural=ts.shifted(split))


def score(rows, before, after, condition_key):
    g = collections.defaultdict(collections.Counter)
    for r, b, a in zip(rows, before, after, strict=True):
        key = condition_key(r)
        c = g[key]
        t, typed = r["target"], r["typed"].lower()
        fb, fa = (None if o[0] == "-" else o[0].lower() for o in (b, a))
        c["rows"] += 1
        c["changed"] += b[0] != a[0]
        if typed == t:
            c["clean"] += 1
            c["baseline_false_on_clean"] += fb is not None
            c["candidate_false_on_clean"] += fa is not None
            c["new_false_on_clean"] += fa is not None and fa != fb
        else:
            c["mistyped"] += 1
            c["baseline_repaired"] += fb == t
            c["candidate_repaired"] += fa == t
            c["gained"] += fa == t and fb != t
            c["lost"] += fb == t and fa != t
            c["new_wrong_word"] += fa is not None and fa != t and fa != fb
    return {k: dict(sorted(v.items())) for k, v in sorted(g.items())}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("split", choices=["dev", "test23u"])
    p.add_argument("output")
    p.add_argument("--baseline", required=True)
    p.add_argument("--candidate", required=True)
    args = p.parse_args()
    report, R, H, start = dict(split=args.split, baseline=args.baseline, candidate=args.candidate, panels={}), 0, 0, 0
    for name, rows in panels(args.split).items():
        before = ts.replay(rows, args.baseline, ts.TAPS, None, True)
        after = ts.replay(rows, args.candidate, ts.TAPS, None, True)
        groups = score(rows, before, after, lambda r: f"{r['condition']}-{r['lang']}")
        for key, c in groups.items():
            if key.startswith("start-"):
                start += c["changed"]
            else:
                R += c.get("gained", 0) - c.get("lost", 0)
                H += 2 * c.get("new_false_on_clean", 0) + c.get("new_wrong_word", 0)
        report["panels"][name] = dict(rows=len(rows), panel_sha256=ts.panel_hash(rows), groups=groups)
    shift_rows = sum(c["rows"] for p_ in report["panels"].values() for k, c in p_["groups"].items() if not k.startswith("start-"))
    report["verdict"] = dict(R=R, H=H, allowed=R / 20, shift_rows=shift_rows, H_share_of_shift_rows=round(H / max(1, shift_rows), 6),
                             start_rows_changed=start, passed=R > 0 and H <= R / 20 and start == 0)
    with open(args.output, "w", encoding="utf-8") as f:
        json.dump(report, f, indent=2)
        f.write("\n")
    print(json.dumps(report["verdict"]))


if __name__ == "__main__":
    main()
