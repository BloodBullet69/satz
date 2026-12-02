"""Test a second lexical history built by translating the last one or two tokens.
The executable uses only prior context. Group labels stratify evaluation.
"""
import json

import numpy as np
import onnxruntime as rt

from projection import LAB, Pack, aligned, top


def measure():
    pack = Pack(LAB / "wide.pack", False)
    aligned_pairs, mappings = aligned(pack)
    options = rt.SessionOptions()
    options.intra_op_num_threads = 2
    session = rt.InferenceSession(str(LAB / "winner-int8.onnx"), options, providers=["CPUExecutionProvider"])
    out = {}
    mapped = {}
    cases = json.loads((LAB / "panels.json").read_text(encoding="utf-8"))["dev"]
    for case in cases:
        group = case["group"]
        target = case["word"].lower()
        history, original, sequence = pack.context(case["context"])
        logits = session.run(None, {"history": sequence})[0][0, 2:]
        probabilities = np.exp(logits - logits.max())
        original[pack.surface] += 1.2 * probabilities / probabilities.sum()
        ids = [mappings.get(pack.ids.get(word, -1)) for word in history[-2:]]
        secondary = None
        if ids and ids[-1] is not None:
            prefix = [ids[-1]]
            if len(ids) == 2 and ids[0] is not None:
                prefix.insert(0, ids[0])
            # Extract the sparse successor evidence alone, avoiding a second frequency prior.
            secondary = np.zeros_like(original)
            factor = 1.0
            keys = [prefix[-1]] if len(prefix) == 1 else [((prefix[0]+1)<<32)|prefix[1], prefix[1]]
            for key in keys:
                if key in pack.rows:
                    decay, begin, end = pack.rows[key]
                    secondary[pack.edge[begin:end]] += factor * pack.mass[begin:end]
                    factor *= decay
            mapped[group] = mapped.get(group, 0) + 1
        for weight in (0, .1, .4):
            scores = original if secondary is None else original + weight * secondary
            row = out.setdefault(str(weight), {}).setdefault(group, [0]*6)
            for letters in range(3):
                if len(target) <= letters or not (history or letters):
                    continue
                row[2*letters] += 1
                row[2*letters+1] += int(pack.ids.get(target, -1) in top(pack, scores, target[:letters], group in ("de","de-en","chat-de"), True))
    return {"aligned_sentences": aligned_pairs, "mapped_words": len(mappings), "mapped_contexts": mapped,
            "columns": "cases0,hits0,cases1,hits1,cases2,hits2", "development": out}


if __name__ == "__main__":
    print(json.dumps(measure(), indent=2))
