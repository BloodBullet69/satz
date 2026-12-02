"""Generate the test-APK-only word pairs from the two unmodified LibreOffice references."""
from pathlib import Path
import hashlib
import re
import sys
import xml.etree.ElementTree as ET

cache,output=map(Path,sys.argv[1:])
ns="{http://openoffice.org/2001/block-list}"
hashes={"de":"83a1a1e44f932ac76b528a9af3559a60284f3ec6e734cb7b5888b5440788dd22",
        "en":"e7e3591f3809c0d6dd118a4806882aaab6816766e8d1c09bfddd42a170ceddf3"}
with output.open("w",encoding="utf-8",newline="\n") as out:
    for lang,digest in hashes.items():
        raw=(cache/(lang+"-test.xml")).read_bytes()
        if hashlib.sha256(raw).hexdigest()!=digest:raise ValueError("Unexpected "+lang+" reference")
        pairs=set()
        for row in ET.fromstring(raw):
            a=row.get(ns+"abbreviated-name","");b=row.get(ns+"name","")
            if all(re.fullmatch(r"[a-zäöüß]{3,24}",w.lower()) for w in (a,b)) and a.lower()!=b.lower():
                pairs.add((a,b))
        for a,b in sorted(pairs):print(lang,a,b,sep="\t",file=out)

