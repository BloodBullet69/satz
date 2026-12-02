"""Mine public, in-sentence language changes and test a writer-supported count adapter."""
from collections import Counter, defaultdict
from functools import lru_cache
import gzip
import json
from pathlib import Path
import re
import sys

from wordfreq import zipf_frequency

from switch_transcripts import LAB, Pack, evaluate, np
from corpus import segments, digest


@lru_cache(maxsize=100000)
def marker(word):
    if len(word)<2 or not word.isalpha():
        return ""
    de,en=(zipf_frequency(word,lang) for lang in ("de","en"))
    if max(de,en)<3 or abs(de-en)<1.25:
        return ""
    return "de" if de>en else "en"


def partition(writer,tree):
    # Keep both the author and the conversation out of the opposing partition.
    # Honor the tree assignment used for initial language-model training as well.
    a=int(digest(writer)[:8],16)%5
    t=int(digest(tree)[:8],16)%12
    if a>=1 and t>=2:return "train"
    if a==0 and t<2:return "held"
    return None


def passages():
    with gzip.open(LAB/"oasst.gz","rt",encoding="utf-8") as file:
        for line in file:
            row=json.loads(line)
            if row["lang"] not in ("de","en") or row["deleted"] or row["synthetic"] or not row.get("review_result"):continue
            labels=row.get("labels") or {}
            flags=dict(zip(labels.get("name",[]),labels.get("value",[])))
            if any(flags.get(k,0)>.1 for k in ("pii","spam","hate_speech","sexual_content")):continue
            writer,tree=row["user_id"],row["message_tree_id"]
            if not writer or not tree:continue
            split=partition(writer,tree)
            if not split or re.search(r"https?://|www\.|@|[<>{}=`]",row["text"]):continue
            for sentence in segments(row["text"]):
                bits=sentence.split()
                tags=[marker(w.lower()) for w in bits]
                for i in range(2,len(bits)-1):
                    target=tags[i];source=tags[i-1]
                    if not source or not target or target==source or tags[i+1]!=target:continue
                    if source not in tags[max(0,i-5):i-1]:continue
                    # Restrict to lowercase surface forms to reduce proper-name confusion.
                    if not bits[i].islower() or not bits[i+1].islower():continue
                    yield split,writer,tree,source+"-"+target,bits,i


def prepare(pack):
    evidence=defaultdict(set)
    held=[];audit=defaultdict(list);counts=Counter();writers=defaultdict(set);trees=defaultdict(set)
    seen=set()
    for split,writer,tree,group,bits,i in passages():
        fingerprint=(split,writer," ".join(bits).lower(),i)
        if fingerprint in seen:continue
        seen.add(fingerprint)
        context=" ".join(bits[:i]);word=bits[i].lower()
        key=split+"-"+group
        counts[key]+=1;writers[key].add(writer);trees[key].add(tree)
        audit[key].append((digest(tree+"|"+context+"|"+word),bits[max(0,i-5):i]+["|"]+bits[i:i+4]))
        if split=="held":
            held.append((group,context,word))
            continue
        target=pack.ids.get(word,-1)
        if target<0:continue
        for length in (1,2):
            anchor=tuple(pack.ids.get(w.lower(),-1) for w in bits[i-length:i])
            if min(anchor)>=0:evidence[anchor,target].add(writer)
    histories=defaultdict(list)
    for (anchor,target),people in evidence.items():
        if len(people)>=2:histories[anchor].append((target,len(people)))
    model={}
    for anchor,items in histories.items():
        indices,weights=zip(*sorted(items))
        model[anchor]=(np.array(indices),np.array(weights)/(8+sum(weights)))
    stats={key:{"events":n,"writers":len(writers[key]),"trees":len(trees[key])} for key,n in sorted(counts.items())}
    return stats,model,held,audit


if __name__=="__main__":
    pack=Pack(LAB/"wide.pack",False)
    stats,model,held,audit=prepare(pack)
    if "--audit" in sys.argv:
        for key,rows in sorted(audit.items()):
            print(key)
            for _,snippet in sorted(rows)[:12]:print(" ".join(snippet))
    else:
        rows=json.loads((LAB/"panels.json").read_text(encoding="utf-8"))["dev"]
        dev=[(r["group"],r["context"],r["word"]) for r in rows]
        print(json.dumps({"events":stats,"contexts":len(model),"edges":sum(len(r[0]) for r in model.values()),
            "columns":"boundary_cases,hits,prefix1_cases,hits,prefix2_cases,hits",
            "development":evaluate(dev,pack,model,[0,.02,.08,.2]),
            "writer_and_tree_disjoint":evaluate(held,pack,model,[0,.08]) if held else {}},indent=2))
