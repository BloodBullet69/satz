"""The compound rule (SpaceCorrection.compoundTouch, CompoundGate) before and after a lexicon change, paired on one panel.

The replay of touch_space.py reads app/assets from the working tree, so each side needs its own tree:
    git worktree add --detach <old tree> <old commit>; git worktree add --detach <new tree> <new commit>
    python compound_lexicon_dump.py <old tree> old.pkl <split>; python compound_lexicon_dump.py <new tree> new.pkl <split>
    python compound_lexicon_pair.py old.pkl new.pkl <split> out.json <new tree>
The .pkl files hold typed words and stay outside the repository; out.json holds aggregate counts only. The table and its
threshold are the written ones on both sides, nothing is fit or tuned here (the dump of dev also keeps the cross-validation
steps of touch_space_compound.py for information)."""
import collections, json, pickle, sys
sys.path.insert(0, sys.argv[5] + "/app/everyday")
import touch_space_compound as tc
T = 0.945
old, new = (pickle.load(open(f, "rb")) for f in sys.argv[1:3])
SPLIT, OUT = sys.argv[3], sys.argv[4]
assert old["panel"] == new["panel"] and len(old["rows"]) == len(new["rows"])
rows = old["rows"]

def parse(line):
    c = line[0].split("|")
    fixed = None if c[0] == "-" else c[0].lower()
    if c[2] == "-":
        return fixed, c[1], None, None
    p = c[2].split(" ")
    return fixed, c[1], p[0], float(p[-1])

def side(lines):
    c = collections.Counter()
    for row, line in zip(rows, lines, strict=True):
        fixed, reason, reading, sure = parse(line)
        r, h = tc.weighted(row, fixed)
        c["all_repaired"] += r; c["all_harm"] += h
        c["gate_rows"] += reading is not None
        if reason == "COMPOUND_ACCEPTED":
            clean = row["typed"].lower() == row["target"]
            c["accepted"] += 1; c["repaired"] += r; c["harm"] += h
            c["false_on_clean"] += clean; c["wrong_word_for_mistyped"] += (not clean) and fixed != row["target"]
            c[row["part"] + "_repaired"] += r; c[row["part"] + "_harm"] += h
    return dict(sorted(c.items()))

def eszett_region(lines):
    c = collections.Counter()
    for row, line in zip(rows, lines, strict=True):
        fixed, reason, reading, sure = parse(line)
        if reading and "ß" in reading:
            right, clean = reading == row["target"], row["typed"].lower() == row["target"]
            c["readings"] += 1; c["reading_right"] += right
            if reason == "COMPOUND_ACCEPTED":
                c["accepted"] += 1; c["accepted_right"] += right and not clean; c["accepted_harm"] += tc.weighted(row, fixed)[1]
            else:
                c["declined"] += 1; c["declined_reading_right"] += right
    return dict(sorted(c.items()))

out = dict(split=SPLIT, old_commit=old.get("commit"), new_commit=new.get("commit"), panel_sha256=old["panel"], rows=len(rows), threshold=T,
           note="the written table, each side with its own app/assets, tap positions and neural context; repaired and harm of the rows CompoundGate accepted are the rule's additions on that side",
           old=side(old["lines"]), new=side(new["lines"]), readings_with_eszett_old=eszett_region(old["lines"]), readings_with_eszett_new=eszett_region(new["lines"]))
if "cv_table" in old:
    steps = lambda d: {t: (d["cv_table"][t]["all"]["repaired"], d["cv_table"][t]["all"]["harm"]) for t in sorted(d["cv_table"], reverse=True) if float(t) >= .93}
    out["cross_validation_repaired_and_harm_by_step"] = dict(old=dict(rule_threshold=old["cv_threshold"], steps=steps(old)), new=dict(rule_threshold=new["cv_threshold"], steps=steps(new)))
p = collections.Counter(); drift = []; examples = collections.defaultdict(list)
for row, a, b in zip(rows, old["lines"], new["lines"], strict=True):
    fa, ra, wa, sa = parse(a); fb, rb, wb, sb = parse(b)
    eszett = "ß" in row["target"] or "ß" in (wa or "") or "ß" in (wb or "") or "ß" in (fa or "") or "ß" in (fb or "")
    ca, cb = ra == "COMPOUND_ACCEPTED", rb == "COMPOUND_ACCEPTED"
    (r0, h0), (r1, h1) = tc.weighted(row, fa), tc.weighted(row, fb)
    if wa is not None and wb is not None and wa == wb:
        p["same_reading_both"] += 1; p["same_reading_other_probability"] += sa != sb
        if sa != sb: drift.append(abs(sa - sb))
        p["same_reading_crosses_threshold"] += (sa >= T) != (sb >= T)
    p["reading_only_old"] += wa is not None and wb is None; p["reading_only_new"] += wa is None and wb is not None
    p["reading_other_word"] += wa is not None and wb is not None and wa != wb
    if fa == fb and ra == rb:
        continue
    p["differing_output_or_reason"] += 1
    kind = ("compound_lost" if ca and not cb else "compound_gained" if cb and not ca else "compound_other_word" if ca and cb else "main_decision")
    key = kind + ("_eszett" if eszett else "")
    p[key] += 1; p[key + "_repair_delta"] += r1 - r0; p[key + "_harm_delta"] += h1 - h0
    if (kind != "main_decision" and len(examples[key]) < 12) or (h1 > h0 and kind != "main_decision"):
        examples[key].append((row["typed"], row["target"], fa, ra, wa, sa, fb, rb, wb, sb))
out["paired"] = dict(sorted(p.items()))
out["paired"]["same_reading_max_probability_difference"] = round(max(drift), 4) if drift else 0
json.dump(out, open(OUT, "w", encoding="utf-8"), indent=2); open(OUT, "a").write("\n")
print(json.dumps(out, indent=1))
for k, v in examples.items():
    print(k)
    for e in v: print("   ", e)
