"""Splits a prepared set of swipes (prep.py) into a training and a development part by session, so that no writer's
session is on both sides.

  python split.py <prepared dir> <split> <name> [--dev-tenths 5] [--language de]

Writes <name>-train.npz and <name>-dev.npz next to the source. A session goes to the development part when the
CRC-32 of "<shard>/<session>" modulo 10 is below --dev-tenths, so the split repeats exactly. Prints the counts per
language and layout on both sides. With --language only that language's swipes are kept, on the same sides as
without it (to weight one language more in training without touching its development part).
"""
import argparse
import zlib
from collections import Counter
from pathlib import Path

import numpy as np


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("data", type=Path); ap.add_argument("split"); ap.add_argument("name")
    ap.add_argument("--dev-tenths", type=int, default=5); ap.add_argument("--language", default="")
    a = ap.parse_args()
    z = np.load(a.data / (a.split + ".npz"))
    words = bytes(z["words"]).decode("utf-8").split("\n")
    languages = bytes(z["languages"]).decode("utf-8").split("\n"); layouts = bytes(z["layouts"]).decode("utf-8").split("\n")
    side = {}
    dev = np.zeros(len(words), bool)
    for i, key in enumerate(zip(z["shard"].tolist(), z["session"].tolist())):
        if key not in side:
            side[key] = zlib.crc32(("%d/%d" % key).encode()) % 10 < a.dev_tenths
        dev[i] = side[key]
    text = lambda lines: np.frombuffer("\n".join(lines).encode("utf-8"), dtype=np.uint8)
    only = np.ones(len(words), bool) if not a.language else z["language"] == languages.index(a.language)
    for part, keep in (("train", ~dev & only), ("dev", dev & only)):
        out = {k: z[k][keep] for k in z.files if k not in ("words", "layouts", "languages")}
        np.savez(a.data / ("%s-%s.npz" % (a.name, part)), words=text([w for w, k in zip(words, keep) if k]),
                 layouts=z["layouts"], languages=z["languages"], **out)
        groups = Counter((languages[g], layouts[l]) for g, l in zip(z["language"][keep].tolist(), z["layout"][keep].tolist()))
        print("%s-%s" % (a.name, part), "swipes", int(keep.sum()), "sessions", sum(1 for v in side.values() if v == (part == "dev")),
              " ".join("%s/%s:%d" % (g[0], g[1], n) for g, n in sorted(groups.items())), flush=True)


if __name__ == "__main__":
    main()
