"""Freeze a separate, previously unreplayed emulator panel before inspecting IME suggestions."""
from collections import defaultdict
import gzip
import json
from pathlib import Path
import re
import sys
from corpus import LAB, digest, mixed, mono, segments
from evaluate import corrupt

def conversational():
    with gzip.open(LAB/"oasst.gz","rt",encoding="utf-8") as source:
        for line in source:
            m=json.loads(line)
            if int(digest(m["message_tree_id"])[:8],16)%12 or m["lang"] not in ("de","en"):continue
            if m["role"]!="prompter" or m["deleted"] or m["synthetic"] or not m.get("review_result"):continue
            labels=m.get("labels") or {};flags=dict(zip(labels.get("name",[]),labels.get("value",[])))
            if any(flags.get(k,0)>.1 for k in ("pii","spam","hate_speech","sexual_content")):continue
            for sentence in segments(m["text"]):
                words=sentence.split()
                for i in range(2,len(words)):
                    yield "chat-"+m["lang"]," ".join(words[max(0,i-12):i]),words[i].lower(),m["message_tree_id"]

def main(out):
    old=json.loads((LAB/"panels.json").read_text(encoding="utf-8"))
    seen={(c["context"].lower(),c["word"].lower()) for cs in old.values() for c in cs}
    rows=list(conversational())
    for c in mono("de",500,1100)+mono("en",500,1100)+mixed(0,900):
        rows.append((c.group,c.context,c.word.lower(),digest(c.context)))
    by=defaultdict(list)
    for g,h,w,tree in rows:
        if (h.lower(),w) in seen or not re.search(r"(?:^| )[a-z]{2,9}$",h):continue
        if not re.fullmatch(r"[a-z]{3}[a-zäöüß]{1,18}",w):continue
        ident=digest(h+"|"+w)[:16];by[g].append((digest("nov23-independent|"+ident),ident,h,w,tree))
    used=set()
    counts={}
    for study,size in (("live",8),("effort",4),("damaged",4)):
        with (out/("fresh-"+study+".tsv")).open("w",encoding="utf-8",newline="\n") as f:
            counts[study]={}
            for g,items in sorted(by.items()):
                trees=set();words=set()
                for _,ident,h,w,tree in sorted(items):
                    if ident in used or w in words or tree in trees:continue
                    if study=="effort" and not re.fullmatch(r"[a-z]{4,16}",w):continue
                    if study=="damaged":
                        if len(w)<5:continue
                        p=corrupt(w,{"context":h,"group":g})
                        if p==w[:4] or not re.fullmatch(r"[a-z]{3,5}",p):continue
                        print(g,h,w,p,sep="\t",file=f)
                    else:print(ident,g,h,w,sep="\t",file=f)
                    used.add(ident);words.add(w);trees.add(tree)
                    if len(trees)==size:break
                counts[study][g]=len(trees)
    print(counts)
    if any(len(group)!=6 or min(group.values())!=max(group.values()) for group in counts.values()):
        raise ValueError("Unbalanced study")
if __name__=="__main__":main(Path(sys.argv[1]))
