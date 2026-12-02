"""Sample a separately sourced English test panel. No entries are packaged in the IME."""
import csv
import hashlib
from pathlib import Path
import re
import sys

REVISION = "b41eb62e9a8096c9ba6636e2365d3f56018a203c"
SOURCE = f"https://raw.githubusercontent.com/crate-ci/typos/{REVISION}/crates/typos-dict/assets/words.csv"
EXPECTED = "9f527a304e4ea717a4dc1b6fc5f3a4d50b8c872f17792097e28422bb595226db"


def freeze(source, output, existing):
    if hashlib.sha256(source.read_bytes()).hexdigest() != EXPECTED:
        raise ValueError(f"Expected pinned dictionary from {SOURCE}")
    # Prevent success on a previously scored LibreOffice typo from counting again.
    excluded = {line.split("\t")[1] for line in existing.read_text(encoding="utf-8").splitlines()}
    pairs = []
    with source.open(encoding="utf-8", newline="") as stream:
        for row in csv.reader(stream):
            if len(row) != 2 or not all(re.fullmatch(r"[a-z]{3,24}", w) for w in row):
                continue
            typo, target = row
            if typo != target and typo not in excluded:
                pairs.append((hashlib.sha256(typo.encode()).digest(), typo, target))
    with output.open("w", encoding="utf-8", newline="") as out:
        for _, typo, target in sorted(pairs)[:4000]:
            print("en", typo, target, sep="\t", file=out)


if __name__ == "__main__":
    freeze(*map(Path, sys.argv[1:]))
