#!/usr/bin/env python3
"""Paired replay: punctuation typed after a space by hand (finding of 04.12.2026, "gut .Auf").

Types short snippets of public text key by key into the real keyboard service (Robolectric, ReplaySpacePunctuation in
app/qa/render) for two checkouts, the baseline and the change, and compares what the field holds with what was typed.
Case is ignored (both keep the automatic capital at a sentence start). No snippet text is written anywhere: the result
holds counts and the SHA-256 of the frozen snippet set only.

Snippets:
  * "hit": every place where a letter, one space and one of . , ! ? ... follows (sampled), with up to ~30 characters
    before and the token after.
  * "control": random lines without such a place, to show that nothing else changes.
Sources: One Million Posts (German forum posts, CC BY-NC-SA, counted only, never stored in the repo; only dev9p writers of
personal_bench.py, the tune or the check half), UD English-EWT and UD German-GSD train (raw sentence text, dev data, tune part only).
Evidence level R.

  python app/everyday/space_punct_replay.py --work /home/user/work --baseline <checkout of main> --change <checkout> \
      --out app/everyday/results/space-punctuation/replay.json
"""
import argparse, hashlib, json, os, random, re, sqlite3, subprocess, sys, tempfile, pathlib

GLUES = ".,!?…"
HIT = re.compile(r"[^\W\d_] ([.,!?…]+)")


def ud_texts(path):
    """Raw sentence text. UD German-GSD writes letters outside Latin-1 as "?" ("griechisch ????"): such lines are left out."""
    with open(path, encoding="utf-8") as f:
        for line in f:
            if line.startswith("# text = ") and "??" not in line:
                yield line[9:].rstrip("\n")


SALT = "satz-personal-9p|"   # the writer split of personal_bench.py: only dev9p writers, never test9p


def omp_texts(db, part):
    con = sqlite3.connect(db)
    staff = {r[0] for r in con.execute("select ID_User from Newspaper_Staff")}
    keep = set()
    for (user,) in con.execute("select distinct ID_User from Posts"):
        d = hashlib.sha256(f"{SALT}{user}".encode()).digest()
        if user not in staff and d[0] % 2 == 0 and ("tune" if d[1] % 2 == 0 else "check") == part:
            keep.add(user)
    for (user, body) in con.execute("select ID_User, Body from Posts where Body is not null and Status='online' order by ID_Post"):
        if user not in keep:
            continue
        for line in body.replace("\r", "\n").split("\n"):
            yield line


def snippet(line, at, end):
    start = max(0, at - 30)
    if start > 0:
        sp = line.find(" ", start)
        start = sp + 1 if 0 <= sp < at else start
    stop = end
    while stop < len(line) and not line[stop].isspace() and stop - end < 16:
        stop += 1
    if stop < len(line) and line[stop] == " ":
        stop = min(len(line), stop + 1)
        while stop < len(line) and not line[stop].isspace() and stop - end < 24:
            stop += 1
    return line[start:stop].strip("\t")


def build(sources, per_source, controls, seed):
    rng = random.Random(seed)
    hits, ctrl = [], []
    for name, texts in sources:
        found, plain = [], []
        for line in texts:
            line = line.strip()
            if not line or len(line) > 2000:
                continue
            ms = list(HIT.finditer(line))
            if ms:
                m = ms[0]
                s = snippet(line, m.start(), m.end())
                if s and HIT.search(s):
                    found.append(s)
            elif 12 <= len(line) <= 120:
                plain.append(line)
        rng.shuffle(found); rng.shuffle(plain)
        hits += [(name, "hit", s) for s in found[:per_source]]
        ctrl += [(name, "control", s) for s in plain[:controls]]
        print(f"{name}: {len(found)} places, {len(plain)} plain lines", file=sys.stderr)
    return hits + ctrl


RUNNER = "app/qa/render/src/ink/satz/ReplaySpacePunctuation.java"


def replay(checkout, lines, cache, runner):
    """The runner is staged into a checkout that lacks it (the baseline) and taken out again; its app sources stay as they are."""
    staged = pathlib.Path(checkout) / RUNNER
    added = not staged.exists()
    if added:
        staged.write_bytes(runner.read_bytes())
    try:
        return run_replay(checkout, lines, cache)
    finally:
        if added:
            staged.unlink()


def run_replay(checkout, lines, cache):
    with tempfile.TemporaryDirectory() as tmp:
        src, dst = pathlib.Path(tmp) / "in.txt", pathlib.Path(tmp) / "out.txt"
        src.write_text("\n".join(lines) + "\n", encoding="utf-8")
        env = dict(os.environ, SATZ_RENDER_CLASS="ink.satz.ReplaySpacePunctuation", SATZ_RENDER_CACHE=str(cache), LC_ALL="C.UTF-8")
        log = subprocess.run([str(pathlib.Path(checkout) / "app/qa/render/render.sh"), "x", "x", tmp, f"-Dreplay.in={src}", f"-Dreplay.out={dst}"],
                             capture_output=True, text=True, env=env)
        if not dst.exists():
            sys.exit("replay failed in " + str(checkout) + "\n" + log.stdout[-3000:] + log.stderr[-3000:])
        out = dst.read_text(encoding="utf-8").split("\n")[:len(lines)]
        return out


def kind(typed):
    """What follows the first place: decides whether the swap helps or harms."""
    m = HIT.search(typed)
    marks = m.group(1)
    after = typed[m.end():m.end() + 1]
    if after == "" or after.isspace():
        return "sentence_end" if marks[0] in ".!?…" else "comma"
    if after.isupper():
        return "stuck_capital"           # "gut .Auf": the next word stuck to the period
    if marks in ("...", "…") or len(marks) > 1:
        return "ellipsis_then_word"
    if after.isdigit():
        return "digit_after"             # ".5", ",5" after a word
    if after.isalpha():
        return "token_after_period" if marks == "." else "word_after_comma"   # ".de", ".txt" vs. "a ,b"
    return "other"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--work", required=True)
    ap.add_argument("--baseline", required=True)
    ap.add_argument("--change", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--part", choices=("tune", "check"), default="tune",
                    help="One Million Posts writers: dev9p tune half (rules developed here) or check half (rules frozen)")
    ap.add_argument("--per-source", type=int, default=1000)
    ap.add_argument("--controls", type=int, default=300)
    ap.add_argument("--debug", action="store_true", help="print unexpected changes to the terminal (never to the result)")
    ap.add_argument("--seed", type=int, default=20261204)
    a = ap.parse_args()
    work = pathlib.Path(a.work)
    sources = [("omp_de", omp_texts(work / "omp/million_post_corpus/corpus.sqlite3", a.part))]
    if a.part == "tune":
        # UD train has too few places to split; it is development data only and never part of the check.
        sources += [("ud_en_ewt", ud_texts(work / "ud/en_ewt-ud-train.conllu")),
                    ("ud_de_gsd", ud_texts(work / "ud/de_gsd-ud-train.conllu"))]
    items = build(sources, a.per_source, a.controls, a.seed)
    lines = [s for _, _, s in items]
    digest = hashlib.sha256("\n".join(lines).encode()).hexdigest()
    cache = pathlib.Path(os.environ.get("SATZ_RENDER_CACHE", pathlib.Path.home() / ".cache/satz-render"))
    runner = pathlib.Path(a.change) / RUNNER
    base = replay(a.baseline, lines, cache, runner)
    new = replay(a.change, lines, cache, runner)
    def head(p):
        return subprocess.run(["git", "-C", p, "rev-parse", "--short", "HEAD"], capture_output=True, text=True).stdout.strip()
    res = {"part": a.part, "snippets_sha256": digest, "seed": a.seed, "baseline": head(a.baseline), "change": head(a.change),
           "note": "counts only; case ignored; Robolectric, no spelling model (no automatic word corrections in either run)",
           "sources": {}}
    for (src, group, typed), b, n in zip(items, base, new):
        r = res["sources"].setdefault(src, {"hit": {"n": 0, "baseline_changed": 0, "change_changed": 0, "by_kind": {}},
                                            "control": {"n": 0, "baseline_changed": 0, "change_changed": 0}})[group]
        r["n"] += 1
        bc, nc = b.casefold() != typed.casefold(), n.casefold() != typed.casefold()
        r["baseline_changed"] += bc
        r["change_changed"] += nc
        if group == "hit":
            k = r["by_kind"].setdefault(kind(typed), {"n": 0, "unchanged": 0, "swapped": 0, "glued": 0, "other_change": 0})
            k["n"] += 1
            m = HIT.search(typed)
            follow = typed[m.end():m.end() + 1]
            swapped = typed[:m.start() + 1] + m.group(1) + ("" if follow == " " else " ") + typed[m.end():]
            glued = typed[:m.start() + 1] + m.group(1) + typed[m.end():]
            got = n.casefold().rstrip()
            if not nc:
                k["unchanged"] += 1
            elif got == swapped.casefold().rstrip():
                k["swapped"] += 1
            elif got == glued.casefold().rstrip():
                k["glued"] += 1
            else:
                k["other_change"] += 1
                if a.debug:
                    print(f"[{src}] {typed!r} -> {n!r}", file=sys.stderr)
    pathlib.Path(a.out).parent.mkdir(parents=True, exist_ok=True)
    pathlib.Path(a.out).write_text(json.dumps(res, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps(res, indent=1, ensure_ascii=False))


if __name__ == "__main__":
    main()
