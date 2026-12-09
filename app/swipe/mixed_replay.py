"""Swipes in German-English mixed writing: real swipes of a word (the emit files of train.py --emit) replayed through
SwipeWords.read in the sentences of a code-switching corpus, with the words before them as context and the text
before them for its language, as the keyboard calls it. Answers whether a word of the other language than the
sentence so far is read (a switch: "Das Meeting war cool"), and what that costs where the language stays.

There are no swipes recorded in mixed sentences. So every word of a corpus sentence that has a swipe of its own in
the emit files (same word, German or English swipe data, a layout of letters as on QWERTY or QWERTZ) takes one of
them, chosen by a hash of the sentence and the place; the sentence gives the context. The corpus labels every word
German (D) or English (E); a word is a switch when its label differs from that of the labelled word before it in its
comment, the first labelled word of a comment counts as "start".

Sets: dev = the Denglisch corpus (Osmelak and Wintner 2023, revision 0910130, Reddit), sentences with an even hash as
in context_bench.py dev8. The odd half is test12s of the typing replays and is not read here.
Only counts are written; --show writes the meant word and readings to a file outside the repository, for looking.

Usage: python mixed_replay.py <emit dir> <mixed.zip> <out.json> [--splits swipe-1-dev,swipe-5-dev] [--language L[,floor[,words]]]
                              [--languages L,f,w;L,f,w...] [--mono split:packed dir:packed split] [--extra file,zmin,beta,minlen]
                              [--show <file>] [--every N]
With --mono the corpus is not read: the swipes of one split in their own sentences, the side where the language stays.
With --languages every setting is paired with the first: won and lost swipes at the first place.
"""
import argparse
import collections
import csv
import hashlib
import io
import json
import os
import re
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import replay  # noqa: E402

ROOT, base = replay.ROOT, replay.base
SALT = "satz-context-bench-2026-11-30:"                 # the halves of context_bench.py
DENGLISCH = "7f09a4f0d246130ce87b5c4e43eb66d4b6aa13a226895861de13468ee223e04b"
LAYOUTS = ("qwerty", "qwertz", "german")              # swipes on keys where a German or English writer swipes
BEFORE = 96                                           # SwipeWords.BEFORE


def comments(path, half):
    """Comments of the corpus as lists of sentences of (token, label), the sentences of the wanted hash half."""
    if hashlib.sha256(Path(path).read_bytes()).hexdigest() != DENGLISCH:
        raise SystemExit("mixed.zip is not revision 0910130 of the Denglisch corpus")
    sentences = collections.defaultdict(list)
    with zipfile.ZipFile(path) as archive:
        for r in csv.DictReader(io.TextIOWrapper(archive.open("Manu_corpus_collapsed.csv"), encoding="utf-8")):
            sentences[r["source"], r["sen_id"], r["sen_num"]].append((r["token"], r["categ"]))
    out, numbers = collections.defaultdict(list), collections.defaultdict(set)
    for key, tokens in sentences.items():
        numbers[key[:2]].add(int(key[2]))               # every sentence's number, also of the other half (no words)
        digest = hashlib.sha256((SALT + "|".join(key)).encode()).digest()
        if digest[0] % 2 == half and len(tokens) >= 4:
            out[key[:2]].append((int(key[2]), key, tokens))
    groups = []
    for comment, v in sorted(out.items()):
        every, kept, before = sorted(numbers[comment]), [], None
        for number, key, tokens in sorted(v):
            # a gap: a sentence left out (other half, too short) or missing between this one and the last kept one;
            # the text before it is then unknown, so its context starts afresh
            gap = before is None or number - before != 1 or any(before < n < number for n in every)
            kept.append((key, tokens, gap)); before = number
        groups.append(kept)
    return groups


def text(tokens):
    """Tokens back to written text: no space before closing punctuation."""
    s = ""
    for t in tokens:
        s += t if not s or re.fullmatch(r"[.,!?:;)\]}'’\"]+", t) else " " + t
    return s


def pools(emit, splits):
    """Per meant word the swipes there are of it: (split, row, layout)."""
    found = collections.defaultdict(list)
    for split in splits:
        for row, line in enumerate((Path(emit) / (split + ".tsv")).read_text(encoding="utf-8").split("\n")):
            f = line.split("\t")
            if len(f) > 3 and f[2] in ("de", "en") and f[1] in LAYOUTS:
                w = replay.target(f[0])
                if w:
                    found[w].append((split, row, f[1]))
    return found


def cases(groups, found, every):
    out = []
    for comment in groups:
        written, last = "", None                       # the comment so far; the label of the last labelled word
                                                       # ("start": none known, at the comment's start or after a gap)
        for key, tokens, gap in comment:
            if gap:
                written, last = "", None               # the sentence before is not ours: nothing known before
            for i, (token, label) in enumerate(tokens):
                if label not in ("D", "E"):
                    continue
                want = replay.target(token)
                place = "start" if last is None else "same" if label == last else "switch"
                last = label
                if len(want) < 2 or not want.isalpha() or not found.get(want):
                    continue
                digest = hashlib.sha256(("mixed|" + "|".join(key) + "|" + str(i)).encode()).digest()
                if int.from_bytes(digest[:4], "big") % every:
                    continue
                pool = found[want]
                split, row, layout = pool[int.from_bytes(digest[4:8], "big") % len(pool)]
                now = text([t for t, _ in tokens[:i]])
                before = (written + " " + now if written and now else written or now)[-BEFORE:]
                out.append(dict(split=split, row=row, layout=layout, target=want, context=replay.context_of(now + " "),
                                before=before.replace("\t", " ").replace("\n", " "), label=label, place=place))
            written = (written + " " + text([t for t, _ in tokens])).strip()
    return out


def mono(emit, split, packed, sentences, every):
    """The swipes of a split in their own sentences (one language each, as replay.py has them), German and English
    only, on the layouts above: the cost side, where no language changes. "start": no word before in the sentence."""
    tables = replay.sentences(packed, sentences)
    out = []
    for number, line in enumerate((Path(emit) / (split + ".tsv")).read_text(encoding="utf-8").split("\n")):
        if not line or number % every:
            continue
        f = line.split("\t")
        word, layout, language, shard, sentence, i = f[0], f[1], f[2], int(f[3]), int(f[5]), int(f[6])
        want = replay.target(word)
        if language not in ("de", "en") or layout not in LAYOUTS or not want:
            continue
        tokens = tables[shard][sentence].split(" ") if 0 <= sentence < len(tables[shard]) else []
        if not (0 <= i < len(tokens) and replay.target(tokens[i]) == want):
            continue
        context = replay.context_of(" ".join(tokens[:i]) + " ")
        out.append(dict(split=split, row=number, layout=layout, target=want, context=context, before=context,
                        label="D" if language == "de" else "E", place="same" if context else "start"))
    return out


def run(emit, rows, flags, show, settings):
    """SwipeReplay over the rows of each split; per row the place of the meant word under each setting."""
    places, times = [None] * len(rows), [None] * len(rows)
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        src = tmp / "src"; src.mkdir()
        for name in replay.CLASSES:
            (src / (name + ".java")).write_bytes((ROOT / base.SRC / (name + ".java")).read_bytes())
        (src / "SwipeReplay.java").write_bytes((ROOT / "app/swipe/java/SwipeReplay.java").read_bytes())
        base.android_stubs(src); base.memory_stubs(src)
        (src / "AssetManager.java").write_text(replay.ASSETS)
        jar = base.CACHE / "phase2/ort/classes.jar"
        subprocess.run(["javac", "--release", "11", "-nowarn", "-encoding", "UTF-8", "-cp", str(jar), "-d", str(tmp / "classes"), *map(str, src.glob("*.java"))], cwd=ROOT, check=True)
        cp = os.pathsep.join(map(str, [tmp / "classes", jar]))
        shown = []
        for split in sorted({r["split"] for r in rows}):
            mine = sorted((r["row"], n) for n, r in enumerate(rows) if r["split"] == split)
            panel = tmp / (split + ".tsv")
            panel.write_text("".join(f"{row}\t{rows[n]['layout']}\t{rows[n]['target']}\t{rows[n]['context']}\t{rows[n]['before']}\n" for row, n in mine), encoding="utf-8", newline="\n")
            extra = ["-Dbench.show=" + str(tmp / (split + ".show"))] if show else []
            lines = subprocess.run(["java", "-Xmx3g", *flags, *extra, "-cp", cp, "ink.satz.SwipeReplay", str(Path(emit).resolve()), split, str(panel), "1"],
                                   cwd=ROOT, check=True, capture_output=True, text=True).stdout.splitlines()
            assert len(lines) == len(mine), (split, len(lines), len(mine))
            for (row, n), line in zip(mine, lines):
                f = line.split("\t")
                places[n] = [int(x) for x in f[:settings]]
                times[n] = [int(x) for x in (f[settings + 2:] if settings > 1 else f[settings + 1:settings + 2])]   # ns per setting
            if show:
                for (row, n), line in zip(mine, (tmp / (split + ".show")).read_text(encoding="utf-8").splitlines()):
                    r = rows[n]
                    shown.append(f"{r['label']}\t{r['place']}\t{r['before'][-40:]}\t{line}")
        if show:
            Path(show).write_text("\n".join(shown) + "\n", encoding="utf-8")
    return places, times


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("emit"); ap.add_argument("corpus"); ap.add_argument("out")
    ap.add_argument("--splits", default="swipe-1-dev,swipe-5-dev")
    ap.add_argument("--language", default="", help="L[,floor[,words]] instead of SwipeWords.LANGUAGE")
    ap.add_argument("--languages", default="", help="L,floor,words;...: several settings of the language in one run")
    ap.add_argument("--mono", default="", help="split:packed dir:packed split instead of the corpus: the swipes in their own sentences")
    ap.add_argument("--extra", default="app/assets/swipe-extra.txt,1.5,0.01,6", help="the extra German words as the app has them")
    ap.add_argument("--every", type=int, default=1)
    ap.add_argument("--show", default="")
    ap.add_argument("-D", action="append", default=[], help="further -D properties for SwipeReplay")
    a = ap.parse_args()
    if a.mono:
        split, packed, sentences = a.mono.split(":")
        rows, name = mono(a.emit, split, packed, sentences, a.every), split
    else:
        rows, name = cases(comments(a.corpus, 0), pools(a.emit, a.splits.split(",")), a.every), "denglisch-dev"
    settings = a.languages.split(";") if a.languages else [a.language or "SwipeWords.LANGUAGE"]
    flags = (["-Dbench.language=" + a.language] if a.language else []) + (["-Dbench.languages=" + a.languages] if a.languages else []) \
        + (["-Dbench.extra=" + a.extra] if a.extra else []) + ["-D" + d for d in a.D]
    places, times = run(a.emit, rows, flags, a.show, len(settings))
    counts = {}
    for k, setting in enumerate(settings):
        c = counts[setting] = collections.defaultdict(lambda: dict(n=0, top1=0, top3=0, won=0, lost=0))
        for r, p in zip(rows, places):
            for g in ("all", f"{r['label']} all", f"{r['label']} {r['place']}"):
                e = c[g]; e["n"] += 1; e["top1"] += p[k] == 0; e["top3"] += 0 <= p[k] < 3
                e["won"] += p[k] == 0 and p[0] != 0; e["lost"] += p[k] != 0 and p[0] == 0   # paired with the first setting
        for e in c.values():
            e["top1_share"] = round(e["top1"] / e["n"], 4); e["top3_share"] = round(e["top3"] / e["n"], 4)
        counts[setting] = dict(sorted(c.items()))
        ns = sorted(t[k] for t in times)   # one reading of SwipeWords.read per swipe, settings taking turns at running first
        counts[setting]["latency_ms"] = dict(median=round(ns[len(ns) // 2] / 1e6, 2), p95=round(ns[int(len(ns) * .95)] / 1e6, 2))
    result = dict(set=name, splits=a.splits, settings=settings, extra=a.extra, every=a.every, flags=a.D,
                  commit=subprocess.run(["git", "rev-parse", "HEAD"], cwd=ROOT, capture_output=True, text=True).stdout.strip(),
                  groups=counts)
    Path(a.out).write_text(json.dumps(result, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    for setting, c in counts.items():
        print(setting, "  ".join(f"{g} {e['top1']}/{e['n']} (+{e['won']}/-{e['lost']})" if "n" in e else f"{g} {e}" for g, e in c.items()))
    if a.out.endswith(".json"):   # for pairing runs: places only, no words
        Path(a.out[:-5] + ".places").write_text("".join("\t".join(map(str, p)) + "\n" for p in places))


if __name__ == "__main__":
    main()
