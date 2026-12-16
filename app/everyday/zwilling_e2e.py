"""Export Satz-Tippspuren (tipp_zwilling.py) for the end-to-end check in the emulator (G2-lite, VERIFY.ps1 -Checks e2e).

Picks the first N sentences per language of one typist from a frozen set, keeps only sentences whose typed words need no
long press (no umlaut or ß: the check taps, it does not hold keys) and writes them as JSON lines for the test APK:
  {"lang", "words": [{"typed", "target", "expect", "taps": [[row, fx, fy], ...]}]}
row is the letter row (0-2); fx is the position within that row's letter keys (0 = left edge of the first letter key,
1 = right edge of the last), fy within the row (0 = top, 1 = bottom). Every tap of a set lies on a letter key (taps on
Shift, Delete or beside the middle row were already lost when the set was made), so the emulator resolves the same letter
as the desktop geometry when its letter keys have equal widths.

"expect" is the desktop decision for that word: SpaceCorrection.correct(..., taps) of the working tree with the neural
context model, the previous typed words of the sentence as context, lower case (the check switches the automatic capital
off), or the typed word when it decides nothing. The history is fixed to the target words before it; when the field ends
up with another word earlier in the sentence, the keyboard sees a different context, so the check compares with "expect"
only while the field still shows the targets (desktop_comparable) and counts the rest apart. Within that, a gap means the
real input path (editor, timing) decides differently than the replay.

The file holds public sentence text (UD German-GSD / English-EWT for zw-dev) and goes only into the test APK assets in
the local cache, never into the repository. Usage: python zwilling_e2e.py --set zw-dev --typist normal --sentences 20 <out.jsonl>
"""
import argparse
import json
from pathlib import Path

import touch_bench as bench
import touch_space as ts
import tipp_zwilling as zw


def export(name, typist, per_lang):
    manifest, sentences = zw.load(name)
    picked, rows = [], []
    for lang in ("de", "en"):
        geo = bench.Geometry(lang)
        width = len(geo.rows[0])
        count = 0
        for s in sentences:
            if count >= per_lang:
                break
            if s["lang"] != lang or s["typist"] != typist:
                continue
            words = [w for w in s["words"] if not w.get("skip")]
            if any(isinstance(t, str) for w in words for t in w["taps"]) or any(not w["typed"] for w in words):
                continue
            count += 1
            out, history = [], []
            for w in words:
                taps = []
                for xn, y in w["taps"]:
                    r = min(2, max(0, int(y)))
                    letters = len(geo.rows[r])
                    fx = (xn * width - geo.start[r]) / (letters * geo.unit[r])
                    taps.append([r, round(min(1., max(0., fx)), 4), round(y - r, 4)])
                out.append(dict(typed=w["typed"], target=w["target"], taps=taps))
                rows.append(dict(lang=lang, typed=w["typed"], target=w["target"], history=bench.context_of(" ".join(history)),
                                 taps=[(xn * width, y) for xn, y in w["taps"]]))
                history.append(w["target"])
            picked.append(dict(lang=lang, words=out))
    decided = ts.replay(rows, None, ts.TAPS, None, True)
    flat = [w for s in picked for w in s["words"]]
    for w, d in zip(flat, decided, strict=True):
        w["expect"] = w["typed"] if d[0] == "-" else d[0].lower()
    return manifest, picked


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--set", default="zw-dev")
    parser.add_argument("--typist", default="normal", choices=list(zw.TYPISTS))
    parser.add_argument("--sentences", type=int, default=20, help="sentences per language")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    manifest, picked = export(args.set, args.typist, args.sentences)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text("".join(json.dumps(s, ensure_ascii=False, separators=(",", ":")) + "\n" for s in picked), encoding="utf-8")
    print(json.dumps(dict(set=args.set, set_sha256=manifest["set_sha256"], typist=args.typist,
                          sentences={l: sum(s["lang"] == l for s in picked) for l in ("de", "en")},
                          words=sum(len(s["words"]) for s in picked))))


if __name__ == "__main__":
    main()
