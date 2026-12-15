"""General sentence starts for the strip after a finished sentence (assets/starts.txt).

Counts the first word of every Tatoeba sentence in app/data (German sample, English CC0 export and sample) whose ID is
even; odd IDs stay out for the check below. Names are left out: a word counts only where it is written in lower case in
at least half of its uses inside a sentence (English "I" excepted). Keeps the TOP most frequent starts per language with
their share of all counted starts.

    python app/tools/sentence_starts.py            writes app/assets/starts.txt
    python app/tools/sentence_starts.py --check [UD test .conllu ...]
        how often the first word of a held-out sentence is among the three offered (odd Tatoeba IDs, and UD test files).
"""
import bz2
import re
import sys
from collections import Counter
from pathlib import Path

APP = Path(__file__).resolve().parents[1]
TOP = 48
WORD = re.compile(r"[^\W\d_]+(?:['’][^\W\d_]+)*")
FILES = {"de": ("tatoeba-deu-sample.tsv.bz2",), "en": ("tatoeba-eng-cc0.tsv.bz2", "tatoeba-eng-sample.tsv.bz2")}


def sentences(lang, keep):
    for name in FILES[lang]:
        for line in bz2.decompress((APP / "data" / name).read_bytes()).decode("utf-8").splitlines():
            fields = line.split("\t")
            if len(fields) >= 3 and fields[0].isdigit() and keep(int(fields[0])):
                yield fields[2]


def norm(word):
    return word.replace("’", "'").lower()


def table(lang):
    starts, lower, inside = Counter(), Counter(), Counter()
    for text in sentences(lang, lambda i: i % 2 == 0):
        words = WORD.findall(text)
        if not words:
            continue
        starts[norm(words[0])] += 1
        for w in words[1:]:
            inside[norm(w)] += 1
            lower[norm(w)] += w[0].islower()
    total = sum(starts.values())
    ok = [(w, c) for w, c in starts.most_common() if w == "i" and lang == "en" or inside[w] and lower[w] / inside[w] >= .5]
    return [(w, c / total) for w, c in ok[:TOP]]


def write():
    with (APP / "assets/starts.txt").open("w", encoding="utf-8", newline="\n") as out:
        print("# General sentence starts (app/tools/sentence_starts.py): language, word, share of counted starts.", file=out)
        print("# From the even sentence IDs of the bundled Tatoeba sentences (see tatoeba-*-credits.txt, SOURCES.txt).", file=out)
        for lang in ("de", "en"):
            for w, p in table(lang):
                print(lang, w, f"{p:.5f}", sep="\t", file=out)


def offered(tables, english, n=3):
    score = Counter()
    for (lang, weight) in (("de", 1 - english), ("en", english)):
        for w, p in tables[lang]:
            score[w] += weight * p
    return [w for w, _ in score.most_common(n)]


def ud(path):
    for block in Path(path).read_text(encoding="utf-8").split("\n\n"):
        for line in block.splitlines():
            cols = line.split("\t")
            if len(cols) > 1 and cols[0].isdigit():
                if WORD.fullmatch(cols[1]):
                    yield cols[1]
                break


def check(paths):
    tables = {lang: table(lang) for lang in ("de", "en")}
    sets = {f"tatoeba-{lang}-odd": (lang, [(WORD.findall(t) or [""])[0] for t in sentences(lang, lambda i: i % 2 == 1)]) for lang in ("de", "en")}
    for p in paths:
        sets[Path(p).name] = ("en" if Path(p).name.startswith("en") else "de", ud(p))
    for name, (lang, firsts) in sets.items():
        firsts = [norm(w) for w in firsts if w]
        for label, english in (("known language", 1.0 if lang == "en" else 0.0), ("mixed .5", .5)):
            shown = offered(tables, english)
            hit = sum(w in shown for w in firsts)
            print(f"{name}\t{label}\tn={len(firsts)}\ttop3={hit / len(firsts):.2%}\t{shown}")


if __name__ == "__main__":
    if sys.argv[1:2] == ["--check"]:
        check(sys.argv[2:])
    else:
        write()
