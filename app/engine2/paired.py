"""Paired changes with corpus-stratified case bootstrap intervals on the fixed test set."""
from collections import defaultdict
import json
import numpy as np
import onnxruntime as rt
from corpus import LAB
from evaluate import Pack,corrupt,top


def predictions(cases,old):
    pack=Pack(LAB/("old-lex.pack" if old else "wide.pack"),old)
    options=rt.SessionOptions()
    options.intra_op_num_threads=2
    session=rt.InferenceSession(str(LAB/("old-context.onnx" if old else "winner-int8.onnx")),options,providers=["CPUExecutionProvider"])
    out=defaultdict(dict)
    for i,c in enumerate(cases):
        w=c["word"].lower();g=c["group"];target=pack.ids.get(w,-1)
        h,sc,x=pack.context(c["context"])
        logits=session.run(None,{"history":x})[0][0,2:]
        p=np.exp(logits-logits.max());sc[pack.surface]+=(1/3 if old else 1.2)*p/p.sum()
        prefixes={"next":""}
        if len(w)>2:prefixes["p2"]=w[:2]
        if len(w)>=5:
            damaged=corrupt(w,c)
            if damaged!=w[:4]:prefixes["mistap"]=damaged
        for metric,prefix in prefixes.items():
            out[metric][i]=bool(h or prefix) and target in top(pack,sc,prefix,g in ("de","de-en","chat-de"),not old)
    return out


def main():
    cases=json.loads((LAB/"panels.json").read_text(encoding="utf-8"))["test"]
    baseline=predictions(cases,True);updated=predictions(cases,False)
    rng=np.random.default_rng(76304);results={}
    for metric in baseline:
        by=defaultdict(list)
        for i,correct in baseline[metric].items():
            by[cases[i]["group"]].append(int(updated[metric][i])-int(correct))
        groups=[np.asarray(rows) for rows in by.values()]
        full=np.concatenate(groups);draws=np.zeros(10000)
        for rows in groups:draws+=rng.choice(rows,(len(draws),len(rows)),replace=True).sum(1)
        results[metric]={"eligible":len(full),"gained":int((full==1).sum()),"lost":int((full==-1).sum()),
            "delta_percentage_points":float(100*full.mean()),"stratified_case_bootstrap_95_percentage_points":list(np.percentile(100*draws/len(full),[2.5,97.5]))}
    print(results)
    (LAB/"paired.json").write_text(json.dumps(results,indent=2))
if __name__=="__main__":main()
