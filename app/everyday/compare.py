"""Join the recorded touch trials by public fixture identity and verify comparison denominators."""
import argparse
import json
from pathlib import Path
from collections import defaultdict

def read(path):
    raw=path.read_bytes()
    text=raw.decode("utf-16" if raw.startswith((b"\xff\xfe",b"\xfe\xff")) else "utf-8-sig")
    assert "INSTRUMENTATION_CODE: -1" in text,path
    return json.loads(next(l.split("result=",1)[1] for l in text.splitlines() if l.startswith("INSTRUMENTATION_RESULT: result=")))

def run(old,new):
    result={}
    for mode in ("live","damaged","effort","editor-reuse"):
        reuse=mode=="editor-reuse"
        paths=({"0.2.1":new/"v1-editor-reuse.log","0.3.0":new/"v2-editor-reuse.log","Gboard":new/"gboard-editor-reuse.log"} if reuse else
               {"0.1.0":old/f"fresh-v1-{mode}.log","0.2.0":old/f"fresh-v2-{mode}.log","0.3.0":new/f"fresh-v2-{mode}.log","Gboard":old/f"fresh-gboard-{mode}.log"})
        trials={v:read(p) for v,p in paths.items()}
        groups={}; matched=0
        for position,items in enumerate(zip(*(d["rows"] for d in trials.values()),strict=True)):
            keys={(r["group"],r["word"],r.get("id"),r.get("typed")) for r in items}
            assert len(keys)==1,keys
            if reuse: valid=all(r["baseline_editor_ok"] for r in items)
            else: valid=all(r["boundary_text_ok"] and (mode=="effort" or r["prefix_text_ok"]) for r in items)
            if mode in ("effort","editor-reuse"):
                valid &= all(r["effort"]["correct_after_separator"] for r in items)
            if not valid:continue
            matched+=1
            g=items[0]["group"]
            if reuse:g=("reused" if position<4 else "controls")+"-"+g
            for v,r in zip(trials,items):
                if mode=="live":metric=[int(r["word"] in r["boundary"]),int(r["word"] in r["prefix2"])]
                elif mode=="damaged":metric=[int(r["reference_offered"]),int(r["accepted_ok"])]
                else:metric=[r["effort"]["letter_taps"],r["effort"]["word_entry_taps"]]
                for name in (g,"all"):
                    agg=groups.setdefault(name,{}).setdefault(v,[0,0,0]);agg[0]+=1
                    for i,k in enumerate(metric,1):agg[i]+=k
        result[mode]={"offered":len(next(iter(trials.values()))["rows"]),"matched":matched,"groups":groups}
        if mode=="effort":
            result[mode]["literal_safety"]={v:[sum(r["after_ok"] for r in d["literal_safety"]),len(d["literal_safety"])] for v,d in trials.items()}
    return result

if __name__=="__main__":
    p=argparse.ArgumentParser();p.add_argument("historical",type=Path);p.add_argument("current",type=Path)
    args=p.parse_args();print(json.dumps(run(args.historical,args.current),indent=2))

