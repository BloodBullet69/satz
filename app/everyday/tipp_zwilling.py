"""Satz-Tippspuren: whole sentences typed as touch points by simulated typists.

Every sentence of a frozen public source becomes one tap trace per typist type, with the coordinates SatzIME would pass
on, so later work (Satz-Check A1, conformal thresholds B1, the neural typo decoder A4, compounds C3, the emulator
end-to-end check G2) can replay identical inputs against any commit.

How a tap is made (the same model as touch_bench.py / touch_space.py, so results stay comparable with them):
  * the intended key centre of the Satz letter geometry (LetterGeometry, rows fill the width, QWERTZ for de, QWERTY for en)
    plus a real human tap offset from the public TSI dataset (Google, CC BY 4.0, revision b7a6d7fb), drawn from one TSI
    writer per sentence, so a sentence keeps one person's systematic bias; dev uses writers 01-08, every held-out set 09-16;
  * the offset is scaled per typist type; a tap that lands on another letter is a neighbour slip ("slip"), one that lands
    on Shift or Delete beside the bottom row is lost ("edge");
  * independent of the position: omitted letters ("omit"), doubled taps ("double"), two adjacent letters in the wrong
    order ("swap"); umlauts and ß are typed by long press and assumed exact (as in all touch panels).
Several mistakes in one sentence happen naturally at these rates; every word records which kinds hit it.

Typist types (parameters are assumptions, stage T, not fitted to anyone's typing; never to the maintainer's data):
  careful   offsets x0.8, omit 0.5 %, double 0.3 %, swap 0.1 %
  normal    offsets x1.0, omit 1.0 %, double 0.5 %, swap 0.2 %   (exactly the running-word panels of touch_space.py)
  fast      offsets x1.6, omit 2.0 %, double 0.8 %, swap 0.4 %   (the "fuzzy" scale of touch_bench.py)
  one-hand  offsets x1.2 and a pull towards the right thumb (keys far from it land short, towards the right),
            omit 1.0 %, double 0.5 %, swap 0.2 %
The TSI offsets are large on the Satz geometry: "normal" mistypes about every third word (as the existing panels do).
The manifest reports the share of mistyped words and letters per typist, so results can be read against it.
Every typist types every sentence with the same TSI writer, so typists are paired against each other too.

Words are typed in lower case (Shift words have their own panels). Tokens the treebank marks as typos, punctuation,
numbers and words with letters outside the layout stay context only ("typed": false).

A set is frozen by its manifest in app/everyday/zwilling-sets/<name>.json (sources and their hashes, parameters,
generator revision, counts and the SHA-256 of the set file). The set itself holds public sentence text and lives only
in the cache ($KEYBOARD_CACHE/zwilling/<name>.jsonl); regenerating it must give the same hash, and zwilling_replay.py
refuses a set that does not match its manifest. Held-out sets are reserved in the held-out registry before they are made.

Set file: one JSON object per sentence:
  {"id", "lang", "writer", "typist", "words": [{"target", "typed", "taps", "kinds", "name", "foreign", "skip"}]}
  taps: per typed letter either [x, y] or the literal letter (long press); x as a share of the keyboard width (0..1),
  y in key rows from the top of the letter rows (0..3). Screen position: x * width, top + y * row height.

Usage: python tipp_zwilling.py --source dev --name zw-dev [--sentences 1000] [--typists careful,normal,fast,one-hand]
       python tipp_zwilling.py --verify zw-dev
"""
import argparse
import hashlib
import json
import random
import re
import subprocess
from pathlib import Path

import fuzzy_replay as base
import touch_bench as bench
import touch_space as ts

ROOT, CACHE = base.ROOT, base.CACHE
SETS = Path(__file__).resolve().parent / "zwilling-sets"
SALT = "satz-tipp-zwilling-2026-12-16:"
VERSION = 1   # the version a new set gets without --version; version 2 adds documents, Shift words and the text unit (B1);
# version 3 takes the first word of the sentence as the one after any opening marks, so "„Berlin" is no Shift word (#592);
# version 4 types that first word after the automatic capital, as the app hands it to the correction (#600)
TYPISTS = {
    "careful": dict(scale=.8, omit=.005, double=.003, swap=.001, thumb=0.0),
    "normal": dict(scale=1.0, omit=.01, double=.005, swap=.002, thumb=0.0),
    "fast": dict(scale=1.6, omit=.02, double=.008, swap=.004, thumb=0.0),
    "one-hand": dict(scale=1.2, omit=.01, double=.005, swap=.002, thumb=.5),
}
THUMB_X = .8  # where a right thumb rests, as a share of the width; keys left of it land short by thumb * distance key widths


def set_path(name):
    return CACHE / "zwilling" / f"{name}.jsonl"


def manifest_path(name):
    return SETS / f"{name}.json"


def type_word(word, geo, pool, typist, rng):
    """Taps for one word. Returns (typed letters, taps, kinds). Taps are in key units of geo (see touch_bench.Geometry)."""
    p = TYPISTS[typist]
    kinds = set()
    letters = list(word)
    i = 0
    while i + 1 < len(letters):
        if letters[i] != letters[i + 1] and bench.LITERAL.isdisjoint((letters[i], letters[i + 1])) and rng.random() < p["swap"]:
            letters[i], letters[i + 1] = letters[i + 1], letters[i]
            kinds.add("swap")
            i += 1
        i += 1
    width = len(geo.rows[0])
    typed, taps = [], []
    for c in letters:
        if c in bench.LITERAL:
            typed.append(c); taps.append(c); continue
        if rng.random() < p["omit"]:
            kinds.add("omit"); continue
        repeat = 2 if rng.random() < p["double"] else 1
        if repeat == 2:
            kinds.add("double")
        row = next(r for r, letters_ in enumerate(geo.rows) if c in letters_)
        cx, cy = geo.centre[c]
        for _ in range(repeat):
            dx, dy = rng.choice(pool)
            dx = dx * p["scale"] + p["thumb"] * max(0., THUMB_X - cx / width)
            x, y = cx + dx * geo.unit[row], cy + dy * p["scale"]
            letter = geo.hit(x, y)
            if letter is None:
                kinds.add("edge"); continue
            if letter != c:
                kinds.add("slip")
            typed.append(letter); taps.append((x, y))
    return "".join(typed), taps, sorted(kinds)


def documents(source, lang):
    """Sentence text -> document id for the treebank files of a split: the UD "newdoc id" where a file has one (English EWT),
    else the sent_id without its last "-part"; a sentence of a source without either (German GSD, plain text files) is its
    own document. Used only by version 2 (konforme-schwellen.md 2.3: one excerpt per drawing unit)."""
    out = {}
    for name, digest in ts.SOURCES[source][lang]:
        if not name.endswith(".conllu"):
            continue
        doc, words = None, []
        for line in bench.read(name, digest).read_text(encoding="utf-8").splitlines():
            if line.startswith("# newdoc id = "):
                doc = line[14:].strip()
            elif not line.strip():
                if words: out.setdefault(" ".join(words), doc)
                words = []
            elif re.match(r"^\d+\t", line):
                words.append(line.split("\t")[1])
        if words: out.setdefault(" ".join(words), doc)
    return out


def normalized(text):
    """For dropping duplicate and near-duplicate excerpts: lower case, letters only, white space collapsed."""
    return " ".join(re.findall(r"[^\W\d_]+", text.lower()))


def shift_word(token, position, first=0):
    """Typed with Shift in mid-sentence: a word written with one capital first letter (German nouns, names), not the first
    word of the sentence (that one the keyboard capitalizes itself). first is the position of that word: 0 up to version 2,
    from version 3 the first token with a letter, so a quote or dash before it does not make it a Shift word (#592)."""
    return position > first and len(token) > 1 and token[0].isupper() and token[1:] == token[1:].lower()


def generate(source, sentences_per_lang, typists, version=1):
    writers = ts.WRITERS[source]
    pools = bench.offsets(writers)
    out = []
    for lang in ("de", "en"):
        if not ts.SOURCES[source][lang]:
            continue
        geo = bench.Geometry(lang)
        width = len(geo.rows[0])
        taken = 0
        docs, seen_docs, seen_text = (documents(source, lang) if version >= 2 else {}), set(), set()
        for sentence in ts.sentences(source, lang):
            if taken >= sentences_per_lang:
                break
            text = " ".join(w[0] for w in sentence)
            typeable = [not typo and re.fullmatch(r"[a-zäöüß]+", token.lower()) is not None and len(token) <= 24
                        and (lang == "de" or not bench.LITERAL & set(token.lower())) for token, upos, typo, foreign in sentence]
            if sum(typeable) < 3:
                continue
            sid = hashlib.sha256((SALT + lang + text).encode()).hexdigest()[:16]
            if version >= 2:  # one excerpt per document, no duplicate excerpts (review of PR #579, finding 3)
                doc = docs.get(text) or "s:" + sid
                if doc in seen_docs or normalized(text) in seen_text:
                    continue
                seen_docs.add(doc); seen_text.add(normalized(text))
            taken += 1
            writer = sorted(pools)[int(sid, 16) % len(pools)]
            for typist in typists:
                rng = random.Random(SALT + sid + typist)
                words = []
                first = next((i for i, w in enumerate(sentence) if re.search(r"[^\W\d_]", w[0])), 0) if version >= 3 else 0
                for position, ((token, upos, typo, foreign), ok) in enumerate(zip(sentence, typeable)):
                    if not ok:
                        words.append(dict(target=token, skip=True))
                        continue
                    target = token.lower()
                    typed, taps, kinds = type_word(target, geo, pools[writer], typist, rng)
                    taps = [t if isinstance(t, str) else [round(t[0] / width, 4), round(t[1], 4)] for t in taps]
                    word = dict(target=target, typed=typed, taps=taps, kinds=kinds, name=upos == "PROPN", foreign=bool(foreign))
                    if version >= 2 and shift_word(token, position, first) and typed:
                        # Shift before the first letter: target and typed keep the capital, the taps stay those of the letters.
                        word.update(target=token, typed=typed[0].upper() + typed[1:], shift=True)
                    elif version >= 4 and position == first and typed:
                        # The keyboard's automatic capital (setting on by default): the first letter comes upper case and the
                        # correction is told so (SatzIME autoCapital, #600). The target stays in lower case as typed words are compared.
                        word.update(typed=typed[0].upper() + typed[1:], auto=True)
                    words.append(word)
                row = dict(id=sid, lang=lang, writer=writer, typist=typist, words=words)
                if version >= 2:
                    row["doc"] = hashlib.sha256((SALT + lang + doc).encode()).hexdigest()[:16]
                out.append(row)
    return out


def dump(rows):
    return "".join(json.dumps(r, ensure_ascii=False, sort_keys=True, separators=(",", ":")) + "\n" for r in rows).encode("utf-8")


def counts(rows):
    c = dict(sentences=0, typed_words=0, mistyped_words=0, sentences_with_mistakes=0, kinds={}, per_typist={})
    for r in rows:
        t = c["per_typist"].setdefault(f"{r['typist']}-{r['lang']}", dict(words=0, mistyped=0, letters=0, letter_edits=0))
        for w in r["words"]:
            if not w.get("skip"):
                t["words"] += 1; t["letters"] += len(w["target"])
                t["mistyped"] += w["typed"].lower() != w["target"].lower(); t["letter_edits"] += base.edit_distance(w["typed"].lower(), w["target"].lower())
        c["sentences"] += 1
        wrong = 0
        for w in r["words"]:
            if w.get("skip"):
                continue
            c["typed_words"] += 1
            if w["typed"].lower() != w["target"].lower():   # case alone (Shift, automatic capital) is no mistake
                wrong += 1
            for k in w["kinds"]:
                c["kinds"][k] = c["kinds"].get(k, 0) + 1
        c["mistyped_words"] += wrong
        c["sentences_with_mistakes"] += wrong > 0
    c["kinds"] = dict(sorted(c["kinds"].items()))
    for t in c["per_typist"].values():
        t["mistyped_share"] = round(t["mistyped"] / max(1, t["words"]), 3)
        t["letter_error_rate"] = round(t["letter_edits"] / max(1, t["letters"]), 4)
    c["per_typist"] = dict(sorted(c["per_typist"].items()))
    return c


def load(name):
    """The rows of a frozen set, checked against its manifest."""
    manifest = json.loads(manifest_path(name).read_text(encoding="utf-8"))
    if not set_path(name).exists():  # a fresh cache (another machine): make it again from the manifest, then check the hash
        set_path(name).parent.mkdir(parents=True, exist_ok=True)
        set_path(name).write_bytes(dump(generate(manifest["source"], manifest["sentences_per_language"], manifest["typists"], manifest.get("version", 1))))
    data = set_path(name).read_bytes()
    if hashlib.sha256(data).hexdigest() != manifest["set_sha256"]:
        raise ValueError(f"{set_path(name)} does not match its manifest; regenerate it with --source {manifest['source']} --name {name}")
    return manifest, [json.loads(line) for line in data.decode("utf-8").splitlines()]


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--source", choices=sorted(ts.SOURCES), help="a split of touch_space.py (dev, or a held-out reserved in the registry)")
    parser.add_argument("--name", help="name of the set, e.g. zw-dev")
    parser.add_argument("--sentences", type=int, default=1000, help="sentences per language (each typed once per typist)")
    parser.add_argument("--typists", default=",".join(TYPISTS))
    parser.add_argument("--version", type=int, default=VERSION, choices=(1, 2, 3, 4), help="2: one excerpt per document, no duplicates, Shift words (B1); 3: Shift after opening marks fixed (#592); 4: first word after the automatic capital (#600)")
    parser.add_argument("--verify", metavar="NAME", help="regenerate a frozen set and compare it with its manifest")
    args = parser.parse_args()
    if args.verify:
        manifest = json.loads(manifest_path(args.verify).read_text(encoding="utf-8"))
        data = dump(generate(manifest["source"], manifest["sentences_per_language"], manifest["typists"], manifest.get("version", 1)))
        same = hashlib.sha256(data).hexdigest() == manifest["set_sha256"]
        print("set matches its manifest" if same else "set differs from its manifest")
        raise SystemExit(0 if same else 1)
    if not (args.source and args.name):
        parser.error("--source and --name are required")
    typists = args.typists.split(",")
    if set(typists) - set(TYPISTS):
        parser.error(f"unknown typist; choose from {', '.join(TYPISTS)}")
    rows = generate(args.source, args.sentences, typists, args.version)
    data = dump(rows)
    set_path(args.name).parent.mkdir(parents=True, exist_ok=True)
    set_path(args.name).write_bytes(data)
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    SETS.mkdir(exist_ok=True)
    manifest = dict(
        name=args.name, version=args.version, source=args.source,
        source_files={lang: [dict(path=p, sha256=d) for p, d in ts.SOURCES[args.source][lang]] for lang in ("de", "en")},
        tsi=dict(files=[TSI_F for TSI_F in bench.TSI[0::2]], sha256=list(bench.TSI[1::2]), writers=ts.WRITERS[args.source]),
        sentences_per_language=args.sentences, typists=typists, typist_parameters={t: TYPISTS[t] for t in typists},
        thumb_x=THUMB_X, salt=SALT, generator_parent=head,
        layout="Satz LetterGeometry, QWERTZ (de, umlauts by long press) / QWERTY (en), lower case",
        set_file=f"$KEYBOARD_CACHE/zwilling/{args.name}.jsonl", set_sha256=hashlib.sha256(data).hexdigest(), counts=counts(rows))
    manifest_path(args.name).write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps(manifest["counts"]))


if __name__ == "__main__":
    main()
