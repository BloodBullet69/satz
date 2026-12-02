"""Dry-run correction rule on clean words and single horizontal substitutions. No editor writes."""
import json
from collections import Counter
from data import RESULTS, WORD, cases, digest
from engine import Engine, alternatives

def propose(typed,layout,e,vec):
    if len(typed)<4 or typed in e.ids:return typed
    candidates=[w for w in alternatives(typed,layout) if w!=typed and w in e.ids]
    candidates.sort(key=lambda w:(-vec[e.ids[w]],w))
    if not candidates:return typed
    best=vec[e.ids[candidates[0]]]
    second=vec[e.ids[candidates[1]]] if len(candidates)>1 else 0
    return candidates[0] if best>=.005 and best>=20*second else typed

def main():
    e=Engine();scores={}
    for c in cases():
        history=WORD.findall(c.context.lower())
        vec=e.blended(history,.82*e.lexical(history)+.18*e.broad)
        w=c.word.lower()
        layout="de" if c.group in ("de","de-en") else "en"
        row=scores.setdefault(c.group,Counter())
        row["clean"]+=1
        row["false_changes"]+=propose(w,layout,e,vec)!=w
        edits=[p for p in alternatives(w,layout) if p!=w]
        if len(w)>=4 and edits:
            typed=edits[int(digest(c.id+"error")[:8],16)%len(edits)]
            result=propose(typed,layout,e,vec)
            row["noisy"]+=1;row["corrected"]+=result==w
            row["wrong_replacements"]+=result not in (typed,w)
    (RESULTS/"correction.json").write_text(json.dumps(scores,indent=2),encoding="utf-8")
    print(scores)
if __name__=="__main__":main()

