"""Chronological public-writer replay. Only aggregate results belong in Git."""
import collections
import datetime
import gzip
import json
from pathlib import Path
import re
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "engine2"))
from corpus import LAB, digest, segments


def freeze(path):
    authors = collections.defaultdict(list)
    with gzip.open(LAB/"oasst.gz", "rt", encoding="utf-8") as source:
        for line in source:
            m = json.loads(line)
            if m["lang"] not in ("de", "en") or m["deleted"] or m["synthetic"] or not m.get("review_result"):
                continue
            labels = m.get("labels") or {}
            flags = dict(zip(labels.get("name", []), labels.get("value", [])))
            if any(flags.get(k, 0) > .1 for k in ("pii", "spam", "hate_speech", "sexual_content")):
                continue
            if re.search(r"https?://|www\.|@|[<>{}=`]", m["text"]) or not m["user_id"] or not m["message_tree_id"]:
                continue
            sentences = list(segments(m["text"]))[:6]
            if not sentences:
                continue
            holdout = int(digest(m["message_tree_id"])[:8], 16) % 12 == 0
            day = datetime.date.fromisoformat(m["created_date"][:10]).toordinal()
            authors[m["lang"], m["user_id"]].append((day, m["message_id"], holdout, sentences))
    counts = collections.Counter()
    with path.open("w", encoding="utf-8", newline="") as out:
        for (lang, writer), messages in sorted(authors.items(), key=lambda item: digest(item[0][1])):
            if counts[lang] >= 12:
                continue
            days = sorted({m[0] for m in messages})
            if len(days) < 6:
                continue
            cutoff = days[len(days)*2//3]
            train, test = [], []
            seen_sentences = set()
            for day, mid, reserve, sentences in sorted(messages):
                for sentence in sentences:
                    if sentence.lower() in seen_sentences:
                        continue
                    seen_sentences.add(sentence.lower())
                    tokens = sentence.split()
                    for i, word in enumerate(tokens):
                        if len(word) > 40:
                            continue
                        prior = tokens[max(0,i-12):i]
                        if day < cutoff and not reserve:
                            train.append((day, " ".join(prior[-2:]).lower(), word))
                        if day >= cutoff and reserve and prior and 3 <= len(word) <= 24:
                            test.append((digest(mid+sentence+str(i)), day, " ".join(prior).lower(), word))
            train = train[-1400:]
            if len({r[0] for r in train}) < 3 or len(test) < 12:
                continue
            label = lang + str(counts[lang])
            counts[lang] += 1
            for day, history, word in train:
                print(label, "train", day, history, word, sep="\t", file=out)
            for _, day, history, word in sorted(test)[:80]:
                print(label, "test", day, history, word, sep="\t", file=out)
    if not all(counts[g] for g in ("de","en")):
        raise ValueError(f"Missing language in replay: {counts}")


if __name__ == "__main__":
    freeze(Path(sys.argv[1]))
