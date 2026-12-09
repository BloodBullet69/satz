"""One side of compound_lexicon_pair.py: replay a split's panel of touch_space_compound.py in one working tree (its sources and
its app/assets) and keep the lines. Only for dev are the cross-validation steps kept too; no model is fit on any other split."""
import pickle, subprocess, sys
sys.path.insert(0, sys.argv[1] + "/app/everyday")
import touch_space as ts, touch_space_compound as tc
split = sys.argv[3]
rows = tc.panel(split)
lines = ts.replay(rows, None, tc.CALL, None, True)
out = dict(rows=rows, lines=lines, panel=ts.panel_hash(rows), commit=subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=sys.argv[1], text=True).strip())
if split == "dev":
    gate = tc.Gate(rows, lines)
    out["cv_threshold"], out["cv_table"] = gate.choose(gate.cv())
pickle.dump(out, open(sys.argv[2], "wb"))
print(sys.argv[1], split, len(rows), out["panel"])
