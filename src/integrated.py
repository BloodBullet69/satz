"""A single-pass German specialist blended with the bilingual core after each word."""
import json
import struct
from collections import Counter,defaultdict
import numpy as np
import gguf
import onnxruntime as rt
import sentencepiece as spm
from wordfreq import word_frequency
from data import LAB, RESULTS, WORD, cases, mono, mixed, digest
from engine import Engine, alternatives

class SpecialistBlend:
    def __init__(self,e):
        reader=gguf.GGUFReader(str(LAB/"de-q8.gguf"))
        self.sp=spm.SentencePieceProcessor(model_proto=bytes(reader.fields["keyboardlm.ext_tokenizer_data"].contents()))
        pairs=[]
        for i in range(len(self.sp)):
            p=self.sp.id_to_piece(i)
            if p.endswith("▁") and WORD.fullmatch(p[:-1]) and p[:-1].lower() in e.ids:
                pairs.append((i,e.ids[p[:-1].lower()]))
        self.token,self.dst=np.array(pairs,dtype=np.int32).T
        opts=rt.SessionOptions();opts.intra_op_num_threads=2;opts.inter_op_num_threads=1
        self.session=rt.InferenceSession(str(LAB/"de33-int8.onnx"),sess_options=opts,providers=["CPUExecutionProvider"])

    def features(self,context,h):
        # A weak prior controls the specialist; both lexical languages always stay active.
        ratios=[np.clip(np.log((word_frequency(w,"de")+1e-8)/(word_frequency(w,"en")+1e-8)),-5,5) for w in h[-4:]]
        prior=1/(1+np.exp(-np.mean(ratios))) if ratios else .5
        alpha=.45*prior if prior>=.30 else 0.
        ids=[self.sp.bos_id()]+self.sp.encode(context)[-31:]
        return float(alpha),ids+[0]*(32-len(ids)),len(ids)-1

    def blend(self,core,features):
        alpha,ids,last=features
        if not alpha:return core
        logits=self.session.run(None,{"tokens":np.array([ids],dtype=np.int64),"last":np.array([last],dtype=np.int64)})[0][0,self.token].astype(np.float64)
        weights=np.exp(logits-logits.max());weights/=weights.sum()
        output=(1-alpha)*core
        np.add.at(output,self.dst,alpha*weights)
        return output

def main():
    e=Engine();model=SpecialistBlend(e)
    references={}
    for file in ("strip-reference","bilingual-reference"):
        references.update(json.loads((RESULTS/(file+".json")).read_text(encoding="utf-8")))
    device=[];counts=Counter();report={}
    for name,pool in [("main",cases()),("followup",mono("de",360,440)+mono("en",360,440)+mixed(200,260)),
                      ("commercial_controls",mono("en",440,600)+mono("de",440,580)+mixed(260,328))]:
        summary=defaultdict(Counter)
        for c in pool:
            if name=="commercial_controls" and c.id not in references:continue
            h=WORD.findall(c.context.lower());target=c.word.lower()
            broad=.82*e.lexical(h)+.18*e.broad;core=e.blended(h,broad)
            features=model.features(c.context,h);vec=model.blend(core,features)
            row=summary[c.group];row["n"]+=1;row["routed"]+=features[0]>0
            boundary=e.query(vec);ref=e.query(core)
            row["base_boundary"]+=target in ref;row["boundary"]+=target in boundary
            row["boundary_gain"]+=target in boundary and target not in ref
            row["boundary_loss"]+=target not in boundary and target in ref
            row["letters"]+=len(target)
            for i in range(len(target)-1):
                if target in (boundary if i==0 else e.query(vec,target[:i])):
                    row["saved"]+=len(target)-i-1
                    break
            layout="de" if c.group in ("de","de-en") else "en"
            options=[p for p in alternatives(target[:3],layout) if p!=target[:3]]
            if len(target)>3 and options:
                noise=options[int(digest(c.id)[:8],16)%len(options)]
                row["noisy_n"]+=1;row["noisy"]+=target in e.fuzzy(vec,noise,layout)
            if len(target)>2:
                p=target[:2];view=e.query(vec,p);old=e.query(core,p)
                row["prefix_n"]+=1;row["base_prefix"]+=target in old;row["prefix"]+=target in view
                row["prefix_gain"]+=target in view and target not in old
                row["prefix_loss"]+=target not in view and target in old
                if c.id in references:
                    references[c.id]["blend"]=int(target in view)
                    references[c.id]["blend_two"]=int(target in view[:2])
            if name=="main" and counts[c.group]<20:
                n=counts[c.group];counts[c.group]+=1
                prefix=c.word[:2].lower() if n%2 else ""
                a,b=[e.ids.get(w,-1) for w in h[-2:]]
                fields=[str(a),str(b),",".join(map(str,e.neural_input(h)[0])),prefix,",".join(str(e.ids[w]) for w in e.query(vec,prefix)),
                    str(features[0]),",".join(map(str,features[1])),str(features[2])]
                device.append("\t".join(fields))
        report[name]=summary
    (RESULTS/"integrated.json").write_text(json.dumps(report,indent=2),encoding="utf-8")
    (RESULTS/"combined-strip-reference.json").write_text(json.dumps(references),encoding="utf-8")
    (LAB/"blend-parity.tsv").write_text("\n".join(device)+"\n",encoding="utf-8")
    with (LAB/"specialist-map.bin").open("wb") as f:
        f.write(struct.pack(">i",len(model.token)))
        f.write(model.token.astype(">i4").tobytes());f.write(model.dst.astype(">i4").tobytes())
    print("Bilingual integration complete")
if __name__=="__main__":main()

