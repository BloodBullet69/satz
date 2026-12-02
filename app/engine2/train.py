"""Train two bilingual next-word networks with identical examples, vocabulary and budget."""
from collections import Counter
import gzip
import json
import math
import sys
import time
import numpy as np
import torch
from torch import nn
from corpus import LAB, WINDOW, WORD

V=16384
BUCKETS=2048
D=128
def suffix(word):
    value=0
    for ch in word[-3:]:value=(31*value+ord(ch))%BUCKETS
    return V+value

def prepare():
    counts=Counter()
    def rows():
        with gzip.open(LAB/"train.txt.gz","rt",encoding="utf-8") as f:
            for line in f:yield line.lower().split()
    for words in rows():counts.update(words)
    vocab=["<pad>","<unk>"]+sorted(counts,key=lambda w:(-counts[w],w))[:V-2]
    (LAB/"vocab2.json").write_text(json.dumps(vocab,ensure_ascii=False),encoding="utf-8")
    ids={w:i for i,w in enumerate(vocab)}
    mapping={w:ids.get(w,suffix(w)) for w in counts}
    buffer=[]
    with (LAB/"examples.bin").open("wb") as f:
        for words in rows():
            seq=[0]*WINDOW+[mapping[w] for w in words]
            for i in range(WINDOW+1,len(seq)):
                if seq[i]<V:buffer.append(seq[i-WINDOW:i+1])
            if len(buffer)>=65000:np.asarray(buffer,dtype=np.uint16).tofile(f);buffer=[]
        np.asarray(buffer,dtype=np.uint16).tofile(f)

class Attention(nn.Module):
    def __init__(self):
        super().__init__()
        self.norm=nn.LayerNorm(D);self.qkv=nn.Linear(D,3*D);self.proj=nn.Linear(D,D)
        self.ff=nn.Sequential(nn.LayerNorm(D),nn.Linear(D,3*D),nn.GELU(),nn.Linear(3*D,D))
    def forward(self,x):
        q,k,v=self.qkv(self.norm(x)).reshape(-1,WINDOW,3,4,D//4).permute(2,0,3,1,4).unbind(0)
        weights=torch.softmax((q@k.transpose(-1,-2))*(D//4)**-.5,dim=-1)
        x=x+self.proj((weights@v).transpose(1,2).reshape(-1,WINDOW,D))
        return x+self.ff(x)

class Network(nn.Module):
    def __init__(self,kind):
        super().__init__();self.kind=kind
        self.embed=nn.Embedding(V+BUCKETS,D,padding_idx=0)
        self.position=nn.Parameter(torch.zeros(1,WINDOW,D))
        if kind=="attention":self.body=nn.Sequential(Attention(),Attention())
        else:self.body=nn.Sequential(nn.Flatten(),nn.Linear(WINDOW*D,384),nn.GELU(),nn.Linear(384,D))
        self.output=nn.Sequential(nn.LayerNorm(D),nn.Linear(D,V))
    def forward(self,history):
        x=self.embed(history)+self.position
        hidden=self.body(x)
        if self.kind=="attention":hidden=hidden[:,-1]
        return self.output(hidden)

def train(kind,device):
    torch.manual_seed(48105);torch.set_num_threads(4)
    torch.set_float32_matmul_precision("high")
    data=np.memmap(LAB/"examples.bin",dtype=np.uint16,mode="r").reshape(-1,WINDOW+1)
    # Test data is never read for checkpoint selection.
    vocab=json.loads((LAB/"vocab2.json").read_text(encoding="utf-8"))
    ids={w:i for i,w in enumerate(vocab)};dev=[]
    for c in json.loads((LAB/"panels.json").read_text(encoding="utf-8"))["dev"]:
        h=WORD.findall(c["context"].lower());w=c["word"].lower()
        if w in ids:dev.append(([0]*WINDOW+[ids.get(t,suffix(t)) for t in h])[-WINDOW:]+[ids[w]])
    valid=torch.tensor(dev,device=device)
    dataset=torch.from_numpy(np.array(data,dtype=np.int32)).to(device)
    model=Network(kind).to(device)
    optimizer=torch.optim.AdamW(model.parameters(),lr=.002,fused=device=="cuda")
    config={"kind":kind,"examples":len(data),"dev_known_targets":len(dev),"epochs":[]}
    best=float("inf");bs=768
    for epoch in range(3):
        start=time.monotonic();losses=[];model.train()
        order=torch.randperm(len(data),device=device)[:min(3200000,len(data))]
        for step,ix in enumerate(order.split(bs)):
            b=dataset[ix].long();x,y=b[:,:-1],b[:,-1]
            progress=(epoch+step*bs/len(order))/3
            lr=.0018*min(1,(epoch*len(order)/bs+step+1)/100)*(.18+.82*(1+math.cos(math.pi*progress))/2)
            optimizer.param_groups[0]["lr"]=lr
            with torch.autocast(device_type=device,dtype=torch.bfloat16,enabled=device=="cuda"):
                logits=model(x);loss=nn.functional.cross_entropy(logits,y)
            optimizer.zero_grad(set_to_none=True);loss.backward()
            nn.utils.clip_grad_norm_(model.parameters(),1.);optimizer.step()
            if step%100==0:losses.append(loss.item())
        model.eval()
        with torch.no_grad():val=nn.functional.cross_entropy(model(valid[:,:-1]),valid[:,-1]).item()
        entry=dict(epoch=epoch+1,steps=len(order),loss=float(np.mean(losses)),validation_nll=val,seconds=time.monotonic()-start)
        print(kind,entry,flush=True);config["epochs"].append(entry)
        if val<best:
            best=val;torch.save(model.state_dict(),LAB/f"{kind}.pt")
        (LAB/f"{kind}-training.json").write_text(json.dumps(config,indent=2))
    model.cpu().load_state_dict(torch.load(LAB/f"{kind}.pt",map_location="cpu",weights_only=True))
    model.eval()
    torch.onnx.export(model,(torch.zeros((1,WINDOW),dtype=torch.long),),str(LAB/f"{kind}.onnx"),input_names=["history"],output_names=["logits"],opset_version=17,dynamo=False)
    import onnxruntime as rt
    sess=rt.InferenceSession(str(LAB/f"{kind}.onnx"),providers=["CPUExecutionProvider"])
    for seq in valid[:16,:-1].cpu():
        reference=model(seq[None]).detach().numpy()
        np.testing.assert_allclose(sess.run(None,{"history":seq[None].numpy()})[0],reference,rtol=.0002,atol=.0001)

if __name__=="__main__":
    if sys.argv[1]=="prepare":prepare()
    else:train(sys.argv[1],"cuda" if torch.cuda.is_available() else "cpu")

