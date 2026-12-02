"""Reference ranker. Dense probabilities are computed once per committed context."""
import bisect
import json
from collections import Counter, defaultdict
from functools import lru_cache
import numpy as np
import onnxruntime as rt
from wordfreq import top_n_list, word_frequency
from data import LAB, WORD, training

def top(prob,ids,k=3):
    ids=np.asarray(ids,dtype=np.int32)
    if not len(ids):return []
    # Vocabulary IDs are assigned in alphabetical order; break equal-score ties by ID.
    order=np.lexsort((ids,-prob[ids]))[:k]
    return ids[order].tolist()

class Engine:
    def __init__(self):
        seqs=[WORD.findall(s.lower()) for s in training()]
        self.uni=Counter(w for row in seqs for w in row)
        freq=Counter()
        for lang in ("de","en"):
            for w in top_n_list(lang,50000):
                if WORD.fullmatch(w):
                    freq[w]+=word_frequency(w,lang)
        self.words=sorted(set(self.uni)|set(freq))
        self.ids={w:i for i,w in enumerate(self.words)}
        self.base=self.vector(self.uni)
        self.broad=self.vector(freq)
        bigrams=defaultdict(Counter)
        trigrams=defaultdict(Counter)
        for row in seqs:
            ids=[self.ids[w] for w in row]
            for i in range(1,len(ids)):
                bigrams[ids[i-1]][ids[i]]+=1
                if i>=2:trigrams[ids[i-2],ids[i-1]][ids[i]]+=1
        self.bi=self.pack_counts(bigrams)
        self.tri=self.pack_counts(trigrams)
        self.neural_vocab=json.loads((LAB/"vocab.json").read_text(encoding="utf-8"))
        self.neural_ids={w:i for i,w in enumerate(self.neural_vocab)}
        self.neural_surface=np.array([self.ids[w] for w in self.neural_vocab[2:]])
        opts=rt.SessionOptions()
        opts.intra_op_num_threads=2
        opts.inter_op_num_threads=1
        self.session=rt.InferenceSession(str(LAB/"context.onnx"),sess_options=opts,providers=["CPUExecutionProvider"])

    def vector(self,counts):
        raw=np.array([counts.get(w,0) for w in self.words],dtype=np.float64)
        return raw/raw.sum()

    @staticmethod
    def pack_counts(grams):
        out={}
        for ctx,row in grams.items():
            n=len(row)
            d=n+sum(row.values())
            out[ctx]=(n/d,np.fromiter(row,dtype=np.int32),np.array(list(row.values()),dtype=np.float64)/d)
        return out

    def lexical(self,history):
        vec=self.base
        a,b=([-1,-1]+[self.ids.get(w,-1) for w in history])[-2:]
        for entry in (self.bi.get(b),self.tri.get((a,b))):
            if entry is not None:
                decay,ids,prob=entry
                vec=vec*decay
                vec[ids]+=prob
        return vec

    def neural_input(self,history):
        return np.array([([0]*6+[self.neural_ids.get(w,1) for w in history[-6:]])[-6:]],dtype=np.int64)

    def blended(self,history,wide):
        logits=self.session.run(None,{"history":self.neural_input(history)})[0][0,2:]
        weights=np.exp(logits.astype(np.float64)-float(logits.max()))
        prob=.75*wide
        prob[self.neural_surface]+=.25*weights/weights.sum()
        return prob

    @lru_cache(maxsize=4096)
    def span(self,prefix):
        return np.arange(bisect.bisect_left(self.words,prefix),bisect.bisect_left(self.words,prefix+chr(0x10ffff)),dtype=np.int32)

    def query(self,vec,prefix=""):
        ids=self.span(prefix)
        return [self.words[i] for i in top(vec,ids[vec[ids]>0])]

    def fuzzy(self,vec,prefix,layout):
        candidates={}
        for p,weight in alternatives(prefix,layout).items():
            for i in top(vec,self.span(p)):
                candidates[i]=max(candidates.get(i,0.),vec[i]*weight)
        ordered=sorted(candidates,key=lambda i:(-candidates[i],i))
        return [self.words[i] for i in ordered[:3] if candidates[i]>0]

def alternatives(prefix,layout):
    result={prefix:1.0}
    rows=("qwertzuiopü","asdfghjklöä","yxcvbnm") if layout=="de" else ("qwertyuiop","asdfghjkl","zxcvbnm")
    for pos,c in enumerate(prefix):
        for row in rows:
            if c in row:
                index=row.index(c)
                for other in row[max(index-1,0):index+2]:
                    if other!=c:result[prefix[:pos]+other+prefix[pos+1:]]=.12
    return result

def combine(proposal,lex):
    return list(dict.fromkeys(([proposal] if proposal else [])+lex))[:3]

