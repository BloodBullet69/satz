"""Freeze a paired replay from held-out OASST trees and Denglisch switch events."""
from collections import defaultdict
import gzip
import json
from pathlib import Path
import sys
import re
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"engine2"))
from corpus import LAB, WORD, digest, mixed
from evaluate import corrupt

def freeze(out):
    by=defaultdict(list)
    with gzip.open(LAB/"oasst.gz","rt",encoding="utf-8") as source:
        for line in source:
            m=json.loads(line)
            if int(digest(m["message_tree_id"])[:8],16)%12!=0 or m["lang"] not in ("de","en"):continue
            if m["deleted"] or m["synthetic"] or not m.get("review_result"):continue
            text=re.sub(r"\s+"," ",m["text"].strip())
            if re.search(r"https?://|www\.|@|[<>{}=]",text):continue
            words=list(WORD.finditer(text))
            if len(words)<8:continue
            choices=[(j,t) for j,t in enumerate(words) if j>=4 and 4<=len(t.group())<=30 and text[t.start()-1]==" "]
            if not choices:continue
            j,t=min(choices,key=lambda p:digest("ordinary|"+m["message_id"]+str(p[0])))
            h=text[:t.start()][-900:].strip()
            by[m["lang"]].append((digest(m["message_id"]),h,t.group()))
            repeat=[t for j,t in choices if t.group().lower() in [x.group().lower() for x in words[max(0,j-100):j]]]
            if repeat:
                t=min(repeat,key=lambda w:digest(m["message_id"]+str(w.start())))
                by["repeat-"+m["lang"]].append((digest(m["message_id"]),text[:t.start()][-900:].strip(),t.group()))
    for c in mixed(0,900):
        if len(c.word)>=4:by[c.group].append((digest(c.context),c.context[-900:],c.word))
    with out.open("w",encoding="utf-8",newline="\n") as f:
        for group,rows in sorted(by.items()):
            for _,h,w in sorted(rows)[:240]:
                noisy=corrupt(w.lower(),{"group":group,"context":h}) if len(w)>=5 else "-"
                print(group,h.replace("\t"," ").replace("\n"," "),w.lower(),noisy,sep="\t",file=f)

if __name__=="__main__":freeze(Path(sys.argv[1]))
