"""Freeze and attribute a bounded sample of owned sentences from Tatoeba's detailed exports."""
import bz2
import hashlib
import heapq
import sys
from pathlib import Path

app = Path(__file__).resolve().parents[1]
cache = Path(sys.argv[1])
cc0 = {line.split("\t")[0] for line in bz2.decompress((app/"data/tatoeba-eng-cc0.tsv.bz2").read_bytes()).decode().splitlines()}
for lang in ("deu", "eng"):
    def owned():
        with bz2.open(cache/f"{lang}-detailed.tsv.bz2", "rt", encoding="utf-8") as lines:
            for line in lines:
                fields = line.rstrip("\n").split("\t")
                if len(fields)!=6:
                    continue
                ident, _, text, author, _, _ = fields
                if author in ("", r"\N") or ident in cc0 or not 3 <= len(text.split()) <= 24:
                    continue
                yield hashlib.sha256(ident.encode()).digest(), ident, author, text
    sample = heapq.nsmallest(35000, owned())
    with bz2.open(app/f"data/tatoeba-{lang}-sample.tsv.bz2","wt",encoding="utf-8",newline="\n") as out:
        for _, ident, author, sentence in sample:
            print(ident, author, sentence, sep="\t", file=out)
    with (app/f"assets/tatoeba-{lang}-credits.txt").open("w",encoding="utf-8") as out:
        print("Tatoeba contributors. Each sentence ID links to https://tatoeba.org/sentences/show/ID and is credited to the contributor on the same line. CC BY 2.0 FR or CC0 where dedicated. Sentence text tokenized for lexical counts and neural training.", file=out)
        authors={}
        for _, ident, author, _ in sample:
            authors.setdefault(author,[]).append(int(ident))
        for author, ids in sorted(authors.items()):
            print(author, " ".join(map(str,sorted(ids))), sep="\t", file=out)

