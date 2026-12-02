"""How often a remembered entry (EntryMemory) would show in ordinary text while the writer means something else.

SatzIME offers one remembered entry in ordinary text after four letters of a fresh word: a name for a capital
first letter; after six, an e-mail address for a small one (--mail-rule separator: or once the whole first part of the
address is typed, from four letters, when a dot, hyphen or underscore follows it and the part is not a lexicon word usually
written in lowercase). --english replays UD English-EWT train (dev) under 20 entry sets. This replay counts, per 1,000 written words, the words during which such an
offer is in the strip although the writer goes on to write something else. That is an upper bound for suggestions the
offer pushes out of the strip, because the offer takes the second slot and only a word in the third slot can be lost.

Entries are synthetic: per writer, five full names and five e-mail addresses drawn with a fixed seed from common German
first names and surnames (lists below, no real persons). Text: the dev9p writers of personal_bench.py (One Million
Posts Corpus, read only for counting; nothing of its text is written). Only `tune` is used to choose a rule; `check`
reports it once. Held out (--heldout, measured once, registered as test-entries): GermEval-2018 training tweets
(uds-lsv/GermEval-2018-Data, file germeval2018.training.txt in $KEYBOARD_CACHE/heldout-entries), the whole text under
each of 20 synthetic entry sets; mentions, links and the label columns are not text and are skipped.

Usage: KEYBOARD_CACHE=... python entries_bench.py --part tune|check [--set S] [--writers N] [--english|--heldout] out.json
"""
import argparse
import collections
import hashlib
import json
import random
import struct
import subprocess

import regex
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import personal_bench as pb  # noqa: E402

FIRST = ("Anna Maria Sophie Laura Lea Lena Julia Sarah Hannah Lisa Katharina Johanna Emma Mia Clara Paula Marie Elena "
         "Lukas Leon Paul Jonas Felix Maximilian Elias Noah Ben Finn David Tobias Jan Niklas Simon Florian Moritz Philipp "
         "Alexander Michael Thomas Andreas Stefan Christian Markus Martin Peter Wolfgang Sabine Petra Monika Claudia").split()
LAST = ("Müller Schmidt Schneider Fischer Weber Meyer Wagner Becker Schulz Hoffmann Schäfer Koch Bauer Richter Klein Wolf "
        "Schröder Neumann Schwarz Zimmermann Braun Krüger Hofmann Hartmann Lange Schmitt Werner Krause Meier Lehmann").split()
ASCII = str.maketrans({"ä": "ae", "ö": "oe", "ü": "ue", "ß": "ss"})
# Harder sets for the sensitivity runs (review of #64): addresses whose local part is a common word, generic addresses,
# names of one word.
WORDS = "schatz sonne weiss hase liebe stern blume maus kater engel wolke sommer winter fuchs vogel".split()
GENERIC = "info kontakt mail hallo post".split()
# First names that are also ordinary lowercase words (ernst, rosa): the worst case for offering vorname.nachname@ once
# the first name is typed (emulator check of 6559fa3).
WORDNAMES = "ernst rosa frank mark heide rose wolf".split()
# The same for English text (re-review of ecd5026): first names that are common lowercase English words.
WORDNAMES_EN = "will gene hope mark bill summer grant may grace joy ray rob art pat guy".split()
SETS = ("default", "wordlike", "generic", "single", "wordname", "wordname-en")


def entries(user, kind="default"):
    rng = random.Random(hashlib.sha256(f"satz-entries|{user}".encode()).digest())
    names = [f"{rng.choice(FIRST)} {rng.choice(LAST)}" for _ in range(5)]
    mails = [f"{rng.choice(FIRST)}.{rng.choice(LAST)}@example.org".lower().translate(ASCII) for _ in range(5)]
    if kind == "wordlike":
        mails = [f"{w}{rng.randrange(10, 99)}@example.org" for w in rng.sample(WORDS, 5)]
    elif kind == "generic":
        mails = [f"{w}@{rng.choice(LAST).lower().translate(ASCII)}.de" for w in GENERIC]
    elif kind == "wordname":
        mails = [f"{w}.{rng.choice(LAST)}@example.org".lower().translate(ASCII) for w in rng.sample(WORDNAMES, 5)]
    elif kind == "wordname-en":
        mails = [f"{w}.{rng.choice(LAST)}@example.org".lower().translate(ASCII) for w in rng.sample(WORDNAMES_EN, 5)]
    elif kind == "single":
        names = rng.sample(FIRST, 5)
    return names, mails


def offer(prefix, names, mails, rule=None):
    """The entry SatzIME would offer for this composing prefix, or None (EntryMemory.complete, case-insensitive)."""
    mail = not prefix[0].isupper()
    if rule and not mail and len(prefix) < rule["min"]:
        return None
    pool = mails if mail else names
    p = prefix.lower()
    for e in pool:
        if len(e) > len(p) and e.lower().startswith(p):
            if rule and mail and not mail_offered(p, e, rule):
                continue
            return e
    return None


def mail_offered(p, e, rule):
    """mail: from mail_min letters; segment: only once the whole first run of letters of the address is typed
    (from min letters); either: one or the other; separator: from mail_min letters, or once the whole first run of
    letters is typed when a dot, hyphen or underscore follows it (vorname.nachname@: the dot ends the typed word)."""
    seg = regex.match(r"\p{L}*", e.lower()).group()
    by_length = len(p) >= rule["mail_min"]
    by_segment = len(p) >= rule["min"] and p == seg
    by_separator = by_segment and e[len(seg):len(seg) + 1] in (".", "-", "_")
    if rule.get("guard") and lowercase_word(p):
        by_separator = False
    return {"min": by_length, "segment": by_segment, "either": by_length or by_segment,
            "separator": by_length or by_separator}[rule.get("mail_rule", "min")]


_LOWER = None


def lowercase_word(word):
    """A lexicon word usually written in lowercase (will, ernst; not louis or paul): SpaceCorrection.lowercaseWord."""
    global _LOWER
    if _LOWER is None:
        data, o, _LOWER = (pb.ASSETS / "lex.pack").read_bytes(), 4, set()
        for _ in range(struct.unpack_from(">i", data, 0)[0]):
            size = struct.unpack_from(">H", data, o)[0]
            if not data[o + 2]:
                _LOWER.add(data[o + 3:o + 3 + size].decode("utf-8"))
            o += 3 + size
    return pb.norm(word) in _LOWER


def english():
    """UD English-EWT train (dev data, free for tuning; $KEYBOARD_CACHE/en-train.conllu), its sentences as posts."""
    posts = []
    for line in (pb.CACHE / "en-train.conllu").read_text(encoding="utf-8").splitlines():
        if line.startswith("# text = "):
            text = line[9:]
            posts.append((0, 0, text, [(m.start(), m.group(), None, None) for m in pb.WORD.finditer(text)]))
    return posts


HELDOUT = ("heldout-entries/germeval2018.training.txt", "0f88c63a344e1ab69c5407aa539d1612cd82a96b51ebd6bd613dc70ff9fef03e")


def tweets():
    path = pb.CACHE / HELDOUT[0]
    if hashlib.sha256(path.read_bytes()).hexdigest() != HELDOUT[1]:
        raise ValueError(f"unexpected contents of {path}")
    posts = []
    for line in path.read_text(encoding="utf-8").splitlines():
        text = " ".join(t for t in line.split("\t")[0].split(" ") if not t.startswith(("@", "http", "|LBR|")))
        posts.append((0, 0, text, [(m.start(), m.group(), None, None) for m in pb.WORD.finditer(text)]))
    return posts


def replay(user, limit, rule, posts=None):
    posts = posts if posts is not None else pb.stream(user, limit)
    if posts is None:
        return None
    names, mails = entries(user, rule.get("set", "default"))
    c = collections.Counter()
    for day, post, text, tokens in posts:
        for start, word, history, cue in tokens:
            c["words"] += 1
            if start > 0 and not text[start - 1].isspace():
                continue
            rest = text[start:]
            wrong = False
            for k in range(min(rule["min"], rule["mail_min"]), len(word) + 1):
                e = offer(word[:k], names, mails, rule)
                if e is not None and not rest.startswith(e):
                    wrong = True
                    break
            if wrong:
                c["wrong"] += 1
                c["wrong_" + ("name" if word[0].isupper() else "mail")] += 1
    return c


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--part", choices=("tune", "check"), default="tune")
    ap.add_argument("--writers", type=int, default=0)
    ap.add_argument("--words", type=int, default=pb.STREAM_WORDS)
    ap.add_argument("--min", type=int, default=4, help="letters before an entry is offered")
    ap.add_argument("--mail-min", type=int, default=6, help="letters before an e-mail address is offered")
    ap.add_argument("--mail-rule", choices=("min", "segment", "either", "separator"), default="separator")
    ap.add_argument("--set", choices=SETS, default="default", help="synthetic entries (sensitivity runs use the harder sets)")
    ap.add_argument("--heldout", action="store_true", help="the held-out tweets, once")
    ap.add_argument("--english", action="store_true", help="UD English-EWT train under 20 entry sets (dev)")
    ap.add_argument("--no-guard", action="store_true", help="also offer by the first part when it is a lowercase word")
    ap.add_argument("out")
    a = ap.parse_args()
    posts = tweets() if a.heldout else english() if a.english else None
    users = ([f"heldout-{i}" for i in range(20)] if a.heldout else [f"english-{i}" for i in range(20)] if a.english
             else pb.writers(a.part, a.words))
    if a.writers:
        users = users[:a.writers]
    rule = {"min": a.min, "mail_min": a.mail_min, "mail_rule": a.mail_rule, "set": a.set, "guard": not a.no_guard}
    total, per = collections.Counter(), []
    for u in users:
        c = replay(u, a.words, rule, posts)
        if c is None:
            continue
        total += c
        per.append(1000 * c["wrong"] / c["words"])
    per.sort()
    result = {
        "part": "test-entries" if a.heldout else "english-ewt-train" if a.english else a.part, "rule": rule, "writers": len(per), "words": total["words"],
        "wrong_per_1000": round(1000 * total["wrong"] / max(1, total["words"]), 3),
        "wrong_name_per_1000": round(1000 * total["wrong_name"] / max(1, total["words"]), 3),
        "wrong_mail_per_1000": round(1000 * total["wrong_mail"] / max(1, total["words"]), 3),
        "writer_median_per_1000": round(per[len(per) // 2], 3) if per else None,
        "writer_max_per_1000": round(per[-1], 3) if per else None,
        "commit": subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=pb.ROOT, text=True).strip(),
    }
    Path(a.out).parent.mkdir(parents=True, exist_ok=True)
    Path(a.out).write_text(json.dumps(result, indent=1) + "\n")
    print(json.dumps(result, indent=1))


if __name__ == "__main__":
    main()
