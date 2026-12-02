"""Fit a small switch-domain count adapter and compare against the frozen deployed scores."""
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import Path
import sys
import tarfile
import numpy as np
import onnxruntime as rt

sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"engine2"))
from corpus import LAB, CACHE, WORD
from evaluate import Pack, top

DIGEST="9f94b4d948b2a3ecc538cc4cd02ddff382f444fc0c023b2a36da12de8b42c97d"

def train(archive,pack):
    if hashlib.sha256(archive.read_bytes()).hexdigest()!=DIGEST:raise ValueError("Transcript file changed")
    counts=Counter()
    articles=defaultdict(set)
    segments=0
    with tarfile.open(archive) as tar:
        for line in tar.extractfile("code-switching/de-en/text"):
            uid,sentence=line.decode("utf-8").strip().split(" ",1)
            article=uid.split("_")[1]
            words=[pack.ids.get(w,-1) for w in WORD.findall(sentence.lower())]
            segments+=1
            for i,target in enumerate(words):
                if target<0:continue
                for size in (1,2):
                    if i<size:continue
                    history=tuple(words[i-size:i])
                    if min(history)<0:continue
                    key=history,target
                    counts[key]+=1;articles[key].add(article)
    buckets=defaultdict(list)
    for (history,target),count in counts.items():
        if len(articles[history,target])>=2:buckets[history].append((target,count))
    model={}
    for history,items in buckets.items():
        total=12+sum(n for _,n in items)
        best=sorted(items,key=lambda pair:(-pair[1],pair[0]))[:24]
        model[history]=(np.array([i for i,n in best]),np.array([n/total for i,n in best]))
    return model,segments

def evaluate(cases,pack,model,blends):
    options=rt.SessionOptions();options.intra_op_num_threads=2
    runtime=rt.InferenceSession(str(LAB/"winner-int8.onnx"),options,providers=["CPUExecutionProvider"])
    result=defaultdict(lambda:{str(k):[0]*6 for k in blends})
    for group,history,word in cases:
        word=word.lower();tokens,base,seq=pack.context(history)
        logits=runtime.run(None,{"history":seq})[0][0,2:];probs=np.exp(logits-logits.max());base[pack.surface]+=1.2*probs/probs.sum()
        delta=np.zeros_like(base)
        for size in (1,2):
            context=tuple(pack.ids.get(w,-1) for w in tokens[-size:])
            if len(context)==size and context in model:
                indices,weights=model[context];delta[indices]+=size*weights
        for k in blends:
            scores=base+k*delta
            for n in range(3):
                if len(word)<=n or (not n and not tokens):continue
                row=result[group][str(k)];row[2*n]+=1
                row[2*n+1]+=int(pack.ids.get(word,-1) in top(pack,scores,word[:n],group in ("de","de-en","chat-de"),True))
    return result

if __name__=="__main__":
    pack=Pack(LAB/"wide.pack",False)
    model,segments=train(CACHE/"switch-sources/cs.tar.gz",pack)
    if sys.argv[1] in ("dev","test"):
        rows=json.loads((LAB/"panels.json").read_text(encoding="utf-8"))[sys.argv[1]]
        cases=[(r["group"],r["context"],r["word"]) for r in rows]
    else:
        cases=[line.split("\t")[:3] for line in Path(sys.argv[1]).read_text(encoding="utf-8").splitlines()]
    blends=[0,.006,.02,.08] if sys.argv[1]=="dev" else [0,float(sys.argv[2])]
    print(json.dumps({"segments":segments,"histories":len(model),"edges":sum(len(r[0]) for r in model.values()),
                      "columns":"boundary_cases,hits,prefix1_cases,hits,prefix2_cases,hits",
                      "results":evaluate(cases,pack,model,blends)},indent=2))
