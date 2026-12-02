"""Train a small closed-vocabulary bilingual context scorer; export a fixed-shape ONNX graph."""
import json
from collections import Counter
import numpy as np
import torch
from torch import nn
from data import LAB, WORD, training

WINDOW=6
class ContextModel(nn.Module):
    def __init__(self,n):
        super().__init__()
        self.embedding=nn.Embedding(n,64,padding_idx=0)
        self.gru=nn.GRU(64,64,batch_first=True)
        self.output=nn.Linear(64,n)
    def forward(self,history):
        h,_=self.gru(self.embedding(history))
        return self.output(h[:,-1])

def main(source=training, destination=LAB):
    torch.manual_seed(20261123)
    torch.set_num_threads(4)
    words=[WORD.findall(s.lower()) for s in source()]
    counts=Counter(w for row in words for w in row)
    vocab=["<pad>","<unk>"]+sorted(counts,key=lambda w:(-counts[w],w))[:8190]
    ids={w:i for i,w in enumerate(vocab)}
    x=[];y=[]
    for row in words:
        seq=[ids.get(w,1) for w in row]
        for i,w in enumerate(seq):
            if w<=1 or not i:
                continue
            x.append(([0]*WINDOW+seq[max(0,i-WINDOW):i])[-WINDOW:])
            y.append(w)
    x=torch.tensor(x);y=torch.tensor(y)
    model=ContextModel(len(vocab))
    opt=torch.optim.AdamW(model.parameters(),lr=.004)
    for epoch in range(3):
        total=0.
        for ix in torch.randperm(len(y)).split(512):
            loss=nn.functional.cross_entropy(model(x[ix]),y[ix])
            opt.zero_grad()
            loss.backward()
            nn.utils.clip_grad_norm_(model.parameters(),1.)
            opt.step()
            total+=loss.item()*len(ix)
        print(f"epoch {epoch+1}, targets {len(y)}, training loss {total/len(y):.4f}",flush=True)
    model.eval()
    torch.onnx.export(model,(x[:1],),str(destination/"context.onnx"),opset_version=17,dynamo=False,input_names=["history"],output_names=["logits"])
    (destination/"vocab.json").write_text(json.dumps(vocab,ensure_ascii=False),encoding="utf-8")
    import onnxruntime as rt
    session=rt.InferenceSession(str(destination/"context.onnx"),providers=["CPUExecutionProvider"])
    for seq in x[:32]:
        with torch.no_grad():gold=model(seq[None]).numpy()
        actual=session.run(None,{"history":seq[None].numpy()})[0]
        np.testing.assert_allclose(actual,gold,rtol=1e-4,atol=2e-5)
    print("Validated 32 ONNX / PyTorch parity cases",flush=True)

if __name__=="__main__":
    main()

