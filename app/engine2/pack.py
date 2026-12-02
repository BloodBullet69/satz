"""Absolute-discount backoff pack with continuation counts and sparse four-gram histories."""
import gzip
import json
import struct
from collections import Counter
from itertools import groupby
import numpy as np
from wordfreq import top_n_list, word_frequency
from corpus import LAB, WORD

def rows():
    with gzip.open(LAB/"train.txt.gz","rt",encoding="utf-8") as f:
        for line in f:yield line.split()

def main():
    unigrams=Counter();caps=Counter();low=Counter();freq=Counter()
    for seq in rows():
        unigrams.update(w.lower() for w in seq)
        for w in seq[1:]:(caps if w==w.capitalize() else low)[w.lower()]+=1
    for lang in ("de","en"):
        for w in top_n_list(lang,105000):
            if WORD.fullmatch(w):freq[w]+=word_frequency(w,lang)
    # Java's UTF-16 binary search must see exactly this collation.
    words=sorted(set(unigrams)|set(freq),key=lambda w:w.encode("utf-16-be"))
    ids={w:i for i,w in enumerate(words)};mask=(1<<20)-1
    assert len(words)<mask
    bi,tri,quad=Counter(),Counter(),Counter()
    for seq in rows():
        s=[ids[w.lower()] for w in seq]
        for i in range(1,len(s)):
            k=s[i-1]<<20|s[i];bi[k]+=1
            if i>=2:
                k=s[i-2]<<40|k;tri[k]+=1
                if i>=3:quad[s[i-3]<<60|k]+=1
    continuations=Counter(words[k&mask] for k in bi)
    vocab=json.loads((LAB/"vocab2.json").read_text(encoding="utf-8"))
    with (LAB/"wide.pack").open("wb") as f:
        def nums(kind,values):f.write(np.asarray(values,dtype=kind).tobytes())
        def integer(n):f.write(struct.pack(">i",n))
        integer(len(words))
        for w in words:
            b=w.encode();f.write(struct.pack(">H?",len(b),caps[w]>=2 and caps[w]>2*low[w]));f.write(b)
        def vector(counts):
            x=np.array([counts[w] for w in words],dtype=np.float64);assert x.sum()>0;return x/x.sum()
        nums(">f4",.40*vector(unigrams)+.60*vector(continuations));nums(">f4",vector(freq))
        integer(len(vocab)-2);nums(">i4",[ids[w] for w in vocab[2:]])
        header=f.tell();integer(0);integer(0);m=n=0
        for order,table,min_count in ((2,bi,1),(3,tri,2),(4,quad,4)):
            for history,g in groupby(sorted(table),lambda k:k>>20):
                group=list(g);total=sum(table[k] for k in group)
                if total<min_count:continue
                k=history
                if order==3:k=((history>>20)+1)<<32|(history&mask)
                if order==4:k=(1<<60)|history
                counts=np.array([table[t] for t in group])
                discount=.72 if order==2 else .85
                weights=(counts-discount)/total
                f.write(struct.pack(">qfi",k,1-weights.sum(),len(group)))
                nums(">i4",[t&mask for t in group]);nums(">f4",weights)
                m+=1;n+=len(group)
            table.clear()
        f.seek(header);integer(m);integer(n)
    print("words",len(words),"histories",m,"edges",n,flush=True)
if __name__=="__main__":main()

