"""Paired word-level selection. Only development results choose the network and blend."""
import argparse
from bisect import bisect_left
from collections import Counter,defaultdict
import hashlib
import json
import re
import struct
import zipfile
import numpy as np
import onnxruntime as rt
from corpus import APP, LAB, WORD, WINDOW

def suffix(w):
    s=0
    for ch in w[-3:]:s=(31*s+ord(ch))%2048
    return 16384+s

class Pack:
    def __init__(self,path,old):
        self.old=old
        with path.open("rb") as f:
            def u32():return struct.unpack(">i",f.read(4))[0]
            def array(n,t):return np.frombuffer(f.read(n*4),dtype=">"+t).astype(t)
            n=u32();self.words=[]
            for _ in range(n):
                size,cap=struct.unpack(">H?",f.read(3));self.words.append(f.read(size).decode())
            self.base=array(n,"f4");self.prior=array(n,"f4")
            assert np.isfinite(self.base).all()
            self.surface=array(u32(),"i4");self.vocab=np.ones(n,dtype=np.int64)
            self.vocab[self.surface]=np.arange(2,2+len(self.surface));self.ids={w:i for i,w in enumerate(self.words)}
            m,total=struct.unpack(">ii",f.read(8));self.rows={};self.edge=np.empty(total,dtype=np.int32);self.mass=np.empty(total,dtype=np.float32);i=0
            for _ in range(m):
                k,d,c=struct.unpack(">qfi",f.read(16));self.rows[k]=(d,i,i+c)
                self.edge[i:i+c]=array(c,"i4");self.mass[i:i+c]=array(c,"f4");i+=c
    def context(self,text):
        h=WORD.findall(re.split("[.!?\n]",text.lower())[-1])[-(6 if self.old else WINDOW):]
        ts=[self.ids.get(w,-1) for w in h];a,b,c=([-1]*3+ts)[-3:]
        keys=[c,((b+1)<<32)|c if min(b,c)>=0 else -1]
        if not self.old:keys.append((1<<60)|(a<<40)|(b<<20)|c if min(a,b,c)>=0 else -1)
        vec=self.base
        for k in keys:
            if k in self.rows:
                d,i,j=self.rows[k];vec=vec*d;vec[self.edge[i:j]]+=self.mass[i:j]
        ix=[(self.vocab[i] if i>=0 else 1) for i in ts]
        if not self.old:ix=[k if k>1 else suffix(w) for k,w in zip(ix,h)]
        width=6 if self.old else WINDOW
        return h,.82*vec+.18*self.prior,np.array([([0]*width+ix)[-width:]],dtype=np.int64)

def variants(p,de,wide,point=None):
    weights={p:1.};L=len(p)
    if not 3<=L<=28:return weights
    rows=("qwertzuiopü","asdfghjklöä","yxcvbnm") if de else ("qwertyuiop","asdfghjkl","zxcvbnm")
    def add(s,w):weights[s]=max(w,weights.get(s,0))
    for i,c in enumerate(p):
        for r,row in enumerate(rows):
            j=row.find(c)
            if j<0:continue
            for k in (j-1,j+1):
                if 0<=k<len(row):add(p[:i]+row[k]+p[i+1:],.065)
            if wide:
                for other in (r-1,r+1):
                    if 0<=other<3:
                        for k in range(j-1,j+2):
                            if 0<=k<len(rows[other]):add(p[:i]+rows[other][k]+p[i+1:],.055)
        if i+1<L and c!=p[i+1]:add(p[:i]+p[i+1]+c+p[i+2:],.075)
        if wide and L>=4:
            add(p[:i]+p[i+1:],.045 if i and c==p[i-1] else .015)
            if i>=1:
                for ch in "abcdefghijklmnopqrstuvwxyzäöüß":add(p[:i]+ch+p[i:],.014)
        if wide:
            for a,b in (("a","ä"),("o","ö"),("u","ü"),("ae","ä"),("oe","ö"),("ue","ü"),("ss","ß")):
                if p.startswith(a,i):add(p[:i]+b+p[i+len(a):],.42)
    return weights

def corrupt(w,case):
    p=w[:4];i=1+int(hashlib.sha256(case["context"].encode()).hexdigest()[:4],16)%2
    mode=int(hashlib.sha256((w+case["context"]).encode()).hexdigest()[:4],16)%4
    if mode==0:return p[:i]+p[i+1]+p[i]+p[i+2:]
    if mode==1:return p[:i]+p[i]+p[i:]
    if mode==2:return p[:i]+p[i+1:]
    rows=("qwertzuiop","asdfghjkl","yxcvbnm") if case["group"] in ("de","de-en","chat-de") else ("qwertyuiop","asdfghjkl","zxcvbnm")
    for r,row in enumerate(rows):
        if p[i] in row:
            other=rows[(r+1)%3];return p[:i]+other[min(row.index(p[i]),len(other)-1)]+p[i+1:]
    return p[:i]+"x"+p[i+1:]

def top(pack,vec,p,de,wide):
    if not p:return np.argpartition(vec,-3)[-3:]
    options={}
    for s,weight in variants(p,de,wide).items():
        a=bisect_left(pack.words,s);b=bisect_left(pack.words,s+"\U0010ffff")
        if a==b:continue
        row=vec[a:b];local=np.argsort(-row,kind="stable")[:3]
        for j in local:
            idx=int(a+j);options[idx]=max(options.get(idx,0),float(row[j])*weight)
    return sorted(options,key=lambda k:-options[k])[:3]

def evaluate(pack,sessions,cases,chosen,split):
    result={};manual=None
    if split=="dev" and not pack.old:
        from wordfreq import word_frequency
        manual=np.array([max(-1,min(1,(np.log10(word_frequency(w,"de")+1e-8)-np.log10(word_frequency(w,"en")+1e-8))/2)) for w in pack.words],dtype=np.float32)
    for c in cases:
        w=c["word"].lower();g=c["group"];target=pack.ids.get(w,-1);de=g in ("de","chat-de","de-en")
        h,lex,seq=pack.context(c["context"]);policies={}
        policies["old-lex" if pack.old else "wide-lex"]=lex
        for name,sess in sessions.items():
            logits=sess.run(None,{"history":seq})[0][0,2:];probs=np.exp(logits-logits.max());probs/=probs.sum()
            blends=[1/3] if pack.old else ([.4,1.2,3.] if split=="dev" else [chosen[1]])
            for beta in blends:
                sc=lex.copy();sc[pack.surface]+=beta*probs
                policies[name if pack.old else f"{name}-{beta}"]=sc
                if manual is not None and beta==1.2 and name=="distilled":
                    sign=1 if g in ("de","chat-de","en-de") else -1
                    policies["target-language-oracle"]=sc*(1+sign*.65*manual)
        for name,sc in policies.items():
            group=result.setdefault(name,{}).setdefault(g,Counter())
            tests={"next":""}
            for n in (1,2,3):
                if len(w)>n:tests["p"+str(n)]=w[:n]
            if len(w)>=5:
                noisy=corrupt(w,c)
                if noisy!=w[:4]:tests["mistap"]=noisy
            for metric,p in tests.items():
                group[metric+"_n"]+=1
                if (p or h) and target in top(pack,sc,p,de,not pack.old):group[metric]+=1
            if split=="test":
                group["letter_taps"]+=len(w)
                for n in range(len(w)-1):
                    if (h or n) and target in top(pack,sc,w[:n],de,not pack.old):
                        group["potential_saved"]+=len(w)-n-1;break
                if target<0 or pack.vocab[target]<=1:
                    if len(w)>3:
                        group["tail_n"]+=1
                        if target in top(pack,sc,w[:3],de,not pack.old):group["tail"]+=1
    return result

def run(split):
    opts=rt.SessionOptions();opts.intra_op_num_threads=2
    panels=json.loads((LAB/"panels.json").read_text(encoding="utf-8"))[split]
    chosen=None if split=="dev" else json.loads((LAB/"choice.json").read_text())
    output={}
    for old in (True,False):
        if old:
            with zipfile.ZipFile(LAB/"Satz-0.1.0.apk") as z:
                for file in ("lex.pack","context.onnx"):(LAB/("old-"+file)).write_bytes(z.read("assets/"+file))
        pack=Pack(LAB/("old-lex.pack" if old else "wide.pack"),old)
        names=["old-context"] if old else (["attention","mlp","distilled"] if split=="dev" else [chosen[0]])
        sessions={n:rt.InferenceSession(str(LAB/("winner-int8.onnx" if split=="test" and not old else f"{n}.onnx")),opts,providers=["CPUExecutionProvider"]) for n in names}
        output.update(evaluate(pack,sessions,panels,chosen,split))
        del pack
    (LAB/f"{split}-scores.json").write_text(json.dumps(output,indent=2))
    def score(groups):
        return float(np.mean([sum(weight*v.get(k,0)/max(1,v[k+"_n"]) for k,weight in (("next",.40),("p2",.35),("mistap",.25))) for v in groups.values()]))
    ranking=sorted(((score(v),k) for k,v in output.items()),reverse=True)
    print(split,ranking,flush=True)
    if split=="dev":
        winner=next(k for _,k in ranking if k.split("-")[0] in ("distilled","attention","mlp"))
        name,beta=winner.split("-");(LAB/"choice.json").write_text(json.dumps([name,float(beta)]))
if __name__=="__main__":
    import sys
    run(sys.argv[1])

