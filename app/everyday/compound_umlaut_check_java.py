"""Self-check of the compound umlaut rule in SpaceCorrection (COMPOUND_UMLAUT) on hand-made words, no corpus text.

Each case is typed at the key centres, mid-sentence, with the tap positions SatzIME passes on, through the working tree's
SpaceCorrection.correct(..., taps). The expected output is "-" for no change. Run before and after every change of the rule:
    KEYBOARD_CACHE=... python compound_umlaut_check_java.py
"""
import sys

import touch_bench as bench
import touch_space as space

# (typed, history, expected output). History is the previous words as SatzIME passes them (lower case, space separated).
CASES = [
    # Two lexicon nouns, one of them without its umlaut: the compound with the umlaut is the only spelling.
    # (Schlusselbund and Zahnburste the tap decoder already repairs; they guard that the rule does not get in its way.)
    ("Schlusselbund", "ich suche meinen", "Schlüsselbund"),
    ("Gemusesuppe", "es gibt heute", "Gemüsesuppe"),
    ("Zahnburste", "ich brauche eine neue", "Zahnbürste"),
    ("Wassermuhle", "wir besuchen die alte", "Wassermühle"),
    # A noun with a linking s before the second noun.
    ("Gefuhlsausbruch", "das war ein", "Gefühlsausbruch"),
    # Two spellings fit (Zubehörladen, Zubehörläden): the rule abstains.
    ("Zubehorladen", "das ist ein", "-"),
    # A place adjective whose second part as typed is a word (burger), and an English word: never touched.
    ("Waldenburger", "der", "-"),
    ("Smartwatch", "meine neue", "-"),
    # A word the lexicon knows stays as it is.
    ("Blumentopf", "der", "-"),
    # Both halves are words as typed: a compound the lexicon lacks, typed correctly; never touched.
    ("Katzenbaum", "der", "-"),
    # Shorter than eight letters: the rule does not apply.
    ("Turgriff", "der", "-"),
]


def main():
    rows = []
    geo = bench.Geometry("de")
    for typed, history, _ in CASES:
        rows.append(dict(lang="de", typed=typed, history=history, taps=[geo.centre[c] for c in typed.lower()]))
    out = space.replay(rows, None, space.TAPS, neural=True)
    failed = 0
    for (typed, history, want), (got, _) in zip(CASES, out, strict=True):
        ok = got == want
        failed += not ok
        print(("ok  " if ok else "FAIL"), typed, "->", got, "" if ok else f"(expected {want})")
    print(f"{len(CASES) - failed}/{len(CASES)} passed")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
