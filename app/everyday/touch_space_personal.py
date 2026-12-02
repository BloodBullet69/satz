"""Paired replay of the Space decision with and without personal key centres (follow-up of steps C and D).

The panel combines the two earlier set-ups. Like touch_space.py it types running words of real sentences with
omitted, doubled and swapped taps, keeps treebank typos out of the targets and counts false replacements on
correctly typed words. Like touch_personal.py every writer of the public TSI dataset is split in time: tasks 1
and 2 are replayed through the port of the production capture path and give the 9x7 histograms the Vault would
hold, tasks 3 and 4 supply the offsets, per key position, with which the same writer types the panel.

The baseline replays SpaceCorrection.correct(..., taps) of a named commit, which scores taps around the key
centres. "own" replays the working tree with the writer's own TouchModel, "foreign" with the model of another
writer (the harm bound for a wrong model). The gate (SpaceGate) and its thresholds are the same on both sides.

Splits (anything chosen is chosen on dev):
  dev:   UD German-GSD train, UD English-EWT train, TSI writers 01-08
  test8d: 10kGNAD test split (German news articles, CC BY-NC-SA 4.0, github.com/tblock/10kGNAD at da845fe) and
         UD English-CHILDES test (r2.17, CC BY-SA 4.0), TSI writers 09-16. The sentences are new to every Satz
         panel. The writers are not: the dataset has 16, and 09-16 already typed test5, test6, test6d and test7.
         10kGNAD is plain text, so it has no typo or proper-noun marks; its words are split at white space.
         The name follows test6d. The held-out set of context_bench.py (step E, "test8e") draws on the 10kGNAD
         train split without the sentences it shares with the test split.

Only aggregate counts are written; no typed or target text is recorded.
Usage: python touch_space_personal.py --split dev|test8d --baseline <commit> results/touch-space-personal/<name>.json
"""
import argparse
import collections
import csv
import hashlib
import json
import random
import re
import subprocess
import tempfile
from pathlib import Path

import fuzzy_replay as base
import touch_bench as bench
import touch_personal as personal
import touch_space as space

ROOT = base.ROOT
SOURCES = {
    "dev": space.SOURCES["dev"],
    "test8d": {"de": [("ud8/de-10kgnad-test.csv", "68ba71a01919261f36b362b6a31e7fa34255dde102a5586db23d72eae2e41514")],
              "en": [("ud8/en-childes-test.conllu", "a985573aeb9fabc10ab54bd3f99fb739628e4bb16da95fd814f84aee19d95f90")]},
}
WRITERS = {"dev": bench.WRITERS["dev"], "test8d": bench.WRITERS["test5"]}
WORDS_PER_LANG = 15000
SALT = "satz-touch-space-personal-2026-11-30:"
EDGE = ".,;:!?\"'()[]„“”‚‘’«»–—-…"

HARNESS = """package ink.satz;
import java.nio.file.*;
import java.util.*;
public class RepairReplay {
    public static void main(String[] args) throws Exception {
        try(Predictor predictor=new Predictor(new android.content.Context())){
            SpaceCorrection model=predictor.spellModel();
            MODELS
            for(String row:Files.readAllLines(Path.of(args[0]))){
                String[] f=row.split("\\t",-1);
                boolean german=f[0].equals("de");
                List<float[]> taps=new ArrayList<>();
                if(!f[3].isEmpty())for(String q:f[3].split(";")){
                    if(q.equals("-")){taps.add(null);continue;}
                    String[] xy=q.split(",");taps.add(new float[]{Float.parseFloat(xy[0]),Float.parseFloat(xy[1])});
                }
                long start=System.nanoTime();
                CALL
                System.out.println(out+"\\t"+(System.nanoTime()-start));
            }
        }
    }
}
"""
MODELS = """Map<String,Map<String,float[]>> histograms=new TreeMap<>();
            for(String row:Files.readAllLines(Path.of(args[0]).resolveSibling("models.tsv"))){
                String[] m=row.split("\\t");float[] bins=new float[m.length-2];
                for(int i=0;i<bins.length;i++)bins[i]=Float.parseFloat(m[i+2]);
                histograms.computeIfAbsent(m[0],k->new HashMap<>()).put(m[1],bins);
            }
            Map<String,TouchModel> models=new HashMap<>();
            for(Map.Entry<String,Map<String,float[]>> e:histograms.entrySet())
                models.put(e.getKey(),TouchModel.of(e.getValue(),%d,%d,%sf,e.getKey().contains("/de/"),false));""" % (personal.COLS, personal.ROWS, personal.EXTENT)
PERSONAL = 'String fixed=model.correct(f[1],german,false,Collections.emptySet(),f[2],null,taps,false,models.get(f[4]));String out=fixed==null?"-":fixed;'
# The gate's candidate, its confidence and whether the strict threshold applies, for every word the fixed rules leave open.
SURE = """double[] v=new double[SpaceCorrection.FEATURES];String w=model.gateInputs(f[1],german,false,taps,MODEL,f[2],v);String out="-";
                if(w!=null)out=w+" "+SpaceGate.probability(v)+" "+(v[SpaceCorrection.F_KNOWN]>0||f[1].length()<=3?1:0);"""
LEVELS = (.5, .7, .8, .9, .95, .98, .99)


def sentences(split, lang):
    """Sentences as lists of (token, upos, typo, foreign), in an order fixed by hash."""
    out = []
    for name, digest in SOURCES[split][lang]:
        if name.endswith(".csv"):  # 10kGNAD: category;'article text'
            with bench.read(name, digest).open(newline="", encoding="utf-8") as stream:
                for row in csv.reader(stream, delimiter=";", quotechar="'"):
                    for sentence in re.split(r"(?<=[.!?])\s+", row[1]):
                        words = [(t.strip(EDGE), "", False, False) for t in sentence.split()]
                        words = [w for w in words if w[0]]
                        if words: out.append(words)
            continue
        words = []
        for line in bench.read(name, digest).read_text(encoding="utf-8").splitlines():
            if not line.strip():
                if words: out.append(words)
                words = []
            elif re.match(r"^\d+\t", line):
                cells = line.split("\t")
                words.append((cells[1], cells[3], "Typo=Yes" in cells[5], "Foreign=Yes" in cells[5]))
        if words: out.append(words)
    return sorted(out, key=lambda s: hashlib.sha256((SALT + " ".join(w[0] for w in s)).encode()).digest())


def type_word(word, lang, geo, pool, scale, rng):
    letters = list(word)
    i = 0
    while i + 1 < len(letters):  # two taps in the wrong order, as in touch_space.py
        if letters[i] != letters[i + 1] and rng.random() < space.SWAP:
            letters[i], letters[i + 1] = letters[i + 1], letters[i]
            i += 1
        i += 1
    return personal.type_word("".join(letters), lang, geo, pool, scale, rng)


def panel(split, future):
    """Running words of real sentences. Each sentence is typed by one writer, with that writer's later offsets, under each condition."""
    rows = []
    for lang in ("de", "en"):
        geo, count = bench.Geometry(lang), 0
        for sentence in sentences(split, lang):
            if count >= WORDS_PER_LANG:
                break
            seed = SALT + lang + " ".join(w[0] for w in sentence)
            writer = sorted(future)[int(hashlib.sha256(seed.encode()).hexdigest(), 16) % len(future)]
            history = []
            for token, upos, typo, foreign in sentence:
                word = token.lower()
                if not typo and re.fullmatch(r"[a-zäöüß]+", word) and len(word) <= 24 and (lang == "de" or not bench.LITERAL & set(word)):
                    for condition, scale in bench.CONDITIONS.items():
                        rng = random.Random(seed + condition + str(len(history)))
                        typed, taps = type_word(word, lang, geo, future[writer], scale, rng)
                        rows.append(dict(lang=lang, condition=condition, writer=writer, target=word, typed=typed, taps=taps, name=upos == "PROPN",
                                         foreign=foreign, block=len(rows) // 800, history=bench.context_of(" ".join(history))))
                    count += 1
                history.append(token)
    return rows


def build(split):
    writers = WRITERS[split]
    trials = personal.taps(writers)
    future = {w: personal.pools(trials[w], personal.FUTURE) for w in writers}
    rows = panel(split, future)
    models = {(w, lang, condition): personal.learn(trials[w], lang, scale, SALT + w + lang + condition)
              for w in writers for lang in ("de", "en") for condition, scale in bench.CONDITIONS.items()}
    return writers, rows, models


def replay(rows, ref, call, models=None, assign=None):
    """One output line per row: the call's result and its host time in nanoseconds."""
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        path = tmp / "panel.tsv"
        path.write_text("".join(f"{r['lang']}\t{r['typed']}\t{r['history']}\t{space.serialize(r)}\t{'/'.join(assign(r)) if models else ''}\n" for r in rows), encoding="utf-8")
        if models:
            (tmp / "models.tsv").write_text("".join(f"{'/'.join(key)}\t{letter}\t" + "\t".join(map(str, bins)) + "\n"
                                                    for key, capture in sorted(models.items()) for letter, bins in sorted(capture.bins.items())), encoding="utf-8")
        for name in ("TouchDecoder", "LetterGeometry", "SpaceGate", "TouchModel"):
            source = ROOT / base.SRC / (name + ".java")
            code = subprocess.run(["git", "show", f"{ref}:{(base.SRC / (name + '.java')).as_posix()}"], cwd=ROOT, capture_output=True).stdout if ref else source.read_bytes()
            if code:
                (tmp / source.name).write_bytes(code)
        harness = HARNESS.replace("MODELS", MODELS if models else "").replace("CALL", call)
        return [line.split("\t") for line in base.run_panel(tmp, path, harness, ref)]


def changes(rows, before, after):
    """Correctly typed words whose outcome differs between the two sides, which the paired totals hide."""
    out = collections.Counter()
    for row, b, a in zip(rows, before, after, strict=True):
        if row["typed"] == row["target"]:
            out["false_new"] += b[0] == "-" and a[0] != "-"
            out["false_gone"] += b[0] != "-" and a[0] == "-"
    return dict(out)


def confidence(rows, models):
    """How many words the gate rates at least as sure as each level, without and with the writer's own model.

    Shows whether the fitted gate stays calibrated when the taps are scored around personal centres: "clean" are
    correctly typed words (any candidate is wrong), "right" and "wrong" mistyped words by whether the candidate is
    the target. "strict" words are known or at most three letters long (threshold SpaceGate.STRICT).
    """
    out = {}
    for name, call in (("none", "null"), ("own", "models.get(f[4])")):
        counts = collections.Counter()
        for row, o in zip(rows, replay(rows, None, SURE.replace("MODEL", call), models, personal.own), strict=True):
            if o[0] == "-":
                continue
            word, sure, strict = o[0].split(" ")
            kind = "clean" if row["typed"] == row["target"] else "right" if word == row["target"] else "wrong"
            for level in LEVELS:
                counts[f"{kind}_{'strict' if strict == '1' else 'open'}_{level}"] += float(sure) >= level
        out[name] = dict(sorted(counts.items()))
    return out


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--split", choices=SOURCES, required=True)
    parser.add_argument("--baseline", required=True)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    writers, rows, models = build(args.split)
    before = replay(rows, args.baseline, space.TAPS)
    result = {}
    for name, assign in (("own", personal.own), ("foreign", personal.foreign(writers))):
        after = replay(rows, None, PERSONAL, models, assign)
        result[name] = dict(clean_words=changes(rows, before, after), groups=space.aggregate(rows, before, after))
    result["gate_confidence"] = confidence(rows, models)
    capture = collections.Counter()
    for m in models.values():
        capture.update(m.stats)
        capture["keys"] += len(m.bins)
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    dirty = bool(subprocess.check_output(["git", "status", "--porcelain", "app/src"], cwd=ROOT, text=True).strip())
    panel_text = "".join(f"{r['lang']}\t{r['condition']}\t{r['writer']}\t{r['typed']}\t{r['target']}\n" for r in rows)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(dict(
        split=args.split, baseline=args.baseline, candidate_parent=head, worktree_dirty=dirty, writers=writers, words_per_language=WORDS_PER_LANG,
        swap_rate=space.SWAP, context="n-gram share only (as SpaceCorrection uses it), no neural scorer",
        layout="Satz LetterGeometry, QWERTZ (de, no umlaut keys) / QWERTY (en), typed in lower case",
        learning=dict(tasks=personal.PAST, fixed_share=personal.FIXED, models=len(models), **dict(sorted(capture.items()))),
        panel_sha256=hashlib.sha256(panel_text.encode()).hexdigest(), **result), indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
