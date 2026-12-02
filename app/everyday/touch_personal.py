"""Personal key centres for the touch decoder (Gboard plan step D), measured on real writers.

Every writer of the public TSI dataset (see touch_bench.py) is split in time: the taps of tasks 1 and 2
are that person's past, the taps of tasks 3 and 4 the future. The past is replayed word by word through a
port of the production capture path (Board.tapKey bins, SatzIME.stageTouchWord labels, Vault.recordTouchBin
decay), which yields the same 9x7 histograms per key that the encrypted Vault holds. The Java TouchModel
turns them into key centres. The future supplies the tap offsets, per key position, with which the same
writer types held-out sentences. Unlike touch_bench.py, offsets are drawn for the key that was aimed at,
so a writer keeps the personal bias of every key.

The baseline replays the strip of a named commit with tap positions (the touch decoder without personal
model); the candidate replays the working tree with the writer's own model. "foreign" hands every writer
the model of another writer, the harm bound for a wrong model (another person, another posture).

Splits (parameters are only ever chosen on dev):
  dev:    UD German-GSD train, UD English-EWT train, TSI writers 01-08
  test6d: UD German-HDT dev, UD English-GUM dev (r2.17), TSI writers 09-16 (held out, first used for step D)

Only aggregate counts are written; no typed or target text is recorded.
Usage: python touch_personal.py --split dev|test6d --baseline <commit> results/touch-personal/<name>.json
"""
import argparse
import collections
import csv
import hashlib
import json
import random
import re
import subprocess
import tempfile
from pathlib import Path

import fuzzy_replay as base
import touch_bench as bench
import touch_strip as strip

ROOT = base.ROOT
SOURCES = {
    "dev": bench.SOURCES["dev"],
    "test6d": {"de": [("ud6/de-hdt-dev.conllu", "49ab7625258e208dcd7881602d38215c68eec1b79bb99de74330a0027029b077")],
               "en": [("ud6/en-gum-dev.conllu", "3d82f594c1945994230f6376ef5f7251954764e692fb063cddf4f698ee286f91")]},
}
WRITERS = {"dev": bench.WRITERS["dev"], "test6d": bench.WRITERS["test5"]}
PAST, FUTURE = ("task1", "task2"), ("task3", "task4")
COLS, ROWS, EXTENT, MAX_SAMPLES = 9, 7, .75, 512  # Insights.KeyStats, Vault.MAX_TOUCH_SAMPLES
# Share of mistyped words that end as the intended word (Space correction, a tapped suggestion or a manual
# fix). The rest stays as typed, so its off-key taps are stored under the wrong key.
FIXED = .7
SALT = "satz-touch-personal-2026-11-30:"


def taps(writers):
    """Per writer: the real tap sequences of every trial, as (task, trial, [(ref_char, dx, dy)])."""
    keys = json.loads(bench.read(*bench.TSI[2:]).read_text())["keys_info"]
    trials = collections.defaultdict(list)
    with bench.read(*bench.TSI[:2]).open(newline="", encoding="utf-8") as stream:
        for tap in csv.DictReader(stream):
            if tap["participant_id"] not in writers or tap["was_deleted"] == "True":
                continue
            c, key = tap["ref_char"], keys.get(tap["ref_char"])
            offset = None
            if c in bench.ALPHABET and key:
                dx = (float(tap["first_frame_touch_x"]) - key["key_center_x"]) / key["key_width"]
                dy = (float(tap["first_frame_touch_y"]) - key["key_center_y"]) / key["key_height"]
                if abs(dx) < 2.5 and abs(dy) < 2.5:  # as in touch_bench.offsets
                    offset = (dx, dy)
            trials[tap["participant_id"], tap["task_id"], int(tap["trial_id"])].append(
                (int(tap["ref_char_index_in_prompt"]), c if offset else None, offset))
    out = collections.defaultdict(list)
    for (writer, task, trial), seq in sorted(trials.items()):
        out[writer].append((task, [(c, o) for _, c, o in sorted(seq, key=lambda t: t[0])]))
    return out


def position(lang, c):
    """The QWERTY letter at the key position of c: a personal bias belongs to the place, not to the letter."""
    for r, row in enumerate(bench.ROWS[lang]):
        if c in row:
            return bench.ROWS["en"][r][row.index(c)]
    return None


def pools(trials, tasks):
    """Per QWERTY key position: the offsets of the given tasks."""
    pool = collections.defaultdict(list)
    for task, seq in trials:
        if task in tasks:
            for c, offset in seq:
                if c:
                    pool[c].append(offset)
    return pool


def bin_of(dx, dy):
    if not (-EXTENT <= dx <= EXTENT and -EXTENT <= dy <= EXTENT):
        return -1
    return min(ROWS - 1, int((dy + EXTENT) * ROWS / (2 * EXTENT))) * COLS + min(COLS - 1, int((dx + EXTENT) * COLS / (2 * EXTENT)))


class Capture:
    """Port of the everyday capture: Board.tapKey, SatzIME.stageTouchWord, Vault.recordTouchBin."""
    def __init__(self, lang):
        self.lang, self.geo = lang, bench.Geometry(lang)
        self.bins, self.count = {}, collections.Counter()
        self.stats = collections.Counter()

    def tap(self, c, offset, scale):
        """One aimed tap: the letter it produces and what Board keeps until the word is confirmed."""
        geo = self.geo
        r = [i for i, row in enumerate(geo.rows) if c in row][0]
        cx, cy = geo.centre[c]
        x, y = cx + offset[0] * scale * geo.unit[r], cy + offset[1] * scale
        hit = geo.hit(x, y)
        if not hit:
            return None, None
        hr = min(2, max(0, int(y // 1)))
        hx, _ = geo.centre[hit]
        dx, dy = (x - hx) / geo.unit[hr], y - hr - .5
        row, i = geo.rows[hr], geo.rows[hr].index(hit)
        j = i + (-1 if dx < 0 else 1)
        neighbor = row[j] if 0 <= j < len(row) else ""
        near = bin_of((x - geo.centre[neighbor][0]) / geo.unit[hr], dy) if neighbor else -1
        return hit, (hit, neighbor, bin_of(dx, dy), near)

    def word(self, target, offsets, scale, rng):
        typed, kept = [], []
        for c, offset in zip(target, offsets):
            hit, sample = self.tap(c, offset, scale)
            if hit:
                typed.append(hit); kept.append(sample)
        typed = "".join(typed)
        accepted = target if typed == target or rng.random() < FIXED else typed
        prefix = accepted.startswith(typed)
        aligned = prefix or len(typed) == len(accepted)
        differences = sum(a != b for a, b in zip(typed, accepted)) if aligned and not prefix else 0
        self.stats["taps"] += len(kept)
        if not aligned:
            return
        for i, (physical, neighbor, own, near) in enumerate(kept):
            letter = accepted[i]
            if differences > 1 and letter != typed[i]:
                continue
            b = own if letter == physical else near if letter == neighbor else -1
            if b >= 0:
                self.record(letter, b)
                self.stats["wrong_key"] += letter != target[i] if len(typed) == len(target) else 0

    def record(self, letter, b):
        bins = self.bins.setdefault(letter, [0] * (COLS * ROWS))
        if self.count[letter] >= MAX_SAMPLES:
            for i in range(len(bins)):
                bins[i] //= 2
            self.count[letter] = sum(bins)
        bins[b] += 1
        self.count[letter] += 1
        self.stats["recorded"] += 1


def learn(trials, lang, scale, seed):
    """The Vault histograms after the writer's past: letter -> 63 counts."""
    capture, rng = Capture(lang), random.Random(seed)
    back = {position(lang, c): c for row in bench.ROWS[lang] for c in row}
    for task, seq in trials:
        if task not in PAST:
            continue
        word = []
        for c, offset in [*seq, (None, None)]:
            if c:
                word.append((back[c], offset))
            elif word:
                capture.word("".join(k for k, _ in word), [o for _, o in word], scale, rng)
                word = []
    return capture


def panel(split, future):
    """Running words of held-out sentences; each sentence is typed by one writer with that writer's future offsets."""
    rows = []
    for lang in ("de", "en"):
        geo, count = bench.Geometry(lang), 0
        sentences = []
        for name, digest in SOURCES[split][lang]:
            words = []
            for line in bench.read(name, digest).read_text(encoding="utf-8").splitlines():
                if not line.strip():
                    if words: sentences.append(words)
                    words = []
                elif re.match(r"^\d+\t", line):
                    words.append(line.split("\t")[1])
            if words: sentences.append(words)
        for sentence in sorted(sentences, key=lambda s: hashlib.sha256((SALT + " ".join(s)).encode()).digest()):
            if count >= bench.WORDS_PER_LANG:
                break
            seed = SALT + lang + " ".join(sentence)
            writer = sorted(future)[int(hashlib.sha256(seed.encode()).hexdigest(), 16) % len(future)]
            history = []
            for token in sentence:
                word = token.lower()
                if re.fullmatch(r"[a-zäöüß]+", word) and len(word) <= 24 and (lang == "de" or not bench.LITERAL & set(word)):
                    for condition, scale in bench.CONDITIONS.items():
                        rng = random.Random(seed + condition + str(len(history)))
                        typed, points = type_word(word, lang, geo, future[writer], scale, rng)
                        rows.append(dict(lang=lang, condition=condition, writer=writer, target=word, typed=typed, taps=points,
                                         history=bench.context_of(" ".join(history))))
                    count += 1
                history.append(token)
    return rows


def type_word(word, lang, geo, pool, scale, rng):
    """As touch_bench.type_word, with offsets of the key position that is aimed at."""
    typed, points = [], []
    for c in word:
        if c in bench.LITERAL:
            typed.append(c); points.append(c); continue
        if rng.random() < bench.OMIT:
            continue
        for _ in range(2 if rng.random() < bench.DOUBLE else 1):
            dx, dy = rng.choice(pool[position(lang, c)])
            cx, cy = geo.centre[c]
            x, y = cx + dx * scale * geo.unit[[r for r, row in enumerate(geo.rows) if c in row][0]], cy + dy * scale
            letter = geo.hit(x, y)
            if letter:
                typed.append(letter); points.append((x, y))
    return "".join(typed), points


HARNESS = strip.HARNESS.replace("OVERRIDE", """Map<String,Map<String,float[]>> histograms=new TreeMap<>();
            for(String row:Files.readAllLines(Path.of(args[0]).resolveSibling("models.tsv"))){
                String[] m=row.split("\\t");float[] bins=new float[m.length-2];
                for(int i=0;i<bins.length;i++)bins[i]=Float.parseFloat(m[i+2]);
                histograms.computeIfAbsent(m[0],k->new HashMap<>()).put(m[1],bins);
            }
            Map<String,TouchModel> models=new HashMap<>();
            for(Map.Entry<String,Map<String,float[]>> e:histograms.entrySet())
                models.put(e.getKey(),TouchModel.of(e.getValue(),%d,%d,%sf,e.getKey().contains("/de/"),false));""" % (COLS, ROWS, EXTENT))
MODEL = "fill(predictor,predictor.suggest(f[1].substring(0,i),german,false,false,taps.subList(0,i),models.get(f[4])),f[1].substring(0,i),german)"


def replay(rows, models, ref, assign):
    """Strip after every tap. models: (writer, lang, condition) -> Capture; assign maps a row to its model key."""
    personal = models is not None
    harness = HARNESS.replace("TOUCHCALL", MODEL) if personal else strip.HARNESS.replace("OVERRIDE", "").replace("TOUCHCALL", strip.TOUCH)
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        path = tmp / "panel.tsv"
        path.write_text("".join(f"{r['lang']}\t{r['typed']}\t{r['history']}\t{strip.serialize(r)}\t{'/'.join(assign(r)) if personal else ''}\n" for r in rows), encoding="utf-8")
        if personal:
            (tmp / "models.tsv").write_text("".join(f"{'/'.join(key)}\t{letter}\t" + "\t".join(map(str, bins)) + "\n"
                                                    for key, capture in sorted(models.items()) for letter, bins in sorted(capture.bins.items())), encoding="utf-8")
        for name in ("Predictor", "EditorMemory", "SpaceCorrection", "FuzzyRepair", "TouchDecoder", "TouchModel", "LetterGeometry"):
            source = ROOT / base.SRC / (name + ".java")
            if ref:
                code = subprocess.run(["git", "show", f"{ref}:{(base.SRC / (name + '.java')).as_posix()}"], cwd=ROOT, capture_output=True).stdout
            else:
                code = source.read_bytes()
            if code:
                (tmp / source.name).write_bytes(code)
        lines = base.run_panel(tmp, path, harness.replace('args[1].equals("touch")', "true"), ref)
        return [line.split("\t") for line in lines]


def build(split, seed=SALT):
    writers = WRITERS[split]
    trials = taps(writers)
    future = {w: pools(trials[w], FUTURE) for w in writers}
    rows = panel(split, future)
    models = {(w, lang, condition): learn(trials[w], lang, scale, seed + w + lang + condition)
              for w in writers for lang in ("de", "en") for condition, scale in bench.CONDITIONS.items()}
    return writers, rows, models


def own(row):
    return row["writer"], row["lang"], row["condition"]


def foreign(writers):
    other = {w: writers[(i + len(writers) // 2) % len(writers)] for i, w in enumerate(writers)}
    return lambda row: (other[row["writer"]], row["lang"], row["condition"])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--split", choices=SOURCES, required=True)
    parser.add_argument("--baseline", required=True)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    writers, rows, models = build(args.split)
    before = replay(rows, None, args.baseline, None)
    result = {"own": strip.aggregate(rows, before, replay(rows, models, None, own)),
              "foreign": strip.aggregate(rows, before, replay(rows, models, None, foreign(writers)))}
    capture = collections.Counter()
    for m in models.values():
        capture.update(m.stats)
        capture["keys"] += len(m.bins)
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    dirty = bool(subprocess.check_output(["git", "status", "--porcelain", "app/src"], cwd=ROOT, text=True).strip())
    panel_text = "".join(f"{r['lang']}\t{r['condition']}\t{r['writer']}\t{r['typed']}\t{r['target']}\n" for r in rows)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(dict(
        split=args.split, baseline=args.baseline, candidate_parent=head, worktree_dirty=dirty, writers=writers,
        learning=dict(tasks=PAST, fixed_share=FIXED, models=len(models), **dict(sorted(capture.items()))),
        panel_sha256=hashlib.sha256(panel_text.encode()).hexdigest(), groups=result), indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
