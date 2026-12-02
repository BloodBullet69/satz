"""Transfer a multilingual causal LM's single-token word distribution on local public text."""
import gzip
import json
import random
import sys
import numpy as np
import torch
from torch.nn import functional as F
from corpus import LAB, WINDOW, WORD
from train import V, Network, suffix

BORROW={"Besprechung":"Meeting","Frist":"Deadline","Mannschaft":"Team","Rückmeldung":"Feedback","Aktualisierung":"Update",
        "Verknüpfung":"Link","Datei":"File","Nachricht":"Message","Rechner":"Computer","Zeitplan":"Schedule",
        "Aufgabe":"Task","Bericht":"Report","Besprechungen":"Meetings","Abgabetermin":"Deadline","Projekt":"Project",
        "meeting":"Termin","team":"Team","deadline":"Frist","message":"Nachricht","project":"Projekt","appointment":"Termin",
        "file":"Datei","update":"Update","feedback":"Feedback","report":"Bericht","office":"Büro"}

def examples():
    from transformers import AutoModelForCausalLM,AutoTokenizer
    tok=AutoTokenizer.from_pretrained(LAB/"qwen",local_files_only=True)
    teacher=AutoModelForCausalLM.from_pretrained(LAB/"qwen",dtype=torch.bfloat16,local_files_only=True).cuda().eval()
    tok.pad_token=tok.eos_token
    vocab=json.loads((LAB/"vocab2.json").read_text(encoding="utf-8"));ids={w:i for i,w in enumerate(vocab)}
    ti=[];si=[]
    for token,i in tok.get_vocab().items():
        if not token.startswith("Ġ"):continue
        word=tok.decode([i]).strip().lower()
        if word in ids and WORD.fullmatch(word):ti.append(i);si.append(ids[word])
    head=teacher.lm_head.weight[ti].detach(); si=torch.tensor(si,device="cuda")
    with gzip.open(LAB/"train.txt.gz","rt",encoding="utf-8") as f:lines=f.read().splitlines()
    rng=random.Random(3107);rng.shuffle(lines)
    X=[];Y=[];K=[];P=[];total=0
    with torch.inference_mode():
        for start in range(0,len(lines),32):
            texts=[];seqs=[]
            for text in lines[start:start+32]:
                words=text.split()[:40]
                if rng.random()<.30:
                    choices=[i for i,w in enumerate(words) if w in BORROW]
                    if choices:
                        i=rng.choice(choices);words[i]=BORROW[words[i]]
                texts.append(" ".join(words));seqs.append(words)
            batch=tok(texts,padding=True,return_offsets_mapping=True,return_tensors="pt",add_special_tokens=False)
            offsets=batch.pop("offset_mapping").tolist()
            state=teacher.model(**batch.to("cuda"),use_cache=False).last_hidden_state
            points=[];xx=[];yy=[]
            for b,words in enumerate(seqs):
                positions={left:t for t,(left,right) in enumerate(offsets[b]) if right>left}
                pos=0;h=[]
                for word in words:
                    k=ids.get(word.lower(),suffix(word.lower()))
                    t=positions.get(pos-1,positions.get(pos,-1))
                    if t>0 and h and k<V:
                        points.append(b*state.shape[1]+t-1);xx.append(([0]*WINDOW+h)[-WINDOW:]);yy.append(k)
                    pos+=len(word)+1;h.append(k)
            if not points:continue
            hidden=state.flatten(0,1)[points]
            probs=(hidden@head.T).float().softmax(-1)
            wordprobs=torch.zeros((len(points),V),device="cuda")
            wordprobs.scatter_add_(1,si.expand(len(points),-1),probs)
            weights,keys=wordprobs.topk(48);weights/=weights.sum(-1,keepdim=True)
            X.append(np.asarray(xx,dtype=np.uint16));Y.append(np.asarray(yy,dtype=np.uint16))
            K.append(keys.cpu().numpy().astype(np.uint16));P.append(weights.cpu().numpy().astype(np.float16))
            total+=len(points)
            if start%16384==0:print("teacher targets",total,flush=True)
            if total>=800000:break
    for name,rows in zip(("x","y","k","p"),(X,Y,K,P)):np.save(LAB/f"teacher-{name}.npy",np.concatenate(rows))
    print("teacher examples",total,"token rows",len(ti),"mapped words",len(set(si.tolist())),flush=True)

def student():
    torch.manual_seed(192);torch.set_num_threads(4)
    model=Network("attention").cuda()
    model.load_state_dict(torch.load(LAB/"attention.pt",weights_only=True))
    x,y,k,p=[torch.from_numpy(np.load(LAB/f"teacher-{n}.npy").astype(np.float32 if n=="p" else np.int32)).cuda() for n in ("x","y","k","p")]
    opt=torch.optim.AdamW(model.parameters(),lr=.00045,fused=True)
    for epoch in range(3):
        for ix in torch.randperm(len(x),device="cuda").split(768):
            with torch.autocast("cuda",dtype=torch.bfloat16):
                logp=model(x[ix].long()).float().log_softmax(-1)
                soft=-(logp.gather(1,k[ix].long())*p[ix]).sum(-1).mean()
                loss=.7*soft+.3*F.nll_loss(logp,y[ix].long())
            opt.zero_grad(set_to_none=True);loss.backward();torch.nn.utils.clip_grad_norm_(model.parameters(),1);opt.step()
        opt.param_groups[0]["lr"]*=.55
        print("distilled epoch",epoch+1,flush=True)
    model.cpu().eval()
    torch.save(model.state_dict(),LAB/"distilled.pt")
    torch.onnx.export(model,(torch.zeros((1,WINDOW),dtype=torch.long),),str(LAB/"distilled.onnx"),input_names=["history"],output_names=["logits"],opset_version=17,dynamo=False)
if __name__=="__main__":
    examples();student()

