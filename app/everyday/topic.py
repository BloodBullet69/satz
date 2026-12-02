"""Train compact sentence-level lexical associations on the released training split."""
import gzip
import json
from pathlib import Path
import struct
import sys
import numpy as np
from scipy import sparse
import onnxruntime as rt
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"engine2"))
from corpus import LAB,CACHE
from evaluate import Pack,top

def train(pack):
    eligible=np.argsort(-pack.base,kind="stable")[:48000]
    ids={pack.words[i]:j for j,i in enumerate(eligible)}
    columns=[];ptr=[0]
    with gzip.open(LAB/"train.txt.gz","rt",encoding="utf-8") as file:
        for line in file:
            group={ids[w] for w in line.lower().split() if w in ids}
            columns.extend(sorted(group));ptr.append(len(columns))
    data=sparse.csr_matrix((np.ones(len(columns),np.float32),np.array(columns,np.int32),np.array(ptr,np.int32)),shape=(len(ptr)-1,len(ids)))
    del ptr,columns
    df=np.asarray(data.sum(axis=0)).ravel()
    weight=np.maximum(0,np.log((len(df)+1)/(df+1)))**.6
    inv=data.T.tocsr(); rows={}
    for start in range(0,len(ids),256):
        block=(inv[start:start+256]@data).tocsr()
        for off in range(block.shape[0]):
            i=start+off
            if df[i]<6 or df[i]>18000:continue
            a,b=block.indptr[off:off+2]; idx=block.indices[a:b];mass=block.data[a:b]
            ok=(idx!=i)&(mass>=3)&(df[idx]<=25000)
            jj=idx[ok];m=mass[ok]
            values=(m-1.5)/(df[i]+30)*weight[jj]
            best=np.argsort(-values,kind="stable")[:24]
            if len(best):
                rows[int(eligible[i])]=(eligible[jj[best]],values[best])
    return rows

def report(pack,rows,cases,weights):
    opt=rt.SessionOptions();opt.intra_op_num_threads=2
    sess=rt.InferenceSession(str(LAB/"winner-int8.onnx"),opt,providers=["CPUExecutionProvider"])
    out={}
    for c in cases:
        g,w=c["group"],c["word"].lower()
        h,base,seq=pack.context(c["context"])
        logits=sess.run(None,{"history":seq})[0][0,2:];probs=np.exp(logits-logits.max());base[pack.surface]+=1.2*probs/probs.sum()
        delta=np.zeros_like(base)
        for pos,word in enumerate(reversed(h)):
            i=pack.ids.get(word,-1)
            if i in rows:
                indices,mass=rows[i];delta[indices]+=mass/(1+pos*.25)
        for beta in weights:
            row=out.setdefault(str(beta),{}).setdefault(g,[0]*6)
            score=base+beta*delta
            for n in range(3):
                if len(w)<=n or not (n or h):continue
                row[2*n]+=1;row[2*n+1]+=int(pack.ids.get(w,-1) in top(pack,score,w[:n],g in ("de","chat-de","de-en"),True))
    return out

if __name__=="__main__":
    pack=Pack(LAB/"wide.pack",False)
    freeze=json.loads((LAB/"panels.json").read_text(encoding="utf-8"))
    if len(sys.argv)>1:
        rows={}
        with (CACHE/"everyday/topic.pack").open("rb") as file:
            for _ in range(struct.unpack(">i",file.read(4))[0]):
                i,n=struct.unpack(">iB",file.read(5)); pairs=[struct.unpack(">if",file.read(8)) for _ in range(n)]
                rows[i]=(np.asarray([j for j,v in pairs]),np.asarray([v for j,v in pairs]))
        test=freeze["test"]
        if sys.argv[1]=="everyday":
            test=[]
            for line in (CACHE/"phase3/tests/assets/everyday.tsv").read_text(encoding="utf-8").splitlines():
                group,h,w,_=line.split("\t");test.append(dict(group=group,context=h,word=w))
        print(json.dumps(report(pack,rows,test,(0,.01)),indent=2));sys.exit()
    rows=train(pack)
    with (CACHE/"everyday/topic.pack").open("wb") as file:
        file.write(struct.pack(">i",len(rows)))
        for i,(jj,val) in sorted(rows.items()):
            file.write(struct.pack(">iB",i,len(jj)))
            for j,v in zip(jj,val):file.write(struct.pack(">if",int(j),v))
    print(json.dumps({"rows":len(rows),"development":report(pack,rows,freeze["dev"],(0,.01,.04,.12))},indent=2))

