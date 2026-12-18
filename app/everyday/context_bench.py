"""Context benchmark for the suggestion strip: next-word prediction, early recognition and decoder choice.

Step E of docs/research/gboard-fuzzy-weg.md. Running words of real sentences are typed as touch points
(real TSI tap offsets on the Satz letter geometry, as in touch_bench.py). Before the first tap and after
every tap the replay asks the strip for its three suggestions, with the true previous words of the
sentence as context (SatzIME.contextOf) and whole-word repairs filling empty slots as in SatzIME.predict.

Splits are frozen by file hash; texts and writers are disjoint between them:
  dev8:  UD German-GSD train (de), UD English-EWT train (en), Denglisch Reddit sentences with an even
         hash (chat), TSI writers 01-08. All choices are made here.
  test8e: 10kGNAD news articles of train.csv (de), XQuAD English paragraphs and questions (en), GermEval
         2018 test tweets (chat), Taskmaster-1 user turns (chat-en), TSI writers 09-16. Held out. No earlier
         Satz panel used these texts: touch_personal.py measured test8d on 10kGNAD test.csv, so the one
         article and every sentence that train.csv shares with test.csv are left out here. The writers were
         already seen by test5, test6, test6d, test7 and test8d.
The Denglisch corpus (Osmelak and Wintner 2023, revision 0910130) is German social media text with English
switches; like the tweets it is typed on the German layout and stands for informal writing. The held-out
texts are only read for counting: 10kGNAD is CC BY-NC-SA 4.0, XQuAD CC BY-SA 4.0; the GermEval 2018 and
Taskmaster repositories name no licence in their README. Nothing from them is shipped or stored.

Variants replay the same panel: a named commit, the working tree, the working tree without the neural
model, another context model file, or system properties read by experimental code.
Only aggregate counts are written; no typed or target text is recorded.
Usage: python context_bench.py --split dev8|test8e --baseline <commit> [--variant name:key=value,...] out.json
       variant keys: ref=<commit>, neural=0, english=1 (typing language English only), assets=<dir with context.onnx and lex.pack>, start=1 (ask the
       predictor at the first word of a sentence too), top=N (count the target anywhere in the first N
       candidates); any other key is passed as -D<key>=<value> to the JVM.
"""
import argparse
import collections
import concurrent.futures
import csv
import hashlib
import io
import json
import os
import random
import re
import subprocess
import tempfile
import unicodedata
import zipfile
from pathlib import Path

import fuzzy_replay as base
import touch_bench as bench

ROOT, CACHE = base.ROOT, base.CACHE
DENGLISCH = ("mixed.zip", "7f09a4f0d246130ce87b5c4e43eb66d4b6aa13a226895861de13468ee223e04b")
# Each group: (reader, file under the cache, SHA-256). Sources of test8e, all fetched on 2026-11-30:
# github.com/tblock/10kGNAD train.csv and test.csv, github.com/google-deepmind/xquad xquad.en.json,
# github.com/uds-lsv/GermEval-2018-Data germeval2018.test.txt,
# github.com/google-research-datasets/Taskmaster TM-1-2019/self-dialogs.json
SOURCES = {
    "dev8": {"de": ("conllu", "de-train.conllu", "6e573e8c49b35217b94c9c24f163fad6f78796f1ad9fc6aa2dbba411199a7619"),
             "en": ("conllu", "en-train.conllu", "6fe5692f2e02198262483daba0626efe346dd19f0ce6c3ee7728b08af9b90a9c"),
             "chat": ("denglisch", *DENGLISCH)},
    "test8e": {"de": ("gnad", "held8/gnad-train.csv", "e0c0fa6ffd83e351173a800b3879f8a1a31a97058ec8615bed8becfc475cc607"),
               "en": ("xquad", "held8/xquad.en.json", "e4c57d1c9143aaa1c5d265ba5987a65f4e69528d2a98f29d6e75019b10344f29"),
               "chat": ("tweets", "held8/germeval2018.test.txt", "45f31510b305d080a933d4087b8d34f7a5e4087141718955b90357ca730074f2"),
               "chat-en": ("taskmaster", "held8/taskmaster-self-dialogs.json", "1e590ed0ccee279e40c2fb9e083d3b9417477c6bfe35ce5b2277167698dd858d")},
    # Typing language "English only" (variant english=1): the user turns of Taskmaster-3 data_01 (google-research-datasets/Taskmaster
    # at d92cb6a), also touch_space.py's test16s. Held out; measured once.
    "test16s": {"en": ("taskmaster", "t16/tm3-01.json", "a4fef75ec7824bb3fb29b8afe9ed63f3354b81077bb9b6f58f2349bb60d660fc")},
    # C1 measurement base (plan section 7.1, 16.12.2026): the Taskmaster-3 data_07 user turns (same repository and commit) and the first
    # 20,000 articles of the Wiki-40B German validation shard 00000-of-00002 (TFDS 1.3.0, CC BY-SA 3.0, only counted, never stored).
    # Wikipedia text is formal; the chat side is English only. Held out; measured once with today's model (Registry test27c).
    "test27c": {"de": ("wiki40b", "t27/wiki-val-0.tfrecord", "b4b9bd6e2c32f2e4d26a90e3fa818d444da36d75e2d02c8df6113ba9ad70f2ab"),
                "chat-en": ("taskmaster", "t27/tm3-07.json", "becec1c0e9b88781fbb81f5d032826f85d77756cfae7c37acbca9b4b2a470fdb")},
}
# Texts another held-out panel has used: their articles and sentences are dropped from the group.
EXCLUDE = {("test8e", "de"): ("gnad", "held8/gnad-test.csv", "68ba71a01919261f36b362b6a31e7fa34255dde102a5586db23d72eae2e41514")}
WRITERS = {"dev8": [f"user{i:02d}" for i in range(1, 9)], "test8e": [f"user{i:02d}" for i in range(9, 17)], "test16s": [f"user{i:02d}" for i in range(9, 17)],
           "test27c": [f"user{i:02d}" for i in range(9, 17)]}
WORDS_PER_GROUP = 3000
SALT = "satz-context-bench-2026-11-30:"
LAYOUT = {"de": "de", "en": "en", "chat": "de", "chat-en": "en"}
TOKEN = re.compile(r"[^\W\d_]+(?:['’][^\W\d_]+)*|\d+|[^\w\s]")

HARNESS = """package ink.satz;
import java.nio.file.*;
import java.util.*;
public class RepairReplay {
    static List<String> fill(Predictor predictor,List<String> base,String prefix,boolean german){
        LinkedHashMap<String,String> words=new LinkedHashMap<>();
        for(String w:base)words.putIfAbsent(Predictor.norm(w),w);
        if(words.size()<3)for(String w:predictor.wholeWordRepairs(prefix,german)){words.putIfAbsent(Predictor.norm(w),w);if(words.size()==3)break;}
        return new ArrayList<>(words.values());
    }
    public static void main(String[] args) throws Exception {
        boolean neural=!"0".equals(System.getProperty("bench.neural")),start="1".equals(System.getProperty("bench.start"));
        int shown=Integer.getInteger("bench.top",3);
        try(Predictor predictor=new Predictor(new android.content.Context())){
            if(neural){
                predictor.enableNeural(new android.content.Context());
                if(!predictor.neural())throw new IllegalStateException("neural context model did not load");
            }
            predictor.spellModel();
            for(String row:Files.readAllLines(Path.of(args[0]))){
                String[] f=row.split("\\t",-1);
                boolean german=f[0].equals("de");
                long c=System.nanoTime();
                predictor.context(f[2]);
                c=System.nanoTime()-c;
                if(neural&&!predictor.neural())throw new IllegalStateException("neural context model was switched off");
                List<float[]> taps=new ArrayList<>();
                if(!f[3].isEmpty())for(String q:f[3].split(";")){
                    if(q.equals("-")){taps.add(null);continue;}
                    String[] xy=q.split(",");taps.add(new float[]{Float.parseFloat(xy[0]),Float.parseFloat(xy[1])});
                }
                StringBuilder out=new StringBuilder().append(c).append('\\t'),calls=new StringBuilder();
                for(int i=0;i<=f[1].length();i++){
                    String p=f[1].substring(0,i);
                    List<String> top=Collections.emptyList();
                    long s=System.nanoTime();
                    // SatzIME.predict shows nothing before the first letter of a sentence.
                    if(i>0||!f[2].isEmpty()||start)top=fill(predictor,predictor.suggest(p,german,false,false,taps.subList(0,i)),p,german);
                    if(i>0)calls.append(calls.length()==0?"":",").append(System.nanoTime()-s);
                    out.append(String.join("|",top.subList(0,Math.min(shown,top.size()))).toLowerCase(Locale.ROOT)).append('\\t');
                }
                System.out.println(out.append(calls));
            }
        }
    }
}
"""
ASSETS = ('package android.content.res; public class AssetManager {public java.io.InputStream open(String name)throws java.io.IOException{'
          'java.io.File f=new java.io.File(System.getProperty("bench.assets","app/assets"),name);'
          'return new java.io.FileInputStream(f.exists()?f:new java.io.File("app/assets",name));}}')
CLASSES = ("Predictor", "EditorMemory", "SpaceCorrection", "SpaceGate", "SpaceGateContext", "SpaceGateClean", "SpaceGateCleanContext",
           "ShiftGate", "ShiftGateContext", "FuzzyRepair", "TouchDecoder", "TouchModel", "LetterGeometry", "WordMemory", "SwipeExtra", "SecretShape", "PracticeSet", "CompoundGate")


def denglisch(path):
    groups = collections.defaultdict(list)
    with zipfile.ZipFile(path) as archive:
        stream = io.TextIOWrapper(archive.open("Manu_corpus_collapsed.csv"), encoding="utf-8")
        for r in csv.DictReader(stream):
            groups[r["source"], r["sen_id"], r["sen_num"]].append(r["token"])
    out = []
    for key, tokens in groups.items():
        digest = hashlib.sha256((SALT + "|".join(key)).encode()).digest()
        if digest[0] % 2 == 0 and len(tokens) >= 4:  # the odd half is left unused
            out.append((digest, tokens))
    return [tokens for _, tokens in sorted(out)]


def conllu(path):
    out, words = [], []
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line.strip():
            if words: out.append(words)
            words = []
        elif re.match(r"^\d+\t", line):
            words.append(line.split("\t")[1])
    if words: out.append(words)
    return out


def plain(texts):
    """Raw text to sentences of tokens. Addresses, user names and hashtags marks are dropped."""
    out = []
    for text in texts:
        text = re.sub(r"https?://\S+|www\.\S+|@\w+|\|LBR\||#", " ", unicodedata.normalize("NFC", text))
        for sentence in re.split(r"(?<=[.!?])\s+|\n+", text):
            tokens = TOKEN.findall(sentence)
            if len(tokens) >= 4:
                out.append(tokens)
    return out


def wiki40b(path, articles=20000):
    """Paragraph texts of the first articles of a Wiki-40B TFRecord (no TensorFlow: records are length-prefixed Example protos)."""
    out, data, pos = [], path.read_bytes(), 0
    while pos + 12 <= len(data) and articles > 0:
        size = int.from_bytes(data[pos:pos + 8], "little")
        record = data[pos + 12:pos + 12 + size]
        pos += 16 + size
        articles -= 1
        text = record.decode("utf-8", "ignore")
        for part in text.split("_START_PARAGRAPH_\n")[1:]:
            out.append(re.split(r"\n_START_|\x12|\x1a", part)[0].replace("_NEWLINE_", "\n"))
    return out


def raw_texts(kind, path):
    if kind == "gnad":  # label;article
        return [line.split(";", 1)[1] for line in path.read_text(encoding="utf-8").splitlines() if ";" in line]
    if kind == "tweets":  # text, coarse label, fine label
        return [line.split("\t")[0] for line in path.read_text(encoding="utf-8").splitlines()]
    if kind == "xquad":
        return [t for article in json.loads(path.read_text(encoding="utf-8"))["data"] for p in article["paragraphs"]
                for t in [p["context"], *[q["question"] for q in p["qas"]]]]
    if kind == "wiki40b":
        return wiki40b(path)
    if kind == "taskmaster":
        return [u["text"] for dialog in json.loads(path.read_text(encoding="utf-8")) for u in dialog["utterances"] if u["speaker"].upper() == "USER"]
    raise ValueError(kind)


def sentences(split, group):
    kind, name, digest = SOURCES[split][group]
    path = bench.read(name, digest)
    if kind == "denglisch":
        return denglisch(path)
    texts = None if kind == "conllu" else raw_texts(kind, path)
    used = set()
    if (split, group) in EXCLUDE:
        other, other_name, other_digest = EXCLUDE[split, group]
        taken = raw_texts(other, bench.read(other_name, other_digest))
        texts, used = [t for t in texts if t not in set(taken)], {" ".join(s) for s in plain(taken)}
    out = conllu(path) if kind == "conllu" else plain(texts)
    unique = {" ".join(s): s for s in out if " ".join(s) not in used}  # repeated lines (retweets, quoted questions) count once
    return sorted(unique.values(), key=lambda s: hashlib.sha256((SALT + " ".join(s)).encode()).digest())


def panel(split, pools, words=WORDS_PER_GROUP, groups=None):
    """Running words of real sentences. Each sentence is typed by one writer under each condition."""
    rows = []
    for group in groups or SOURCES[split]:
        lang = LAYOUT[group]
        geo, count = bench.Geometry(lang), 0
        for sentence in sentences(split, group):
            if count >= words:
                break
            seed = SALT + group + " ".join(sentence)
            writer = sorted(pools)[int(hashlib.sha256(seed.encode()).hexdigest(), 16) % len(pools)]
            history = []
            for token in sentence:
                word = token.lower()
                if re.fullmatch(r"[a-zäöüß]+", word) and len(word) <= 24 and (lang == "de" or not bench.LITERAL & set(word)):
                    for condition, scale in bench.CONDITIONS.items():
                        rng = random.Random(seed + condition + str(len(history)))
                        typed, taps = bench.type_word(word, geo, pools[writer], scale, rng)
                        rows.append(dict(group=group, lang=lang, condition=condition, target=word, typed=typed, taps=taps,
                                         history=bench.context_of(" ".join(history))))
                    count += 1
                history.append(token)
    return rows


def serialize(row):
    width = len(bench.Geometry(row["lang"]).rows[0])
    parts = []
    for tap in row["taps"]:
        if isinstance(tap, str):
            parts.append("-")
            continue
        x, y = tap
        r = min(2, max(0, int(y // 1)))
        parts.append(f"{x / width:.4f},{y - r:.4f}")
    return ";".join(parts)


def replay(rows, ref=None, neural=True, assets=None, props=None, patch=None, english=False):
    """Strip suggestions of one variant. ref: commit or None for the working tree; patch edits the copied sources;
    english loads the lexicon for the typing language "English only"."""
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        path = tmp / "panel.tsv"
        path.write_text("".join(f"{r['lang']}\t{r['typed']}\t{r['history']}\t{serialize(r)}\n" for r in rows), encoding="utf-8")
        for name in CLASSES:
            source = base.SRC / (name + ".java")
            if ref:
                code = subprocess.run(["git", "show", f"{ref}:{source.as_posix()}"], cwd=ROOT, capture_output=True).stdout
            else:
                code = (ROOT / source).read_bytes() if (ROOT / source).exists() else b""
            if code:
                (tmp / source.name).write_bytes(code)
        if patch:
            patch(tmp)
        harness = HARNESS.replace("new Predictor(new android.content.Context())", "new Predictor(new android.content.Context(),true)") if english else HARNESS
        (tmp / "RepairReplay.java").write_text(harness, encoding="utf-8")
        base.android_stubs(tmp)
        base.memory_stubs(tmp)
        (tmp / "AssetManager.java").write_text(ASSETS)
        cp = os.pathsep.join(map(str, [tmp, CACHE / "phase3/build/satz.jar", CACHE / "phase2/ort/classes.jar"]))
        subprocess.run(["javac", "--release", "11", "-nowarn", "-encoding", "UTF-8", "-cp", cp, "-d", tmp, *tmp.glob("*.java")], cwd=ROOT, check=True)
        flags = [f"-D{k}={v}" for k, v in (props or {}).items()]
        if not neural: flags.append("-Dbench.neural=0")
        if assets: flags.append(f"-Dbench.assets={assets}")
        lines = subprocess.check_output(["java", *flags, "-cp", cp, "ink.satz.RepairReplay", path], cwd=ROOT, text=True).splitlines()
        return [line.split("\t") for line in lines]


def facts(row, out, top=3):
    """What one row contributes: metric name -> hit, for every metric the row is eligible for."""
    target, typed = row["target"], row["typed"]
    strips = [s.split("|")[:top] if s else [] for s in out[1:-1]]
    clean = typed == target
    f = {}
    if row["condition"] == "normal":  # the suggestion before the first tap does not depend on the taps
        if row["history"]:
            f["next_top3"] = target in strips[0]
            f["next_top1"] = bool(strips[0]) and strips[0][0] == target
        else:  # first word of a sentence: SatzIME shows nothing here, bench.start=1 asks the predictor anyway
            f["start_top3"] = target in strips[0]
    for k in (1, 2, 3):
        if len(target) > k and len(typed) >= k:
            f[f"top3_after_{k}"] = target in strips[k]
    if len(target) >= 5 and len(typed) >= 4:
        f["top3_after_4_long"] = target in strips[4]
    if typed:
        f["top3_end_clean" if clean else "top3_end_damaged"] = target in strips[-1]
        f["first_end_clean" if clean else "first_end_damaged"] = bool(strips[-1]) and strips[-1][0] == target
    return f


def saved(row, out):
    """Letters not typed if the target is taken from the strip the first time it shows (one tap to take it)."""
    strips = [s.split("|")[:3] if s else [] for s in out[1:-1]]
    for k, strip in enumerate(strips):
        if row["target"] in strip:
            return max(0, len(row["target"]) - k - 1)
    return 0


def aggregate(rows, before, after, top=3):
    groups = collections.defaultdict(collections.Counter)
    slow = collections.defaultdict(list)
    for row, b, a in zip(rows, before, after, strict=True):
        key = f"{row['condition']}-{row['group']}"
        g = groups[key]
        g["words"] += 1
        g["clean"] += row["typed"] == row["target"]
        g["letters"] += len(row["target"])
        g["baseline_letters_saved"] += saved(row, b)
        g["candidate_letters_saved"] += saved(row, a)
        for side, out in (("baseline", b), ("candidate", a)):
            slow[key, side, "context"].append(int(out[0]))
            slow[key, side, "tap"].extend(int(v) for v in out[-1].split(",") if v)
        fb, fa = facts(row, b), facts(row, a, top)
        for name in fb:
            g[f"{name}_n"] += 1
            g[f"{name}_baseline"] += fb[name]
            g[f"{name}_candidate"] += fa[name]
            g[f"{name}_gained"] += fa[name] and not fb[name]
            g[f"{name}_lost"] += fb[name] and not fa[name]
        g["first_slot_changed"] += sum(x.split("|")[0] != y.split("|")[0] for x, y in zip(b[2:-1], a[2:-1]))
        g["prefix_strips"] += len(b) - 3
    result = {}
    for key in sorted(groups):
        g = dict(sorted(groups[key].items()))
        for side in ("baseline", "candidate"):
            for what in ("context", "tap"):
                ts = sorted(slow[key, side, what])
                g[f"{side}_{what}_host_p50_ms"] = round(ts[len(ts) // 2] / 1e6, 3)
                g[f"{side}_{what}_host_p95_ms"] = round(ts[int(.95 * (len(ts) - 1))] / 1e6, 3)
        result[key] = g
    return result


def parse_variant(text):
    name, _, rest = text.partition(":")
    options = dict(item.split("=", 1) for item in rest.split(",") if item)
    return name, options


def run_variant(rows, options):
    options = dict(options)
    ref = options.pop("ref", None)
    neural = options.pop("neural", "1") != "0"
    assets = options.pop("assets", None)
    english = options.pop("english", "0") == "1"
    if "top" in options: options["bench.top"] = options.pop("top")  # oracle: is the target anywhere in the first N
    if "start" in options: options["bench.start"] = options.pop("start")
    return replay(rows, ref, neural, assets, options, english=english)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--split", choices=SOURCES, required=True)
    parser.add_argument("--baseline", required=True, help="commit replayed with its released context model")
    parser.add_argument("--variant", action="append", default=[], help="name:key=value,... (default: the working tree)")
    parser.add_argument("--words", type=int, default=WORDS_PER_GROUP, help="running words per group (smaller for dev sweeps)")
    parser.add_argument("--jobs", type=int, default=1, help="variants replayed in parallel (latencies are then not comparable)")
    parser.add_argument("--groups", help="only these groups, comma separated (e.g. en for the typing language English only)")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    if args.split != "dev8" and (args.words != WORDS_PER_GROUP or args.jobs != 1):
        raise SystemExit("the held-out split is measured whole and one variant at a time")
    rows = panel(args.split, bench.offsets(WRITERS[args.split]), args.words, args.groups.split(",") if args.groups else None)
    before = replay(rows, args.baseline)
    variants = [parse_variant(v) for v in args.variant] or [("worktree", {})]
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    dirty = bool(subprocess.check_output(["git", "status", "--porcelain", "app/src"], cwd=ROOT, text=True).strip())
    panel_text = "".join(f"{r['group']}\t{r['condition']}\t{r['typed']}\t{r['target']}\t{r['history']}\n" for r in rows)
    result = dict(split=args.split, baseline=args.baseline, candidate_parent=head, worktree_dirty=dirty,
                  writers=WRITERS[args.split], words_per_group=args.words, groups=args.groups or "all", parallel_jobs=args.jobs,
                  panel_sha256=hashlib.sha256(panel_text.encode()).hexdigest(), variants={})
    with concurrent.futures.ThreadPoolExecutor(args.jobs) as pool:
        outputs = list(pool.map(lambda v: run_variant(rows, v[1]), variants))
    for (name, options), after in zip(variants, outputs):
        result["variants"][name] = dict(options=options, groups=aggregate(rows, before, after, int(options.get("top", 3))))
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
