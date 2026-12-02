"""Evaluate alternate lexical priors for word completion on development data."""
import json
from pathlib import Path
import sys
import numpy as np
import onnxruntime as rt
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"engine2"))
from corpus import LAB
from evaluate import Pack, top
def run():
    pack=Pack(LAB/"wide.pack",False)
    opt=rt.SessionOptions();opt.intra_op_num_threads=2
    sess=rt.InferenceSession(str(LAB/"winner-int8.onnx"),opt,providers=["CPUExecutionProvider"])
    out={}
    for c in json.loads((LAB/"panels.json").read_text(encoding="utf-8"))["dev"]:
        g,w=c["group"],c["word"].lower()
        h,base,seq=pack.context(c["context"])
        logits=sess.run(None,{"history":seq})[0][0,2:];probs=np.exp(logits-logits.max());base[pack.surface]+=1.2*probs/probs.sum()
        for beta in (0,.5,2,6):
            row=out.setdefault(str(beta),{}).setdefault(g,[0]*6)
            score=base+beta*pack.prior
            for n in (1,2,3):
                if len(w)<=n:continue
                row[2*n-2]+=1;row[2*n-1]+=int(pack.ids.get(w,-1) in top(pack,score,w[:n],g in ("de","chat-de","de-en"),True))
    print(json.dumps(out,indent=2))
if __name__=="__main__":run()

