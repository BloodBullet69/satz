"""Build the installable app's corpus-specific assets, separate from the research packs."""
import bz2, collections, json, struct, sys
from pathlib import Path
import numpy as np
from wordfreq import top_n_list, word_frequency
APP=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(APP.parent/"src"))
from data import WORD
import train
def source():
    def read(name):return bz2.decompress((APP/"data"/name).read_bytes()).decode().splitlines()
    yield from read("cv-de.txt.bz2")
    for s in read("tatoeba-eng-cc0.tsv.bz2"):yield s.split("\t")[2]
    for lang in ("deu","eng"):
        for s in read(f"tatoeba-{lang}-sample.tsv.bz2"):yield s.split("\t")[2]
    for _ in range(10):yield from (APP/"data/everyday.txt").read_text(encoding="utf-8").splitlines()

def main():
    assets=APP/"assets"
    train.main(source,assets)
    unigram=collections.Counter();caps=collections.Counter();lower=collections.Counter()
    bi=collections.defaultdict(collections.Counter);tri=collections.defaultdict(collections.Counter)
    for line in source():
        surface=WORD.findall(line)
        ws=[w.lower() for w in surface];unigram.update(ws)
        for i in range(1,len(ws)):
            w=ws[i]
            (caps if surface[i]==w.capitalize() else lower)[w]+=1
            bi[ws[i-1]][w]+=1
            if i>=2:tri[ws[i-2],ws[i-1]][w]+=1
    freq=collections.Counter()
    for lang in ("de","en"):
        for w in top_n_list(lang,55000):
            if WORD.fullmatch(w):freq[w]+=word_frequency(w,lang)
    words=sorted(set(unigram)|set(freq));ids={w:i for i,w in enumerate(words)}
    vocab=json.loads((assets/"vocab.json").read_text(encoding="utf-8"))
    rows=[(ids[k],v) for k,v in bi.items()]+[(((ids[a]+1)<<32)|ids[b],v) for (a,b),v in tri.items() if sum(v.values())>=2]
    with (assets/"lex.pack").open("wb") as f:
        def ints(*ns):f.write(struct.pack(">"+"i"*len(ns),*ns))
        ints(len(words))
        for w in words:
            b=w.encode();f.write(struct.pack(">HB",len(b),caps[w]>=2 and caps[w]>2*lower[w]));f.write(b)
        for values in (unigram,freq):
            x=np.array([values[w] for w in words]);f.write((x/x.sum()).astype(">f4").tobytes())
        ints(len(vocab)-2);f.write(np.array([ids[w] for w in vocab[2:]],dtype=">i4").tobytes())
        ints(len(rows),sum(len(v) for _,v in rows))
        for k,r in sorted(rows):
            n=len(r);d=n+sum(r.values());f.write(struct.pack(">qfi",k,n/d,n))
            f.write(np.array([ids[w] for w in r],dtype=">i4").tobytes())
            f.write((np.array(list(r.values()))/d).astype(">f4").tobytes())
    (assets/"vocab.json").unlink()
    print("Lexicon",len(words),"contexts",len(rows),flush=True)
if __name__=="__main__":main()

