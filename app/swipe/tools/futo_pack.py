"""Packs the public FUTO swipe dataset (JSON lines) into compact numpy shards for the Satz swipe benchmarks.

Source: https://huggingface.co/datasets/futo-org/swipe.futo.org (MIT, real swipes collected by FUTO, see
docs/research/swipe-tippen.md). The raw files are 6.9 GB of JSON; the shards keep every field the benchmarks
need at about a tenth of the size. Nothing here is personal to Satz users: the data is the public dataset.

Each shard is an .npz with one row per swipe:
  id int64, timestamp int64, word_idx int16, canvas_w/canvas_h float32, distance float32, invalid bool,
  orientation, language, layout uint8 (index into orientations, languages, layouts; the last two are empty
  text where the source has no such field, i.e. English on QWERTY), session int32 (index into sessions),
  sentence int32 (index into sentences), n int32 (points of the swipe), and the points of all swipes one after another:
  x, y float32 as in the source, t uint16 milliseconds since the swipe's first point (65535 = that or later).
  words, sessions, sentences, orientations, languages, layouts: UTF-8 text, one entry per line.
Swipes with two fingers (swipe-5, dual_finger = 1, points given per hand) are left out and counted as "dual".
Usage: python futo_pack.py <raw dir> <out dir> [--shard 100000] [--only <part of a file path>]
Prints one JSON line of statistics per source file; writes <out dir>/stats.json with all of them.
"""
import argparse
import hashlib
import json
import sys
from pathlib import Path

import numpy as np


def text(lines):
    return np.frombuffer("\n".join(s.replace("\n", " ").replace("\r", " ") for s in lines).encode("utf-8"), dtype=np.uint8)


class Shard:
    def __init__(self):
        self.rows = {k: [] for k in ("id", "timestamp", "word_idx", "canvas_w", "canvas_h", "distance", "invalid",
                                     "orientation", "language", "layout", "session", "sentence", "n")}
        self.words, self.x, self.y, self.t = [], [], [], []
        self.tables = {k: {} for k in ("orientation", "language", "layout", "session", "sentence")}

    def index(self, table, value):
        t = self.tables[table]
        return t.setdefault(value, len(t))

    def add(self, r, pts):
        rows = self.rows
        rows["id"].append(int(r.get("id", -1)))
        rows["timestamp"].append(int(r.get("timestamp") or 0))
        rows["word_idx"].append(int(r.get("word_idx") if r.get("word_idx") is not None else -1))
        rows["canvas_w"].append(float(r.get("canvas_width") or 0))
        rows["canvas_h"].append(float(r.get("canvas_height") or 0))
        d = r.get("distance")
        rows["distance"].append(float(d) if d is not None else float("nan"))
        rows["invalid"].append(bool(r.get("potentially_invalid_sentence")))
        rows["orientation"].append(self.index("orientation", str(r.get("orientation") or "")))
        rows["language"].append(self.index("language", str(r.get("language") or "")))
        rows["layout"].append(self.index("layout", str(r.get("layout") or "")))
        rows["session"].append(self.index("session", str(r.get("session") or "")))
        rows["sentence"].append(self.index("sentence", str(r.get("sentence") or "")))
        rows["n"].append(len(pts))
        self.words.append(str(r.get("word") or ""))
        if pts:
            t0 = pts[0][2]
            self.x.append(np.asarray([p[0] for p in pts], dtype=np.float32))
            self.y.append(np.asarray([p[1] for p in pts], dtype=np.float32))
            self.t.append(np.clip(np.asarray([p[2] - t0 for p in pts], dtype=np.float64), 0, 65535).astype(np.uint16))

    def __len__(self):
        return len(self.words)

    def save(self, path):
        r = self.rows
        cat = lambda parts, dtype: np.concatenate(parts) if parts else np.zeros(0, dtype)
        np.savez_compressed(
            path,
            id=np.asarray(r["id"], np.int64), timestamp=np.asarray(r["timestamp"], np.int64),
            word_idx=np.asarray(r["word_idx"], np.int16), canvas_w=np.asarray(r["canvas_w"], np.float32),
            canvas_h=np.asarray(r["canvas_h"], np.float32), distance=np.asarray(r["distance"], np.float32),
            invalid=np.asarray(r["invalid"], np.bool_), orientation=np.asarray(r["orientation"], np.uint8),
            language=np.asarray(r["language"], np.uint8), layout=np.asarray(r["layout"], np.uint8),
            session=np.asarray(r["session"], np.int32), sentence=np.asarray(r["sentence"], np.int32),
            n=np.asarray(r["n"], np.int32), x=cat(self.x, np.float32), y=cat(self.y, np.float32), t=cat(self.t, np.uint16),
            words=text(self.words), sessions=text(list(self.tables["session"])),
            sentences=text(list(self.tables["sentence"])), orientations=text(list(self.tables["orientation"])),
            languages=text(list(self.tables["language"])), layouts=text(list(self.tables["layout"])))


def points(r):
    out = []
    for p in r.get("data") or []:
        if isinstance(p, dict):
            x, y, t = p.get("x"), p.get("y"), p.get("t")
        else:  # a plain [t, x, y] or [x, y, t] triple is not expected; fail loudly rather than guess
            raise ValueError("unexpected point format: %r" % (p,))
        if x is None or y is None or t is None:
            continue
        out.append((float(x), float(y), float(t)))
    return out


def pack(source, out, name, shard_size):
    sha = hashlib.sha256()
    shard, part, count = Shard(), 0, 0
    lens, xs, ys, widths, heights, durations = [], [], [], [], [], []
    sessions, sentences, orientations, keys = set(), set(), {}, {}
    invalid = bad = dual = 0
    combos = {}
    first = None
    with open(source, "rb") as f:
        for line in f:
            sha.update(line)
            line = line.strip()
            if not line:
                continue
            try:
                r = json.loads(line)
                if r.get("dual_finger"):
                    dual += 1
                    continue
                pts = points(r)
            except (ValueError, TypeError) as e:
                bad += 1
                if bad <= 3:
                    print("skipped a line of %s: %s" % (source.name, e), file=sys.stderr)
                continue
            if first is None:
                first = {k: (v if k != "data" else v[:3]) for k, v in r.items()}
                for k in r:
                    keys[k] = type(r[k]).__name__
            shard.add(r, pts)
            count += 1
            lens.append(len(pts))
            sessions.add(r.get("session")); sentences.add(r.get("sentence"))
            o = str(r.get("orientation")); orientations[o] = orientations.get(o, 0) + 1
            invalid += bool(r.get("potentially_invalid_sentence"))
            c = "%s/%s" % (r.get("language") or "", r.get("layout") or ""); combos[c] = combos.get(c, 0) + 1
            widths.append(float(r.get("canvas_width") or 0)); heights.append(float(r.get("canvas_height") or 0))
            if pts and count % 20 == 0:
                xs.extend(p[0] for p in pts); ys.extend(p[1] for p in pts)
                durations.append(pts[-1][2] - pts[0][2])
            if len(shard) >= shard_size:
                shard.save(out / ("%s-%03d.npz" % (name, part))); part += 1; shard = Shard()
    if len(shard):
        shard.save(out / ("%s-%03d.npz" % (name, part))); part += 1
    q = lambda a, ps: [float(v) for v in np.percentile(np.asarray(a, dtype=np.float64), ps)] if len(a) else []
    ps = [0, 1, 5, 25, 50, 75, 95, 99, 100]
    stats = {"file": str(source.name), "name": name, "sha256": sha.hexdigest(), "bytes": source.stat().st_size,
             "swipes": count, "unparsed": bad, "dual": dual, "language_layout": combos, "shards": part, "sessions": len(sessions), "sentences": len(sentences),
             "orientations": orientations, "potentially_invalid": invalid, "fields": keys, "percentiles": ps,
             "points": q(lens, ps), "x": q(xs, ps), "y": q(ys, ps), "canvas_w": q(widths, ps), "canvas_h": q(heights, ps),
             "duration_ms": q(durations, ps), "first_record": first}
    print(json.dumps(stats, ensure_ascii=False))
    return stats


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("raw", type=Path); ap.add_argument("out", type=Path); ap.add_argument("--shard", type=int, default=100000)
    ap.add_argument("--only", default="")
    a = ap.parse_args()
    for stream in (sys.stdout, sys.stderr):      # the statistics hold words of the data; a Windows console is not UTF-8
        stream.reconfigure(encoding="utf-8", errors="replace")
    a.out.mkdir(parents=True, exist_ok=True)
    files = sorted(p for p in a.raw.rglob("*.jsonl") if a.only in p.relative_to(a.raw).as_posix())
    if not files:
        sys.exit("no .jsonl files under %s" % a.raw)
    all_stats = []
    for p in files:
        rel = p.relative_to(a.raw)
        name = "-".join(rel.with_suffix("").parts).replace(" ", "_")
        if len(rel.parts) == 1:
            name = "swipe-1-" + name
        all_stats.append(pack(p, a.out, name, a.shard))
    name = "stats.json" if not a.only else "stats-%s.json" % a.only.replace("/", "-")
    (a.out / name).write_text(json.dumps(all_stats, ensure_ascii=False, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main()
