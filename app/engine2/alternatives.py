"""Attested alternative next words across distinct held-out conversation trees."""
from collections import Counter, defaultdict
import gzip
import json
import numpy as np
import onnxruntime as rt
from corpus import LAB, digest, segments
from evaluate import Pack


def cases():
    bank = defaultdict(dict)
    with gzip.open(LAB/"oasst.gz", "rt", encoding="utf-8") as source:
        for line in source:
            message = json.loads(line)
            tree, lang = message["message_tree_id"], message["lang"]
            if int(digest(tree)[:8], 16) % 12 or lang not in ("de", "en"):
                continue
            if message["deleted"] or message["synthetic"] or not message.get("review_result") or message["role"] != "prompter":
                continue
            labels = message.get("labels") or {}
            flags = dict(zip(labels.get("name", []), labels.get("value", [])))
            if any(flags.get(k, 0) > .1 for k in ("pii","spam","hate_speech","sexual_content")):
                continue
            for sentence in segments(message["text"]):
                words = sentence.lower().split()
                for i in range(3, len(words)):
                    key = (lang, " ".join(words[i-3:i]))
                    bank[key].setdefault(tree, words[i])
    by = defaultdict(list)
    for (lang, context), examples in bank.items():
        answers = set(examples.values())
        if len(answers) < 2:
            continue
        tree = min(examples, key=lambda x: digest(context + x))
        by[lang].append((context, examples[tree], answers))
    return {lang:sorted(rows, key=lambda row: digest(row[0]))[:200] for lang, rows in by.items()}


def main():
    by = cases()
    options = rt.SessionOptions()
    options.intra_op_num_threads = 2
    report = {}
    for version, old in [("0.1.0",True), ("0.2.0",False)]:
        pack = Pack(LAB/("old-lex.pack" if old else "wide.pack"),old)
        session = rt.InferenceSession(str(LAB/("old-context.onnx" if old else "winner-int8.onnx")),options,providers=["CPUExecutionProvider"])
        report[version] = {}
        for lang, rows in sorted(by.items()):
            counts = Counter()
            for context, reference, answers in rows:
                _, scores, seq = pack.context(context)
                logits = session.run(None,{"history":seq})[0][0,2:]
                p = np.exp(logits-logits.max())
                scores[pack.surface] += (1/3 if old else 1.2) * p / p.sum()
                suggestions = {pack.words[i] for i in np.argpartition(scores,-3)[-3:]}
                counts["contexts"] += 1
                counts["reference_hit"] += int(reference in suggestions)
                counts["any_attested_hit"] += int(bool(suggestions & answers))
                counts["reference_miss_with_another_attested_word"] += int(reference not in suggestions and bool(suggestions & answers))
            report[version][lang] = dict(counts)
        del pack
    (LAB/"alternatives.json").write_text(json.dumps(report,indent=2))
    print(report)


if __name__ == "__main__":
    main()
