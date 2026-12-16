# Dev panel for MeasureRevisit: UD German-GSD and English-EWT train (conllu in ./ud/), one word per sentence.
import random,re,sys,hashlib
def sents(path):
    for l in open(path,encoding='utf-8'):
        if l.startswith('# text = '):yield l[9:].strip()
out=[]
for lang,path in [('de','ud/de_gsd-ud-train.conllu'),('en','ud/en_ewt-ud-train.conllu')]:
    S=[s for s in sents(path) if 20<len(s)<160 and '\t' not in s]
    r=random.Random('revisit-'+lang);r.shuffle(S)
    short=long=0
    for s in S:
        toks=[(m.group(),m.start()) for m in re.finditer(r"[^\W\d_]+",s)]
        toks=[t for t in toks[1:] if len(t[0])>=3]
        if not toks:continue
        w,at=r.choice(toks)
        if len(w)>=10 and long<100:long+=1
        elif len(w)<10 and short<100:short+=1
        else:continue
        out.append(f"{lang}\t{s}\t{at}\t{w}")
        if long>=100 and short>=100:break
open('dev-revisit.tsv','w',encoding='utf-8').write('\n'.join(out)+'\n')
print(len(out),hashlib.sha256('\n'.join(out).encode()).hexdigest()[:16])
