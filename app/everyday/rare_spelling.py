"""Freeze literal fidelity probes from public held-out conversations, outside Git and the APK."""
from collections import defaultdict
import gzip
import json
from pathlib import Path
import re
import sys

sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"engine2"))
from corpus import LAB, WORD, digest
from evaluate import Pack

def freeze(output):
    vocabulary=Pack(LAB/"wide.pack",False).ids
    authors=defaultdict(set)
    examples={}
    with gzip.open(LAB/"oasst.gz","rt",encoding="utf-8") as data:
        for line in data:
            row=json.loads(line)
            if row["lang"] not in ("de","en") or int(digest(row["message_tree_id"])[:8],16)%12:continue
            if row["deleted"] or row["synthetic"] or not row.get("review_result"):continue
            text=row["text"]
            if re.search(r"https?://|www\.|@|[<>{}=]",text):continue
            for match in WORD.finditer(text):
                literal=match.group()
                if not re.fullmatch("[a-zäöüß]{4,24}",literal.lower()) or literal.lower() in vocabulary:continue
                key=(row["lang"],literal.lower())
                authors[key].add(row["user_id"])
                choice=digest(row["message_id"]+"|"+str(match.start()))
                if key not in examples or choice<examples[key][0]:
                    history=" ".join(text[:match.start()].split())[-192:]
                    examples[key]=(choice,history,literal)
    groups=defaultdict(list)
    for key,(_,history,literal) in examples.items():
        group=key[0]+("-several" if len(authors[key])>1 else "-single")
        groups[group].append((digest("satz:rare:"+key[1]),history,literal))
    with output.open("w",encoding="utf-8",newline="\n") as out:
        for group,rows in sorted(groups.items()):
            for _,history,literal in sorted(rows)[:240]:
                print(group,history,literal,sep="\t",file=out)

if __name__=="__main__":freeze(Path(sys.argv[1]))
