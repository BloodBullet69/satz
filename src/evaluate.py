"""Score fixed policies on the same held-out cases; write aggregate and deidentified paired outcomes."""
import csv
import json
import math
import statistics
import time
from collections import defaultdict
import numpy as np
from data import LAB, RESULTS, WORD, cases, digest
from engine import Engine, alternatives, combine

def run():
    engine=Engine()
    labels=("trigram","broad","gru","de33","gemma","lfm")
    generated={name:json.loads((LAB/f"{name}.json").read_text(encoding="utf-8")) for name in labels[3:]}
    rows=[];times=defaultdict(list)
    for c in cases():
        history=WORD.findall(c.context.lower())
        target=c.word.lower()
        prefix=target[:2]
        t=time.perf_counter()
        base=engine.lexical(history)
        broad=.82*base+.18*engine.broad
        neural=engine.blended(history,broad)
        times["context_refresh"].append((time.perf_counter()-t)*1000)
        vecs={"trigram":base,"broad":broad,"gru":neural}
        layout="de" if c.group in ("de","de-en") else "en"
        possible=[p for p in alternatives(target[:3],layout) if p!=target[:3]]
        noisy=possible[int(digest(c.id)[:8],16)%len(possible)] if possible and len(target)>3 else None
        for model in labels:
            vec=vecs.get(model,broad)
            boundary=engine.query(vec)
            start=time.perf_counter()
            pref=engine.query(vec,prefix)
            if model=="gru":times["exact_prefix"].append((time.perf_counter()-start)*1000)
            first=boundary[0]
            phrase=[first,engine.query(engine.lexical(history+[first]))[0]]
            ref=generated.get(model,{}).get(c.id)
            if ref:
                w=ref["words"]
                boundary=combine(w[0] if w else "",boundary)
                pref=combine(ref.get("prefix",""),pref)
                phrase=w[:2]
                times[model].append(ref["ms"])
                if "prefix_ms" in ref:times[model+"_prefix"].append(ref["prefix_ms"])
            fields=dict(id=c.id,group=c.group,model=model,top1=int(boundary[0]==target),
                top3=int(target in boundary),prefix2=int(target in pref) if len(target)>2 else None,
                phrase2=int(phrase==[target,c.second.lower()]) if c.second else None)
            # Do not silently score fuzzy correction as an automatic replacement.
            if noisy and model in vecs:
                start=time.perf_counter()
                fields["noisy3"]=int(target in engine.fuzzy(vec,noisy,layout))
                if model=="gru":times["fuzzy_prefix"].append((time.perf_counter()-start)*1000)
            else:fields["noisy3"]=None
            # One tap accepts an exact match; all other observed letters are typed.
            fields["letters"]=len(target)
            fields["saved"]=0
            for i in range(len(target)-1):
                strip=boundary if i==0 else pref if i==2 else engine.query(vec,target[:i])
                if target in strip:
                    fields["saved"]=len(target)-i-1
                    break
            rows.append(fields)
    metrics=("top1","top3","prefix2","phrase2","noisy3","saved")
    summary={}
    for group in ("de","en","de-en","en-de"):
        summary[group]={}
        for name in labels:
            subset=[r for r in rows if r["group"]==group and r["model"]==name]
            summary[group][name]={}
            for m in metrics:
                valid=[r for r in subset if r[m] is not None]
                summary[group][name][m]=[sum(r[m] for r in valid),sum(r["letters"] for r in valid) if m=="saved" else len(valid)]
    summary["host_ms"]={k:dict(n=len(v),p50=round(statistics.median(v),3),p95=round(sorted(v)[math.ceil(.95*len(v))-1],3)) for k,v in times.items()}
    (RESULTS/"replay.json").write_text(json.dumps(summary,indent=2),encoding="utf-8")
    with (RESULTS/"paired.csv").open("w",newline="",encoding="utf-8") as f:
        writer=csv.DictWriter(f,fieldnames=rows[0].keys());writer.writeheader();writer.writerows(rows)
    print("Completed",len(rows),"case/policy pairs")

if __name__=="__main__":run()

