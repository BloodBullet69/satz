"""Frozen replay units and public-data paths. Targets are never passed to a predictor."""
import csv
import hashlib
import io
import os
import re
import zipfile
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CACHE = Path(os.environ.get("KEYBOARD_CACHE", ROOT.parents[1] / "work"))
LAB = CACHE / "phase2"
RESULTS = ROOT / "results"
WORD = re.compile(r"[^\W\d_]+(?:['’][^\W\d_]+)*")

def digest(value):
    return hashlib.sha256(value.encode("utf-8")).hexdigest()

def sentences(lang, split):
    path = CACHE / f"{lang}-{split}.conllu"
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.startswith("# text = "):
            yield line[9:]

def training():
    for lang in ("de", "en"):
        yield from sentences(lang, "train")

@dataclass(frozen=True)
class Case:
    context: str
    word: str
    second: str
    group: str
    @property
    def id(self):
        return digest(self.group + "|" + self.context + "|" + self.word)[:20]

def mono(lang,start=200,stop=360):
    seen = {s.casefold() for s in training()}
    eligible = []
    for s in sentences(lang,"test"):
        if s.casefold() in seen:
            continue
        seen.add(s.casefold())
        words = list(WORD.finditer(s))
        positions = [i for i in range(3,len(words)) if s[words[i-1].end():words[i].start()]==" "]
        if positions:
            i = min(positions,key=lambda j:digest(s+"|"+str(j)))
            second = ""
            if i+1<len(words) and s[words[i].end():words[i+1].start()]==" ":
                second = words[i+1].group()
            eligible.append((digest(s),Case(s[:words[i].start()].rstrip(),words[i].group(),second,lang)))
    # Phase 1 used indices 0..199.
    return [case for _,case in sorted(eligible,key=lambda v:v[0])[start:stop]]

def mixed(start=100,stop=200):
    groups = defaultdict(list)
    with zipfile.ZipFile(CACHE/"mixed.zip") as archive:
        stream = io.TextIOWrapper(archive.open("Manu_corpus_collapsed.csv"),encoding="utf-8")
        for r in csv.DictReader(stream):
            groups[r["source"],r["sen_id"],r["sen_num"]].append((r["token"],r["categ"]))
    pool = defaultdict(dict)
    for tokens in groups.values():
        for i in range(3,len(tokens)):
            source,dest = tokens[i-1][1],tokens[i][1]
            if {source,dest} != {"D","E"} or not all(WORD.fullmatch(t[0]) for t in tokens[i-2:i+1]):
                continue
            ctx = " ".join(t[0] for t in tokens[:i])
            w = tokens[i][0]
            second = tokens[i+1][0] if i+1<len(tokens) and WORD.fullmatch(tokens[i+1][0]) else ""
            direction = "de-en" if source=="D" else "en-de"
            pool[direction].setdefault((ctx,w.lower()),Case(ctx,w,second,direction))
            break
    out=[]
    for group in ("de-en","en-de"):
        keys=sorted(pool[group],key=lambda k:digest("|".join(k)))
        out.extend(pool[group][k] for k in keys[start:stop])
    return out

def cases():
    return mono("de")+mono("en")+mixed()

