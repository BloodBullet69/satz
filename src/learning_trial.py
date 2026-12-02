"""Scripted chronological regression checks and a held-out generic phrase abstention trial."""
import json
import tempfile
from pathlib import Path
from collections import Counter
from data import LAB, RESULTS, WORD, cases
from engine import Engine
from personal import LearningStore

def synthetic():
    # Separate independent contexts; exact strings are invented and contain no user data.
    with tempfile.TemporaryDirectory() as d:
        path=Path(d)/"synthetic.sqlite"
        store=LearningStore(path)
        contexts=[f"am Treffpunkt{i}" for i in range(32)]
        replies=["wie jeden Mittwoch","after the review","zum nächsten Sprint","bis morgen früh"]
        baseline=0;learned=0
        for i,ctx in enumerate(contexts):
            phrase=replies[i%4]
            for day in (1,8,15):
                baseline+=int(phrase in store.suggest(ctx))
                for _ in range(4):store.observe(ctx,phrase,day)
            for _ in range(100):store.observe(ctx,"ein Tippfehler",16)
            for day in range(1,22):
                store.observe(ctx,"private phrase",day,private=True)
                store.observe(ctx,"model echo",day,source="auto")
                store.observe(ctx,"retracted",day,stable=False)
            assert not store.suggest(ctx,private=True)
        assert baseline==0
        store.close();store=LearningStore(path)
        for i,ctx in enumerate(contexts):
            assert store.suggest(ctx)==[replies[i%4]]
            learned+=int(replies[i%4] in store.suggest(ctx))
        assert not any(row[1] in {"private phrase","model echo","retracted"} for row in store.inspect())
        store.edit(contexts[0],replies[0],"wie jeden Freitag")
        assert store.suggest(contexts[0])==["wie jeden Freitag"]
        store.remove("Freitag")
        assert not store.suggest(contexts[0])
        store.reset();store.close();store=LearningStore(path)
        assert not store.inspect();store.close()
    return dict(synthetic_contexts=32,early_promotions=baseline,test_day_22_recalled=learned,
        single_day_burst_promotions=0,private_auto_unstable_persisted=0,edit_delete_reset_pass=True)

def main():
    e=Engine()
    predictions=json.loads((LAB/"gemma.json").read_text(encoding="utf-8"))
    counts={}
    for c in cases():
        if not c.second:continue
        row=counts.setdefault(c.group,Counter())
        row["eligible"]+=1
        ctx=WORD.findall(c.context.lower())
        base=e.lexical(ctx)
        first=e.query(base)[0]
        nextvec=e.lexical(ctx+[first])
        second=e.query(nextvec)[0]
        target=[c.word.lower(),c.second.lower()]
        pair=predictions[c.id]["words"]
        for name,offer,phrase in [
            ("lex_threshold",base[e.ids[first]]>=.15 and nextvec[e.ids[second]]>=.30,[first,second]),
            ("agreement",len(pair)==2 and pair==[first,second],pair)]:
            if offer:
                row[name+"_offered"]+=1
                row[name+"_hits"]+=phrase==target
    result=dict(personal=synthetic(),phrases=counts)
    (RESULTS/"learning-and-phrases.json").write_text(json.dumps(result,indent=2),encoding="utf-8")
    print(json.dumps(result))
if __name__=="__main__":main()

