"""Frozen balanced live replay, restricted to unambiguous letter keys on both IMEs."""
import json,re,sys
from pathlib import Path
from corpus import LAB, digest
def main(out):
    by={}
    for c in json.loads((LAB/"panels.json").read_text(encoding="utf-8"))["test"]:
        h=c["context"].strip();w=c["word"].lower()
        match=re.search(r"(?:^| )([a-z]{2,9})$",h)
        if not match or len(w)<4 or not re.fullmatch("[a-z]{3}",w[:3]):continue
        ident=digest(h+"|"+w)[:16]
        by.setdefault(c["group"],[]).append((ident,h,w))
    with Path(out).open("w",encoding="utf-8",newline="\n") as f:
        for group,rows in sorted(by.items()):
            for idx,h,w in sorted(rows)[:12]:print(idx,group,h,w,sep="\t",file=f)
def detailed(out):
    from evaluate import corrupt
    with Path(out).open("w",encoding="utf-8",newline="\n") as f:
        for case in json.loads((LAB/"panels.json").read_text(encoding="utf-8"))["test"]:
            w=case["word"].lower()
            if len(w)<5:continue
            prefix=corrupt(w,case)
            if prefix!=w[:4]:print(case["group"],case["context"].replace("\t"," "),w,prefix,sep="\t",file=f)

if __name__=="__main__":
    main(sys.argv[1])
    if len(sys.argv)>2:detailed(sys.argv[2])

