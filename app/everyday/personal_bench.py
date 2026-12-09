"""Prototype benchmark for the personal engine: does learning from a writer's earlier text predict their later text?

Decision support for docs/research/persoenlichkeits-engine.md. Nothing here is product code.

Every writer's posts are replayed in the order they were written. Before the first letter and after every letter
of a sampled word the replay asks for the three suggestions, typed without mistakes and without tap positions.
After a post is finished, every variant learns from it, so a variant only ever knows earlier posts
(the text field of the current post is known to all variants through the port of EditorMemory).

The general model is a Python port of Predictor.context() and Predictor.suggest() without taps: the n-gram
counts of lex.pack, the lexicon prior, the neural context.onnx and the words of the current text field.

Variants (all share the general model):
  general      the general model as the app runs it (no strip at the first word of a sentence)
  general+     the general model, asked at the first word of a sentence too
  rule         port of what Vault.observe()/Vault.personal() do today: rows counted in distinct days, at most
               3000 rows, learned words go first in the strip. Assumes every word was typed by hand.
  rule-nocap   the same without the limit of 3000 rows
  cache        the writer's word counts mixed in with a fixed weight (Fowler et al. 2015)
  count        approach A: word counts rescale the general model, the writer's words outside the lexicon come
               from their own counts, counts of word pairs (and triples) are added as observations on top
               (the more often a context was seen, the more they count), optionally a short horizon
  recall       approach B: every learned word is stored with the state of the neural context model before it;
               at prediction the most similar stored states vote (continuous cache / nearest neighbours)
  count+recall both

Grids (--grid): `unigram`, `ngram`, `recall` and `combine` are the tuning runs on the `tune` half, in that
order; `final` holds the variants of the document with the constants chosen there.

Data: One Million Posts Corpus (Schabus, Skowron, Trapp, SIGIR 2017), user comments of an Austrian news site,
CC BY-NC-SA 4.0, from https://github.com/OFAI/million-post-corpus (release v1.0.0), unpacked to
$KEYBOARD_CACHE/omp/million_post_corpus/corpus.sqlite3. Only read for counting; no text is written anywhere,
the result files hold counts only. Writers are split by a hash of their id:
  dev9p   even hash. `tune` half for choosing constants, `check` half to report them.
  test9p  odd hash. Held out for the implementation; this script refuses to read it without --allow-heldout.

Usage: KEYBOARD_CACHE=... python personal_bench.py --part tune|check [--grid name] [--writers N] out.json
Needs numpy, regex, onnx and onnxruntime.

Java mode (--java, section 11 of the document): the app's Predictor and WordMemory (PersonalReplay.java) replay the
same writers, typed without mistakes at the centres of the keys of the German layout (so the strip runs through the
touch decoder as in the app), with whole-word repairs filling empty slots as in SatzIME.predict. Strips:
  general   Predictor without the memory (the strip of the app without anything learned)
  rule      today's rule (port above, verified against the Java code) in front of the Java general strip
  personal  Predictor with the memory, plus the learned phrases the app keeps (Vault.personal/prefixedPhrase); called
            stage1 in the result files of stage 1
  ref       with --ref <commit>: the strip with the memory of that commit (stage 2: stage 1 on main), paired word by
            word; the counters vsref_* count words won and lost against it
--ref <commit> compiles the Predictor of another commit as well and counts strips where its general strip differs.
Needs javac/java and onnxruntime classes (phase2/ort/classes.jar) in the cache.
"""
import argparse
import bisect
import collections
import datetime
import hashlib
import heapq
import json
import math
import multiprocessing
import os
import sqlite3
import struct
import subprocess
import sys
import time
import unicodedata
from pathlib import Path

for _name in ("OMP_NUM_THREADS", "OPENBLAS_NUM_THREADS", "MKL_NUM_THREADS"):
    os.environ.setdefault(_name, "1")   # one writer per process; threads inside a process only get in the way

import numpy as np
import regex

ROOT = Path(__file__).resolve().parents[2]
CACHE = Path(os.environ.get("KEYBOARD_CACHE", ROOT.parents[1] / "work"))
ASSETS = ROOT / "app/assets"
CORPUS = ("omp/million_post_corpus/corpus.sqlite3", "a18794962a57f46107fc391b906c03ea8d4a445927d7940a976e63efcc8bc1b4")
SALT = "satz-personal-9p|"
WINDOW = 12
STREAM_WORDS = 20000      # words replayed per writer; writers with fewer are skipped
SAMPLE = 25               # one post in SAMPLE is measured
BUCKETS = (1000, 3000, 10000, 20000, 50000, 100000)   # words learned before the measured word: <1k, 1-3k, 3-10k, ...

BREAK = regex.compile(r"[.!?\n]")
WORD = regex.compile(r"[\p{L}\p{M}]+(?:['’][\p{L}\p{M}]+)*")
LEARNABLE = regex.compile(r"[\p{L}][\p{L}’'\-]{1,39}")
ROWS = ("qwertzuiop", "asdfghjkl", "yxcvbnm")
INSERT = "abcdefghijklmnopqrstuvwxyzäöüß"
FROM, TO = ("a", "o", "u", "ae", "oe", "ue", "ss"), ("ä", "ö", "ü", "ä", "ö", "ü", "ß")


def norm(text):
    return unicodedata.normalize("NFC", text).lower()


# ---------------------------------------------------------------- general model (port of Predictor)

class Lexicon:
    def __init__(self):
        data = (ASSETS / "lex.pack").read_bytes()
        o = 4
        n = struct.unpack_from(">i", data, 0)[0]
        self.words = []
        for _ in range(n):
            size = struct.unpack_from(">H", data, o)[0]
            self.words.append(data[o + 3:o + 3 + size].decode("utf-8"))
            o += 3 + size
        self.n = n
        self.base = np.frombuffer(data, ">f4", n, o).astype(np.float32); o += 4 * n
        self.prior = np.frombuffer(data, ">f4", n, o).astype(np.float32); o += 4 * n
        count = struct.unpack_from(">i", data, o)[0]; o += 4
        self.surface = np.frombuffer(data, ">i4", count, o).astype(np.int64); o += 4 * count
        self.neural_id = np.ones(n, np.int64)
        self.neural_id[self.surface] = np.arange(2, 2 + count)
        m, total = struct.unpack_from(">ii", data, o); o += 8
        self.rows = {}
        self.edge = np.empty(total, np.int32)
        self.mass = np.empty(total, np.float32)
        at = 0
        for _ in range(m):
            key, decay, c = struct.unpack_from(">qfi", data, o); o += 16
            self.edge[at:at + c] = np.frombuffer(data, ">i4", c, o); o += 4 * c
            self.mass[at:at + c] = np.frombuffer(data, ">f4", c, o); o += 4 * c
            self.rows[key] = (decay, at, at + c)
            at += c
        self.ids = {w: i for i, w in enumerate(self.words)}
        self.unigram = self.prior / self.prior.sum()

    def span(self, prefix):
        """Index range of the lexicon words that start with prefix."""
        if not prefix:
            return 0, self.n
        lo = bisect.bisect_left(self.words, prefix)
        hi = bisect.bisect_left(self.words, prefix[:-1] + chr(ord(prefix[-1]) + 1), lo)
        return lo, hi


def neural_session():
    """context.onnx with the state before the output layer as a second output (same weights)."""
    import onnx
    import onnxruntime as rt
    model = onnx.load(str(ASSETS / "context.onnx"))
    hidden = [n.output[0] for n in model.graph.node if n.op_type == "LayerNormalization"][-1]
    model.graph.node.append(onnx.helper.make_node("Identity", [hidden], ["hidden"]))
    model.graph.output.append(onnx.helper.make_tensor_value_info("hidden", onnx.TensorProto.FLOAT, [1, 128]))
    options = rt.SessionOptions()
    options.intra_op_num_threads = 1
    options.inter_op_num_threads = 1
    return rt.InferenceSession(model.SerializeToString(), options, providers=["CPUExecutionProvider"])


CHUNK = regex.compile(r"\S+")
SPACE = regex.compile(r"\s")
END = regex.compile(r"[.!?…][\p{Pe}\p{Pf}\"']*$")
EDGE = regex.compile(r"^[\p{Ps}\p{Pi}\"'„“]+|[\p{Pe}\p{Pf}\"',:;.!?…]+$")
EDITOR_WORD = regex.compile(r"[\p{L}\p{M}]{2,36}(?:['’][\p{L}\p{M}]+)?")
EDITOR_LIMIT = 1024


def bounded(text):
    if len(text) < EDITOR_LIMIT:
        return text
    suffix = text[-EDITOR_LIMIT:]
    blank = SPACE.search(suffix)
    return suffix[blank.end():] if blank else ""


def editor_words(text, history):
    """Port of EditorMemory.read: key -> [display, weight, observations, matching, matchedPair]."""
    entries = {}
    last = history[-1] if history else ""
    prev = history[-2] if len(history) > 1 else ""
    a = b = ""
    end = 0
    for chunk in CHUNK.finditer(text):
        if "\n" in text[end:chunk.start()]:
            a = b = ""
        end = chunk.end()
        raw = chunk.group()
        surface = EDGE.sub("", raw)
        if surface.lower() in ("i", "a"):
            a, b = b, norm(surface)
            if END.search(raw):
                a = b = ""
            continue
        if not EDITOR_WORD.fullmatch(surface):
            a = b = ""
            continue
        key = norm(surface)
        anchored = b != "" and b == last
        pair = anchored and a != "" and a == prev
        item = entries.setdefault(key, [surface, 0.0, 0, 0, False])
        item[0] = surface
        item[2] += 1
        if anchored:
            item[3] += 1
        if pair:
            item[4] = True
        recency = 1.0 / (1 + (len(text) - end) / 400.0)
        item[1] = min(.48, item[1] + recency * (.23 if pair else .037 if anchored else .004))
        a, b = b, key
        if END.search(raw):
            a = b = ""
    return entries


class General:
    def __init__(self, lex, session):
        self.lex, self.session = lex, session

    def sequence(self, history):
        lex = self.lex
        parts = history[-WINDOW:]
        seq = np.zeros((1, WINDOW), np.int64)
        older = a = b = -1
        for j, word in enumerate(parts):
            older, a, b = a, b, lex.ids.get(word, -1)
            nid = 1 if b < 0 else int(lex.neural_id[b])
            if nid == 1:
                h = 0
                for ch in word[-3:]:
                    h = (31 * h + ord(ch)) & 2047
                nid = 16384 + h
            seq[0, j + WINDOW - len(parts)] = nid
        return seq, older, a, b

    def state(self, history):
        return self.session.run(["hidden"], {"history": self.sequence(history)[0]})[0][0]

    def context(self, history, editor):
        """Scores of every lexicon word, the words of the text field outside the lexicon, and the neural state."""
        lex = self.lex
        seq, older, a, b = self.sequence(history)
        bi = lex.rows.get(b) if b >= 0 else None
        tri = lex.rows.get(((a + 1) << 32) | b) if a >= 0 and b >= 0 else None
        quad = lex.rows.get((1 << 60) | (older << 40) | (a << 20) | b) if older >= 0 and a >= 0 and b >= 0 else None
        d1, d2, d3 = (bi[0] if bi else 1.0), (tri[0] if tri else 1.0), (quad[0] if quad else 1.0)
        scores = np.float32(.82 * d1 * d2 * d3) * lex.base + np.float32(.18) * lex.prior
        for row, weight in ((bi, .82 * d2 * d3), (tri, .82 * d3), (quad, .82)):
            if row:
                scores[lex.edge[row[1]:row[2]]] += np.float32(weight) * lex.mass[row[1]:row[2]]
        extras = {}
        for key, (display, weight, seen, matching, pair) in editor_words(editor, history).items():
            i = lex.ids.get(key, -1)
            if i >= 0:
                scores[i] += weight
            else:
                extras[key] = (weight, 0 if pair or matching >= 2 else 2 if seen >= 2 else 3)
        logits, hidden = self.session.run(None, {"history": seq})
        p = np.exp(logits[0, 2:] - logits[0, 2:].max())
        scores[lex.surface] += (1.2 * p / p.sum()).astype(np.float32)
        return scores, extras, hidden[0]


def variants(p):
    """The spellings Predictor.suggest() collects for the typed letters, with their weights."""
    out = [(p, 1.0)]
    if not 3 <= len(p) <= 28:
        return out
    for i, c in enumerate(p):
        left, right = p[:i], p[i + 1:]
        for r, row in enumerate(ROWS):
            j = row.find(c)
            if j < 0:
                continue
            for k in range(max(0, j - 1), min(len(row) - 1, j + 1) + 1):
                if k != j:
                    out.append((left + row[k] + right, .065))
            for nr in range(max(0, r - 1), min(len(ROWS) - 1, r + 1) + 1):
                if nr != r:
                    for k in range(max(0, j - 1), min(len(ROWS[nr]) - 1, j + 1) + 1):
                        out.append((left + ROWS[nr][k] + right, .055))
        if len(p) >= 4:
            out.append((left + right, .045 if i > 0 and c == p[i - 1] else .015))
            if i >= 1:
                for ch in INSERT:
                    out.append((left + ch + p[i:], .014))
        for a, b in zip(FROM, TO):
            if p.startswith(a, i):
                out.append((left + b + p[i + len(a):], .42))
        if i + 1 < len(p) and c != p[i + 1]:
            out.append((p[:i] + p[i + 1] + c + p[i + 2:], .075))
    return out


class Query:
    """The candidates of one strip request: every spelling Predictor.suggest() collects, its lexicon range and the
    three best general words in it. A variant that rescales all general scores by one factor and gives its own
    values to the words it knows finds its three best words among these and its own words."""

    def __init__(self, lex, scores, extras, prefix):
        self.texts = variants(prefix)
        self.spans = []
        for text, weight in self.texts:
            lo, hi = lex.span(text)
            n = hi - lo
            if n == 0:
                continue
            top = np.arange(lo, hi) if n <= 3 else lo + np.argpartition(scores[lo:hi], n - 3)[n - 3:]
            self.spans.append((weight, lo, hi, top))
        self.extra = {}
        if extras:
            keys = sorted(extras)
            for text, weight in self.texts:
                at = bisect.bisect_left(keys, text)
                while at < len(keys) and keys[at].startswith(text):
                    value, minimum = extras[keys[at]]
                    if len(text) >= minimum and weight * value > self.extra.get(keys[at], 0):
                        self.extra[keys[at]] = weight * value
                    at += 1
        self.cache = {}

    def unknown(self, memory, frozen):
        """Ranges of the writer's words outside the lexicon (sorted) that the collected spellings reach."""
        found = self.cache.get(id(memory))
        if found is None:
            keys, found = frozen["unknown_keys"], []
            if keys:
                for text, weight in self.texts:
                    lo = bisect.bisect_left(keys, text)
                    hi = lo
                    while hi < len(keys) and keys[hi].startswith(text):
                        hi += 1
                    if hi > lo:
                        found.append((weight, lo, hi))
            self.cache[id(memory)] = found
        return found


def strip(lex, scores, query, scale=1.0, own_ids=None, own_values=None, unknown=None):
    """Three best words. own_ids (sorted lexicon ids) with own_values replace the scaled general score of the words a
    variant knows; unknown = (ranges from Query.unknown, sorted keys, their scores) are its words outside the lexicon."""
    best = {}
    have = own_ids is not None and len(own_ids) > 0
    for weight, lo, hi, top in query.spans:
        if have:
            a, b = np.searchsorted(own_ids, (lo, hi))
            if b > a:
                at = np.searchsorted(own_ids[a:b], top)
                top = top[(at >= b - a) | (own_ids[a:b][np.minimum(at, b - a - 1)] != top)]
                if b - a <= 3:
                    pick = range(a, b)
                else:
                    pick = a + np.argpartition(own_values[a:b], b - a - 3)[b - a - 3:]
                for j in pick:
                    v = weight * float(own_values[j])
                    i = int(own_ids[j])
                    if v > best.get(i, 0):
                        best[i] = v
        for i in top:
            i = int(i)
            v = weight * scale * float(scores[i])
            if v > best.get(i, 0):
                best[i] = v
    words = {lex.words[i]: v for i, v in best.items()}
    for key, v in query.extra.items():
        if v > words.get(key, 0):
            words[key] = v
    if unknown:
        ranges, keys, values = unknown
        for weight, lo, hi in ranges:
            for j in range(lo, hi):
                v = weight * float(values[j])
                if v > words.get(keys[j], 0):
                    words[keys[j]] = v
    return [w for w, _ in sorted(words.items(), key=lambda kv: (-kv[1], kv[0]))[:3]]


# ---------------------------------------------------------------- today's rule (port of Vault.observe/personal)

class Rule:
    def __init__(self, cap=3000):
        self.cap, self.rows, self.heap, self.seq = cap, {}, [], 0
        self.promoted, self.dirty = {}, True

    @staticmethod
    def priority(row):
        return row[0] + min(20, row[1]) * 30

    def record(self, ctx, word, day):
        row = self.rows.get((ctx, word))
        if row is None:
            self.seq += 1
            row = self.rows[(ctx, word)] = [day, 1, 1.0, self.seq]   # day, days, recent, order
            heapq.heappush(self.heap, (self.priority(row), row[3], ctx, word))
        elif day > row[0]:
            row[2] = 1 + row[2] * .5 ** ((day - row[0]) / 10.0)
            row[0] = day
            row[1] = min(365, row[1] + 1)
            heapq.heappush(self.heap, (self.priority(row), row[3], ctx, word))
            self.dirty = True

    def observe(self, ctx, word, day):
        if not LEARNABLE.fullmatch(word):
            return
        self.record("", word, day)
        if ctx:
            self.record(ctx.split(" ")[-1], word, day)
            if " " in ctx:
                self.record(ctx, word, day)
        while len(self.rows) > self.cap:
            priority, order, c, w = heapq.heappop(self.heap)
            row = self.rows.get((c, w))
            if row is not None and row[3] == order and self.priority(row) == priority:
                del self.rows[(c, w)]
                if row[1] >= 2:
                    self.dirty = True

    def index(self):
        if self.dirty:
            self.promoted = {}
            for (ctx, word), row in self.rows.items():
                if row[1] < 2:
                    continue
                by = self.promoted.setdefault(ctx, {})
                key = norm(word)
                if key not in by or row[1] > by[key][1][1]:
                    by[key] = (word, row)
            self.dirty = False

    def reliable(self, ctx, word, support):
        other = sum(row[1] for (c, w), row in self.rows.items() if c == ctx and w.lower() != word.lower())
        return support >= 4 * other

    def continuation(self, cue, first):
        key = norm(first)
        firsts, follows = self.promoted.get(cue), self.promoted.get(cue + " " + key)
        if not firsts or not follows or len(follows) != 1 or key not in firsts:
            return None
        support, (end_word, end) = firsts[key][1], next(iter(follows.values()))
        if support[1] >= 4 and end[1] >= 4 and self.reliable(cue, first, support[1]) and self.reliable(cue + " " + key, end_word, end[1]):
            return first + " " + end_word
        return None

    def personal(self, history, prefix, today):
        self.index()
        last = history[-1] if history else ""
        pair = " ".join(history[-2:]) if len(history) > 1 else ""
        rank = {}
        for ctx in dict.fromkeys((pair, last, "")):
            words = self.promoted.get(ctx)
            if not words or (ctx == "" and prefix == ""):
                continue
            for key, (word, row) in words.items():
                if not key.startswith(prefix):
                    continue
                age, days = max(0, today - row[0]), row[1]
                if days < 3 and (ctx == "" or len(prefix) < 2 or age > 10):
                    continue
                value = (0 if ctx == "" else 40 if " " in ctx else 20) + round(4 * math.log1p(min(days, 90))) \
                    + round(2.5 * row[2] * .5 ** (age / 10.0))
                rank[word] = max(rank.get(word, -1), value)
        ranked = sorted(rank, key=lambda w: (-rank[w], w))
        phrase = self.continuation(last, ranked[0]) if prefix == "" and last and ranked else None
        limit = 2 if phrase else 1 if prefix and len(prefix) < 3 else 3
        out = ranked[:limit]
        late = None
        if phrase:
            out.append(phrase)
        elif len(prefix) >= 2 and out and len(out) <= 2 and history:
            late = self.continuation(last, out[0])   # Vault.prefixedPhrase: SatzIME puts it in the third slot
        return [norm(w) for w in out], late


# ---------------------------------------------------------------- personal memory for approaches A and B

class Memory:
    """What the engine variants know about one writer: counts per word, per previous word and per two previous
    words, and for approach B the neural state before every learned word."""

    def __init__(self, lex, halflife=0, keys=0):
        self.lex = lex
        self.words, self.index, self.lexid = [], {}, []
        self.count, self.sightings = [], []
        self.bi, self.tri = {}, {}
        self.bi_total, self.tri_total = collections.Counter(), collections.Counter()
        self.total = 0.0
        self.step = 2 ** (1.0 / halflife) if halflife else 1.0
        self.inflate = 1.0
        self.keys = np.zeros((keys + 4096 if keys else 0, 128), np.float32)
        self.key_word = np.zeros(len(self.keys), np.int32)
        self.stored = 0
        self.starts = 0
        self.frozen = None

    def word(self, w):
        i = self.index.get(w)
        if i is None:
            i = self.index[w] = len(self.words)
            self.words.append(w)
            self.lexid.append(self.lex.ids.get(w, -1))
            self.count.append(0.0)
            self.sightings.append(0)
        return i

    def learn(self, u, v, w, hidden):
        """One finished word w after the words u v of its sentence ('<s>' at the start)."""
        self.inflate *= self.step
        self.starts += v == "<s>"
        i = self.word(w)
        self.count[i] += self.inflate
        self.sightings[i] += 1
        self.total += self.inflate
        row = self.bi.setdefault(v, {})
        row[i] = row.get(i, 0.0) + self.inflate
        self.bi_total[v] += self.inflate
        if u is not None:
            row = self.tri.setdefault((u, v), {})
            row[i] = row.get(i, 0.0) + self.inflate
            self.tri_total[(u, v)] += self.inflate
        if hidden is not None and self.stored < len(self.keys):
            self.keys[self.stored] = hidden / (np.linalg.norm(hidden) + 1e-9)
            self.key_word[self.stored] = i
            self.stored += 1
        self.frozen = None

    def freeze(self):
        """Arrays for scoring, rebuilt after learning."""
        if self.frozen is None:
            lexid = np.array(self.lexid, np.int64)
            known = np.flatnonzero(lexid >= 0)
            order = known[np.argsort(lexid[known])]
            unknown = np.flatnonzero(lexid < 0)
            unknown = unknown[np.argsort(np.array([self.words[i] for i in unknown], dtype=object))] if len(unknown) else unknown
            self.frozen = dict(lexid=lexid, known=order, known_ids=lexid[order], unknown=unknown,
                               unknown_keys=[self.words[i] for i in unknown],
                               count=np.array(self.count, np.float64) / self.inflate, total=self.total / self.inflate, factor={},
                               sightings=np.array(self.sightings, np.int64))
        return self.frozen


def rescaled(memory, lex, scores, P):
    """Step 1 of approach A: the writer's word frequencies rescale the general scores of every lexicon word.
    A word typed c times where the general unigram expects e = C*U gets the factor ((c+a)/(e+a))^beta: the mean of a
    Gamma(a, a) prior on the ratio after seeing c with e expected. Rare words the writer never typed keep their
    score, common words the writer never uses lose theirs (the other language of a one-language writer)."""
    f = memory.freeze()
    key = (P["a"], P["beta"])
    factor = f["factor"].get(key)
    if factor is None:
        dense = np.zeros(lex.n)
        dense[f["known_ids"]] = f["count"][f["known"]]
        factor = f["factor"][key] = (((dense + P["a"]) / (f["total"] * lex.unigram + P["a"])) ** P["beta"]).astype(np.float32)
    adjusted = scores * factor
    return adjusted, float(adjusted.sum())


def engine(memory, recent, lex, scores, adjusted, z, history, hidden, kind, P):
    """Scores of approach A0 ('cache'), A ('count'), B ('recall') or A and B for the next word, on the scale of the
    general scores: every lexicon word scores scale * dense[word], the words in ids score values instead, the
    writer's words outside the lexicon score unknown (in the order of Memory.freeze()['unknown'])."""
    f = memory.freeze()
    total = float(scores.sum())
    n = len(memory.words)
    known, known_ids, C = f["known"], f["known_ids"], f["total"]
    add = np.zeros(n)                       # probability added to the writer's words
    touched = np.zeros(n, bool)
    if kind == "cache":
        lam = P["lam"] * C / (C + P["warm"])
        keep = 1 - lam
        add += lam * f["count"] / C
        touched[:] = True
        dense, scale = scores, keep
    else:
        if "count" in kind:
            dense, keep = adjusted, total / z          # keep * dense sums to total
        else:
            dense, keep = scores, 1.0
        if "count" in kind:
            unknown = f["unknown"]
            if len(unknown):                           # words outside the lexicon: the writer's own frequency
                seen = f["sightings"][unknown] >= P["oov"]
                share = np.maximum(f["count"][unknown] - P["odisc"], 0) * seen / (C + P["warm"])
                keep *= 1 - share.sum()
                add[unknown] = share
            v = history[-1] if history else "<s>"
            u2 = history[-2] if len(history) > 1 else ("<s>" if history else None)
            for table, totals, key, mu, D in ((memory.bi, memory.bi_total, v, P["mu1"], P["d1"]),
                                              (memory.tri, memory.tri_total, (u2, v), P["mu2"], P["d2"])):
                row = table.get(key) if not isinstance(key, tuple) or key[0] is not None else None
                if not row:
                    continue
                c = totals[key] / memory.inflate
                back = (mu + D * len(row)) / (c + mu)
                keep *= back
                add *= back
                idx = np.fromiter(row.keys(), np.int64, len(row))
                cnt = np.fromiter(row.values(), np.float64, len(row)) / memory.inflate
                add[idx] += np.maximum(cnt - D, 0) / (c + mu)
                touched[idx] = True
        if recent is not None:
            # the short horizon: what the writer typed in the last few hundred words, whatever the context
            r = recent.freeze()
            rho = P["rho"] * r["total"] / (r["total"] + P["rwarm"])
            keep *= 1 - rho
            add = add * (1 - rho) + rho * r["count"] / r["total"]
            touched |= r["count"] * P["rho"] / r["total"] > 1e-7
        if "recall" in kind and memory.stored >= P["rmin"]:
            # B: the stored states most similar to the current one vote for the words that followed them
            q = hidden / (np.linalg.norm(hidden) + 1e-9)
            sims = memory.keys[:memory.stored] @ q
            k = min(P["k"], memory.stored)
            near = np.argpartition(sims, memory.stored - k)[memory.stored - k:]
            weight = np.exp(P["theta"] * (sims[near] - 1.0))
            votes = np.bincount(memory.key_word[near], weights=weight, minlength=n)
            mass = weight.sum()
            back = P["mub"] / (mass + P["mub"])
            keep *= back
            add = add * back + votes / (mass + P["mub"])
            touched |= votes > 0
        scale = keep
    pick = touched[known]
    ids = known_ids[pick]
    values = scale * dense[ids] + total * add[known[pick]]
    return dense, scale, ids, values, total * add[f["unknown"]]


# ---------------------------------------------------------------- data

def writers(part, words, allow_heldout=False, third=None):
    """Candidate writers of one part in the fixed order of their hash. third: only the test9p writers whose hash has
    byte 2 mod 3 equal to it (0 test9p-a for stage 1, 1 test9p-b for stage 2, 2 test9p-c for stage 4)."""
    path = CACHE / CORPUS[0]
    if hashlib.sha256(path.read_bytes()).hexdigest() != CORPUS[1]:
        raise ValueError(f"unexpected contents of {path}")
    db = sqlite3.connect(path)
    staff = {r[0] for r in db.execute("select ID_User from Newspaper_Staff")}
    out = []
    for user, chars in db.execute("select ID_User, sum(length(Body)) from Posts where Body is not null and Status='online' group by ID_User having sum(length(Body)) >= ?", (words * 6,)):
        digest = hashlib.sha256(f"{SALT}{user}".encode()).digest()
        split = "test9p" if digest[0] % 2 else "dev9p"
        half = "tune" if digest[1] % 2 == 0 else "check"
        if user in staff:
            continue
        if part == "test9p":
            if not allow_heldout:
                raise SystemExit("test9p is held out for the implementation; see docs/research/persoenlichkeits-engine.md")
            if split == "test9p" and (third is None or digest[2] % 3 == third):
                out.append((digest.hex(), user))
        elif split == "dev9p" and half == part:
            out.append((digest.hex(), user))
    return [user for _, user in sorted(out)]


def stream(user, limit):
    """Posts of one writer in the order written: (day, post id, text, [(start, word, history words, cue)])."""
    db = sqlite3.connect(CACHE / CORPUS[0])
    posts, words = [], 0
    for post, created, body in db.execute("select ID_Post, CreatedAt, Body from Posts where ID_User=? and Body is not null and Status='online' order by CreatedAt, ID_Post", (user,)):
        text = unicodedata.normalize("NFC", body.replace("\r\n", "\n").replace("\r", "\n"))
        tokens = []
        offset = 0
        for segment in BREAK.split(text):
            history, cue, end = [], [], None
            for m in WORD.finditer(segment):
                if end is not None and segment[end:m.start()].strip(" ") != "":
                    cue = []   # SatzIME drops the learning cue at any separator other than a space
                tokens.append((offset + m.start(), m.group(), list(history), " ".join(cue[-2:])))
                history.append(norm(m.group()))
                cue.append(norm(m.group()))
                end = m.end()
            offset += len(segment) + 1
        if not tokens:
            continue
        day = datetime.date.fromisoformat(created[:10]).toordinal()
        posts.append((day, post, text, tokens))
        words += len(tokens)
        if words >= limit:
            break
    return posts if words >= limit else None


# ---------------------------------------------------------------- replay

def saved_letters(target, strips):
    for k, shown in enumerate(strips):
        if shown is not None and target in shown:
            return max(0, len(target) - k - 1)
    return 0


def replay(job):
    user, grid, limit = job
    posts = stream(user, limit)
    if posts is None:
        return None
    lex = STATE["lex"]
    general = STATE["general"]
    names = ["general", "general+", "rule", "rule-nocap"] + [name for name, _, _ in grid]
    rules = {"rule": Rule(3000), "rule-nocap": Rule(10 ** 9)}
    memories = {}
    halflife = {name: P.get("halflife", 0) for name, kind, P in grid}
    recall = any("recall" in kind for name, kind, P in grid)
    for name, kind, P in grid:
        for h in (P.get("halflife", 0), P["recent"] if P.get("rho") else 0):
            if h not in memories:
                memories[h] = Memory(lex, h, limit if recall and h == P.get("halflife", 0) else 0)
    out = {name: collections.defaultdict(collections.Counter) for name in names}
    learned = 0
    timing = collections.Counter()
    for day, post, text, tokens in posts:
        measured = hashlib.sha256(f"{SALT}{post}".encode()).digest()[0] % SAMPLE == 0
        hiddens = []
        for start, word, history, cue in tokens:
            target = norm(word)
            t0 = time.perf_counter()
            if not measured:
                hiddens.append(general.state(history) if recall else None)
                timing["state"] += time.perf_counter() - t0
                continue
            scores, extras, hidden = general.context(history, bounded(text[:start]))
            timing["context"] += time.perf_counter() - t0
            hiddens.append(hidden)
            if len(target) > 24:
                continue
            bucket = next(b for b in BUCKETS if learned < b or b == BUCKETS[-1])
            engines, dense = {}, {}
            t0 = time.perf_counter()
            for name, kind, P in grid:
                memory = memories[halflife[name]]
                if not memory.words:
                    continue
                key = None
                if "count" in kind:
                    key = (halflife[name], P["a"], P["beta"])
                    if key not in dense:
                        dense[key] = rescaled(memory, lex, scores, P)
                engines[name] = (key,) + engine(memory, memories[P["recent"]] if P.get("rho") and kind != "cache" else None, lex, scores,
                                                *(dense[key] if key else (None, None)), history, hidden, kind, P)
            timing["engine"] += time.perf_counter() - t0
            t0 = time.perf_counter()
            strips = {name: [] for name in names}
            done = set()
            for k in range(len(target) + 1):
                if k > 3 and len(done) == len(names):
                    break
                prefix = target[:k]
                queries = {None: Query(lex, scores, extras, prefix)}
                base = strip(lex, scores, queries[None])
                first = k == 0 and not history
                for name in names:
                    if k > 3 and name in done:
                        continue
                    if name == "general":
                        shown = None if first else base
                    elif name == "general+":
                        shown = base
                    elif name in rules:
                        own, late = rules[name].personal(history, prefix, day)
                        if first and not own:
                            shown = None
                        else:
                            shown = list(dict.fromkeys(own + ([] if first else base)))
                            if late and late not in shown:
                                shown.insert(min(2, len(shown)), late)
                            shown = shown[:3]
                    elif name not in engines:
                        shown = None if first else base
                    else:
                        memory = memories[halflife[name]]
                        P = next(q for n, _, q in grid if n == name)
                        key, array, scale, ids, values, others = engines[name]
                        if first and (memory.starts < 5 or not P.get("start", 1)):
                            shown = None
                        else:
                            if key not in queries:
                                queries[key] = Query(lex, array, extras, prefix)
                            frozen = memory.freeze()
                            shown = strip(lex, array, queries[key], scale, ids, values, (queries[key].unknown(memory, frozen), frozen["unknown_keys"], others))
                    strips[name].append(shown)
                    if shown is not None and target in shown:
                        done.add(name)
            timing["strip"] += time.perf_counter() - t0
            known = target in lex.ids
            for name in names:
                s = strips[name]
                c = out[name][bucket]
                c["words"] += 1
                c["letters"] += len(target)
                c["saved"] += saved_letters(target, s)
                c["unknown_words"] += not known
                c["unknown_saved"] += 0 if known else saved_letters(target, s)
                c["unknown_letters"] += 0 if known else len(target)
                hit0 = s[0] is not None and target in s[0]
                if history:
                    c["next"] += 1
                    c["next_top3"] += hit0
                else:
                    c["start"] += 1
                    c["start_top3"] += hit0
                for k in (1, 2, 3):
                    if len(target) > k:
                        hit = len(s) > k and s[k] is not None and target in s[k]
                        c[f"after{k}"] += 1
                        c[f"after{k}_top3"] += hit
                        ref = strips["general"]
                        ref_hit = len(ref) > k and ref[k] is not None and target in ref[k]
                        c[f"after{k}_won"] += hit and not ref_hit
                        c[f"after{k}_lost"] += ref_hit and not hit
                ref0 = strips["general"][0] is not None and target in strips["general"][0]
                c["first_won"] += hit0 and not ref0
                c["first_lost"] += ref0 and not hit0
                c["shown_first"] += s[0] is not None
        # the post is sent: every variant learns it
        for (start, word, history, cue), hidden in zip(tokens, hiddens):
            target = norm(word)
            for rule in rules.values():
                rule.observe(cue, word, day)
            v = history[-1] if history else "<s>"
            u = history[-2] if len(history) > 1 else ("<s>" if history else None)
            for memory in memories.values():
                memory.learn(u, v, target, hidden)
        learned += len(tokens)
    return {name: {str(b): dict(c) for b, c in buckets.items()} for name, buckets in out.items()}, dict(timing)


# ---------------------------------------------------------------- Java mode

JAVA_CLASSES = ("Predictor", "EditorMemory", "SpaceCorrection", "SpaceGate", "SpaceGateContext", "SpaceGateClean", "SpaceGateCleanContext", "ShiftGate", "ShiftGateContext", "FuzzyRepair", "TouchDecoder", "TouchModel",
                "LetterGeometry", "WordMemory", "PracticeSet")
JAVA_STUBS = {
    "Vault.java": """package ink.satz;
final class Vault {
    static final String ALIAS="bench";
    static javax.crypto.SecretKey key(String alias){return new javax.crypto.spec.SecretKeySpec(new byte[16],"AES");}
    static long day(){return java.time.LocalDate.now().toEpochDay();}
    static String last(String h){int i=h.lastIndexOf(' ');return Predictor.norm(h.substring(i+1));}
}
""",
    "Context.java": "package android.content; public class Context {public android.content.res.AssetManager getAssets(){return new android.content.res.AssetManager();}"
                    "public java.io.File getNoBackupFilesDir(){return new java.io.File(\".\");}}",
    "AssetManager.java": "package android.content.res; public class AssetManager {public java.io.InputStream open(String name)throws java.io.IOException{"
                         "return new java.io.FileInputStream(new java.io.File(System.getProperty(\"bench.assets\",\"app/assets\"),name));}}",
}


def java_build(tmp, ref=None):
    """Compiles the harness with the app classes of the working tree (ref None) or of a commit; returns the classpath."""
    from memory_bench import ATOMIC_FILE
    src = tmp / "src"
    src.mkdir(parents=True)
    for name in JAVA_CLASSES:
        path = f"app/src/ink/satz/{name}.java"
        if ref and subprocess.run(["git", "cat-file", "-e", f"{ref}:{path}"], cwd=ROOT, stderr=subprocess.DEVNULL).returncode:
            continue  # a class the baseline lacks (ShiftGate)
        code = subprocess.run(["git", "show", f"{ref}:{path}"], cwd=ROOT, capture_output=True, check=True).stdout if ref \
            else (ROOT / path).read_bytes()
        (src / f"{name}.java").write_bytes(code)
    for name, code in {**JAVA_STUBS, "AtomicFile.java": ATOMIC_FILE}.items():
        (src / name).write_text(code, encoding="utf-8")
    for name in ("PersonalReplay.java",) + (() if ref else ("PersonalChecks.java",)):
        (src / name).write_text((Path(__file__).parent / name).read_text(encoding="utf-8"), encoding="utf-8")
    ort = CACHE / "phase2/ort/classes.jar"
    subprocess.run(["javac", "--release", "11", "-nowarn", "-encoding", "UTF-8", "-cp", str(ort), "-d", str(tmp / "classes"),
                    *map(str, src.glob("*.java"))], check=True, capture_output=True)
    return str(tmp / "classes") + os.pathsep + str(ort)


def escape(text):
    return text.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")


def centre_taps(word):
    """Taps at the key centres of the German layout, as context_bench.py serializes them; - for letters typed by long press."""
    import touch_bench
    geo = JAVA["geometry"]
    width = len(touch_bench.ROWS["de"][0])
    out = []
    for c in word:
        if c not in geo.centre:
            out.append("-")
            continue
        x, y = geo.centre[c]
        out.append(f"{x / width:.4f},{y - int(y):.4f}")
    return ";".join(out)


class Harness:
    def __init__(self, classpath, folder):
        # Phrase constants to try (--phrase-min, --phrase-words), handed on through the environment to the workers.
        props = os.environ.get("SATZ_PHRASE_PROPS", "").split()
        self.proc = subprocess.Popen(["java", "-Xmx1g", *props, "-cp", classpath, "ink.satz.PersonalReplay", folder], cwd=ROOT,
                                     stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True, encoding="utf-8")

    def send(self, *fields):
        self.proc.stdin.write("\t".join(fields) + "\n")

    def ask(self, *fields):
        self.send(*fields)
        self.proc.stdin.flush()
        return self.proc.stdout.readline().rstrip("\n")


JAVA = {}


def java_init(classpaths):
    import tempfile
    import touch_bench
    JAVA["geometry"] = touch_bench.Geometry("de")
    JAVA["lexicon"] = set(Lexicon().words)
    JAVA["folder"] = tempfile.mkdtemp(prefix="personal-java-")
    JAVA["harness"] = {name: Harness(cp, JAVA["folder"] + "/" + name) for name, cp in classpaths.items()}


def parse_strips(text):
    return [s.split("|") if s else None for s in text.split(";")]


def replay_java(job):
    """One writer through the Java harness: general, rule, personal (and with --ref the strips of that commit)."""
    user, limit, sample = job
    posts = stream(user, limit)
    if posts is None:
        return None
    harness = JAVA["harness"]
    work = harness["work"]
    names = ["general", "rule", "personal", "general+ph", "personal+ph"] + (["ref"] if "ref" in harness else [])
    # Multi-word phrases (docs/research/mehrwort-wendungen.md): the variants +ph show Predictor.phrase in the third slot
    # (as SatzIME.predict does), and the writer, who knows what comes next, takes a phrase whenever it is exactly the
    # word and the words after it in the same sentence (only spaces between) at the latest letter where the plain word
    # would have been taken. Words a taken phrase wrote are counted as saved in full and not typed.
    rule = Rule(3000)
    out = {name: collections.defaultdict(collections.Counter) for name in names}
    timing = collections.defaultdict(list)
    ref_diff = collections.Counter()
    for h in harness.values():
        h.send("W")
    learned = 0
    for day, post, text, tokens in posts:
        measured = hashlib.sha256(f"{SALT}{post}".encode()).digest()[0] % sample == 0
        covered = {"general+ph": 0, "personal+ph": 0}
        for index, (start, word, history, cue) in enumerate(tokens if measured else ()):
            following = []
            for later in tokens[index + 1:index + 4]:
                end = (tokens[index + len(following)][0] + len(tokens[index + len(following)][1]))
                if text[end:later[0]] != " ":
                    break
                following.append(norm(later[1]))
            target = norm(word)
            if len(target) > 24:
                continue
            line = ("M", "de", escape(" ".join(history[-WINDOW:])), escape(bounded(text[:start])), escape(target), centre_taps(target))
            answer = work.ask(*line).split("\t")
            contexts = answer[0].split(",")
            timing["context_general"].append(int(contexts[0]))
            timing["context_personal"].append(int(contexts[1]))
            for item in answer[3].split(",") if answer[3] else ():
                side, ns = item.split(":")
                timing["suggest_general" if side == "0" else "suggest_personal"].append(int(ns))
            general, personal = parse_strips(answer[1]), parse_strips(answer[2])
            phrase_general = answer[4].split(";") if len(answer) > 4 else [""] * len(general)
            phrase_personal = answer[5].split(";") if len(answer) > 5 else [""] * len(general)
            ref_personal = None
            if "ref" in harness:
                ref_answer = harness["ref"].ask(*line).split("\t")
                ref, ref_personal = parse_strips(ref_answer[1]), parse_strips(ref_answer[2])
                ref_diff["strips"] += len(ref)
                ref_diff["different"] += sum(a != b for a, b in zip(ref, general))
            first = not history
            strips = {"general": [], "rule": [], "personal": [], "ref": [], "general+ph": [], "personal+ph": []}
            offered = {"general+ph": [], "personal+ph": []}
            for k in range(len(target) + 1):
                prefix = target[:k]
                base = general[k] or []
                strips["general"].append(None if first and k == 0 else base)
                shown = None if first and k == 0 else list(base)
                late_ph = phrase_general[k] if k < len(phrase_general) else ""
                if shown is not None and late_ph and late_ph not in shown:
                    shown.insert(min(2, len(shown)), late_ph)
                strips["general+ph"].append(None if shown is None else shown[:3])
                offered["general+ph"].append(late_ph if shown is not None and late_ph in shown[:3] else "")
                own, late = rule.personal(history, prefix, day)
                if first and k == 0 and not own:
                    strips["rule"].append(None)
                else:
                    shown = list(dict.fromkeys(own + base))
                    if late and late not in shown:
                        shown.insert(min(2, len(shown)), late)
                    strips["rule"].append(shown[:3])
                # Stage 1 (SatzIME.predict): learned words no longer go first; the learned phrase keeps its slot.
                # Since stage 2 the strip with the memory may be filled at a sentence start (the harness says when).
                phrase = next((w for w in own if " " in w), None) or late
                for name, side in (("personal", personal), ("ref", ref_personal)):
                    if side is None:
                        continue
                    if first and k == 0 and side[0] is None:
                        strips[name].append(None)
                    else:
                        shown = list(side[k] or [])
                        if phrase and phrase not in shown:
                            shown.insert(min(2, len(shown)), phrase)
                        strips[name].append(shown[:3])
                        if name == "personal":
                            # SatzIME.predict: the new phrase only where no learned phrase (Vault) takes the slot.
                            new_ph = "" if phrase else (phrase_personal[k] if k < len(phrase_personal) else "")
                            shown = list(side[k] or [])
                            if phrase and phrase not in shown:
                                shown.insert(min(2, len(shown)), phrase)
                            if new_ph and new_ph not in shown:
                                shown.insert(min(2, len(shown)), new_ph)
                            strips["personal+ph"].append(shown[:3])
                            offered["personal+ph"].append(new_ph if new_ph in shown[:3] else "")
                if first and k == 0 and len(strips["personal+ph"]) == k:
                    strips["personal+ph"].append(None)
                    offered["personal+ph"].append("")
            bucket = next(b for b in BUCKETS if learned < b or b == BUCKETS[-1])
            count(out, names, bucket, target, strips, history)
            for name in covered:
                take_phrases(out[name][bucket], name, target, strips, offered[name], following, covered)
        for start, word, history, cue in tokens:
            rule.observe(cue, word, day)
            c = cue.split(" ")[-1] if cue else ("^" if not history else "")
            for h in harness.values():
                h.send("L", escape(c), escape(word))
        for h in harness.values():
            h.ask("D")
        learned += len(tokens)
    return {name: {str(b): dict(c) for b, c in buckets.items()} for name, buckets in out.items()}, \
        {"timing": {k: v for k, v in timing.items()}, "ref": dict(ref_diff)}


def take_phrases(c, name, target, strips, offered, following, covered):
    """Corrects the saved letters of a +ph variant for phrases taken (see replay_java) and counts what phrases cost."""
    s, plain = strips[name], strips[name.replace("+ph", "")]
    normal = saved_letters(target, s)
    shown = [k for k, p in enumerate(offered) if p]
    c["ph_strips"] += sum(1 for x in s if x is not None)
    c["ph_shown"] += len(shown)
    c["ph_words_shown"] += bool(shown)
    if covered[name]:
        covered[name] -= 1
        c["saved"] += len(target) - normal
        c["ph_covered_words"] += 1
        c["ph_covered_letters"] += len(target)
        return
    # A phrase that displaced the word itself from a strip where the plain variant had it.
    c["ph_displaced"] += saved_letters(target, plain) > normal
    c["ph_displaced_letters"] += max(0, saved_letters(target, plain) - normal)
    single = next((k for k, x in enumerate(s) if x is not None and target in x), len(target) + 1)
    for k in shown:
        if k > single:
            break
        words = offered[k].split(" ")
        if words[0] == target and words[1:] == following[:len(words) - 1]:
            c["ph_taken"] += 1
            c["saved"] += max(0, len(target) - k - 1) - normal
            covered[name] = len(words) - 1
            return
    # The first word was right but what followed was not: a phrase a hurried writer might take by mistake.
    c["ph_first_right_rest_wrong"] += any(offered[k].split(" ")[0] == target for k in shown)


def one_edit(a, b):
    """True if b is a, with one letter left out, added, changed, or two neighbours swapped (Damerau distance 1)."""
    if a == b or abs(len(a) - len(b)) > 1:
        return False
    if len(a) > len(b):
        a, b = b, a
    i = 0
    while i < len(a) and a[i] == b[i]:
        i += 1
    if len(a) < len(b):
        return a[i:] == b[i + 1:]
    return a[i + 1:] == b[i + 1:] or (i + 1 < len(a) and a[i] == b[i + 1] and a[i + 1] == b[i] and a[i + 2:] == b[i + 2:])


def count(out, names, bucket, target, strips, history):
    """Adds one measured word to the counters of every variant (the same counters as replay())."""
    known = target in JAVA["lexicon"]
    for name in names:
        s = strips[name]
        c = out[name][bucket]
        # A misspelling of the word being typed, offered in the strip: a word outside the lexicon one edit away from
        # the lexicon word the writer meant (the writer's own typos, learned). Counted once per measured word.
        if known:
            shown = {norm(w) for k in range(1, len(target)) for w in (s[k] or ())}
            typo = any(w not in JAVA["lexicon"] and " " not in w and one_edit(w, target) for w in shown)
            c["typo_words"] += typo
        c["words"] += 1
        c["letters"] += len(target)
        c["saved"] += saved_letters(target, s)
        c["unknown_words"] += not known
        c["unknown_saved"] += 0 if known else saved_letters(target, s)
        c["unknown_letters"] += 0 if known else len(target)
        hit0 = s[0] is not None and target in s[0]
        if history:
            c["next"] += 1
            c["next_top3"] += hit0
        else:
            c["start"] += 1
            c["start_top3"] += hit0
        for k in (1, 2, 3):
            if len(target) > k:
                hit = len(s) > k and s[k] is not None and target in s[k]
                c[f"after{k}"] += 1
                c[f"after{k}_top3"] += hit
                ref = strips["general"]
                ref_hit = len(ref) > k and ref[k] is not None and target in ref[k]
                c[f"after{k}_won"] += hit and not ref_hit
                c[f"after{k}_lost"] += ref_hit and not hit
        ref0 = strips["general"][0] is not None and target in strips["general"][0]
        c["first_won"] += hit0 and not ref0
        c["first_lost"] += ref0 and not hit0
        # The same within a sentence only (at a sentence start the general strip is empty, so nothing is lost there).
        c["next_won"] += bool(history) and hit0 and not ref0
        c["next_lost"] += bool(history) and ref0 and not hit0
        c["start_shown"] += not history and bool(s[0])
        c["shown_first"] += s[0] is not None
        # Paired against the strip with the memory of --ref (stage 2: against stage 1 on main), before the first letter
        # (history or sentence start) and after two letters.
        if strips.get("ref"):
            base = strips["ref"]
            b0 = base[0] is not None and target in base[0]
            c["vsref_first_won"] += hit0 and not b0
            c["vsref_first_lost"] += b0 and not hit0
            c["vsref_next_won"] += bool(history) and hit0 and not b0
            c["vsref_next_lost"] += bool(history) and b0 and not hit0
            if len(target) > 2:
                hit = s[2] is not None and target in s[2]
                b2 = base[2] is not None and target in base[2]
                c["vsref_after2_won"] += hit and not b2
                c["vsref_after2_lost"] += b2 and not hit


STATE = {}


def init():
    lex = Lexicon()
    STATE["lex"] = lex
    STATE["general"] = General(lex, neural_session())


BASE = dict(a=1.0, beta=.75, oov=2, mu1=3.0, d1=0.0, mu2=1.5, d2=0.0, theta=16.0, mub=3.0, k=256, rmin=200, lam=.2, warm=1500.0,
            rho=0.0, recent=500, rwarm=50.0, odisc=0.0)


def P(**changes):
    return {**BASE, **changes}


OFF = 1e12   # a bigram or trigram prior this large switches the step off
UNI = dict(mu1=OFF, mu2=OFF)
A = dict(a=.3, beta=1.0, mu1=30.0, d1=.9, mu2=OFF)     # chosen on the grids 'unigram', 'ngram' and 'recall'
RECENT = dict(recent=5000, rho=.05)
B = dict(theta=15.0, mub=25.0, k=4096)
AB = dict(theta=15.0, mub=100.0, k=1024)               # recall on top of the counts
GRIDS = {
    "unigram": [("cache-.1", "cache", P(lam=.1)), ("cache-.2", "cache", P(lam=.2)), ("cache-.3", "cache", P(lam=.3)), ("cache-.4", "cache", P(lam=.4))]
               + [(f"uni-a{a}-b{b}", "count", P(a=a, beta=b, oov=1, **UNI)) for a in (.1, .3, 1.0, 3.0) for b in (.5, .75, 1.0, 1.25)]
               + [(f"uni-oov{o}", "count", P(a=.3, beta=1.0, oov=o, **UNI)) for o in (2, 3)]
               + [(f"uni-warm{w}", "count", P(a=.3, beta=1.0, oov=1, warm=w, **UNI)) for w in (0.0, 500.0, 5000.0)],
    "ngram": [("uni", "count", P(a=.3, beta=1.0, **UNI))]
             + [(f"odisc{d}", "count", P(a=.3, beta=1.0, oov=1, odisc=d, **UNI)) for d in (.5, .75, .9)]
             + [(f"bi-m{m}-d{d}", "count", P(a=.3, beta=1.0, mu1=m, d1=d, mu2=OFF)) for m in (1.0, 3.0, 10.0, 30.0) for d in (0.0, .5)]
             + [(f"tri-m{m}-d{d}", "count", P(a=.3, beta=1.0, mu1=3.0, d1=.5, mu2=m, d2=d)) for m in (.5, 1.5, 5.0) for d in (0.0, .5)],
    "recall": [("uni", "count", P(a=.3, beta=1.0, **UNI))]
              + [(f"bi-m{m}-d{d}", "count", P(a=.3, beta=1.0, mu1=m, d1=d, mu2=OFF)) for m in (30.0, 100.0, 300.0) for d in (.5, .75, .9)]
              + [(f"recall-t{t}-m{m}", "recall", P(theta=t, mub=m)) for t in (5.0, 15.0, 45.0) for m in (1.0, 5.0, 25.0)]
              + [(f"recall-k{k}", "recall", P(theta=15.0, mub=5.0, k=k)) for k in (32, 1024)],
    "combine": [("uni", "count", P(a=.3, beta=1.0, **UNI)), ("bi", "count", P(**A))]
               + [(f"bi-recent{h}-r{r}", "count", P(**A, recent=h, rho=r)) for h in (200, 1000, 5000) for r in (.05, .15)]
               + [(f"bi-half{h}", "count", P(**A, halflife=h)) for h in (5000, 20000)]
               + [(f"recall-k{k}-m{m}", "recall", P(theta=15.0, mub=m, k=k)) for k in (1024, 4096) for m in (5.0, 25.0)]
               + [(f"bi+recall-t{t}-m{m}", "count+recall", P(**A, theta=t, mub=m, k=1024)) for t in (15.0, 45.0) for m in (5.0, 25.0, 100.0)],
    # stage 1 (frequencies and own words, no suggestions at the sentence start): is the short horizon worth it?
    "stage1": [("uni", "count", P(a=.3, beta=1.0, start=0, **UNI)),
               ("uni-odisc.9", "count", P(a=.3, beta=1.0, odisc=.9, start=0, **UNI))]
              + [(f"uni-recent{h}-r{r}", "count", P(a=.3, beta=1.0, start=0, recent=h, rho=r, **UNI)) for h in (1000, 5000) for r in (.02, .05)],
    # the variants reported in docs/research/persoenlichkeits-engine.md, constants as chosen on `tune`
    "final": [("A0 cache", "cache", P(lam=.3)),
              ("A1 frequencies", "count", P(a=.3, beta=1.0, **UNI)),
              ("A2 + word pairs", "count", P(**A)),
              ("A3 + recent words", "count", P(**A, **RECENT)),
              ("B recall", "recall", P(**B)),
              ("A2 + B", "count+recall", P(**A, **AB)),
              ("A3 + B", "count+recall", P(**A, **RECENT, **AB))],
}


def summarize(results):
    total = {}
    for result, _ in results:
        for name, buckets in result.items():
            for bucket, counts in buckets.items():
                for scope in (bucket, "all"):
                    c = total.setdefault(name, {}).setdefault(scope, collections.Counter())
                    c.update(counts)
    return {name: {scope: dict(c) for scope, c in scopes.items()} for name, scopes in total.items()}


def table(summary, scope="all"):
    lines = [f"{'variant':24} saved%  next3%  start3%  a1%   a2%   a3%   unk-saved%  won/lost a2   first won/lost  typos/1000"]
    for name, scopes in summary.items():
        c = scopes.get(scope)
        if not c:
            continue
        pct = lambda a, b: 100.0 * c.get(a, 0) / max(1, c.get(b, 0))
        lines.append(f"{name:24} {pct('saved', 'letters'):5.2f}  {pct('next_top3', 'next'):5.2f}  {pct('start_top3', 'start'):6.2f}  "
                     f"{pct('after1_top3', 'after1'):5.2f} {pct('after2_top3', 'after2'):5.2f} {pct('after3_top3', 'after3'):5.2f}  "
                     f"{pct('unknown_saved', 'unknown_letters'):6.2f}      {c.get('after2_won', 0):5}/{c.get('after2_lost', 0):<5}  {c.get('first_won', 0):5}/{c.get('first_lost', 0):<5}  {1000.0 * c.get('typo_words', 0) / max(1, c.get('words', 0)):6.2f}")
    return "\n".join(lines)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("out")
    parser.add_argument("--part", choices=("tune", "check", "test9p"), default="tune")
    parser.add_argument("--writers", type=int, default=24)
    parser.add_argument("--grid", default="unigram")
    parser.add_argument("--words", type=int, default=STREAM_WORDS, help="words replayed per writer")
    parser.add_argument("--jobs", type=int, default=os.cpu_count())
    parser.add_argument("--allow-heldout", action="store_true")
    parser.add_argument("--third", choices=("a", "b", "c"), help="test9p only: the third of the writers (section 11)")
    parser.add_argument("--java", action="store_true", help="replay the app's Java classes (see the module docstring)")
    parser.add_argument("--ref", help="Java mode: also compile the general model of this commit and count differing strips")
    parser.add_argument("--sample", type=int, default=SAMPLE, help="measure one post in SAMPLE")
    parser.add_argument("--checks", action="store_true", help="only the desktop checks of stage 1 (PersonalChecks.java)")
    parser.add_argument("--phrase-min", type=float, help="Java mode: Predictor.PHRASE_MIN to try (multi-word phrases)")
    parser.add_argument("--phrase-mu", type=float, help="Java mode: Predictor.PHRASE_MU to try")
    parser.add_argument("--phrase-words", type=int, help="Java mode: Predictor.PHRASE_WORDS to try (1: no phrases)")
    args = parser.parse_args()
    if args.checks:
        return main_checks(args)
    users = writers(args.part, args.words, args.allow_heldout, None if args.third is None else "abc".index(args.third))
    if args.java:
        props = [f"-Dsatz.phraseMin={args.phrase_min}"] * (args.phrase_min is not None) + [f"-Dsatz.phraseWords={args.phrase_words}"] * (args.phrase_words is not None) + [f"-Dsatz.phraseMu={args.phrase_mu}"] * (args.phrase_mu is not None)
        os.environ["SATZ_PHRASE_PROPS"] = " ".join(props)
        return main_java(args, users)
    grid = GRIDS[args.grid]
    started = time.time()
    results = []
    with multiprocessing.Pool(args.jobs, initializer=init) as pool:
        for r in pool.imap(replay, [(u, grid, args.words) for u in users]):   # in order: the first writers with enough text
            if r:
                results.append(r)
            if len(results) == args.writers:
                pool.terminate()
                break
    summary = summarize(results)
    timing = collections.Counter()
    for _, t in results:
        timing.update(t)
    commit = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    report = dict(part=args.part, split="test9p" if args.part == "test9p" else "dev9p", grid=args.grid, writers=len(results),
                  stream_words=args.words, sample=SAMPLE, corpus_sha256=CORPUS[1], commit=commit,
                  lex_sha256=hashlib.sha256((ASSETS / "lex.pack").read_bytes()).hexdigest(),
                  context_sha256=hashlib.sha256((ASSETS / "context.onnx").read_bytes()).hexdigest(),
                  parameters={name: {"kind": kind, **p} for name, kind, p in grid},
                  seconds=round(time.time() - started), results=summary, phrase_min=args.phrase_min, phrase_words=args.phrase_words, phrase_mu=args.phrase_mu,
                  # one row per writer in replay order, without the corpus' user ids
                  per_writer=[{name: [sum(c.get(k, 0) for c in buckets.values()) for k in ("saved", "letters", "next_top3", "next")]
                               for name, buckets in result.items()} for result, _ in results])
    Path(args.out).write_text(json.dumps(report, indent=1, sort_keys=True), encoding="utf-8")
    print(len(results), "writers", round(time.time() - started), "s", {k: round(v) for k, v in timing.items()})
    print(table(summary))


def percentiles(values):
    v = sorted(values)
    pick = lambda q: round(v[min(len(v) - 1, int(q * len(v)))] / 1e6, 3) if v else None
    return {"n": len(v), "p50_ms": pick(.5), "p95_ms": pick(.95), "p99_ms": pick(.99)}


def main_checks(args):
    import shutil
    import tempfile
    tmp = Path(tempfile.mkdtemp(prefix="personal-checks-"))
    try:
        out = subprocess.run(["java", "-cp", java_build(tmp), "ink.satz.PersonalChecks"], cwd=ROOT, capture_output=True, text=True)
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    sys.stderr.write("".join(l + "\n" for l in out.stderr.splitlines() if not l.startswith("Picked up")))
    if out.returncode != 0:
        raise SystemExit(out.returncode)
    result = json.loads(out.stdout[out.stdout.index("{"):])
    result["commit"] = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    Path(args.out).write_text(json.dumps(result, indent=1) + "\n", encoding="utf-8")
    print(json.dumps(result, indent=1))


def main_java(args, users):
    import shutil
    import tempfile
    started = time.time()
    # The commit and the state of the sources when they are compiled, not when the run ends.
    commit = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    dirty = subprocess.run(["git", "status", "--porcelain", "app/src", "app/everyday/PersonalReplay.java"], cwd=ROOT, capture_output=True, text=True).stdout.strip() != ""
    tmp = Path(tempfile.mkdtemp(prefix="personal-build-"))
    try:
        classpaths = {"work": java_build(tmp / "work")}
        if args.ref:
            classpaths["ref"] = java_build(tmp / "ref", args.ref)
        results = []
        with multiprocessing.Pool(args.jobs, initializer=java_init, initargs=(classpaths,)) as pool:
            for r in pool.imap(replay_java, [(u, args.words, args.sample) for u in users]):
                if r:
                    results.append(r)
                    print(len(results), "writers", round(time.time() - started), "s", flush=True)
                if len(results) == args.writers:
                    pool.terminate()
                    break
    finally:
        shutil.rmtree(tmp, ignore_errors=True)
    summary = summarize([(r, None) for r, _ in results])
    timing = collections.defaultdict(list)
    ref = collections.Counter()
    for _, extra in results:
        for k, v in extra["timing"].items():
            timing[k] += v
        ref.update(extra["ref"])
    split = "test9p" + (f"-{args.third}" if args.third else "") if args.part == "test9p" else "dev9p"
    report = dict(mode="java", part=args.part, split=split, writers=len(results), stream_words=args.words, sample=args.sample,
                  corpus_sha256=CORPUS[1], commit=commit, working_tree_changed=dirty, ref=args.ref,
                  ref_general_differs=dict(ref) if args.ref else None, taps="key centres, German layout",
                  lex_sha256=hashlib.sha256((ASSETS / "lex.pack").read_bytes()).hexdigest(),
                  context_sha256=hashlib.sha256((ASSETS / "context.onnx").read_bytes()).hexdigest(),
                  seconds=round(time.time() - started), results=summary, phrase_min=args.phrase_min, phrase_words=args.phrase_words, phrase_mu=args.phrase_mu,
                  latency={k: percentiles(v) for k, v in sorted(timing.items())},
                  java=subprocess.run(["java", "-version"], capture_output=True, text=True).stderr.splitlines()[-1],
                  per_writer=[{name: [sum(c.get(k, 0) for c in buckets.values()) for k in ("saved", "letters", "next_top3", "next")]
                               for name, buckets in result.items()} for result, _ in results])
    Path(args.out).write_text(json.dumps(report, indent=1, sort_keys=True), encoding="utf-8")
    print(len(results), "writers", round(time.time() - started), "s")
    print(table(summary))
    print(phrase_table(summary))
    print(json.dumps(report["latency"], indent=1), report["ref_general_differs"])


def phrase_table(summary):
    """Multi-word phrases: what the +ph variants gain and cost against the same strip without phrases."""
    lines = [f"{'variant':14} saved%  gain   shown/100strips  taken  precision%  words-covered  displaced  displaced-letters  first-right-rest-wrong/1000w"]
    for name in ("general+ph", "personal+ph"):
        c, b = summary.get(name, {}).get("all"), summary.get(name.replace("+ph", ""), {}).get("all")
        if not c or not b:
            continue
        saved, base = 100.0 * c["saved"] / max(1, c["letters"]), 100.0 * b["saved"] / max(1, b["letters"])
        lines.append(f"{name:14} {saved:5.2f}  {saved - base:+5.2f}  {100.0 * c.get('ph_shown', 0) / max(1, c.get('ph_strips', 0)):10.2f}  "
                     f"{c.get('ph_taken', 0):9}  {100.0 * c.get('ph_taken', 0) / max(1, c.get('ph_words_shown', 0)):8.1f}  "
                     f"{c.get('ph_covered_words', 0):12}  {c.get('ph_displaced', 0):9}  {c.get('ph_displaced_letters', 0):12}  "
                     f"{1000.0 * c.get('ph_first_right_rest_wrong', 0) / max(1, c['words']):10.2f}")
    return "\n".join(lines)


if __name__ == "__main__":
    main()
