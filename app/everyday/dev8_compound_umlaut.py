"""Desktop feasibility study. Only dev8, no change to the IME.
Freeze the panel first with --freeze, then pass the recorded hash with --sha256.
The candidate postprocesses the baseline's abstentions with a two-part noun hypothesis.
"""
import argparse
from collections import Counter, defaultdict
from hashlib import sha256
import json
from pathlib import Path
import re
import subprocess

import context_bench as ctx
import touch_space as space

BASE = "35046cd9e8ce8084d702f41110655d40a40aa171"
FOLD = str.maketrans("ÄÖÜäöü", "AOUaou")


def lexicon():
    path = "app/assets/lex.pack"
    blob = subprocess.check_output(["git", "rev-parse", BASE+":"+path], cwd=space.ROOT)
    if blob != subprocess.check_output(["git", "hash-object", path], cwd=space.ROOT):
        raise ValueError("baseline lexicon required")
    words, nouns = set(), set()
    with (space.ROOT/path).open("rb") as f:
        for _ in range(int.from_bytes(f.read(4), "big")):
            size = int.from_bytes(f.read(2), "big")
            capital = f.read(1) == b"\x01"
            word = f.read(size).decode()
            words.add(word)
            if capital:
                nouns.add(word)
    return words, nouns


def panel():
    geo = ctx.bench.Geometry("de")
    rows = []
    for group in ("de", "en", "chat"):
        counts = Counter()
        for sentence in ctx.sentences("dev8", group):
            for i, target in enumerate(sentence):
                if not i or not re.fullmatch("[A-ZÄÖÜ][a-zäöüß]{7,23}", target):
                    continue
                history = ctx.bench.context_of(" ".join(sentence[:i]))
                for kind, typed in (("clean", target), ("umlaut", target.translate(FOLD))):
                    if counts[kind] >= 1500 or kind == "umlaut" and (typed == target or group != "de"):
                        continue
                    taps = [geo.centre.get(c, c) for c in typed.lower()]
                    rows.append(dict(group=group, kind=kind, lang="de", typed=typed, target=target,
                                     history=history, taps=taps))
                    counts[kind] += 1
            if counts["clean"] >= 1500 and (group != "de" or counts["umlaut"] >= 1500):
                break
    return rows


def proposal(typed, words, nouns, folded, both_parts=False, noun_pair=False):
    if not re.fullmatch("[A-Z][a-zß]{7,23}", typed):
        return None
    p = typed.lower()
    if p in words or p.translate(FOLD) != p:
        return None
    options = set()
    noun_options = set()
    for cut in range(4, len(p)-3):
        left, right = p[:cut], p[cut:]
        if left in words and right in words:
            return None
        if both_parts:
            left_forms = set(folded.get(left, ()))
            if left in words:
                left_forms.add(left)
            right_forms = {w for w in folded.get(right, ()) if w in nouns}
            if right in nouns:
                right_forms.add(right)
            options.update(a+b for a in left_forms for b in right_forms)
            if noun_pair:
                noun_options.update(a+b for a in left_forms if a in nouns for b in right_forms)
            continue
        if left in words:
            options.update(left + w for w in folded.get(right, ()) if w in nouns)
        if right in nouns:
            options.update(w + right for w in folded.get(left, ()))
    if len(options) == 1 and (not noun_pair or options == noun_options):
        return options.pop().capitalize()
    return None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--noun-pair", action="store_true")
    parser.add_argument("--both-parts", action="store_true")
    parser.add_argument("--freeze", action="store_true")
    parser.add_argument("--sha256")
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    rows = panel()
    digest = sha256(json.dumps(rows, ensure_ascii=False, separators=(",", ":")).encode()).hexdigest()
    if args.freeze:
        print(digest, len(rows))
        return
    if args.sha256 != digest or not args.out:
        parser.error("supply the frozen hash and output path")
    words, nouns = lexicon()
    folded = defaultdict(list)
    for word in words:
        plain = word.translate(FOLD)
        if word != plain:
            folded[plain].append(word)
    outputs = space.replay(rows, BASE, space.TAPS, neural=True)
    by = defaultdict(Counter)
    for row, (base, _) in zip(rows, outputs, strict=True):
        c = by[row["group"]+"/"+row["kind"]]
        c["n"] += 1
        candidate = base
        if base == "-":
            candidate = proposal(row["typed"], words, nouns, folded, args.both_parts or args.noun_pair, args.noun_pair) or "-"
        for label, offered in (("baseline", base), ("candidate", candidate)):
            text = row["typed"] if offered == "-" else offered
            c[label+"_exact"] += text == row["target"]
            c[label+"_wrong_change"] += text not in (row["target"], row["typed"])
    args.out.write_text(json.dumps(dict(commit=BASE, sha256=digest, counts=by), indent=2)+"\n")


if __name__ == "__main__":
    main()
