"""Compares two keyboards on the same recorded swipes (raw records of the emulator harness SwipeRunner).

A word counts as written when the text the keyboard added to the context is the meant word (case and the
punctuation around it ignored). Reported per language and layout: how often each keyboard wrote it, the paired
counts (both, only one, neither) and an exact two-sided sign test on the discordant pairs; "top3" also counts the
meant word among the labels of the keyboard's strip after the swipe. Only counts are written.

Usage: python gb_analyze.py <set.jsonl> <name A> <raw A.jsonl[,more]> <name B> <raw B.jsonl[,more]> <out.json>
"""
import collections
import hashlib
import json
import math
import re
import sys
import unicodedata
from pathlib import Path


def target(word):
    w = unicodedata.normalize("NFC", word).lower().replace("’", "'")
    return re.sub(r"^[\W_]+|[\W_]+$", "", w)


def records(paths):
    out, heads = {}, []
    for p in paths.split(","):
        for line in Path(p).read_text(encoding="utf-8").splitlines():
            if not line.strip():
                continue
            r = json.loads(line)
            if "id" in r:
                out[r["id"]] = r
            else:
                heads.append({k: r[k] for k in ("ime", "sdk") if k in r})
    return out, heads


def sign_test(a, b):
    """Two-sided exact probability of a split at least this uneven among a + b discordant pairs."""
    n, k = a + b, min(a, b)
    return 1.0 if n == 0 else min(1.0, 2 * sum(math.comb(n, i) for i in range(k + 1)) / 2 ** n)


def main():
    items_path, name_a, raw_a, name_b, raw_b, out = sys.argv[1:7]
    data = Path(items_path).read_bytes()
    items = [json.loads(line) for line in data.decode("utf-8").splitlines() if line.strip()]
    (a, head_a), (b, head_b) = records(raw_a), records(raw_b)
    groups = collections.defaultdict(lambda: collections.Counter())
    for item in items:
        ra, rb = a.get(item["id"]), b.get(item["id"])
        names = ["all", f"lang {item['language']} layout {item['layout']}", "first word" if item["word_idx"] == 0 else "with words before"]
        if ra is None or rb is None or "error" in ra or "error" in rb:
            for g in names:
                groups[g]["not_run"] += 1
            continue
        def wrote(r):
            text = r.get("text", "")
            added = text[len(item["context"]):] if text.startswith(item["context"]) else text
            return target(added.strip()) == item["word"]
        def shown(r):
            return wrote(r) or any(target(re.sub(r"^Suggest ", "", s)) == item["word"] for s in r.get("strip", []))  # Satz labels its strip "Suggest <word>"
        wa, wb = wrote(ra), wrote(rb)
        for g in names:
            c = groups[g]
            c["n"] += 1; c[name_a] += wa; c[name_b] += wb
            c["both"] += wa and wb; c["only_" + name_a] += wa and not wb; c["only_" + name_b] += wb and not wa; c["neither"] += not wa and not wb
            c[name_a + "_top3"] += shown(ra); c[name_b + "_top3"] += shown(rb)
            c[name_a + "_nothing"] += ra.get("text", "") == item["context"]
            c[name_b + "_nothing"] += rb.get("text", "") == item["context"]
    result = {}
    for g, c in sorted(groups.items()):
        n = c["n"]
        row = dict(c)
        if n:
            row[name_a + "_share"] = round(c[name_a] / n, 4); row[name_b + "_share"] = round(c[name_b] / n, 4)
            row["sign_test_p"] = round(sign_test(c["only_" + name_a], c["only_" + name_b]), 5)
        result[g] = row
    summary = dict(set_sha256=hashlib.sha256(data).hexdigest(), items=len(items), keyboards={name_a: head_a[:1], name_b: head_b[:1]}, groups=result)
    Path(out).write_text(json.dumps(summary, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(json.dumps(summary, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
