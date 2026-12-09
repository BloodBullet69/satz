"""Komposita beim Wischen (docs/research/swipe-komposita.md): the German words of wordfreq 3.1.1 large_de
that lex.pack lacks, with their Zipf frequency, as extra words for swiping only.

Cleaning (decided on general grounds, before any held-out): letters a-z, ä, ö, ü, ß only; no word whose spelling with
every ß written ss is a lexicon word; no word for which a spelling with one ß for ss or with one umlaut for a, o, u is
more frequent in wordfreq or in the lexicon (Swiss and umlaut-less spellings: "aktivitaten", "grossgemeinden"; words
needing two such changes, "befehlsgemäss", stay).

Usage: python extra_words.py <wordfreq wheel or large_de.msgpack.gz> <lex.tsv of LexDump> <out.tsv>
The wheel comes from PyPI (wordfreq==3.1.1, data CC BY-SA 4.0, as lex.pack).
The shipped app/assets/swipe-extra.txt is the lines of <out.tsv> with Zipf >= 1.5 and at least 6 letters
(SwipeExtra.MIN_ZIPF, MIN_LETTERS), in the same order.
"""
import gzip
import io
import re
import sys
import zipfile

import msgpack


def load(path):
    if path.endswith(".whl"):
        with zipfile.ZipFile(path) as z:
            raw = z.read("wordfreq/data/large_de.msgpack.gz")
    else:
        raw = open(path, "rb").read()
    data = msgpack.unpackb(gzip.decompress(raw), raw=False)
    return {w: 9 - i / 100 for i, bucket in enumerate(data[1:]) for w in bucket}   # cB bucket i: 10^(-i/100) -> Zipf


def main():
    zipf = load(sys.argv[1])
    lex = {line.split("\t", 1)[0] for line in open(sys.argv[2], encoding="utf-8")}
    known = lambda w: zipf[w] if w in zipf else 9 if w in lex else -1   # a lexicon word wordfreq lacks counts as frequent
    umlaut = {"a": "ä", "o": "ö", "u": "ü"}
    n = 0
    with open(sys.argv[3], "w", encoding="utf-8", newline="\n") as out:
        for w, z in sorted(zipf.items(), key=lambda x: (-x[1], x[0])):
            if w in lex or not re.fullmatch(r"[a-zäöüß]+", w) or w.replace("ß", "ss") in lex:
                continue
            others = [w[:i] + umlaut[c] + w[i + 1:] for i, c in enumerate(w) if c in umlaut]
            others += [w[:i] + "ß" + w[i + 2:] for i in range(len(w) - 1) if w[i:i + 2] == "ss"]
            if any(known(o) > z for o in others):
                continue
            out.write(f"{w}\t{z:.2f}\n"); n += 1
    print(n, "words")


if __name__ == "__main__":
    main()
