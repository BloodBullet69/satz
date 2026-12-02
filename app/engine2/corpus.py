"""Freeze a training mixture and disjoint public conversational/development panels."""
import bz2
from collections import Counter, defaultdict
import gzip
import hashlib
import heapq
import json
from pathlib import Path
import re
import sys
import unicodedata

APP = Path(__file__).resolve().parents[1]
sys.path.append(str(APP.parent/"src"))
from data import CACHE, WORD, Case, digest, mixed, mono, cases
LAB = CACHE/"engine2"
WINDOW = 12

def segments(text):
    for part in re.split(r"[.!?\n]+",unicodedata.normalize("NFC",text)):
        if re.search(r"https?://|www\.|@|[<>{}=]",part): continue
        words=WORD.findall(part)
        if 3<=len(words)<=60 and all(len(w)<=48 for w in words):
            yield " ".join(words)

def conversation():
    panels=defaultdict(list)
    train=[]
    with gzip.open(LAB/"oasst.gz","rt",encoding="utf-8") as f:
        for line in f:
            m=json.loads(line)
            if m["lang"] not in ("de","en") or m["deleted"] or m["synthetic"] or not m.get("review_result"):continue
            labels=m.get("labels") or {}
            flags=dict(zip(labels.get("name",[]),labels.get("value",[])))
            if any(flags.get(k,0)>.1 for k in ("pii","spam","hate_speech","sexual_content")):continue
            split=int(digest(m["message_tree_id"])[:8],16)%12
            lines=list(segments(m["text"]))
            if split>=2:train.extend(lines);continue
            if m["role"]!="prompter" or not lines:continue
            sentence=max(lines,key=lambda s:len(s.split()))
            words=sentence.split()
            if len(words)<5:continue
            i=2+int(digest(m["message_id"])[:8],16)%(len(words)-3)
            group="chat-"+m["lang"]
            case=Case(" ".join(words[:i]),words[i],words[i+1],group)
            panels[split,group].append((digest(m["message_tree_id"]),case,sentence.lower()))
    for key,rows in panels.items():
        seen=set();unique=[]
        for tree,c,s in sorted(rows,key=lambda r:r[0]):
            if tree in seen:continue
            unique.append((c,s));seen.add(tree)
        panels[key]=unique[:200]
    return train,panels

def main():
    LAB.mkdir(exist_ok=True)
    public,panels=conversation()
    splits={}
    for i,name in enumerate(("test","dev")):
        cs=[c for lang in ("de","en") for c,_ in panels[i,"chat-"+lang]]
        cs+=(cases() if name=="test" else mono("de",360,440)+mono("en",360,440)+mixed(260,300))
        splits[name]=[vars(c) for c in cs]
    (LAB/"panels.json").write_text(json.dumps(splits,ensure_ascii=False),encoding="utf-8")
    excluded={s for rows in panels.values() for _,s in rows}
    initial=[]
    for name in ("cv-de.txt.bz2","tatoeba-eng-cc0.tsv.bz2","tatoeba-eng-sample.tsv.bz2","tatoeba-deu-sample.tsv.bz2"):
        for l in bz2.decompress((APP/"data"/name).read_bytes()).decode().splitlines():
            initial.extend(segments(l.split("\t")[2] if "tsv" in name else l))
    credits=defaultdict(list)
    for lang in ("deu","eng"):
        file=CACHE/"phase3"/f"{lang}-detailed.tsv.bz2"
        def owned():
            with bz2.open(file,"rt",encoding="utf-8") as f:
                for l in f:
                    fields=l.rstrip("\n").split("\t")
                    if len(fields)!=6 or fields[3] in ("",r"\N") or not 3<=len(fields[2].split())<=32:continue
                    yield hashlib.sha256(fields[0].encode()).digest(),fields[0],fields[2],fields[3]
        for _,idx,s,author in heapq.nsmallest(220000,owned()):
            initial.extend(segments(s));credits[author].append(int(idx))
    with (LAB/"credits.txt").open("w",encoding="utf-8") as f:
        print("Additional Tatoeba sentences. Author followed by sentence IDs. Each source: https://tatoeba.org/sentences/show/ID. Default CC BY 2.0 FR. Sentences normalized and used for language model training.",file=f)
        for author,ids in sorted(credits.items()):print(author," ".join(map(str,sorted(ids))),sep="\t",file=f)
    seen=set(excluded)
    with gzip.open(LAB/"train.txt.gz","wt",encoding="utf-8",newline="\n") as f:
        for s in initial+public:
            if s.lower() not in seen:
                print(s,file=f);seen.add(s.lower())
        for _ in range(10):f.write((APP/"data/everyday.txt").read_text(encoding="utf-8").strip()+"\n")
    print("unique training segments",len(seen)-len(excluded),{k:dict(Counter(c["group"] for c in v)) for k,v in splits.items()})

if __name__=="__main__":main()

