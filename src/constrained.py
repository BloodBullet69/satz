"""Independent follow-up: constrain decoding to a retrieval shortlist on a new split."""
import json
import socket
import subprocess
import time
import urllib.request
from collections import defaultdict
import numpy as np
from wordfreq import word_frequency
from data import CACHE, LAB, RESULTS, WORD, mono, mixed
from engine import Engine, top, combine

def main():
    e=Engine()
    cases=mono("de",360,440)+mono("en",360,440)+mixed(200,260)
    by_model={}
    for model,file in (("gemma",CACHE/"gemma-q8.gguf"),("lfm",LAB/"lfm-q4.gguf")):
        with socket.socket() as sock:
            sock.bind(("127.0.0.1",0));port=sock.getsockname()[1]
        url=f"http://127.0.0.1:{port}"
        args=[str(CACHE/"llama/llama-server.exe"),"-m",str(file),"--host","127.0.0.1","--port",str(port),"-t","4","-tb","4","-c","512","-np","1","-ngl","0"]
        with (LAB/(model+"-grammar.log")).open("wb") as log, subprocess.Popen(args,stdout=log,stderr=log,creationflags=subprocess.CREATE_NO_WINDOW) as server:
            try:
                for _ in range(120):
                    try:
                        if urllib.request.urlopen(url+"/health",timeout=1).status==200:break
                    except OSError:
                        if server.poll() is not None:raise RuntimeError("model server exited")
                        time.sleep(.25)
                counts=defaultdict(lambda:defaultdict(int));timings=[]
                for c in cases:
                    if len(c.word)<=2:continue
                    target=c.word.lower()
                    surface=c.word[:2];prefix=surface.lower()
                    h=WORD.findall(c.context.lower())
                    broad=.82*e.lexical(h)+.18*e.broad
                    vec=e.blended(h,broad)
                    valid=e.span(prefix)
                    pool=[e.words[i] for i in top(vec,valid,24)]
                    row=counts[c.group];row["n"]+=1
                    row["baseline"]+=target in e.query(e.lexical(h),prefix)
                    row["gru"]+=target in pool[:3]
                    row["recall24"]+=target in pool
                    # Reserve one slot for the less likely preceding language when prefix evidence supports a word.
                    langs=("de","en")
                    prior=[sum(np.log((word_frequency(w,lang)+1e-8)) for w in h[-4:]) for lang in langs]
                    other=langs[0] if prior[0]<prior[1] else langs[1]
                    previous=langs[1] if other==langs[0] else langs[0]
                    rival=next((w for w in pool if word_frequency(w,other)>4*(word_frequency(w,previous)+1e-9)),None)
                    row["language_slot"]+=target in list(dict.fromkeys(pool[:2]+([rival] if rival else [])+pool[2:3]))[:3]
                    predicted=""
                    if pool:
                        allowed=[surface+w[len(prefix):] for w in pool]
                        grammar="root ::= ("+" | ".join(json.dumps(" "+w,ensure_ascii=False) for w in allowed)+') "\\n"'
                        params=dict(prompt=c.context[-256:],grammar=grammar,n_predict=12,temperature=0,repeat_penalty=1.,cache_prompt=False,seed=1)
                        req=urllib.request.Request(url+"/completion",data=json.dumps(params).encode(),headers={"Content-Type":"application/json"})
                        t=time.perf_counter()
                        with urllib.request.urlopen(req,timeout=60) as f:reply=json.load(f)
                        timings.append((time.perf_counter()-t)*1000)
                        raw=reply["content"]
                        if raw.endswith("\n") and raw.strip() in allowed:predicted=raw.strip().lower()
                    row["valid_choice"]+=bool(predicted)
                    row["constrained"]+=target in combine(predicted,pool)
                by_model[model]=dict(groups=counts,p50_ms=float(np.median(timings)),p95_ms=float(np.percentile(timings,95)))
            finally:server.terminate()
    (RESULTS/"constrained.json").write_text(json.dumps(by_model,indent=2),encoding="utf-8")
if __name__=="__main__":main()

