"""Touch-point typing benchmark: Satz today versus a touch-decoder prototype on the same simulated taps.

Step A of research/gboard-fuzzy-weg.md. Instead of letter substitutions, every intended letter becomes a
touch point: the intended Satz key centre plus a real human tap offset from the public TSI dataset
(Lertvittayakumjorn et al., UIST 2024, Google, CC BY 4.0, revision b7a6d7fb). Offsets are measured in key
widths and key heights and drawn per writer, so each simulated sentence keeps one person's systematic bias.
The touch point is then resolved on the Satz letter geometry (LetterGeometry, rows fill the screen width),
exactly like a tap without personal or contextual touch correction (both off by default).

Conditions: "normal" uses the measured offsets, "fuzzy" scales them by 1.6 to mimic fast careless typing.
Both add rare omitted taps (1 %) and double taps (0.5 %). Taps on Shift or Delete count as omitted letters.

Splits are frozen by file hash. Writers and texts are disjoint between them:
  dev:   UD German-GSD train, UD English-EWT train, TSI writers 01-08 (all tuning happens here)
  test5: UD German-HDT train-a-1, UD English-GENTLE and ParTUT test, TSI writers 09-16 (held out)

Measured per language and condition, over running words of real sentences with the true previous words
as context:
  * Satz after Space: SpaceCorrection.correct() on the resolved letters (the released Space decision).
  * Satz strip: Predictor.suggest() top 3 after every tap (early recognition).
  * Prototype: Gaussian key model per tap times the lexicon prior (lex.pack), searched over all lexicon
    words of the typed length and of one tap more or less. Strip only, it never replaces anything.
Wrong replacements are counted per 1,000 words whose taps all landed on the intended keys.
Only aggregate counts are written; no typed or target text is recorded.
Usage: python touch_bench.py --split dev|test5 [--ref <commit>] results/touch-bench/<name>.json
"""
import argparse
import bisect
import collections
import csv
import hashlib
import json
import math
import random
import re
import struct
import unicodedata
import subprocess
import tempfile
from pathlib import Path

import numpy as np

import fuzzy_replay as base

ROOT, CACHE = base.ROOT, base.CACHE
TSI = ("tsi/touch_data.csv", "f6aaa9c79596a5d61c5d2429d722db30013fd92d333d28863adc77e54ef4d8a3",
       "tsi/keyboard_data.json", "642e95984ed8b04f5bb7c56bb6237c6654034c5ff0c15aef55a127c93530213d")
# https://github.com/UniversalDependencies/UD_German-GSD, UD_English-EWT (train, as in the cache since 0.4.x),
# UD_German-HDT/tree/r2.17 de_hdt-ud-train-a-1, UD_English-GENTLE/tree/r2.17 test, UD_English-ParTUT/tree/r2.17 test
SOURCES = {
    "dev": {"de": [("de-train.conllu", None)], "en": [("en-train.conllu", None)]},
    "test5": {"de": [("ud5/de-hdt-train-a-1.conllu", "5ce7c52f169386553642d34e5b0e390ad850358eb11088417bd68f38567a724d")],
              "en": [("ud5/en-gentle.conllu", "9447bc6484f6a2413aa238e8aa288199d7d6fc6f4f6994527723184108a07a76"),
                     ("ud5/en-partut.conllu", "158f50d98f0632b7669e805c06204abed6b7dd72c61b2753d6c59fb5d54dcc8b")]},
}
WRITERS = {"dev": [f"user{i:02d}" for i in range(1, 9)], "test5": [f"user{i:02d}" for i in range(9, 17)]}
WORDS_PER_LANG = 1500
CONDITIONS = {"normal": 1.0, "fuzzy": 1.6}
OMIT, DOUBLE = .01, .005
SALT = "satz-touch-bench-2026-11-29:"
ROWS = {"de": ("qwertzuiop", "asdfghjkl", "yxcvbnm"), "en": ("qwertyuiop", "asdfghjkl", "zxcvbnm")}
SIDE = (0., .5, 1.45)  # LetterGeometry side weights per row; bottom sides are Shift and Delete
LITERAL = set("äöüß")  # typed by long press, assumed exact
ALPHABET = "abcdefghijklmnopqrstuvwxyz"
# Prototype parameters, chosen on dev only (see --sweep).
SIGMA = (.31, .22)
EDIT_COST = 7.0
PRIOR_WEIGHT = 1.0

HARNESS = """package ink.satz;
import java.nio.file.*;
import java.util.*;
public class RepairReplay {
    public static void main(String[] args) throws Exception {
        try(Predictor predictor=new Predictor(new android.content.Context())){
            // The released IME enables the neural context scorer after construction (SatzIME.onCreate).
            predictor.enableNeural(new android.content.Context());
            if(!predictor.neural())throw new IllegalStateException("neural context model did not load");
            SpaceCorrection model=predictor.spellModel();
            for(String row:Files.readAllLines(Path.of(args[0]))){
                String[] f=row.split("\\t",-1);
                boolean german=f[0].equals("de");
                predictor.context(f[2]);
                long start=System.nanoTime();
                String fixed=model.correct(f[1],german,false,Collections.emptySet(),f[2]);
                long elapsed=System.nanoTime()-start;
                StringBuilder out=new StringBuilder(fixed==null?"-":fixed).append('\\t').append(elapsed);
                StringBuilder strip=new StringBuilder();
                for(int i=1;i<=f[1].length();i++){
                    long s=System.nanoTime();
                    List<String> top=predictor.suggest(f[1].substring(0,i),german,false,true);
                    strip.append(strip.length()==0?"":",").append(System.nanoTime()-s);
                    out.append('\\t').append(String.join("|",top.subList(0,Math.min(3,top.size()))).toLowerCase(Locale.ROOT));
                }
                System.out.println(out.append('\\t').append(strip));
            }
        }
    }
}
"""


def read(name, digest):
    path = CACHE / name
    if digest and hashlib.sha256(path.read_bytes()).hexdigest() != digest:
        raise ValueError(f"unexpected contents of {path}")
    return path


def offsets(writers):
    """Per-writer tap offsets in key units, relative to the intended key centre."""
    read(*TSI[2:])
    keys = json.loads(read(*TSI[2:]).read_text())["keys_info"]
    pool = collections.defaultdict(list)
    with read(*TSI[:2]).open(newline="", encoding="utf-8") as stream:
        for tap in csv.DictReader(stream):
            key = keys.get(tap["ref_char"])
            if tap["participant_id"] not in writers or tap["ref_char"] not in ALPHABET or not key:
                continue
            dx = (float(tap["first_frame_touch_x"]) - key["key_center_x"]) / key["key_width"]
            dy = (float(tap["first_frame_touch_y"]) - key["key_center_y"]) / key["key_height"]
            if abs(dx) < 2.5 and abs(dy) < 2.5:  # larger offsets are alignment slips, not aiming errors
                pool[tap["participant_id"]].append((dx, dy))
    return {w: pool[w] for w in writers}


class Geometry:
    """Satz letter rows in key units: every row spans the same screen width, row height 1."""
    def __init__(self, lang):
        self.rows = ROWS[lang]
        width = len(self.rows[0])
        self.unit, self.start, self.centre = [], [], {}
        for r, (letters, side) in enumerate(zip(self.rows, SIDE)):
            unit = width / (len(letters) + 2 * side)
            self.unit.append(unit)
            self.start.append(side * unit)
            for i, c in enumerate(letters):
                self.centre[c] = (side * unit + (i + .5) * unit, r + .5)

    def hit(self, x, y):
        r = min(2, max(0, int(math.floor(y))))
        i = math.floor((x - self.start[r]) / self.unit[r])
        letters = self.rows[r]
        if SIDE[r] > 0 and (i < 0 or i >= len(letters)):
            return None  # Shift or Delete beside the bottom row, empty spacers beside the middle row
        return letters[min(len(letters) - 1, max(0, i))]


def sentences(split, lang):
    out = []
    for name, digest in SOURCES[split][lang]:
        words = []
        for line in read(name, digest).read_text(encoding="utf-8").splitlines():
            if not line.strip():
                if words: out.append(words)
                words = []
            elif re.match(r"^\d+\t", line):
                words.append(line.split("\t")[1])
        if words: out.append(words)
    return sorted(out, key=lambda s: hashlib.sha256((SALT + " ".join(s)).encode()).digest())


def panel(split, pools):
    """Running words of real sentences. Each sentence is typed by one writer under each condition."""
    rows = []
    for lang in ("de", "en"):
        geo, count = Geometry(lang), 0
        for sentence in sentences(split, lang):
            if count >= WORDS_PER_LANG:
                break
            seed = SALT + lang + " ".join(sentence)
            writer = sorted(pools)[int(hashlib.sha256(seed.encode()).hexdigest(), 16) % len(pools)]
            history = []
            for token in sentence:
                word = token.lower()
                if re.fullmatch(r"[a-zäöüß]+", word) and len(word) <= 24 and (lang == "de" or not LITERAL & set(word)):
                    for condition, scale in CONDITIONS.items():
                        rng = random.Random(seed + condition + str(len(history)))
                        typed, taps = type_word(word, geo, pools[writer], scale, rng)
                        rows.append(dict(lang=lang, condition=condition, target=word, typed=typed, taps=taps,
                                         history=context_of(" ".join(history))))
                    count += 1
                history.append(token)
    return rows


def context_of(before):
    """SatzIME.contextOf: words of the current sentence only, normalized, at most Predictor.WINDOW."""
    words = re.findall(r"[^\W\d_]+(?:['’][^\W\d_]+)*", re.split(r"[.!?\n]", before)[-1])
    return " ".join(unicodedata.normalize("NFC", w).lower() for w in words[-12:])


def type_word(word, geo, pool, scale, rng):
    typed, taps = [], []
    for c in word:
        if c in LITERAL:
            typed.append(c); taps.append(c); continue
        if rng.random() < OMIT:
            continue
        for _ in range(2 if rng.random() < DOUBLE else 1):
            dx, dy = rng.choice(pool)
            cx, cy = geo.centre[c]
            x, y = cx + dx * scale * geo.unit[[r for r, row in enumerate(geo.rows) if c in row][0]], cy + dy * scale
            letter = geo.hit(x, y)
            if letter:
                typed.append(letter); taps.append((x, y))
    return "".join(typed), taps


class Prototype:
    """Touch decoder sketch: per-tap Gaussian key likelihoods times the lexicon prior."""
    def __init__(self, sigma=SIGMA, edit=EDIT_COST, prior_weight=PRIOR_WEIGHT):
        self.sigma, self.edit, self.prior_weight = sigma, edit, prior_weight
        with (ROOT / "app/assets/lex.pack").open("rb") as f:
            n, = struct.unpack(">I", f.read(4))
            words = []
            for _ in range(n):
                size, _ = struct.unpack(">H?", f.read(3))
                words.append(f.read(size).decode())
            f.read(4 * n)
            prior = np.frombuffer(f.read(4 * n), ">f4").astype(np.float64)
        self.symbols = ALPHABET + "äöüß"
        index = {c: i for i, c in enumerate(self.symbols)}
        self.by_length = {}
        groups = collections.defaultdict(list)
        for w, p in zip(words, prior):
            if p > 0 and 1 <= len(w) <= 24 and all(c in index for c in w):
                groups[len(w)].append((w, p))
        for length, items in groups.items():
            codes = np.array([[index[c] for c in w] for w, _ in items], dtype=np.int16)
            logp = np.log(np.array([p for _, p in items]))
            self.by_length[length] = ([w for w, _ in items], codes, logp)
        self.words = {}
        for length, (ws, _, logp) in self.by_length.items():
            for w, lp in zip(ws, logp):
                self.words[w] = lp

    def tap_costs(self, taps, geo):
        """Negative log likelihood of every tap for every symbol (rows: taps, columns: symbols)."""
        out = np.full((len(taps), len(self.symbols)), 60.)
        sx, sy = self.sigma
        for t, tap in enumerate(taps):
            if isinstance(tap, str):
                out[t, self.symbols.index(tap)] = 0.
                continue
            x, y = tap
            for s, c in enumerate(self.symbols):
                if c in geo.centre:
                    cx, cy = geo.centre[c]
                    r = int(cy)
                    out[t, s] = .5 * (((x - cx) / (sx * geo.unit[r])) ** 2 + ((y - cy) / sy) ** 2)
                elif c in "äöü":  # long-press variant of a, o, u, small extra cost when tapped plainly
                    cx, cy = geo.centre[{"ä": "a", "ö": "o", "ü": "u"}[c]]
                    out[t, s] = .5 * (((x - cx) / (sx * geo.unit[int(cy)])) ** 2 + ((y - cy) / sy) ** 2) + 4.
        return out - out.min(axis=1, keepdims=True)

    def rank(self, costs, complete=True, k=3):
        """Top-k words for the taps. complete=False scores completions of the tapped prefix."""
        n = len(costs)
        cands = []
        lengths = [n - 1, n, n + 1] if complete else range(n, 25)
        for length in lengths:
            if length not in self.by_length or length < 1:
                continue
            words, codes, logp = self.by_length[length]
            if complete and length == n:
                spatial = costs[np.arange(n), codes[:, :n]].sum(axis=1)
            elif complete and length == n - 1:  # one extra tap: skip the cheapest one
                spatial = np.min([np.delete(costs, j, 0)[np.arange(n - 1), codes].sum(axis=1) for j in range(n)], axis=0) + self.edit
            elif complete:  # one missing tap: the word has a letter without tap
                spatial = np.min([costs[np.arange(n), np.delete(codes, j, 1)].sum(axis=1) for j in range(length)], axis=0) + self.edit
            else:
                spatial = costs[np.arange(n), codes[:, :n]].sum(axis=1)
            score = spatial - self.prior_weight * logp
            top = np.argpartition(score, min(k, len(score) - 1))[:k + 5]
            cands.extend((score[i], words[i]) for i in top)
        best = {}
        for s, w in sorted(cands):
            best.setdefault(w, s)
        return sorted(best, key=best.get)[:k], sorted(best.values())[:k]


def satz(rows, ref):
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        path = tmp / "panel.tsv"
        path.write_text("".join(f"{r['lang']}\t{r['typed']}\t{r['history']}\n" for r in rows), encoding="utf-8")
        return [line.split("\t") for line in base.run_panel(tmp, path, HARNESS, ref)]


def evaluate(rows, outputs, proto):
    groups = collections.defaultdict(collections.Counter)
    latency = collections.defaultdict(list)
    geos = {lang: Geometry(lang) for lang in ROWS}
    for row, out in zip(rows, outputs, strict=True):
        target, typed = row["target"], row["typed"]
        fixed, space_ns, strips = out[0], int(out[1]), out[2:-1]
        strip_ns = [int(v) for v in out[-1].split(",") if v]
        clean = typed == target
        key = f"{row['condition']}-{row['lang']}"
        g = groups[key]
        g["words"] += 1
        g["clean"] += clean
        latency[key, "space"].append(space_ns); latency[key, "strip"].extend(strip_ns)
        after = typed if fixed == "-" else fixed.lower()
        g["satz_space_right"] += after == target
        if clean:
            g["satz_space_wrong_on_clean"] += after != target
        else:
            g["satz_space_fixed"] += after == target
            g["satz_space_wrong_change"] += fixed != "-" and after != target
        final = strips[-1].split("|") if strips else []
        g["satz_strip_top3_end"] += target in final
        long = len(target) >= 5 and len(strips) >= 4 and len(row["taps"]) >= 4
        if long:  # both decoders are compared on exactly the first four taps
            g["long"] += 1
            g["satz_top3_at_4_taps"] += target in strips[3].split("|")
        if not row["taps"]:
            continue
        costs = proto.tap_costs(row["taps"], geos[row["lang"]])
        top, _ = proto.rank(costs)
        g["proto_top1_end"] += bool(top) and top[0] == target
        g["proto_top3_end"] += target in top
        if clean:
            g["proto_top1_differs_on_clean"] += not top or top[0] != target
        else:
            g["proto_top1_end_damaged"] += bool(top) and top[0] == target
            g["proto_top3_end_damaged"] += target in top
            g["satz_strip_top3_end_damaged"] += target in final
        if long:
            prefix_top, _ = proto.rank(costs[:4], complete=False)
            g["proto_top3_at_4_taps"] += target in prefix_top
    result = {}
    for key in sorted(groups):
        g = dict(sorted(groups[key].items()))
        for name in ("space", "strip"):
            ts = sorted(latency[key, name])
            g[f"satz_{name}_{'call' if name == 'space' else 'tap'}_host_p95_ms"] = round(ts[int(.95 * (len(ts) - 1))] / 1e6, 3)
        g["satz_wrong_per_1000_clean"] = round(1000 * g.get("satz_space_wrong_on_clean", 0) / max(1, g["clean"]), 2)
        result[key] = g
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--split", choices=SOURCES, required=True)
    parser.add_argument("--ref", help="Satz revision to replay (default: working tree)")
    parser.add_argument("--sweep", action="store_true", help="dev only: prototype parameter grid, no Satz replay")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    pools = offsets(WRITERS[args.split])
    rows = panel(args.split, pools)
    if args.sweep:
        if args.split != "dev":
            raise SystemExit("parameters are only ever chosen on dev")
        grid = {}
        for sigma in ((.25, .18), (.31, .22), (.38, .27)):
            for edit in (4., 7., 10.):
                proto = Prototype(sigma, edit)
                fake = [["-", "0", *[""] * len(r["typed"]), "0"] for r in rows]  # prototype only, Satz fields unused
                res = evaluate(rows, fake, proto)
                grid[f"sigma={sigma} edit={edit}"] = {k: {m: v[m] for m in ("proto_top1_end", "proto_top3_end", "proto_top1_differs_on_clean", "proto_top3_at_4_taps")} for k, v in res.items()}
        args.output.write_text(json.dumps(grid, indent=1) + "\n", encoding="utf-8")
        return
    outputs = satz(rows, args.ref)
    result = evaluate(rows, outputs, Prototype())
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    panel_text = "".join(f"{r['lang']}\t{r['condition']}\t{r['typed']}\t{r['target']}\n" for r in rows)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(dict(
        split=args.split, satz=args.ref or head, writers=WRITERS[args.split],
        prototype=dict(sigma_key_units=SIGMA, edit_cost=EDIT_COST, prior_weight=PRIOR_WEIGHT),
        layout="Satz LetterGeometry, QWERTZ (de, no umlaut keys) / QWERTY (en), touch correction off",
        panel_sha256=hashlib.sha256(panel_text.encode()).hexdigest(), groups=result), indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
