"""Builds the German set of recorded swipes for the keyboard comparison in the emulator from the HeliBoard Gesture
Data Project (single words, no text before them), in the format of gbswipe.py.

The rule is fixed in docs/research/swipe-tippen.md ("Schlussmessung: vorab festgelegt"):
- half A: words whose SHA-256 of "swipe-de-a:" + word (lower case, as target) begins with a hex digit below 8;
- gestures on QWERTZ without an umlaut row (first letter row q w e r t z u i o p, no key ä, ö or ü), one finger, at
  least two points, a meant word of at least two letters from a-z, ä, ö, ü, ß;
- per word the gesture with the smallest SHA-256 of "<seed>:" + its uuid; the words ordered by SHA-256 of
  "<seed>:" + word, the first --words of them.
A trace is written in key units of the letter block like gbswipe.py (centre of q at 0.5 / 0.5; the key width is
the distance of the centres of q and w, the row height that of the first and second letter row, both from the
gesture's own key sizes), time in ms since the first point. Nothing is filtered by quality, frequency or by whether
a keyboard knows the word; what the rule leaves out is counted.

The data is CC BY-SA 4.0 and stays local, as does the set; only counts and the SHA-256 are printed. --tail N writes
the last N words of the order (never among the chosen ones) to a second file, for checking the format by hand.
Usage: python heliswipe.py <heliboard dir> <out.jsonl> --seed heliswipe1 [--words 1000] [--tail 5 --tail-out x.jsonl]
Needs Python 3.14 (compression.zstd).
"""
import argparse
import hashlib
import json
import re
import unicodedata
from collections import Counter
from compression import zstd
from pathlib import Path

LETTERS = re.compile(r"[a-zäöüß]{2,}")


def target(word):
    w = unicodedata.normalize("NFC", word).lower().replace("’", "'")
    return re.sub(r"^[\W_]+|[\W_]+$", "", w)


def sha(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def centre(k):
    return k["left"] + k["width"] / 2, k["top"] + k["height"] / 2


def board(keys):
    """Key centres of the letters, or None when the board is not QWERTZ without an umlaut row."""
    letters = {k["value"].lower(): centre(k) for k in keys if len(k["value"]) == 1 and k["value"].isalpha()}
    if any(c in letters for c in "äöü") or not all(c in letters for c in "qwertzuiopa"):
        return None
    rows = sorted({round(y) for x, y in letters.values()})
    first = sorted((x, c) for c, (x, y) in letters.items() if round(y) == rows[0])
    if "".join(c for x, c in first)[:10] != "qwertzuiop":
        return None
    return letters


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("heliboard", type=Path); ap.add_argument("out", type=Path)
    ap.add_argument("--seed", required=True); ap.add_argument("--words", type=int, default=1000)
    ap.add_argument("--tail", type=int, default=0); ap.add_argument("--tail-out", type=Path)
    a = ap.parse_args()
    files = sorted(p for p in a.heliboard.glob("compressed/*/*/*.zst") if p.parent.name.split("-")[0] == "de")
    counts, lost, best = Counter(), Counter(), {}
    for p in files:
        for g in json.loads(zstd.decompress(p.read_bytes()).decode("utf-8")):
            counts["gestures"] += 1
            want = target(g.get("targetWord") or "")
            if int(sha("swipe-de-a:" + want)[0], 16) >= 8:
                continue
            counts["half_a"] += 1
            letters = board(g["keyboardInfo"]["keys"])
            if letters is None:
                lost["layout"] += 1
                continue
            counts["half_a_qwertz_no_umlaut_row"] += 1
            points = g["gesture"]
            why = "fingers" if len({q["id"] for q in points}) > 1 else "points" if len(points) < 2 else \
                "word" if not LETTERS.fullmatch(want) else None
            if why:
                lost[why] += 1
                continue
            key = sha(a.seed + ":" + g["uuid"])
            if want in best and best[want][0] <= key:
                lost["other_gesture_same_word"] += 1
                continue
            if want in best:
                lost["other_gesture_same_word"] += 1
            (qx, qy), (wx, _), (_, ay) = letters["q"], letters["w"], letters["a"]
            width, row, start = wx - qx, ay - qy, points[0]["millis"]
            trace = [[round((q["x"] - qx) / width + .5, 3), round((q["y"] - qy) / row + .5, 3), int(q["millis"] - start)] for q in points]
            best[want] = (key, dict(id="heliswipe-" + g["uuid"], language="de", layout="qwertz", word=want, word_idx=0, context="",
                                    source=p.parent.parent.name, trace=trace))
    order = sorted(best, key=lambda w: sha(a.seed + ":" + w))
    items = [best[w][1] for w in order[:a.words]]
    text = "".join(json.dumps(r, ensure_ascii=False, separators=(",", ":")) + "\n" for r in items).encode("utf-8")
    a.out.write_bytes(text)
    result = dict(seed=a.seed, files=len(files), counts=dict(counts), words_eligible=len(best), items=len(items),
                  left_out=dict(lost), sha256=hashlib.sha256(text).hexdigest())
    if a.tail:
        tail = [best[w][1] for w in order[max(a.words, len(order) - a.tail):]]
        a.tail_out.write_text("".join(json.dumps(r, ensure_ascii=False, separators=(",", ":")) + "\n" for r in tail), encoding="utf-8")
        result["tail"] = len(tail)
    print(json.dumps(result))


if __name__ == "__main__":
    main()
