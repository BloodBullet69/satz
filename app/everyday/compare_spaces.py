"""Join actual touch trials by input and exclude inaccurate pre-space input on either keyboard."""
from collections import defaultdict
import json
from pathlib import Path
import sys

def load_trials(path):
    lines=path.read_text(encoding="utf-8-sig").splitlines()
    if "INSTRUMENTATION_CODE: -1" not in lines:raise ValueError(f"Incomplete run {path}")
    line=next(s for s in lines if s.startswith("INSTRUMENTATION_RESULT: result="))
    return json.loads(line.split("result=",1)[1])["rows"]

def compare(directory):
    satz=load_trials(directory/"v2-space-correction.log")
    gboard=load_trials(directory/"gboard-space-correction.log")
    if len(satz)!=48:raise ValueError("Expected 48 original trials")
    groups=defaultdict(lambda:[0]*7)
    for left,right in zip(satz,gboard,strict=True):
        if any(left[k]!=right[k] for k in ("group","typed","reference")):raise ValueError("Unpaired inputs")
        kind="clean" if left["typed"]==left["reference"] else "damaged"
        counts=groups[left["group"]+" "+kind]
        counts[0]+=1
        if not (left["input_valid"] and right["input_valid"]):
            counts[1]+=1
            continue
        counts[2]+=1
        for i,row in enumerate((left,right)):
            counts[3+2*i]+=row["correct"]
            counts[4+2*i]+=not (row["literal"] or row["correct"])
    return {"columns":"total,excluded,paired,satz_correct,satz_wrong_change,gboard_correct,gboard_wrong_change",
            "groups":dict(groups)}

if __name__=="__main__":print(json.dumps(compare(Path(sys.argv[1])),indent=2))
