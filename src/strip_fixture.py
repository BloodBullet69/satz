import base64
import csv
import json
from data import LAB, RESULTS, WORD, mono, mixed
from engine import Engine
def main():
    e=Engine()
    selected=[c for c in mono("en",440,600) if len(c.word)>2 and c.word.isascii() and c.word.isalpha() and c.word.islower()][:32]
    lines=[]; outcomes={}
    for c in selected:
        prefix=c.word[:2];h=WORD.findall(c.context.lower())
        base=e.lexical(h);gru=e.blended(h,.82*base+.18*e.broad)
        outcomes[c.id]={"trigram":int(c.word in e.query(base,prefix)),"gru":int(c.word in e.query(gru,prefix)),"gru_two":int(c.word in e.query(gru,prefix)[:2])}
        data=base64.b64encode((c.context+" ").encode()).decode()
        lines.append("\t".join((c.id,data,c.word)))
    assets=LAB/"editor/assets";assets.mkdir(parents=True,exist_ok=True)
    (assets/"strips.tsv").write_text("\n".join(lines)+"\n",encoding="utf-8")
    (RESULTS/"strip-reference.json").write_text(json.dumps(outcomes),encoding="utf-8")
    bilingual=mono("de",440,580)+mixed(260,328)
    lines=[]; outcomes={};counts={}
    for c in bilingual:
        target=c.word.lower()
        if len(target)<3 or not (target[:2].isascii() and target[:2].isalpha()) or counts.get(c.group,0)>=24:continue
        h=WORD.findall(c.context.lower());base=e.lexical(h);gru=e.blended(h,.82*base+.18*e.broad)
        p=target[:2]
        outcomes[c.id]={"group":c.group,"trigram":int(target in e.query(base,p)),"gru":int(target in e.query(gru,p)),"gru_two":int(target in e.query(gru,p)[:2])}
        data=base64.b64encode((c.context+" ").encode()).decode()
        lines.append("\t".join((c.id,data,target)));counts[c.group]=counts.get(c.group,0)+1
    (assets/"bilingual.tsv").write_text("\n".join(lines)+"\n",encoding="utf-8")
    (RESULTS/"bilingual-reference.json").write_text(json.dumps(outcomes),encoding="utf-8")
if __name__=="__main__":main()

