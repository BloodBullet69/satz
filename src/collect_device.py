"""Audit verified taps before comparing strips and retain numeric device evidence."""
import json,re
from collections import Counter,defaultdict
from data import LAB,RESULTS

def main():
    ref=json.loads((RESULTS/"combined-strip-reference.json").read_text())
    out={}
    for file in ("heliboard-strips","gboard-strips","heli-bilingual"):
        log=(LAB/(file+".log")).read_text(encoding="utf-8-sig")
        rows=json.loads(re.search(r"^INSTRUMENTATION_RESULT: result=(.*)$",log,re.M)[1])
        groups=defaultdict(Counter)
        for v in rows:
            rr=ref[v["id"]];row=groups[rr.get("group","en")]
            row["n"]+=1;row["input_verified"]+=v["typed_ok"];row["strip_observed"]+=v["strip_size"]>0
            if v["typed_ok"] and v["strip_size"]:
                row["usable"]+=1;row["ime_hits"]+=v["hit"]
                for key in ("gru","gru_two","trigram","blend","blend_two"):row[key]+=rr[key]
        out[file]=dict(groups=groups,rows=rows)
    (RESULTS/"ime-comparison.json").write_text(json.dumps(out,indent=2))
    for file in ("android-run","android-specialist","android-blend","android-lean"):
        log=(LAB/(file+".log")).read_text(encoding="utf-8-sig")
        raw=next(line for line in log.splitlines() if line.startswith("{"))
        (RESULTS/(file+".json")).write_text(json.dumps(json.loads(raw),indent=2))
    for model in ("gemma","lfm"):
        (RESULTS/(model+"-emulator-bench.json")).write_bytes((LAB/("emulator-5576-"+model+"-bench.json")).read_bytes())
if __name__=="__main__":main()

