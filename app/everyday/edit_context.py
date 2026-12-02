"""Paired right-context ordering on simulated edits of public UD German GSD and English EWT."""
from bisect import bisect_left
from collections import Counter
import hashlib
import json
from pathlib import Path
import sys
import tarfile

import numpy as np
import onnxruntime as rt

APP = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(APP / "engine2"))
from evaluate import Pack, top


def cases(path, limit):
    examples = {}
    sentence = []
    for line in path.read_text(encoding="utf-8").splitlines() + [""]:
        if line:
            fields = line.split("\t")
            if fields[0].isdigit():
                sentence.append(fields[1].lower())
            continue
        for i in range(1, len(sentence)-1):
            word = sentence[i]
            if not (word.isalpha() and 4 <= len(word) <= 16 and sentence[i+1].isalpha()):
                continue
            tag = hashlib.sha256((" ".join(sentence)+str(i)).encode()).digest()
            keep = max(2, len(word)-1-tag[0]%3)
            examples[tag] = (tag, " ".join(sentence[max(0,i-12):i]), word[:keep], word, sentence[i+1])
        sentence = []
    return sorted(examples.values())[:limit]


def switch_cases(archive):
    from conversation_switches import marker
    from switch_transcripts import DIGEST
    if hashlib.sha256(archive.read_bytes()).hexdigest() != DIGEST:
        raise ValueError("Unexpected public transcript archive")
    groups = {"de-en": {}, "en-de": {}}
    with tarfile.open(archive) as source:
        for line in source.extractfile("code-switching/de-en/text"):
            recording, text = line.decode().strip().split(" ", 1)
            article = recording.split("_")[1]
            words = text.lower().split()
            for i in range(2, len(words)-1):
                word = words[i]
                if not word.isalpha() or not 4 <= len(word) <= 16 or not words[i+1].isalpha():
                    continue
                before, after = marker(words[i-1]), marker(word)
                direction = f"{before}-{after}"
                if direction not in groups or before not in [marker(w) for w in words[max(0,i-5):i-1]]:
                    continue
                tag = hashlib.sha256((text+str(i)).encode()).digest()
                keep = max(2, len(word)-1-tag[0]%3)
                case = (tag, " ".join(words[max(0,i-12):i]), word[:keep], word, words[i+1])
                previous = groups[direction].get(article)
                if previous is None or tag < previous[0]:
                    groups[direction][article] = case
    return {group: sorted(set(articles.values()))[:500] for group, articles in groups.items()}


def evaluate(pack, session, examples, german):
    totals = Counter()
    for _, history, typed, intended, right in examples:
        _, scores, sequence = pack.context(history)
        logits = session.run(None, {"history": sequence})[0][0, 2:]
        probs = np.exp(logits-logits.max())
        scores[pack.surface] += 1.2*probs/probs.sum()
        candidates = [i for i in top(pack, scores, typed, german, True) if pack.words[i] != typed]
        old = candidates[0] if candidates else -1
        follower = pack.ids.get(right)
        def rank(item):
            order, candidate = item
            lift = 0.
            if follower is not None and candidate in pack.rows:
                _, first, last = pack.rows[candidate]
                index = bisect_left(pack.edge, follower, first, last)
                if index < last and pack.edge[index] == follower:
                    lift = pack.mass[index] / max(1e-8, pack.prior[follower])
            return (1., .50, .30)[order] * min(4., (1+.35*lift)**.5)
        new = max(enumerate(candidates), key=rank)[1] if candidates else -1
        target = pack.ids.get(intended, -2)
        totals.update(tests=1, baseline=old==target, reordered=new==target, available=target in candidates,
                      rescued=old!=target and new==target, spoiled=old==target and new!=target)
    return totals


if __name__ == "__main__":
    cache, out = map(Path, sys.argv[1:])
    opts = rt.SessionOptions()
    opts.intra_op_num_threads = 1
    session = rt.InferenceSession(str(APP/"assets/context.onnx"), opts, providers=["CPUExecutionProvider"])
    pack = Pack(APP/"assets/lex.pack", False)
    results = {}
    for partition in ("dev", "test"):
        root = cache/"046" if partition == "dev" else cache
        for lang in ("de", "en"):
            panel = cases(root/f"{lang}-{partition}.conllu", 500)
            results[f"{lang}-{partition}"] = evaluate(pack, session, panel, lang=="de")
    for direction, panel in switch_cases(cache/"switch-sources/cs.tar.gz").items():
        results[direction] = evaluate(pack, session, panel, True)
    out.write_text(json.dumps(results, indent=2)+"\n", encoding="utf-8")
    print(results)
