"""Build the separate QA APK's paired clean/slipped test panel from UD test partitions."""
import hashlib
from pathlib import Path
import sys

rows = ("qwertzuiop", "asdfghjkl", "yxcvbnm")
horizontal = {c: row[max(0, i-1):i] + row[i+1:i+2]
              for row in rows for i, c in enumerate(row)}


def write_panel(source, out, language):
    previous = ""
    for n, line in enumerate(source.read_text(encoding="utf-8").splitlines()):
        if not line:
            previous = ""
            continue
        fields = line.split("\t")
        if not fields[0].isdigit():
            continue
        word = fields[1]
        if len(word) == 3 and word.islower() and word.isalpha() and previous:
            choices = horizontal.get(word[-1], "")
            byte = hashlib.sha256(f"{source.name}-{n}".encode()).digest()[0]
            typo = word[:-1] + choices[byte % len(choices)] if choices else ""
            print(language, previous, word, typo, sep="\t", file=out)
        previous = word.lower() if word.isalpha() else ""


if __name__ == "__main__":
    cache, output = map(Path, sys.argv[1:])
    with output.open("w", encoding="utf-8", newline="\n") as out:
        for language in ("de", "en"):
            write_panel(cache / (language + "-test.conllu"), out, language)
            held = cache / "046" / (language + "-dev.conllu")
            digest = {"de": "39c7b34178ca9f339422640ca9373c88a1b7a94b0eacc7fa8ec247587550853b",
                      "en": "de507882611c54f19934f9a65d654b37f55a5c315da1794b9f13348b28b39c12"}
            if hashlib.sha256(held.read_bytes()).hexdigest() != digest[language]:
                raise ValueError(f"Unexpected {language} validation partition")
            write_panel(held, out, language + "-validation")
