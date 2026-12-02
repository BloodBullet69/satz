"""Evaluate sparse cross-language word projections on the frozen development panel."""
import bz2
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import Path
import sys
import numpy as np
import onnxruntime as rt
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "engine2"))
from corpus import APP, CACHE, LAB, WORD
from evaluate import Pack, top

def aligned(pack):
    source = CACHE / "everyday/deu-eng_links.tsv.bz2"
    assert hashlib.sha256(source.read_bytes()).hexdigest() == "30f79bb84d2b579482bb43b15e90091595bde629063195555aeda535f6ecda2e"
    credited = set()
    with (APP / "assets/engine2-tatoeba-credits.txt").open(encoding="utf-8") as file:
        next(file)
        for line in file:
            credited.update(map(int, line.rstrip().split("\t")[-1].split()))
    sentences = {}
    for lang in ("deu","eng"):
        with bz2.open(CACHE / "phase3" / (lang+"-detailed.tsv.bz2"), "rt", encoding="utf-8") as file:
            for line in file:
                key, _, text, *_ = line.split("\t")
                if int(key) in credited:
                    sentences[int(key)] = {pack.ids[w] for w in WORD.findall(text.lower()) if w in pack.ids}
    joint, left, right = Counter(), Counter(), Counter()
    count = 0
    with bz2.open(source, "rt") as file:
        for line in file:
            a,b = map(int,line.split())
            if a not in sentences or b not in sentences: continue
            x,y = sentences[a],sentences[b]
            count += 1
            left.update(x); right.update(y)
            joint.update((i,j) for i in x for j in y if i != j)
    choices = defaultdict(list)
    for (i,j),n in joint.items():
        score = 2*n/(left[i]+right[j])
        if n>=3 and score>=.15:
            choices[i].append((score,j)); choices[j].append((score,i))
    return count, {i:max(items)[1] for i,items in choices.items()}

def main():
    pack = Pack(LAB/"wide.pack",False)
    pairs,edges = aligned(pack)
    ai=np.array(list(edges)); bi=np.array(list(edges.values()))
    opts=rt.SessionOptions(); opts.intra_op_num_threads=2
    sess=rt.InferenceSession(str(LAB/"winner-int8.onnx"),opts,providers=["CPUExecutionProvider"])
    out={}
    for c in json.loads((LAB/"panels.json").read_text(encoding="utf-8"))["dev"]:
        g,w=c["group"],c["word"].lower()
        h,base,seq=pack.context(c["context"])
        logits=sess.run(None,{"history":seq})[0][0,2:]
        probs=np.exp(logits-logits.max()); base[pack.surface]+=1.2*probs/probs.sum()
        delta=np.bincount(bi,base[ai],minlength=len(base))
        target=pack.ids.get(w,-1)
        for beta in (0,.05,.2):
            row=out.setdefault(str(beta),{}).setdefault(g,[0]*6)
            score=base+beta*delta
            for n in range(3):
                if len(w)<=n or not (n or h): continue
                row[2*n]+=1
                row[2*n+1]+=int(target in top(pack,score,w[:n],g in ("de","de-en","chat-de"),True))
    print(json.dumps({"aligned_sentences":pairs,"edges":len(edges),"rows":"n0,hit0,n1,hit1,n2,hit2","development":out},indent=2))
if __name__=="__main__": main()

