"""Desktop Space replay, not an emulator run. gbv2 is comparison-only.
Fetch refs/pull/161/head once for the frozen fixture. Set up KEYBOARD_CACHE as for
touch_space.py (desktop ONNX runtime). Use the same app/assets on both sides.
"""
import argparse
import collections
import hashlib
import json
import math
import subprocess
from pathlib import Path

import touch_space as space

FIXTURE = "17d890f739239d9a535b20141f0d00da92721bae"
DIRECTORY = "docs/research/gboard-vergleich/"
DIGEST = "6ad55ef46992f1dde6622239b72c2ca6df16803e2354cdf1097e835fdee44fd0"
ERROR_GROUPS = {"stark", "dreher", "dreher_slip", "umlaut"}


def fixture(name):
    return subprocess.check_output(["git", "show", f"{FIXTURE}:{DIRECTORY}{name}"], cwd=space.ROOT)


def rows():
    data = fixture("gbv2.jsonl")
    if hashlib.sha256(data).hexdigest() != DIGEST:
        raise ValueError("unexpected gbv2 digest")
    items = list(map(json.loads, data.splitlines()))
    panel = []
    for start in range(0, len(items), 160):
        raw = fixture(f"results/raw/satz084-gbv2-{start:04d}.jsonl")
        header, *records = map(json.loads, raw.splitlines())
        geo = header["geometry"]
        left = geo["q"][0] - geo["q"][2] / 2
        width = geo["p"][0] + geo["p"][2] / 2 - left
        for item, record in zip(items[start:start+160], records, strict=True):
            if item["id"] != record["id"] or not record["before"].startswith(item["context"]):
                raise ValueError("inconsistent recorded field")
            typed = record["before"][len(item["context"]):]
            points = []
            letters = [t for t in item["taps"] if t[0] != "Shift"]
            for (key, dx, dy), hit in zip(letters, typed.lower(), strict=True):
                x, y, w, h = geo[key]
                hit_y, hit_height = geo[hit][1], geo[hit][3]
                # serialize() uses a ten-unit-wide board and a fraction within the hit row.
                relative_y = .5 + (y + dy*h - hit_y) / hit_height
                points.append((10 * (x + dx*w - left) / width, min(.99999, max(0, relative_y))))
            panel.append(dict(lang="de", typed=typed, taps=points, history=space.bench.context_of(item["context"])))
    return items, panel


def summarize(items, panel, outputs):
    counts = collections.defaultdict(collections.Counter)
    elapsed = []
    for item, row, (replacement, nanos) in zip(items, panel, outputs, strict=True):
        got = row["typed"] if replacement == "-" else replacement
        faulty = item["group"] in ERROR_GROUPS
        groups = ["all", item["lang"]]
        if item["target"][0].isupper():
            groups.append("capitalized")
        for group in groups:
            c = counts[group]
            if faulty:
                c["typo_cases"] += 1
                c["exact_target"] += got == item["target"]
                c["wrong_change"] += got not in (row["typed"], item["target"])
            else:
                c["control_cases"] += 1
                c["control_misses"] += got != item["target"]
                c["wrong_control_change"] += got not in (row["typed"], item["target"])
        elapsed.append(int(nanos))
    return dict(counts=counts, p95_ns=sorted(elapsed)[math.ceil(.95*len(elapsed))-1])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ref", required=True)
    parser.add_argument("out", type=Path)
    args = parser.parse_args()
    ref = subprocess.check_output(["git", "rev-parse", "--verify", args.ref+"^{commit}"], cwd=space.ROOT, text=True).strip()
    for name in ("lex.pack", "context.onnx"):
        path = f"app/assets/{name}"
        blob = subprocess.check_output(["git", "rev-parse", f"{ref}:{path}"], cwd=space.ROOT)
        if blob != subprocess.check_output(["git", "hash-object", path], cwd=space.ROOT):
            raise ValueError("asset mismatch: "+name)
    items, panel = rows()
    outputs = space.replay(panel, ref, space.TAPS, neural=True)
    report = dict(commit=ref, fixture=FIXTURE, sha256=DIGEST, **summarize(items, panel, outputs))
    args.out.write_text(json.dumps(report, indent=2)+"\n", encoding="utf-8")


if __name__ == "__main__":
    main()
