"""Turns the packed FUTO shards (tools/futo_pack.py) into training arrays: every swipe in key units, resampled.

Output <out>/<split>.npz, one row per swipe that has at least two points and a layout file:
  time [N, 64, 2] float16   u, v uniform in time (swipe_common.resample)
  path [N, 64, 3] float16   u, v uniform along the path, and ms per key width there (at most 5000)
  aspect, duration (ms), length (key widths) float32; points int32 (points of the raw swipe)
  layout, language uint8 with tables layouts, languages; word_idx int16; session, sentence int32 (as in the shard,
  per shard: add `shard` to tell them apart); invalid bool; distance float32; id int64
  words: UTF-8 text, one per line, as swiped (the display form of the sentence)
Usage: python prep.py <packed dir> <out dir> [--splits swipe-1-dev,swipe-1-train,...]
"""
import argparse
import json
from pathlib import Path

import numpy as np

import swipe_common as sc


def futo_layout(path):
    """A layout file of the dataset: key centres and half sizes on the unit square of the swipe canvas."""
    raw = json.loads(Path(path).read_text(encoding="utf-8"))
    keys = raw.get("keys", raw) if isinstance(raw, dict) else raw
    items = keys.items() if isinstance(keys, dict) else [(k.get("letter") or k.get("key") or k.get("label") or k.get("char"), k) for k in keys]
    letters, centres, rx, ry = "", [], [], []
    for name, k in items:
        if not isinstance(k, dict) or name is None or len(name) != 1 or "cx" not in k:
            continue
        letters += name.lower()
        centres.append((k["cx"], k["cy"])); rx.append(k["rx"]); ry.append(k["ry"])
    if not letters:
        raise ValueError("no keys read from %s" % path)
    across, down = 1 / (2 * float(np.median(rx))), 1 / (2 * float(np.median(ry)))   # key widths and rows on the canvas
    centres = np.asarray(centres, np.float64) * [across, down]
    return sc.Frame(letters, centres, across, Path(path).stem), across, down


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("packed", type=Path); ap.add_argument("out", type=Path)
    ap.add_argument("--splits", default="")
    a = ap.parse_args()
    a.out.mkdir(parents=True, exist_ok=True)
    layouts = {p.stem: futo_layout(p) for p in sorted((a.packed / "meta").rglob("layouts/*.json"))}
    names = sorted({p.name.rsplit("-", 1)[0] for p in a.packed.glob("*.npz")})
    for split in names:
        if a.splits and split not in a.splits.split(","):
            continue
        rows = {k: [] for k in ("time", "path", "aspect", "duration", "length", "points", "layout", "language", "word_idx",
                                "session", "sentence", "shard", "invalid", "distance", "id")}
        words, tables, skipped = [], {"layout": {}, "language": {}}, {"points": 0, "layout": 0, "canvas": 0}
        for number, p in enumerate(sorted(a.packed.glob(split + "-*.npz"))):
            s = sc.Shard(p)
            z = s.z
            shard_layouts = bytes(z["layouts"]).decode("utf-8").split("\n") if "layouts" in z else [""]
            shard_languages = bytes(z["languages"]).decode("utf-8").split("\n") if "languages" in z else [""]
            for i in range(len(s)):
                name = (shard_layouts[z["layout"][i]] if "layout" in z else "") or "qwerty"
                language = (shard_languages[z["language"][i]] if "language" in z else "") or "en"
                x, y, t = s.trace(i)
                w, h = float(z["canvas_w"][i]), float(z["canvas_h"][i])
                why = "points" if len(x) < 2 else "layout" if name not in layouts else "canvas" if w <= 0 or h <= 0 else None
                if why:
                    skipped[why] += 1
                    continue
                frame, across, down = layouts[name]
                aspect = (h / down) / (w / across)
                by_time, by_path, duration, length = sc.resample(x * across, y * down, t, aspect)
                by_path[:, 2] = np.clip(by_path[:, 2], 0, 5000)
                rows["time"].append(by_time.astype(np.float16)); rows["path"].append(by_path.astype(np.float16))
                rows["aspect"].append(aspect); rows["duration"].append(duration); rows["length"].append(length)
                rows["points"].append(len(x))
                rows["layout"].append(tables["layout"].setdefault(name, len(tables["layout"])))
                rows["language"].append(tables["language"].setdefault(language, len(tables["language"])))
                for k in ("word_idx", "session", "sentence", "invalid", "distance", "id"):
                    rows[k].append(z[k][i])
                rows["shard"].append(number)
                words.append(s.words[i])
        kinds = {"aspect": np.float32, "duration": np.float32, "length": np.float32, "points": np.int32, "layout": np.uint8,
                 "language": np.uint8, "word_idx": np.int16, "session": np.int32, "sentence": np.int32, "shard": np.int16,
                 "invalid": np.bool_, "distance": np.float32, "id": np.int64}
        out = {k: np.asarray(v, kinds[k]) for k, v in rows.items() if k in kinds}
        out["time"] = np.stack(rows["time"]); out["path"] = np.stack(rows["path"])
        text = lambda lines: np.frombuffer("\n".join(lines).encode("utf-8"), dtype=np.uint8)
        np.savez(a.out / (split + ".npz"), words=text(words), layouts=text(list(tables["layout"])),
                 languages=text(list(tables["language"])), **out)
        print(split, "swipes", len(words), "skipped", skipped, "layouts", tables["layout"], flush=True)
    meta = {name: {"keys": f.keys, "centres": f.centres.tolist(), "width": across, "rows": down} for name, (f, across, down) in layouts.items()}
    (a.out / "layouts.json").write_text(json.dumps(meta, ensure_ascii=False, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main()
