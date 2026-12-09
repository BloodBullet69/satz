"""Makes artificial swipes for words of the lexicon, as an addition to real ones in training (never for measuring).

Real German swipes are few. The net then learns the shapes of frequent English words along with the places of the
keys. Artificial swipes of German words show it more words on the German layouts. A finger is drawn as a point
that is pulled towards one key after the other: it cuts corners, overshoots, misses the middle of a key by a
little and trembles. Speed, damping, the distance at which it turns to the next key, the offsets and the size of
the keys on the screen are drawn anew for every swipe.

  python synth.py <prepared dir> <name> [--language de] [--layouts qwertz,german,qwerty] [--count 200000] [--seed 1]
                  [--flatten 0.75] [--pull 0.008,0.028]
  python synth.py <prepared dir> <split> --stats [--language de]

--stats writes nothing: it prints, for a prepared split (real or artificial), the tenth, the median and the nine
tenths of duration, path length, keys, time per key and of the path length against the straight way through the
key centres, to set --pull so that artificial swipes take about as long as real ones.

Reads <prepared dir>/layouts.json (prep.py) and writes <prepared dir>/<name>.npz in the format of prep.py, with
session, sentence and id -1. Words come from app/assets/lex.pack; --language de takes a word by the German part of
its frequency (lang.share), en by the English part, flattened (--flatten) so that rare words are seen as well.
"""
import argparse
import json
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import swipe_common as sc  # noqa: E402

ROOT = Path(__file__).resolve().parents[3]
STEPS = 900


def english_share(n):
    """The English share of every lexicon word (Predictor.share), None when lang.share does not fit the pack."""
    raw = (ROOT / "app/assets/lang.share").read_bytes()
    if int.from_bytes(raw[:4], "big") != n:
        return None
    q = np.frombuffer(raw, np.uint8, n, 4).astype(np.float64)
    return np.where(q == 0, 0.0, 2 ** ((q - 255) / 16))


def draw(targets, lengths, aspect, rng, pull):
    """Paths of a batch: targets [B, L, 2] in key units (u, v), lengths [B]. Returns u, v, t [B, STEPS] and ends [B]."""
    b = len(lengths)
    a = aspect[:, None]
    goal = targets * np.stack([np.ones_like(a), a], -1)                  # isotropic: key widths in both directions
    dt = rng.choice([8.0, 10.0, 12.0, 16.0], b)                          # ms between two touch events
    omega = rng.uniform(pull[0], pull[1], b)                             # pull towards the key, 1/ms
    zeta = rng.uniform(.55, 1.05, b)                                     # below 1 the finger overshoots
    turn = rng.uniform(.1, .42, b)                                       # distance at which it turns to the next key
    stop = rng.uniform(.05, .25, b)                                      # distance to the last key at which it lifts
    at = np.zeros(b, int)
    pos = goal[:, 0] + rng.normal(0, .05, (b, 2)); vel = np.zeros((b, 2))
    xs = np.zeros((b, STEPS, 2)); end = np.full(b, STEPS - 1)
    done = np.zeros(b, bool)
    rows = np.arange(b)
    for s in range(STEPS):
        xs[:, s] = pos
        target = goal[rows, at]
        gap = np.hypot(*(target - pos).T)
        last = at == lengths - 1
        finished = ~done & last & (gap < stop) & (s > 2)
        end[finished] = s; done |= finished
        if done.all():
            break
        at = np.where(~last & (gap < turn), at + 1, at)
        target = goal[rows, at]
        acc = (omega ** 2)[:, None] * (target - pos) - (2 * zeta * omega)[:, None] * vel
        vel = vel + acc * dt[:, None]
        pos = pos + vel * dt[:, None]
    # Tremble: smoothed noise, a few hundredths of a key.
    noise = rng.normal(0, 1, (b, STEPS + 8, 2))
    kernel = np.hanning(9); kernel /= np.sqrt((kernel ** 2).sum())
    smooth = np.stack([np.apply_along_axis(lambda r: np.convolve(r, kernel, "valid"), 1, noise[:, :, k]) for k in range(2)], -1)
    xs = xs + smooth * rng.uniform(.01, .05, (b, 1, 1))
    t = np.arange(STEPS)[None, :] * dt[:, None]
    return xs[:, :, 0], xs[:, :, 1] / a, t, end


def stats(data, split, language):
    """Prints what real and artificial swipes are compared by."""
    z = np.load(data / (split + ".npz")); raw = json.loads((data / "layouts.json").read_text(encoding="utf-8"))
    words = bytes(z["words"]).decode("utf-8").split("\n"); names = bytes(z["layouts"]).decode("utf-8").split("\n")
    languages = bytes(z["languages"]).decode("utf-8").split("\n")
    frames = {n: sc.Frame(raw[n]["keys"], raw[n]["centres"], raw[n]["width"], n) for n in names if n in raw}
    keys, straight, rows = [], [], []
    for i, w in enumerate(words):
        f = frames.get(names[z["layout"][i]])
        seq = f.sequence(w.lower()) if f is not None and languages[z["language"][i]] == language else None
        if not seq or len(seq) < 2 or ("invalid" in z and z["invalid"][i]):
            continue
        c = f.centres[seq]
        rows.append(i); keys.append(len(seq))
        straight.append(float(np.hypot(np.diff(c[:, 0]), np.diff(c[:, 1]) * z["aspect"][i]).sum()))
    rows, keys, straight = np.asarray(rows), np.asarray(keys), np.maximum(np.asarray(straight), 1e-3)
    q = lambda v: [round(float(x), 2) for x in np.quantile(v, [.1, .5, .9])]
    print(split, language, "swipes", len(rows), "tenth, median, nine tenths: ms", q(z["duration"][rows]), "key widths", q(z["length"][rows]),
          "keys", q(keys), "ms per key", q(z["duration"][rows] / keys), "ms per key width", q(z["duration"][rows] / np.maximum(z["length"][rows], 1e-3)),
          "path against the straight way", q(z["length"][rows] / straight), flush=True)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("data", type=Path); ap.add_argument("name")
    ap.add_argument("--language", default="de", choices=["de", "en"])
    ap.add_argument("--layouts", default="qwertz,german,qwerty")
    ap.add_argument("--count", type=int, default=200000); ap.add_argument("--seed", type=int, default=1)
    ap.add_argument("--flatten", type=float, default=.75, help="exponent on the word frequency when drawing words")
    ap.add_argument("--pull", default="0.008,0.028", help="range of the pull towards the next key, 1/ms: sets the speed")
    ap.add_argument("--batch", type=int, default=20000); ap.add_argument("--stats", action="store_true")
    a = ap.parse_args()
    if a.stats:
        return stats(a.data, a.name, a.language)
    rng = np.random.default_rng(a.seed)
    pull = [float(x) for x in a.pull.split(",")]
    raw = json.loads((a.data / "layouts.json").read_text(encoding="utf-8"))
    names = [n for n in a.layouts.split(",") if n in raw]
    if not names:
        raise SystemExit("none of the layouts %s in layouts.json" % a.layouts)
    frames = [sc.Frame(raw[n]["keys"], raw[n]["centres"], raw[n]["width"], n) for n in names]
    words, _, prior = sc.read_lexicon()
    share = english_share(len(words))
    if share is None:
        raise SystemExit("lang.share does not belong to lex.pack")
    weight = prior * (share if a.language == "en" else 1 - share)
    usable = np.array([w.isalpha() and 2 <= len(w) <= 24 for w in words]) & (weight > 0)
    p = np.where(usable, weight, 0) ** a.flatten
    p /= p.sum()
    out = {k: [] for k in ("time", "path", "aspect", "duration", "length", "points", "layout")}
    kept, tried = [], 0
    while len(kept) < a.count:
        b = min(a.batch, a.count - len(kept) + 64)
        picks = rng.choice(len(words), b, p=p); lay = rng.integers(0, len(frames), b); tried += b
        seqs = [frames[l].sequence(words[w]) for w, l in zip(picks, lay)]
        ok = [i for i, s in enumerate(seqs) if s is not None and 2 <= len(s) <= 28]
        most = max(len(seqs[i]) for i in ok)
        targets = np.zeros((len(ok), most, 2)); lengths = np.zeros(len(ok), int)
        for row, i in enumerate(ok):
            c = frames[lay[i]].centres[seqs[i]]
            targets[row, :len(c)] = c; targets[row, len(c):] = c[-1]; lengths[row] = len(c)
        aspect = rng.uniform(.95, 1.7, len(ok))
        # Where the finger aims: off the middle of the key, the whole swipe shifted a little, one key in sixteen missed widely.
        wide = rng.random((len(ok), most, 1)) < .06
        targets = targets + rng.normal(0, .1, (len(ok), 1, 2)) + rng.normal(0, 1, (len(ok), most, 2)) * np.where(wide, .36, .15)
        u, v, t, end = draw(targets, lengths, aspect, rng, pull)
        for row, i in enumerate(ok):
            n = end[row] + 1
            if n < 4 or len(kept) == a.count:
                continue
            by_time, by_path, duration, length = sc.resample(u[row, :n], v[row, :n], t[row, :n], aspect[row])
            by_path[:, 2] = np.clip(by_path[:, 2], 0, 5000)
            out["time"].append(by_time.astype(np.float16)); out["path"].append(by_path.astype(np.float16))
            out["aspect"].append(aspect[row]); out["duration"].append(duration); out["length"].append(length)
            out["points"].append(n); out["layout"].append(lay[i]); kept.append(words[picks[i]])
    n = len(kept)
    text = lambda lines: np.frombuffer("\n".join(lines).encode("utf-8"), dtype=np.uint8)
    np.savez(a.data / (a.name + ".npz"), words=text(kept), layouts=text(names), languages=text([a.language]),
             time=np.stack(out["time"]), path=np.stack(out["path"]),
             aspect=np.asarray(out["aspect"], np.float32), duration=np.asarray(out["duration"], np.float32),
             length=np.asarray(out["length"], np.float32), points=np.asarray(out["points"], np.int32),
             layout=np.asarray(out["layout"], np.uint8), language=np.zeros(n, np.uint8), word_idx=np.zeros(n, np.int16),
             session=np.full(n, -1, np.int32), sentence=np.full(n, -1, np.int32), shard=np.zeros(n, np.int16),
             invalid=np.zeros(n, np.bool_), distance=np.zeros(n, np.float32), id=np.full(n, -1, np.int64))
    per = {name: int((np.asarray(out["layout"]) == i).sum()) for i, name in enumerate(names)}
    print(a.name, "swipes", n, "of", tried, "drawn", "different words", len(set(kept)), "layouts", per, flush=True)
    stats(a.data, a.name, a.language)


if __name__ == "__main__":
    main()
