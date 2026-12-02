"""Paired, host-side trial of a bounded language prior. Keeps every bilingual candidate eligible."""
import json
import re
import struct
import sys
from pathlib import Path
import numpy as np
import onnxruntime as rt
from wordfreq import word_frequency
app=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(app.parent/"src"))
from data import mono, mixed, WORD, cases

def load_pack():
    with (app/"assets/lex.pack").open("rb") as f:
        def array(n,kind):return np.frombuffer(f.read(n*4),dtype=kind).astype(kind[-2:])
        integer=lambda:struct.unpack(">i",f.read(4))[0]
        n=integer();words=[]
        for _ in range(n):
            size,_=struct.unpack(">H?",f.read(3));words.append(f.read(size).decode())
        base,prior=array(n,">f4"),array(n,">f4")
        surface=array(integer(),">i4");vocab=np.ones(n,dtype=np.int64);vocab[surface]=np.arange(2,2+len(surface))
        count,_=struct.unpack(">ii",f.read(8));rows={}
        for _ in range(count):
            key,decay,num=struct.unpack(">qfi",f.read(16))
            rows[key]=(decay,array(num,">i4"),array(num,">f4"))
    return words,base,prior,surface,vocab,rows

def main():
    words,base,prior,surface,vocab,rows=load_pack()
    ids={w:i for i,w in enumerate(words)}
    bias=[]
    for word in words:
        de,en=(word_frequency(word,l) for l in ("de","en"))
        bias.append(round(127*(de-en)/(de+en+1e-8)))
    bias=np.asarray(bias,dtype=np.int8);scale=bias.astype(np.float32)/127
    opts=rt.SessionOptions();opts.intra_op_num_threads=2
    session=rt.InferenceSession(str(app/"assets/context.onnx"),opts,providers=["CPUExecutionProvider"])
    out={}
    for name,samples in [("fresh",mono("de",650,810)+mono("en",650,810)+mixed(300,400)),("main",cases())]:
        groups=out[name]={}
        for c in samples:
            stats=groups.setdefault(c.group,dict(N=0,P=0,base_next=0,prior_next=0,base_prefix=0,prior_prefix=0))
            w=c.word.lower();h=WORD.findall(re.split(r"[.!?\n]",c.context.lower())[-1])[-6:]
            tokens=[ids.get(t,-1) for t in h];a,b=([-1,-1]+tokens)[-2:]
            vec=base
            for key in (b,((a+1)<<32)|b if min(a,b)>=0 else -1):
                if key in rows:
                    d,idx,m=rows[key];vec=vec*d;vec[idx]+=m
            vec=.82*vec+.18*prior
            seq=np.array([([0]*6+[vocab[t] if t>=0 else 1 for t in tokens])[-6:]],dtype=np.int64)
            logits=session.run(None,{"history":seq})[0][0,2:];probs=np.exp(logits-logits.max());vec[surface]+=probs/(3*probs.sum())
            context=np.mean([scale[i] if i>=0 else 0 for i in tokens[-4:]]) if tokens else 0
            biased=vec*(1+.35*context*scale)
            stats["N"]+=1
            if len(w)>2:stats["P"]+=1
            from bisect import bisect_left
            lo,hi=bisect_left(words,w[:2]),bisect_left(words,w[:2]+chr(0x10ffff))
            for variant,score in (("base",vec),("prior",biased)):
                if h and ids.get(w,-1) in np.argpartition(score,-3)[-3:]:stats[variant+"_next"]+=1
                if len(w)>2 and hi>lo and ids.get(w,-1) in lo+np.argsort(-score[lo:hi],kind="stable")[:3]:stats[variant+"_prefix"]+=1
    print(json.dumps(out,indent=2))
if __name__=="__main__":main()

