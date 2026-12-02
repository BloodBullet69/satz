"""Identify cross-language continuations observed in the existing licensed training mix."""
from collections import Counter
import gzip
import json
from pathlib import Path
import struct
import sys
import numpy as np
import onnxruntime as rt
from wordfreq import word_frequency
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"engine2"))
from corpus import LAB, CACHE
from evaluate import Pack, top

def train(pack):
    tag=np.zeros(len(pack.words),np.int8)
    for i,w in enumerate(pack.words):
        de,en=(word_frequency(w,lang) for lang in ("de","en"))
        tag[i]=1 if de>6*en and de>1e-8 else -1 if en>6*de and en>1e-8 else 0
    votes=dict(zip(pack.words,tag.tolist()))
    counts={1:Counter(),-1:Counter()}
    with gzip.open(LAB/"train.txt.gz","rt",encoding="utf-8") as f:
        for line in f:
            words=line.lower().split(); markers=[votes.get(w,0) for w in words]
            for i in range(2,len(words)):
                l=markers[i]
                if l and sum(markers[max(0,i-5):i])*l<=-2:
                    counts[-l][words[i]]+=1
    priors={}
    for lang,ct in counts.items():
        vec=np.zeros(len(tag),np.float32)
        for word,count in ct.items():
            if count>=3:vec[pack.ids[word]]=count**.65
        priors[lang]=vec/vec.sum()
    return votes,priors

def main():
    pack=Pack(LAB/"wide.pack",False)
    votes,priors=train(pack)
    opt=rt.SessionOptions();opt.intra_op_num_threads=2
    sess=rt.InferenceSession(str(LAB/"winner-int8.onnx"),opt,providers=["CPUExecutionProvider"])
    out={}
    for c in json.loads((LAB/"panels.json").read_text(encoding="utf-8"))["dev"]:
        g,w=c["group"],c["word"].lower()
        h,base,seq=pack.context(c["context"])
        logits=sess.run(None,{"history":seq})[0][0,2:];probs=np.exp(logits-logits.max());base[pack.surface]+=1.2*probs/probs.sum()
        v=sum(votes.get(t,0) for t in h[-5:]); delta=priors[1 if v>0 else -1] if abs(v)>=2 else 0
        for beta in (0,.02,.08,.2):
            row=out.setdefault(str(beta),{}).setdefault(g,[0]*6)
            score=base+beta*delta
            for n in range(3):
                if len(w)<=n or not (n or h):continue
                row[2*n]+=1;row[2*n+1]+=int(pack.ids.get(w,-1) in top(pack,score,w[:n],g in ("de","chat-de","de-en"),True))
    print(json.dumps({"eligible_types":{k:int(np.count_nonzero(v)) for k,v in priors.items()},"dev":out},indent=2))
    with (CACHE/"everyday/borrow.pack").open("wb") as file:
        file.write(bytes(v+1 for v in votes.values()))
        for direction in (1,-1):
            pairs=np.flatnonzero(priors[direction]);file.write(struct.pack(">i",len(pairs)))
            for i in pairs:file.write(struct.pack(">if",int(i),priors[direction][i]))
if __name__=="__main__":main()

