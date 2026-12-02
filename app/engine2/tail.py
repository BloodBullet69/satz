"""Evaluate the same rare references for both packs, defined by the old neural vocabulary."""
import json
from collections import Counter
import numpy as np
import onnxruntime as rt
from corpus import LAB
from evaluate import Pack, top


def main():
    cases=json.loads((LAB/"panels.json").read_text(encoding="utf-8"))["test"]
    results={}
    for version,old in [("0.1.0",True),("0.2.0",False)]:
        pack=Pack(LAB/("old-lex.pack" if old else "wide.pack"),old)
        if old:
            known={pack.words[i] for i in pack.surface}
            cases=[c for c in cases if len(c["word"])>3 and c["word"].lower() not in known]
        session_options=rt.SessionOptions()
        session_options.intra_op_num_threads=2
        session=rt.InferenceSession(str(LAB/("old-context.onnx" if old else "winner-int8.onnx")),session_options,providers=["CPUExecutionProvider"])
        totals=Counter()
        for case in cases:
            word=case["word"].lower()
            _,scores,seq=pack.context(case["context"])
            logits=session.run(None,{"history":seq})[0][0,2:]
            p=np.exp(logits-logits.max())
            scores[pack.surface]+=(1/3 if old else 1.2)*p/p.sum()
            target=pack.ids.get(word,-1)
            totals["cases"]+=1
            totals["in_surface_dictionary"]+=int(target>=0)
            german=case["group"] in ("de","de-en","chat-de")
            for n in (2,3,4):
                if len(word)>n:
                    totals[f"p{n}_cases"]+=1
                    totals[f"p{n}_hits"]+=int(target in top(pack,scores,word[:n],german,not old))
        results[version]=dict(totals)
        del pack
    print(results)
    (LAB/"tail.json").write_text(json.dumps(results,indent=2))


if __name__=="__main__":
    main()
