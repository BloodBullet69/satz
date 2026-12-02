"""Report paired physical-touch trials. Keep invalid contexts and failed edits visible."""
from collections import Counter
import json
from pathlib import Path
from corpus import LAB

KEYBOARDS=("v1","v2","gboard")

def read(name):
    data=(LAB/f"{name}.log").read_bytes()
    text=data.decode("utf-16" if data.startswith((b"\xff\xfe",b"\xfe\xff")) else "utf-8-sig")
    if "INSTRUMENTATION_CODE: -1" not in text:raise ValueError(name)
    return json.loads(next(l.split("result=",1)[1] for l in text.splitlines() if l.startswith("INSTRUMENTATION_RESULT: result=")))

def summarize(kind,prefix=""):
    datasets={k:read(prefix+k+"-"+kind) for k in KEYBOARDS}
    waves={k:{r["id"]:r for r in d["rows"]} for k,d in datasets.items()}
    keys=list(waves["v1"])
    if any(set(keys)!=set(rows) for rows in waves.values()):raise ValueError("Unpaired cases")
    totals={k:Counter() for k in KEYBOARDS}
    groups={}; paired=[];valid_count=0; finished_count=0
    for i in keys:
        trial={k:rows[i] for k,rows in waves.items()}
        group=trial["v1"]["group"]
        matched=all(r["boundary_text_ok"] and (kind=="effort" or r["prefix_text_ok"]) for r in trial.values())
        complete=matched and kind=="effort" and all(r["effort"]["correct_after_separator"] for r in trial.values())
        valid_count+=int(matched);finished_count+=int(complete)
        ledger={"id":i,"group":group,"matched":matched}
        for k,r in trial.items():
            n=len(r["word"])
            a=Counter()
            a["offered_cases"]+=1
            a["boundary_valid"]+=int(r["boundary_text_ok"])
            if kind=="live":
                a["prefix_valid"]+=int(r["prefix_text_ok"])
                if matched:
                    a["valid"]+=1
                    boundary=r["word"] in r["boundary"];prefix=r["word"] in r["prefix2"]
                    a["boundary_hit"]+=boundary;a["prefix_hit"]+=prefix;a["prefix_inserted"]+=int(r.get("accept_ok",False))
                    ledger[k]=[int(boundary),int(prefix),int(r.get("accept_ok",False))]
            else:
                e=r["effort"]
                if matched:
                    a["valid"]+=1;a["correct_after_separator"]+=int(e["correct_after_separator"])
                    a["correct_before_separator"]+=int(e["correct_before_separator"])
                if complete:
                    a["jointly_correct"]+=1;a["letters"]+=n;a["taps"]+=e["word_entry_taps"];a["accepted"]+=int(e["accepted"])
                ledger[k]=[bool(e["correct_after_separator"]),n,e["word_entry_taps"]]
            totals[k].update(a);groups.setdefault(group,{}).setdefault(k,Counter()).update(a)
        paired.append(ledger)
    result=dict(offered=len(keys),matched=valid_count,totals=totals,groups=groups,cases=paired)
    if kind=="effort":
        result["jointly_correct"]=finished_count
        result["literal_safety"]={k:dict(cases=len(d["literal_safety"]),before=sum(w["before_ok"] for w in d["literal_safety"]),after=sum(w["after_ok"] for w in d["literal_safety"])) for k,d in datasets.items()}
    return result

def damaged(prefix=""):
    waves={k:read(prefix+k+"-damaged")["rows"] for k in KEYBOARDS}
    totals={k:Counter() for k in KEYBOARDS}
    paired=[]
    for trial in zip(*(waves[k] for k in KEYBOARDS),strict=True):
        signatures={(r["group"],r["word"],r["typed"]) for r in trial}
        if len(signatures)!=1:raise ValueError("Mismatched noisy inputs")
        matched=all(r["boundary_text_ok"] and r["prefix_text_ok"] for r in trial)
        item={"group":trial[0]["group"],"matched":matched}
        for k,r in zip(KEYBOARDS,trial):
            scores=totals[k]
            scores["attempted"]+=1
            scores["valid_text"]+=int(r["boundary_text_ok"] and r["prefix_text_ok"])
            if matched:
                scores["matched"]+=1
                scores["offered"]+=int(r["reference_offered"])
                scores["inserted"]+=int(r["accepted_ok"])
            item[k]=[r["reference_offered"],r["accepted_ok"]]
        paired.append(item)
    return {"totals":totals,"cases":paired}

if __name__=="__main__":
    import sys
    for study in sys.argv[1:] or ("live","effort"):
        name=study.removeprefix("fresh-");prefix=study[:-len(name)]
        result=damaged(prefix) if name=="damaged" else summarize(name,prefix)
        (LAB/(study+"-comparison.json")).write_text(json.dumps(result,indent=2))
        print(study,result["totals"],result.get("literal_safety",{}))

