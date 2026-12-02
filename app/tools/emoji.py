"""Rebuild bilingual Android emoji search from pinned Unicode source data."""
import hashlib
import json
from pathlib import Path
import re
import sys
import urllib.request

cache=Path(sys.argv[1])
cache.mkdir(parents=True,exist_ok=True)
root="https://raw.githubusercontent.com/unicode-org/cldr-json/47.0.0/cldr-json"
sources=[
    ("emoji-test.txt","https://unicode.org/Public/emoji/16.0/emoji-test.txt","24f0c534e86cf142e2496953e8f0e46a3e702392911eddcd29c6cced85139697"),
    ("emoji-en.json",f"{root}/cldr-annotations-full/annotations/en/annotations.json","2405d3f2e4c5812a4faf93d965630246269e0177ce907d863c7d6bb197e957c1"),
    ("emoji-de.json",f"{root}/cldr-annotations-full/annotations/de/annotations.json","1071d9ccbcad11b9c02f05fa5a2d5f42feddb0cb177d20132e40ac988d14c3af"),
    ("derived-en.json",f"{root}/cldr-annotations-derived-full/annotationsDerived/en/annotations.json","8ebc16e27adf6c555c9ce467335cee8fc9416e5d8646a91bd4eacbb450ebee22"),
    ("derived-de.json",f"{root}/cldr-annotations-derived-full/annotationsDerived/de/annotations.json","5ee716dda7bba385b709752c4ab33cc72da2654a17aa2b809a3941ca3875121f"),
]
tables={"de":{},"en":{}}
for name,url,digest in sources:
    path=cache/name
    if not path.exists():
        urllib.request.urlretrieve(url,path)
    raw=path.read_bytes()
    if hashlib.sha256(raw).hexdigest()!=digest:
        raise ValueError(f"Unexpected source digest for {name}")
    if name.endswith(".json"):
        lang=name[-7:-5]
        table=next(iter(json.loads(raw).values()))["annotations"]
        tables[lang].update({k.replace("\ufe0f",""):v for k,v in table.items()})
rows=[]
for line in (cache/"emoji-test.txt").read_text(encoding="utf-8").splitlines():
    if line.startswith("# group: "):group=line.removeprefix("# group: ")
    match=re.match(r"^([0-9A-F ]+);\s*fully-qualified\s*#\s*\S+\s+E[\d.]+\s+(.+)$",line)
    if not match:continue
    glyph="".join(chr(int(x,16)) for x in match[1].split())
    keywords=[]
    for table in (tables["en"],tables["de"]):
        entry=table.get(glyph.replace("\ufe0f",""),{})
        keywords.extend(entry.get("tts",[])+entry.get("default",[]))
    local=tables["de"].get(glyph.replace("\ufe0f",""),{}).get("tts",[""])[0]
    rows.append("\t".join((glyph,match[2]," ".join(dict.fromkeys(keywords)),group,local)))
assert len(rows)==3781
(Path(__file__).resolve().parents[1]/"assets/emoji.tsv").write_text("\n".join(rows)+"\n",encoding="utf-8",newline="\n")
