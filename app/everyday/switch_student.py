"""Adapt the existing student on synthetic switches at aligned Tatoeba word boundaries."""
import bz2
from collections import Counter
import json
from pathlib import Path
import struct
import sys
import numpy as np
import torch
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"engine2"))
from corpus import APP,LAB,CACHE,WORD
from train import V,WINDOW,Network,suffix
from evaluate import Pack,top,corrupt

OUT=CACHE/"everyday"
def prepare():
    ids={w:i for i,w in enumerate(json.loads((LAB/"vocab2.json").read_text(encoding="utf-8")))}
    credit=set()
    with (APP/"assets/engine2-tatoeba-credits.txt").open(encoding="utf-8") as file:
        next(file)
        for line in file:credit.update(map(int,line.rstrip().split("\t")[-1].split()))
    sentences={}
    for lang in ("deu","eng"):
        with bz2.open(CACHE/"phase3"/(lang+"-detailed.tsv.bz2"),"rt",encoding="utf-8") as file:
            for line in file:
                idx,_,text,*_=line.split("\t")
                if int(idx) in credit:sentences[int(idx)]=WORD.findall(text.lower())
    pairs=[];co=Counter();left=Counter();right=Counter()
    with bz2.open(OUT/"deu-eng_links.tsv.bz2","rt") as file:
        for line in file:
            a,b=map(int,line.split())
            if a not in sentences or b not in sentences:continue
            x,y=sentences[a],sentences[b];pairs.append((x,y))
            l,r=set(x),set(y);left.update(l);right.update(r);co.update((i,j) for i in l for j in r)
    rows=[]
    for x,y in pairs:
        for i in range(len(x)):
            scores=[(2*co[x[i],w]/(left[x[i]]+right[w]),j) for j,w in enumerate(y) if co[x[i],w]>=3]
            if not scores:continue
            score,j=max(scores)
            if score<.18 or x[i]==y[j]:continue
            for src,dst,si,di in ((x,y,i,j),(y,x,j,i)):
                if si<2:continue
                for n in range(3):
                    if di+n>=len(dst):break
                    target=ids.get(dst[di+n],1)
                    if target<2:continue
                    words=(src[:si]+dst[di:di+n])[-WINDOW:]
                    rows.append(tuple(([0]*WINDOW+[ids.get(w,suffix(w)) for w in words])[-WINDOW:]+[target]))
    return np.array(sorted(set(rows)),np.int32)

def train():
    torch.manual_seed(32147);torch.set_num_threads(3);torch.set_float32_matmul_precision("high")
    new=prepare();clean=np.memmap(LAB/"examples.bin",dtype=np.uint16,mode="r").reshape(-1,WINDOW+1)
    rng=np.random.default_rng(411)
    device="cuda" if torch.cuda.is_available() else "cpu"
    net=Network("attention").to(device);net.load_state_dict(torch.load(LAB/"distilled.pt",weights_only=True,map_location=device))
    optimizer=torch.optim.AdamW(net.parameters(),lr=.00022)
    for epoch in range(2):
        data=np.vstack([new,clean[rng.integers(len(clean),size=3*len(new))]])
        for idx in np.array_split(rng.permutation(len(data)),max(1,len(data)//512)):
            t=torch.as_tensor(data[idx],device=device).long()
            optimizer.zero_grad(set_to_none=True)
            with torch.autocast(device_type=device,dtype=torch.bfloat16,enabled=device=="cuda"):
                loss=torch.nn.functional.cross_entropy(net(t[:,:-1]),t[:,-1])
            loss.backward();torch.nn.utils.clip_grad_norm_(net.parameters(),1.);optimizer.step()
    torch.save(net.cpu().state_dict(),OUT/"switch-student.pt")
    print("Unique synthetic examples",len(new),device,flush=True)

def evaluate(split,scales):
    torch.set_num_threads(2);pack=Pack(LAB/"wide.pack",False)
    old=torch.load(LAB/"distilled.pt",weights_only=True,map_location="cpu")
    new=torch.load(OUT/"switch-student.pt",weights_only=True,map_location="cpu")
    models={}
    for scale in scales:
        net=Network("attention");net.load_state_dict({k:torch.lerp(v,new[k],scale) for k,v in old.items()});models[str(scale)]=net.eval()
    out={};cases=json.loads((LAB/"panels.json").read_text(encoding="utf-8"))[split]
    with torch.inference_mode():
        for c in cases:
            w=c["word"].lower();g=c["group"];target=pack.ids.get(w,-1);german=g in ("de","de-en","chat-de")
            h,base,seq=pack.context(c["context"])
            for name,net in models.items():
                probs=net(torch.from_numpy(seq))[0,2:].softmax(0).numpy();score=base.copy();score[pack.surface]+=1.2*probs
                row=out.setdefault(name,{}).setdefault(g,[0]*6)
                for n,p in enumerate(("",w[:2],corrupt(w,c) if len(w)>=5 else "")):
                    if n==0 and not h or n==1 and len(w)<=2 or n==2 and (not p or p==w[:4]):continue
                    row[2*n]+=1;row[2*n+1]+=int(target in top(pack,score,p,german,True))
    print(json.dumps(out,indent=2))
    (OUT/("switch-"+split+".json")).write_text(json.dumps(out,indent=2))
if __name__=="__main__":
    if sys.argv[1]=="train":train()
    else:evaluate(sys.argv[1],[float(x) for x in sys.argv[2:]])

