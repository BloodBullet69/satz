"""Paired desktop replay for Issue #279: the same code with the lexicon before and after app/tools/eszett_prior.py.

The after side runs the working tree's Predictor and SpaceCorrection with the assets of --after, the before side the
code of --ref (default: the working tree too) with the assets of --before (each directory holds lex.pack and lang.share;
context.onnx comes from app/assets). The panels:
  space:<split>  touch_space.py's panels (dev, chat, crate, swap, umlaut, shift, capitals): the Space decision with tap positions.
  eszett         every word group eszett_prior.py moves (ß forms and their ss spelling), typed without context by the dev
                 writers of touch_space.py under both noise levels, in three kinds: "sz" (a ß form, ß by long press),
                 "sz_via_ss" (a ß form typed as ss, as without long press), "ss" (the ss spelling meant, as in Switzerland).
                 Space decision and strip after every tap. Strip metrics per prefix: the target among the three suggestions
                 (top3), the target first (top1), any word with ß shown (sz_shown), and for the ß kinds whether the ss
                 spelling is shown (ss_shown).
  reform         the ss spelling of every German group whose sentences use ss at least 3 times as often (dass, muss, Fluss),
                 typed like eszett: their old ß spellings must not come into the strip (sz_shown).
  sample         the prefixes of Issue #279 with their context, strip only; with --show the strips are printed (public words).
The touch panels read UD German-GSD/English-EWT train and TSI writers 01-08 (dev). No threshold is chosen here: RATIO in
eszett_prior.py was fixed before this replay (from SwipeWords, PR #267). Only aggregate counts are written.
Usage: python eszett_replay.py --before DIR --after DIR [--ref COMMIT] --panel space:dev|eszett|sample [--show] out.json
"""
import argparse
import collections
import json
import os
import random
import subprocess
import sys
from pathlib import Path

import numpy as np

import context_bench as cb
import fuzzy_replay as base
import touch_bench as bench
import touch_space as space

ROOT = base.ROOT
sys.path.insert(0, str(ROOT / "app/tools"))
import eszett_prior  # noqa: E402

ASSETS = None


def run_panel(tmp, panel, harness, ref=None):
    """fuzzy_replay.run_panel with the assets of ASSETS (context_bench's AssetManager)."""
    for name in ("Predictor", "EditorMemory", "SpaceCorrection", "FuzzyRepair", "WordMemory"):
        path = base.SRC / (name + ".java")
        if ref:
            code = subprocess.run(["git", "show", f"{ref}:{path.as_posix()}"], cwd=ROOT, capture_output=True).stdout
            if code:
                (tmp / path.name).write_bytes(code)
        elif (ROOT / path).exists():
            (tmp / path.name).write_bytes((ROOT / path).read_bytes())
    (tmp / "RepairReplay.java").write_text(harness, encoding="utf-8")
    base.android_stubs(tmp)
    base.memory_stubs(tmp)
    (tmp / "AssetManager.java").write_text(cb.ASSETS)
    cp = os.pathsep.join(map(str, [tmp, base.CACHE / "phase3/build/satz.jar", base.CACHE / "phase2/ort/classes.jar"]))
    subprocess.run(["javac", "--release", "11", "-nowarn", "-encoding", "UTF-8", "-cp", cp, "-d", tmp, *tmp.glob("*.java")], cwd=ROOT, check=True)
    return subprocess.check_output(["java", f"-Dbench.assets={ASSETS}", "-cp", cp, "ink.satz.RepairReplay", panel], cwd=ROOT, text=True).splitlines()


base.run_panel = run_panel


def space_rows(split):
    named = {"crate": space.misspelled, "chat": space.chat, "swap": space.swaps, "umlaut": space.umlauts,
             "shift": space.shifted, "capitals": space.capitals}
    return named[split]() if split in named else space.panel(split)


def space_replay(rows, assets, ref=None):
    global ASSETS
    ASSETS = assets
    return space.replay(rows, ref, space.TAPS)


def moved_groups(before):
    data = (Path(before) / "lex.pack").read_bytes()
    words, b0, p0 = eszett_prior.layout(data)
    n = len(words)
    shares = (Path(before) / "lang.share").read_bytes()[4:4 + n]
    base_ = np.frombuffer(data[b0:b0 + 4 * n], ">f4").astype(np.float64)
    prior = np.frombuffer(data[p0:p0 + 4 * n], ">f4")
    return eszett_prior.shift(words, base_, prior, shares)[2]


def eszett_rows(before):
    pools = bench.offsets(space.WRITERS["dev"])
    geo, rows = bench.Geometry("de"), []
    for g in moved_groups(before):
        for kind, target, spelled in [("sz", f, f) for f in g["forms"]] + [("sz_via_ss", f, g["ss"]) for f in g["forms"]] + [("ss", g["ss"], g["ss"])]:
            seed = space.SALT + "eszett" + kind + target
            writer = sorted(pools)[int.from_bytes(seed.encode()[:8], "big") % len(pools)]
            for condition, scale in bench.CONDITIONS.items():
                rng = random.Random(seed + condition)
                typed, taps = bench.type_word(spelled, geo, pools[writer], scale, rng)
                rows.append(dict(lang="de", condition=f"{kind}-{condition}", group=kind, target=target, spelled=spelled, ss=g["ss"],
                                 typed=typed, taps=taps, name=False, foreign=False, history=""))
    return rows


def reform_rows(before):
    """The ss spelling of every German group whose sentences use ss at least RATIO times as often as ß (dass, muss, Fluss):
    the reform words, whose old ß spellings (daß, muß, Fluß) must not come into the strip."""
    data = (Path(before) / "lex.pack").read_bytes()
    words, b0, p0 = eszett_prior.layout(data)
    n = len(words)
    shares = (Path(before) / "lang.share").read_bytes()[4:4 + n]
    base_ = np.frombuffer(data[b0:b0 + 4 * n], ">f4")
    ids = {w: i for i, w in enumerate(words)}
    groups = collections.defaultdict(list)
    for i, w in enumerate(words):
        if "ß" in w:
            groups[w.replace("ß", "ss")].append(i)
    pools = bench.offsets(space.WRITERS["dev"])
    geo, rows = bench.Geometry("de"), []
    for ss, forms in sorted(groups.items()):
        s = ids.get(ss)
        if s is None or eszett_prior.share_of(shares[s]) >= .5 or base_[s] <= 0 or base_[s] < eszett_prior.RATIO * sum(base_[i] for i in forms):
            continue
        seed = space.SALT + "reform" + ss
        writer = sorted(pools)[int.from_bytes(seed.encode()[:8], "big") % len(pools)]
        for condition, scale in bench.CONDITIONS.items():
            typed, taps = bench.type_word(ss, geo, pools[writer], scale, random.Random(seed + condition))
            rows.append(dict(lang="de", condition=f"reform-{condition}", group="reform", target=ss, spelled=ss, ss=ss,
                             typed=typed, taps=taps, name=False, foreign=False, history=""))
    return rows


def strip_facts(row, out):
    strips = [s.split("|")[:3] if s else [] for s in out[1:-1]]
    f = collections.Counter()
    for k in range(1, min(len(row["typed"]), len(strips) - 1) + 1):
        if k >= len(row["target"]):
            break
        s = strips[k]
        f["prefixes"] += 1
        f["top3"] += row["target"] in s
        f["top1"] += bool(s) and s[0] == row["target"]
        f["sz_shown"] += any("ß" in w for w in s)
        if row["group"] not in ("ss", "reform"):
            f["ss_shown"] += row["ss"] in s
            f["ss_before_target"] += row["ss"] in s and (row["target"] not in s or s.index(row["ss"]) < s.index(row["target"]))
    return f


def strip_compare(rows, before, after):
    out = collections.defaultdict(collections.Counter)
    for row, b, a in zip(rows, before, after, strict=True):
        fb, fa = strip_facts(row, b), strip_facts(row, a)
        g = out[row["condition"]]
        for k in set(fb) | set(fa):
            g[f"{k}_baseline"] += fb[k]
            g[f"{k}_candidate"] += fa[k]
    return {k: dict(sorted(v.items())) for k, v in sorted(out.items())}


SAMPLE = [("", "ausse"), ("ich wohne in der", "stras"), ("das", "heis"), ("ich", "weis"), ("wir spielen heute", "fuss"),
          ("das haus ist sehr", "gro"), ("es macht", "spa"), ("er sitzt", "draus"), ("", "stra"), ("", "fu"), ("", "hei"),
          ("", "wei"), ("", "grü"), ("", "drau"), ("ich gehe", "schlies"), ("das ist", "regelmäs"),
          # review of PR #281: reform words whose old ß spelling must stay out of the strip
          ("ich glaube", "dass"), ("ich", "muss"), ("der", "fluss"), ("das", "schloss"), ("ich", "wusste"), ("ein", "biss"),
          ("die", "masse"), ("das ist", "unfassb"), ("ein", "schlussw"), ("ich habe es", "gemusst")]


def sample_rows():
    geo = bench.Geometry("de")
    rows = []
    for history, prefix in SAMPLE:
        typed, taps = bench.type_word(prefix, geo, [(0.0, 0.0)], 0.0, random.Random(0))
        rows.append(dict(lang="de", condition="sample", group="sample", target=prefix, typed=typed, taps=taps, history=history))
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--before", required=True)
    parser.add_argument("--after", required=True)
    parser.add_argument("--panel", required=True)
    parser.add_argument("--ref", help="code of the before side (default: the working tree on both sides)")
    parser.add_argument("--show", action="store_true")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    result = dict(panel=args.panel, before_code=args.ref or "working tree", code=subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip(),
                  code_dirty=bool(subprocess.check_output(["git", "status", "--porcelain", "app/src"], cwd=ROOT, text=True).strip()),
                  before={n: bench.hashlib.sha256((Path(args.before) / n).read_bytes()).hexdigest() for n in ("lex.pack", "lang.share")},
                  after={n: bench.hashlib.sha256((Path(args.after) / n).read_bytes()).hexdigest() for n in ("lex.pack", "lang.share")})
    if args.panel.startswith("space:"):
        rows = space_rows(args.panel[6:])
        b, a = space_replay(rows, args.before, args.ref), space_replay(rows, args.after)
        result.update(panel_sha256=space.panel_hash(rows), changed=sum(x[0] != y[0] for x, y in zip(b, a)),
                      groups=space.aggregate(rows, b, a))
        if args.show:
            for r, x, y in zip(rows, b, a):
                if x[0] != y[0]:
                    print(r["condition"], r["lang"], repr(r["typed"]), "->", x[0], "|", y[0], "target", r["target"])
    elif args.panel in ("eszett", "reform", "sample"):
        rows = eszett_rows(args.before) if args.panel == "eszett" else reform_rows(args.before) if args.panel == "reform" else sample_rows()
        b = cb.replay(rows, ref=args.ref, assets=args.before)
        a = cb.replay(rows, assets=args.after)
        if args.panel in ("eszett", "reform"):
            sb, sa = space_replay(rows, args.before, args.ref), space_replay(rows, args.after)
            result.update(words=len(rows), strip=strip_compare(rows, b, a), space=space.aggregate(rows, sb, sa),
                          space_changed=sum(x[0] != y[0] for x, y in zip(sb, sa)))
            if args.show:
                for r, x, y in zip(rows, sb, sa):
                    if x[0] != y[0]:
                        print(r["condition"], repr(r["typed"]), "->", x[0], "|", y[0], "target", r["target"])
        else:
            result.update(rows=[dict(context=r["history"], typed=r["typed"], before=x[-2].split("|")[:3], after=y[-2].split("|")[:3])
                                for r, x, y in zip(rows, b, a)])
            if args.show:
                for r in result["rows"]:
                    print(f"({r['context']}) {r['typed']}: {' / '.join(r['before'])}  ->  {' / '.join(r['after'])}")
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
