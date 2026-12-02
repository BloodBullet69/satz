"""Build a local research pack and paired Android parity vectors from the reference engine."""
import struct
import numpy as np
from data import LAB, WORD, cases
from engine import Engine
def main():
    e=Engine()
    with (LAB/"lex.bin").open("wb") as f:
        def integer(v):f.write(struct.pack(">i",v))
        integer(len(e.words))
        for w in e.words:
            enc=w.encode("utf-8");integer(len(enc));f.write(enc)
        for vec in (e.base,e.broad):f.write(vec.astype(">f8").tobytes())
        integer(len(e.neural_surface));f.write(e.neural_surface.astype(">i4").tobytes())
        rows=[(k,v) for k,v in e.bi.items()]+[((a+1)<<32 | b,v) for (a,b),v in e.tri.items()]
        rows.sort(key=lambda pair:pair[0])
        integer(len(rows));integer(sum(len(v[1]) for _,v in rows))
        for key,(decay,ids,prob) in rows:
            f.write(struct.pack(">qdi",key,decay,len(ids)))
            f.write(ids.astype(">i4").tobytes());f.write(prob.astype(">f8").tobytes())
    lines=[]
    groups={}
    for c in cases():
        n=groups.get(c.group,0);groups[c.group]=n+1
        if n>=20:continue
        history=WORD.findall(c.context.lower())
        a,b=[e.ids.get(w,-1) for w in history[-2:]]
        prefix=c.word[:2].lower() if n%2 else ""
        vec=e.blended(history,.82*e.lexical(history)+.18*e.broad)
        expected=",".join(str(e.ids[w]) for w in e.query(vec,prefix))
        inputs=",".join(map(str,e.neural_input(history)[0]))
        lines.append("\t".join((str(a),str(b),inputs,prefix,expected)))
    (LAB/"parity.tsv").write_text("\n".join(lines)+"\n",encoding="utf-8")
    print("Lexicon",len(e.words),"probe cases",len(lines))
if __name__=="__main__":main()

