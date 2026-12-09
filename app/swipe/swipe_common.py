"""Shared pieces of the swipe research code: lexicon, key layouts, the packed FUTO data and trace features.

Coordinates: a keyboard frame in key units. u counts key widths from the left edge of the letter rows, v counts
rows from the top of the first letter row (row r has its centre at v = r + .5). A layout is a list of keys with
their centres in that frame, so the same model and decoder serve QWERTY, QWERTZ and the row with ä, ö, ü.
"""
import struct
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[2]
POINTS = 64                      # points a trace is resampled to (uniform in time)
FEATURES = 7                     # see train.batch: position, step, speed, aspect, pace or duration


def read_lexicon(path=ROOT / "app/assets/lex.pack"):
    """words (sorted, normalized), capitalize flags and the unigram prior of lex.pack, as Predictor reads them."""
    b = Path(path).read_bytes()
    n = struct.unpack_from(">i", b, 0)[0]
    o = 4
    words, cap = [], np.zeros(n, bool)
    for i in range(n):
        l = struct.unpack_from(">H", b, o)[0]
        cap[i] = b[o + 2]
        words.append(b[o + 3:o + 3 + l].decode("utf-8"))
        o += 3 + l
    o += 4 * n                   # base
    prior = np.frombuffer(b, ">f4", n, o).astype(np.float32)
    return words, cap, prior


class Layout:
    """Letter keys with centres in key units. rows: (letters, side weight) as in LetterGeometry."""

    def __init__(self, rows, name):
        self.name = name
        self.width = max(len(l) + 2 * s for l, s in rows)   # key widths across the board
        self.keys, cu, cv = "", [], []
        for r, (letters, side) in enumerate(rows):
            total = len(letters) + 2 * side
            scale = self.width / total                        # every row fills the board width
            for i, c in enumerate(letters):
                self.keys += c
                cu.append((side + i + .5) * scale)
                cv.append(r + .5)
        self.centres = np.stack([np.asarray(cu, np.float32), np.asarray(cv, np.float32)], 1)
        self.index = {c: i for i, c in enumerate(self.keys)}
        fold = {"ä": "a", "ö": "o", "ü": "u", "ß": "s"}
        for c, base in fold.items():                          # without an own key, the base letter's key
            if c not in self.index and base in self.index:
                self.index[c] = self.index[base]

    def sequence(self, word, collapse=True):
        """Key indices a swipe for this word passes; None when a letter has no key. Other signs are skipped."""
        out = []
        for c in word:
            k = self.index.get(c)
            if k is None:
                if c.isalpha():
                    return None
                continue
            if collapse and out and out[-1] == k:
                continue
            out.append(k)
        return out or None


class Frame:
    """A layout given by key centres (FUTO layout files): keys, centres in key units, board width in key widths."""

    def __init__(self, keys, centres, width, name):
        self.name, self.keys, self.width = name, keys, width
        self.centres = np.asarray(centres, np.float32)
        self.index = {c: i for i, c in enumerate(keys)}
        for c, base in {"ä": "a", "ö": "o", "ü": "u", "ß": "s"}.items():
            if c not in self.index and base in self.index:
                self.index[c] = self.index[base]

    sequence = Layout.sequence


QWERTY = Layout([("qwertyuiop", 0), ("asdfghjkl", .5), ("zxcvbnm", 1.45)], "qwerty")
QWERTZ = Layout([("qwertzuiop", 0), ("asdfghjkl", .5), ("yxcvbnm", 1.45)], "qwertz")
QWERTZ_UMLAUT = Layout([("qwertzuiopü", 0), ("asdfghjklöä", 0), ("yxcvbnm", 1.45)], "qwertz-umlaut")


def resample(u, v, t, aspect, n=POINTS):
    """Two views of a trace, n points each: uniform in time and uniform along the path.

    Returns (time view [n, 2], path view [n, 3], duration ms, path length in key widths). The path view carries,
    as its third value, the time the finger took per key width around that point (ms, 0 where unknown): the
    dwell that a view by path length would otherwise lose. Timestamps that stand still or run backwards are
    spread one millisecond apart, so both views are defined for every trace and easy to repeat in Java.
    """
    u, v = np.asarray(u, np.float64), np.asarray(v, np.float64)
    t = np.asarray(t, np.float64)
    if len(u) == 1:
        one = np.stack([np.full(n, u[0]), np.full(n, v[0])], 1)
        return one, np.concatenate([one, np.zeros((n, 1))], 1), 0.0, 0.0
    dt = np.maximum(np.diff(t), 1.0)
    tau = np.concatenate([[0.0], np.cumsum(dt)])
    grid = np.linspace(0, tau[-1], n)
    by_time = np.stack([np.interp(grid, tau, u), np.interp(grid, tau, v)], 1)
    step = np.hypot(np.diff(u), np.diff(v) * aspect)
    arc = np.concatenate([[0.0], np.cumsum(step)])
    if arc[-1] <= 1e-6:
        return by_time, np.concatenate([by_time * 0 + by_time[:1], np.zeros((n, 1))], 1), float(tau[-1]), 0.0
    arc = arc + np.arange(len(arc)) * 1e-9                      # strictly increasing for the interpolation
    grid = np.linspace(0, arc[-1], n)
    when = np.interp(grid, arc, tau)
    pace = np.gradient(when) / (arc[-1] / (n - 1))              # ms per key width
    by_path = np.stack([np.interp(grid, arc, u), np.interp(grid, arc, v), pace], 1)
    return by_time, by_path, float(tau[-1]), float(arc[-1])


def features(u, v, aspect):
    """Model input for resampled traces, [..., n, FEATURES]. aspect = key height / key width on the screen.

    Kept to what a few lines of Java reproduce exactly: positions around the board's middle, central differences
    (one-sided at the ends) with the vertical step in key widths, and the speed.
    """
    u, v = np.asarray(u, np.float32), np.asarray(v, np.float32)
    du, dv = np.gradient(u, axis=-1), np.gradient(v, axis=-1) * aspect
    return np.stack([u - 5, v - 1.5, du, dv, np.hypot(du, dv), np.broadcast_to(np.float32(aspect), u.shape)], -1).astype(np.float32)


def key_basis(centres, width, order=8):
    """Fixed cosine basis of every key centre, [keys, order*order]: the model's output is a function over the board."""
    x = np.clip(centres[:, 0] / width, 0, 1)[:, None]
    y = np.clip(centres[:, 1] / 3, 0, 1)[:, None]
    i = np.arange(order)[None, :]
    bx, by = np.cos(np.pi * i * x), np.cos(np.pi * i * y)
    return (bx[:, :, None] * by[:, None, :]).reshape(len(centres), order * order).astype(np.float32)


class Shard:
    """One packed .npz of futo_pack.py."""

    def __init__(self, path):
        z = np.load(path)
        self.z = {k: z[k] for k in z.files}
        lines = lambda k: bytes(self.z[k]).decode("utf-8").split("\n")
        self.words, self.sessions, self.sentences = lines("words"), lines("sessions"), lines("sentences")
        self.orientations = lines("orientations")
        self.start = np.concatenate([[0], np.cumsum(self.z["n"])])

    def __len__(self):
        return len(self.words)

    def trace(self, i):
        a, b = self.start[i], self.start[i + 1]
        return self.z["x"][a:b], self.z["y"][a:b], self.z["t"][a:b]
