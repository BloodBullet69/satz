"""Evaluate raw base-model continuations through an isolated loopback-only llama.cpp server."""
import argparse
import json
import re
import socket
import subprocess
import time
import urllib.request
from data import CACHE, LAB, WORD, cases

def words_from(text,eos):
    found=[]
    for match in WORD.finditer(text):
        gap=text[:match.start()] if not found else text[last:match.start()]
        if (not gap and not found) or not gap.isspace():
            break
        if match.end()==len(text) and not eos:
            break
        found.append(match.group().lower())
        last=match.end()
        if len(found)==2:
            break
    return found

def run(name):
    model={"gemma":CACHE/"gemma-q8.gguf","lfm":LAB/"lfm-q4.gguf"}[name]
    with socket.socket() as sock:
        sock.bind(("127.0.0.1",0));port=sock.getsockname()[1]
    addr=f"http://127.0.0.1:{port}"
    args=[str(CACHE/"llama/llama-server.exe"),"-m",str(model),"--host","127.0.0.1","--port",str(port),"-t","4","-tb","4","-c","512","-np","1","-ngl","0"]
    with (LAB/(name+"-server.log")).open("wb") as log, subprocess.Popen(args,stdout=log,stderr=log,creationflags=subprocess.CREATE_NO_WINDOW) as server:
        try:
            for _ in range(120):
                try:
                    if urllib.request.urlopen(addr+"/health",timeout=1).status==200:
                        break
                except OSError:
                    if server.poll() is not None: raise RuntimeError(f"{name} server exited")
                    time.sleep(.25)
            def completion(ctx):
                # Bound editor context before tokenization, including pasted long paragraphs.
                payload=dict(prompt=ctx[-256:],n_predict=6,temperature=0,repeat_penalty=1.,cache_prompt=False,seed=1)
                req=urllib.request.Request(addr+"/completion",data=json.dumps(payload).encode(),headers={"Content-Type":"application/json"})
                start=time.perf_counter()
                with urllib.request.urlopen(req,timeout=60) as f:r=json.load(f)
                return r["content"],r.get("stop_type")=="eos",1000*(time.perf_counter()-start)
            completion("Wir treffen uns")
            rows={}
            for c in cases():
                out,eos,ms=completion(c.context)
                row={"words":words_from(out,eos),"ms":ms}
                if len(c.word)>2:
                    prefix=c.word[:2]
                    out,eos,ms=completion(c.context+" "+prefix)
                    m=WORD.match(prefix+out)
                    row["prefix"]=m.group().lower() if m and (m.end()<len(prefix+out) or eos) else ""
                    row["prefix_ms"]=ms
                rows[c.id]=row
            (LAB/(name+".json")).write_text(json.dumps(rows,ensure_ascii=False),encoding="utf-8")
            print(name,len(rows),"cases")
        finally:
            server.terminate()

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("models",nargs="+",choices=["lfm","gemma"])
    for model in parser.parse_args().models:run(model)

