"""Paired desktop replay of the compound umlaut rule in SpaceCorrection (COMPOUND_UMLAUT) against a named baseline commit.

Both sides replay SpaceCorrection.correct(..., taps) in Java with the neural context shares, at the key centres, mid-sentence,
for words begun with Shift. The baseline is a commit, the candidate the working tree. Only counts and hashes are written,
except for the held-out source under CC BY 4.0 (court decisions), whose new errors are listed word by word for the PR.

Splits:
  dev8    the frozen panel of dev8_compound_umlaut.py (PR #260, SHA-256 c72df791...), development only. Also checks that the Java
          rule decides exactly like the Python prototype a1c5383 (noun pair) on every abstention of the baseline.
  devu    development: the same construction as test18s on UD German-GSD train (dev8's German source), PROPN as names.
  test18s held out, once (registry: test18s). Court decisions of the Legal Entity Recognition corpus (elenanereiss/
          Legal-Entity-Recognition, data/ler.conll, CC BY 4.0) and the GermEval-2021 training comments (germeval2021toxic/
          SharedTask, counted only). Capitalized words mid-sentence the lexicon lacks, 8 to 24 letters: typed as spelled
          ("clean", only words without umlauts, where the rule could act) and with every umlaut written as its plain vowel
          ("umlaut"). Entity tokens of the court decisions count as names; the comments carry no tags, so every new error
          there counts double like a name.
Use --freeze first and record the printed hash, then --sha256 HASH --out FILE.

Acceptance rule (07.12.2026): at most one new wrong replacement per 20 additional repairs and at most 0.2 % of the
cases; names and English words count double.
"""
import argparse
from collections import Counter, defaultdict
import csv
import hashlib
import io
import json
import math
import re
import subprocess
from pathlib import Path

import dev8_compound_umlaut as study
import touch_bench as bench
import touch_space as space

CACHE = study.ctx.CACHE
LER = ("t18/ler.conll", "https://raw.githubusercontent.com/elenanereiss/Legal-Entity-Recognition/master/data/ler.conll")
GERMEVAL = ("t18/germeval21-train.csv", "https://raw.githubusercontent.com/germeval2021toxic/SharedTask/main/Data%20Sets/GermEval21_TrainData.csv")
# Entity classes of the court decisions that are names: persons, judges, lawyers, places, streets, landscapes, organizations,
# companies, institutions, courts, brands. Norms, regulations, case law and literature (GS, VO, EUN, VS, VT, RS, LIT) are neither
# names nor plain nouns and are left out.
NAMES = {"PER", "RR", "AN", "LD", "ST", "STR", "LDS", "ORG", "UN", "INN", "GRT", "MRK"}
SKIP = {"GS", "VO", "EUN", "VS", "VT", "RS", "LIT"}
WORD = re.compile("[A-ZÄÖÜ][a-zäöüß]{7,23}")
CAPS = {"clean": 3000, "umlaut": 3000}
SALT = "satz-compound-umlaut-test18s|"
DEV8 = "c72df791728465d53a43986c6b19fa44a7a101cdc177ffec7099eff1c5dc041c"


def digest(data):
    return hashlib.sha256(data).hexdigest()


def row(target, typed, history, group, name):
    geo = bench.Geometry("de")
    return dict(lang="de", group=group, name=name, target=target, typed=typed, history=history,
                taps=[geo.centre.get(c, c) for c in typed.lower()])


def ler_sentences():
    out, words = [], []
    for line in (CACHE / LER[0]).read_text(encoding="utf-8").splitlines():
        if not line.strip():
            if words: out.append(words)
            words = []
            continue
        token, tag = line.rsplit(" ", 1)
        words.append((token, tag[2:] if tag != "O" else "O"))
    if words: out.append(words)
    return out


def germeval_sentences():
    text = (CACHE / GERMEVAL[0]).read_text(encoding="utf-8")
    comments = [r["comment_text"] for r in csv.DictReader(io.StringIO(text))]
    return [[(t, "O") for t in s] for s in study.ctx.plain(comments)]


def test18s_rows(words, dev=False):
    rows = []
    parts = (("gsd", gsd_sentences(), True),) if dev else (("court", ler_sentences(), True), ("comments", germeval_sentences(), False))
    for source, sentences, tagged in parts:
        buckets = defaultdict(dict)
        for sentence in sentences:
            history = []
            for i, (target, tag) in enumerate(sentence):
                context = bench.context_of(" ".join(history))
                history.append(target)
                if not i or not context or tag in SKIP or not WORD.fullmatch(target) or target.lower() in words:
                    continue
                name = tagged and tag in NAMES
                plain = target.translate(study.FOLD)
                kind = "clean" if plain == target else "umlaut"
                group = f"{source}/{'name' if name else 'noun'}/{kind}"
                if target not in buckets[group]:
                    buckets[group][target] = row(target, plain, context, group, name or not tagged)
        for group, bucket in sorted(buckets.items()):
            order = sorted(bucket, key=lambda w: digest((SALT + w).encode()))
            rows.extend(bucket[w] for w in order[:CAPS[group.rsplit("/", 1)[1]]])
    return rows


def gsd_sentences():
    out, words = [], []
    for line in study.ctx.bench.read("de-train.conllu", study.ctx.SOURCES["dev8"]["de"][2]).read_text(encoding="utf-8").splitlines():
        if not line.strip():
            if words: out.append(words)
            words = []
        elif re.match(r"^\d+\t", line):
            f = line.split("\t")
            words.append((f[1], "PER" if f[3] == "PROPN" else "O"))
    if words: out.append(words)
    return out


def dev8_rows():
    panel = study.panel()
    if digest(json.dumps(panel, ensure_ascii=False, separators=(",", ":")).encode()) != DEV8:
        raise ValueError("dev8 panel differs from PR #260")
    # English words count double like names (project rule); the dev8 panel's English group is en/clean.
    return [dict(r, group=r["group"] + "/" + r["kind"], name=r["group"] == "en") for r in panel]


def summarize(rows, base, cand, proto=None):
    counts = defaultdict(Counter)
    errors = Counter()
    times = {"baseline": [], "candidate": []}
    for r, b, c, *p in zip(rows, base, cand, *([proto] if proto else []), strict=True):
        times["baseline"].append(int(b[1]))
        times["candidate"].append(int(c[1]))
        got = {k: r["typed"] if o[0] == "-" else o[0] for k, o in (("baseline", b), ("candidate", c))}
        weight = 2 if r["name"] else 1
        for key in (r["group"], "all"):
            g = counts[key]
            g["cases"] += 1
            for side, out in got.items():
                g[side + "_exact"] += out == r["target"]
                g[side + "_wrong_change"] += out not in (r["typed"], r["target"])
            g["gained"] += got["candidate"] == r["target"] != got["baseline"]
            g["lost"] += got["baseline"] == r["target"] != got["candidate"]
            new_wrong = got["candidate"] != got["baseline"] and got["candidate"] != r["target"]
            g["new_wrong"] += new_wrong
            g["new_wrong_weighted"] += weight * new_wrong
            if p:
                g["prototype_disagrees"] += (p[0] or "-") != c[0]
        if got["candidate"] != got["baseline"] and got["candidate"] != r["target"] and r["group"].startswith(("court/", "gsd/")):
            errors[f"{r['group']}: {r['typed']} -> {got['candidate']} (meant {r['target']})"] += 1
    a = counts["all"]
    allowed = min(a["gained"] / 20, .002 * a["cases"])
    verdict = dict(gained=a["gained"], new_wrong_weighted=a["new_wrong_weighted"], allowed=round(allowed, 2),
                   passes=a["new_wrong_weighted"] <= allowed)
    p95 = {k: round(sorted(v)[math.ceil(.95 * len(v)) - 1] / 1e6, 3) for k, v in times.items()}
    return dict(counts=counts, verdict=verdict, space_host_p95_ms=p95, court_errors=sorted(errors))


def prototype(rows, base, words, nouns):
    folded = defaultdict(list)
    for w in words:
        plain = w.translate(study.FOLD)
        if plain != w:
            folded[plain].append(w)
    return [study.proposal(r["typed"], words, nouns, folded, True, True) if b[0] == "-" else b[0] for r, b in zip(rows, base, strict=True)]


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--split", choices=("dev8", "devu", "test18s"), required=True)
    parser.add_argument("--baseline", required=True)
    parser.add_argument("--freeze", action="store_true")
    parser.add_argument("--sha256")
    parser.add_argument("--out", type=Path)
    parser.add_argument("--latency", type=int, metavar="N", help="instead of counting: N alternating runs of each side, p50/p95/mean of the host time")
    args = parser.parse_args()
    ref = subprocess.check_output(["git", "rev-parse", "--verify", args.baseline + "^{commit}"], cwd=space.ROOT, text=True).strip()
    for name in ("lex.pack", "context.onnx"):
        path = f"app/assets/{name}"
        if subprocess.check_output(["git", "rev-parse", f"{ref}:{path}"], cwd=space.ROOT) != subprocess.check_output(["git", "hash-object", path], cwd=space.ROOT):
            raise ValueError("baseline and working tree must share " + name)
    words, nouns = study.lexicon()
    sources = {}
    if args.split == "dev8":
        rows = dev8_rows()
    elif args.split == "devu":
        rows = test18s_rows(words, dev=True)
    else:
        sources = {name: digest((CACHE / name).read_bytes()) for name, _ in (LER, GERMEVAL)}
        rows = test18s_rows(words)
    fingerprint = digest(json.dumps([[r["group"], r["typed"], r["target"], r["history"]] for r in rows], ensure_ascii=False).encode())
    if args.freeze:
        print(fingerprint, len(rows), dict(sorted(Counter(r["group"] for r in rows).items())), sources)
        return
    if args.sha256 != fingerprint or not args.out:
        parser.error("supply the frozen hash and an output path")
    if args.latency:
        runs = {"baseline": [], "candidate": []}
        for _ in range(args.latency):
            for side, r in (("baseline", ref), ("candidate", None)):
                t = sorted(int(o[1]) for o in space.replay(rows, r, space.TAPS, neural=True))
                runs[side].append(dict(p50_ms=round(t[math.ceil(.5 * len(t)) - 1] / 1e6, 3), p95_ms=round(t[math.ceil(.95 * len(t)) - 1] / 1e6, 3),
                                       mean_ms=round(sum(t) / len(t) / 1e6, 3)))
        median = {side: round(sorted(x["p95_ms"] for x in v)[len(v) // 2], 3) for side, v in runs.items()}
        args.out.parent.mkdir(parents=True, exist_ok=True)
        args.out.write_text(json.dumps(dict(split=args.split, baseline=ref, panel_sha256=fingerprint, runs=runs, median_p95_ms=median), indent=2) + "\n")
        print(median)
        return
    base = space.replay(rows, ref, space.TAPS, neural=True)
    cand = space.replay(rows, None, space.TAPS, neural=True)
    proto = prototype(rows, base, words, nouns) if args.split == "dev8" else None
    report = dict(split=args.split, baseline=ref, candidate="working tree (see the commit of this file)", panel_sha256=fingerprint,
                  sources=sources, **summarize(rows, base, cand, proto))
    if args.split == "dev8":
        report.pop("court_errors")
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps(report["verdict"]), report["space_host_p95_ms"])


if __name__ == "__main__":
    main()
