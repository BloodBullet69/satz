"""Builds a set of recorded swipes for the keyboard comparison in the emulator (docs/research/gboard-vergleich/harness,
SwipeRunner): whole sentences of the packed FUTO shards, one item per swiped word with the words before it as context.

Traces are written in key units of the letter block (x in key widths from the left edge of the q key, y in rows
from the top of the first letter row, ms since the finger landed), so every keyboard gets the same movement on its
own keys. Sentences are chosen by a hash of the seed, the shard and the sentence; a word whose text is not the
word_idx-th word of its sentence, or with fewer than two points, is left out (counted).

The set stays local (public MIT recordings, but large); the comparison keeps its SHA-256 and the counts.
Usage: python gbswipe.py <packed dir> <split> <out.jsonl> --seed NAME [--words 1000] [--language en] [--layout qwerty]
                         [--dev-tenths N]
--dev-tenths keeps only sessions on the development side of tools/split.py (same rule), for a split that was cut in two.
"""
import argparse
import hashlib
import json
import re
import sys
import unicodedata
import zlib
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import prep  # noqa: E402
import swipe_common as sc  # noqa: E402


def target(word):
    w = unicodedata.normalize("NFC", word).lower().replace("’", "'")
    return re.sub(r"^[\W_]+|[\W_]+$", "", w)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("packed", type=Path); ap.add_argument("split"); ap.add_argument("out", type=Path)
    ap.add_argument("--seed", required=True); ap.add_argument("--words", type=int, default=1000)
    ap.add_argument("--language", default=""); ap.add_argument("--layout", default="")
    ap.add_argument("--dev-tenths", type=int, default=0)
    a = ap.parse_args()
    layouts = {p.stem: prep.futo_layout(p) for p in sorted((a.packed / "meta").rglob("layouts/*.json"))}
    groups, lost = {}, {"points": 0, "layout": 0, "sentence": 0}
    for number, p in enumerate(sorted(a.packed.glob(a.split + "-*.npz"))):
        s = sc.Shard(p); z = s.z
        names = bytes(z["layouts"]).decode("utf-8").split("\n") if "layouts" in z else [""]
        languages = bytes(z["languages"]).decode("utf-8").split("\n") if "languages" in z else [""]
        for i in range(len(s)):
            name = (names[z["layout"][i]] if "layout" in z else "") or "qwerty"
            language = (languages[z["language"][i]] if "language" in z else "") or "en"
            if a.language and language != a.language or a.layout and name != a.layout:
                continue
            if a.dev_tenths and zlib.crc32(("%d/%d" % (number, int(z["session"][i]))).encode()) % 10 >= a.dev_tenths:
                continue
            x, y, t = s.trace(i)
            tokens, at, want = s.sentences[int(z["sentence"][i])].split(" "), int(z["word_idx"][i]), target(s.words[i])
            why = "points" if len(x) < 2 else "layout" if name not in layouts or "q" not in layouts[name][0].keys else \
                "sentence" if not want or not 0 <= at < len(tokens) or target(tokens[at]) != want else None
            if why:
                lost[why] += 1
                continue
            frame, across, down = layouts[name]
            qu, qv = (float(c) for c in frame.centres[frame.keys.index("q")])
            trace = [[round(float(u) * float(across) - qu + .5, 3), round(float(v) * float(down) - qv + .5, 3), int(ms)] for u, v, ms in zip(x, y, t)]
            key = (number, int(z["session"][i]), int(z["sentence"][i]))
            groups.setdefault(key, []).append(dict(
                id=f"{a.split}-{number}-{int(z['id'][i])}", language=language, layout=name, word=want, word_idx=at,
                context="".join(tok + " " for tok in tokens[:at]), distance=round(float(z["distance"][i]), 4),
                at=[number, int(z["session"][i]), int(z["sentence"][i]), len(x)], trace=trace))
    order = sorted(groups, key=lambda k: hashlib.sha256(f"{a.seed}:{k[0]}:{k[1]}:{k[2]}".encode()).hexdigest())
    items = []
    for key in order:
        if len(items) >= a.words:
            break
        items.extend(sorted(groups[key], key=lambda r: r["word_idx"]))
    text = "".join(json.dumps(r, ensure_ascii=False, separators=(",", ":")) + "\n" for r in items).encode("utf-8")
    a.out.write_bytes(text)
    print(json.dumps(dict(seed=a.seed, split=a.split, language=a.language, layout=a.layout, items=len(items),
                          first_words=sum(r["word_idx"] == 0 for r in items), left_out=lost, sha256=hashlib.sha256(text).hexdigest())))

if __name__ == "__main__":
    main()
