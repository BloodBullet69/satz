"""Where the Space decision loses words with several mistapped letters (research for issues #59 and #61).

Types panels of touch_space.py through the working tree's SpaceCorrection and reports, per number of letters that
landed on a wrong key, how far each word gets: the target is among the decoder's finished words, it is the gate's
candidate, the gate replaces. Dev-type analysis only; nothing here is a held-out measurement.

Panels:
  dev     the dev panel of touch_space.py (real TSI tap offsets, conditions normal and fuzzy)
  forced  words of dev sentences with exactly k mistapped letters at chosen positions: the taps of those letters are
          redrawn from the writer's own offsets until they land on another letter key, all other taps until they hit.
          --positions 0,1,3 is the case of first, second and fourth letter wrong; --errors k draws k random
          positions. Words shorter than the last position are skipped.
Only aggregate counts are written; no typed or target text is recorded.
Usage: KEYBOARD_CACHE=<cache> python touch_multi.py dev|forced [--positions 0,1,3 | --errors 3] [--scale 1.0]
       [--neural] [--patch NAME=VALUE ...] [--clean FALSE_COST,WRONG_COST|off] out.json
--patch replaces a static constant of TouchDecoder (SIGMA_X, SIGMA_Y, EDIT, KEEP) on the fly, for what-if runs.
--clean replaces the two costs of SpaceGateClean (the second question of the Space decision), "off" switches it off.
"""
import argparse
import collections
import hashlib
import json
import random
import re
import subprocess
import tempfile
from pathlib import Path

import fuzzy_replay as base
import touch_bench as bench
import touch_space as space

ROOT = base.ROOT
SALT = "satz-touch-multi-2026-12-03:"

DIAG = """SpaceCorrection.Trace trace=new SpaceCorrection.Trace();
                String fixed=model.correct(f[1],german,false,Collections.emptySet(),f[2],trace,taps,false);
                String p=f[1].toLowerCase(Locale.ROOT);
                String out=(fixed==null?"-":fixed)+"\\t"+trace.reason+"\\t"+(trace.first==null?"-":trace.first.word)+"\\t"+(trace.first==null||trace.first.score==null?-1:trace.first.score);
                int place=-1;double targetCost=-1,literalCost=-1;
                boolean ok=taps.size()==p.length()&&!p.isEmpty();
                for(int i=0;ok&&i<p.length();i++)if(TouchDecoder.SYMBOLS.indexOf(p.charAt(i))<0)ok=false;
                if(ok){
                    double[][] cost=TouchDecoder.costs(p,taps,german,false,null);
                    List<Double> totals=new ArrayList<>();
                    List<String> found=predictor.touch().whole(cost,TouchDecoder.KEEP,totals);
                    place=found.indexOf(f[4]);
                    if(f[4].length()==p.length()){targetCost=TouchDecoder.tapCost(cost,f[4]);if(targetCost==Double.MAX_VALUE)targetCost=-1;}
                    literalCost=0;for(int t=0;t<p.length();t++)literalCost+=cost[t][TouchDecoder.SYMBOLS.indexOf(p.charAt(t))];
                }
                out+="\\t"+place+"\\t"+targetCost+"\\t"+literalCost;"""


def sequences(writers):
    """Per writer, the letter taps of every TSI trial in the order they were typed: offsets in key units from the aimed key.

    touch_bench.offsets() pools a writer's taps, so every simulated tap is an independent draw. Runs of consecutive real
    taps keep whatever burstiness real typing has. On the dev writers that is little: the panel typed from runs holds
    8 % more words with three mistapped letters and 20 % more with four or more than the panel of independent draws
    (docs/research/starke-vertipper.md)."""
    import csv
    keys = json.loads(bench.read(*bench.TSI[2:]).read_text())["keys_info"]
    trials = collections.defaultdict(lambda: collections.defaultdict(list))
    with bench.read(*bench.TSI[:2]).open(newline="", encoding="utf-8") as stream:
        for tap in csv.DictReader(stream):
            key = keys.get(tap["ref_char"])
            if tap["participant_id"] not in writers or tap["ref_char"] not in bench.ALPHABET or not key:
                continue
            dx = (float(tap["first_frame_touch_x"]) - key["key_center_x"]) / key["key_width"]
            dy = (float(tap["first_frame_touch_y"]) - key["key_center_y"]) / key["key_height"]
            if abs(dx) < 2.5 and abs(dy) < 2.5:
                trials[tap["participant_id"]][tap["task_id"], tap["trial_id"]].append((dx, dy))
    return {w: [t for _, t in sorted(trials[w].items()) if t] for w in writers}


def type_word_seq(word, geo, trials, scale, rng):
    """touch_space.type_word with the offsets of consecutive real taps instead of independent draws."""
    letters = list(word)
    i = 0
    while i + 1 < len(letters):
        if letters[i] != letters[i + 1] and rng.random() < space.SWAP:
            letters[i], letters[i + 1] = letters[i + 1], letters[i]
            i += 1
        i += 1
    run, at = rng.choice(trials), 0
    at = rng.randrange(len(run))
    typed, taps = [], []
    for c in letters:
        if c in bench.LITERAL:
            typed.append(c); taps.append(c); continue
        if rng.random() < bench.OMIT:
            continue
        for _ in range(2 if rng.random() < bench.DOUBLE else 1):
            if at >= len(run):
                run, at = rng.choice(trials), 0
            dx, dy = run[at]; at += 1
            cx, cy = geo.centre[c]
            x, y = cx + dx * scale * geo.unit[[r for r, row in enumerate(geo.rows) if c in row][0]], cy + dy * scale
            letter = geo.hit(x, y)
            if letter:
                typed.append(letter); taps.append((x, y))
    return "".join(typed), taps


def panel_seq(split, trials=None):
    """The panel of touch_space.panel() (same sentences, writers and conditions) typed with runs of consecutive real taps."""
    trials = trials or sequences(space.WRITERS[split])
    rows = []
    for lang in ("de", "en"):
        geo, count = bench.Geometry(lang), 0
        for sentence in space.sentences(split, lang):
            if count >= space.WORDS_PER_LANG[split]:
                break
            seed = space.SALT + lang + " ".join(w[0] for w in sentence)
            writer = sorted(trials)[int(hashlib.sha256(seed.encode()).hexdigest(), 16) % len(trials)]
            history = []
            for token, upos, typo, foreign in sentence:
                word = token.lower()
                if not typo and re.fullmatch(r"[a-zäöüß]+", word) and len(word) <= 24 and (lang == "de" or not bench.LITERAL & set(word)):
                    for condition, scale in bench.CONDITIONS.items():
                        rng = random.Random(SALT + seed + condition + str(len(history)))
                        typed, taps = type_word_seq(word, geo, trials[writer], scale, rng)
                        rows.append(dict(lang=lang, condition=condition, target=word, typed=typed, taps=taps, name=upos == "PROPN",
                                         foreign=foreign, block=len(rows) // 800, history=bench.context_of(" ".join(history))))
                    count += 1
                history.append(token)
    return rows


def forced(positions=None, errors=None, scale=1.0, per_lang=6000, pools=None):
    """Dev words with exactly the wanted letters on a wrong key, by rejection sampling from the writer's real offsets."""
    pools = pools or bench.offsets(space.WRITERS["dev"])
    rows = []
    for lang in ("de", "en"):
        geo, count = bench.Geometry(lang), 0
        for sentence in space.sentences("dev", lang)[3::7]:  # other sentences than the swap check
            if count >= per_lang:
                break
            seed = SALT + lang + " ".join(w[0] for w in sentence)
            writer = sorted(pools)[int(hashlib.sha256(seed.encode()).hexdigest(), 16) % len(pools)]
            history = []
            for token, upos, typo, foreign in sentence:
                word = token.lower()
                need = (max(positions) + 1) if positions else max(4, errors + 1)
                if not typo and re.fullmatch(r"[a-z]+", word) and need <= len(word) <= 24:
                    rng = random.Random(seed + str(len(history)) + str(positions) + str(errors) + str(scale))
                    wrong = set(positions) if positions else set(rng.sample(range(len(word)), errors))
                    typed, taps, ok = [], [], True
                    for i, c in enumerate(word):
                        cx, cy = geo.centre[c]
                        unit = geo.unit[[r for r, row in enumerate(geo.rows) if c in row][0]]
                        for _ in range(400):
                            dx, dy = rng.choice(pools[writer])
                            x, y = cx + dx * scale * unit, cy + dy * scale
                            letter = geo.hit(x, y)
                            if letter and (letter != c) == (i in wrong):
                                typed.append(letter); taps.append((x, y)); break
                        else:
                            ok = False
                            break
                    if ok:
                        rows.append(dict(lang=lang, condition=f"forced-{len(wrong)}", target=word, typed="".join(typed), taps=taps, name=upos == "PROPN",
                                         foreign=foreign, block=0, history=bench.context_of(" ".join(history))))
                        count += 1
                history.append(token)
    return rows


def replay(rows, neural=False, patches=(), clean=None):
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        path = tmp / "panel.tsv"
        path.write_text("".join(f"{r['lang']}\t{r['typed']}\t{r['history']}\t{space.serialize(r)}\t{r['target']}\n" for r in rows), encoding="utf-8")
        for name in ("TouchDecoder", "LetterGeometry", "SpaceGate", "SpaceGateContext", "SpaceGateClean", "SpaceGateCleanContext", "ShiftGate", "ShiftGateContext", "TouchModel"):
            code = (ROOT / base.SRC / (name + ".java")).read_text(encoding="utf-8")
            if name == "SpaceGateClean" and clean:
                code, changed = re.subn(r"static final double FALSE_COST=[0-9.]+,WRONG_COST=[0-9.]+;", f"static final double FALSE_COST={clean[0]},WRONG_COST={clean[1]};", code)
                if changed != 1:
                    raise ValueError("SpaceGateClean costs not found")
            if name == "TouchDecoder":
                for patch in patches:
                    key, value = patch.split("=")
                    code, changed = re.subn(rf"\b{key}\s*=\s*[0-9.]+", f"{key}={value}", code, count=1)
                    if changed != 1:
                        raise ValueError(f"constant {key} not found")
            (tmp / (name + ".java")).write_text(code, encoding="utf-8")
        harness = (space.NEURAL_HARNESS if neural else space.HARNESS).replace("CALL", DIAG)
        return [line.split("\t") for line in base.run_panel(tmp, path, harness)]


def errors_of(row):
    typed, target = row["typed"], row["target"]
    if len(typed) != len(target):
        return "length"
    n = sum(a != b for a, b in zip(typed, target))
    return str(n) if n < 4 else "4+"


def aggregate(rows, outputs):
    groups = collections.defaultdict(collections.Counter)
    for row, out in zip(rows, outputs, strict=True):
        fixed, reason, cand, sure, place, target_cost, literal_cost = out[0], out[1], out[2], float(out[3]), int(out[4]), float(out[5]), float(out[6])
        kind = errors_of(row)
        size = "short" if len(row["target"]) <= 3 else "mid" if len(row["target"]) <= 6 else "long"
        for key in (f"{row['condition']}/errors={kind}", f"{row['condition']}/errors={kind}/{size}", f"all/errors={kind}"):
            g = groups[key]
            g["words"] += 1
            fixed_word = None if fixed == "-" else fixed.lower()
            if kind == "0":
                g["replaced_wrongly"] += fixed_word is not None
                continue
            g["repaired"] += fixed_word == row["target"]
            g["wrong_word"] += fixed_word is not None and fixed_word != row["target"]
            g["target_in_decoder_list"] += place >= 0
            g["target_first_in_decoder_list"] += place == 0
            g["target_is_gate_candidate"] += cand == row["target"]
            g["rules_settled_before_gate"] += reason not in ("TOUCH_ACCEPTED", "TOUCH_DECLINED")
            if cand == row["target"] and fixed_word != row["target"] and reason == "TOUCH_DECLINED":
                g["declined_sure_" + ("<0.5" if sure < .5 else "<0.8" if sure < .8 else "<0.9" if sure < .9 else "<0.95" if sure < .95 else ">=0.95")] += 1
            if target_cost >= 0:
                g["target_tap_cost_sum_x10"] += round(10 * target_cost)
                g["target_tap_cost_n"] += 1
    return {key: dict(sorted(g.items())) for key, g in sorted(groups.items())}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("panel", choices=["dev", "dev-seq", "forced"])
    parser.add_argument("--positions")
    parser.add_argument("--errors", type=int)
    parser.add_argument("--scale", type=float, default=1.0)
    parser.add_argument("--neural", action="store_true")
    parser.add_argument("--patch", action="append", default=[])
    parser.add_argument("--clean")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    if args.panel == "dev":
        rows = space.panel("dev")
    elif args.panel == "dev-seq":
        rows = panel_seq("dev")
    else:
        rows = forced([int(v) for v in args.positions.split(",")] if args.positions else None, args.errors, args.scale)
    clean = ("Double.POSITIVE_INFINITY", 0.) if args.clean == "off" else tuple(float(v) for v in args.clean.split(",")) if args.clean else None
    outputs = replay(rows, args.neural, args.patch, clean)
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(dict(panel=args.panel, positions=args.positions, errors=args.errors, scale=args.scale, neural=args.neural, patches=args.patch, clean=args.clean or "as in SpaceGateClean.java",
                                           commit=head, panel_sha256=space.panel_hash(rows), groups=aggregate(rows, outputs)), indent=1) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
