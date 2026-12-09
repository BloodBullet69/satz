"""Paired check for #170: strips that show a word twice, once with the straight and once with the typographic apostrophe.

Prefixes: every lexicon word that has both spellings (cut at the apostrophe) plus 1,500 seeded random lexicon prefixes,
30 % with one neighbour typo. Each runs through the plain strip and the tap path (key centres). Usage: apostrophe_check.py <base-ref> <out.json>
Needs KEYBOARD_CACHE with phase2/ort/classes.jar (see fuzzy_replay.py). Only counts are written, no words.
"""
import sys,struct,random,subprocess,tempfile,os
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2];sys.path.insert(0,str(ROOT/'app/everyday'))
import fuzzy_replay as fr
d=open(ROOT/'app/assets/lex.pack','rb').read();n=struct.unpack('>i',d[:4])[0];o=4;ws=[]
for i in range(n):
    l=struct.unpack('>H',d[o:o+2])[0];o+=3;ws.append(d[o:o+l].decode());o+=l
s=set(ws)
twins=sorted({w.split("'")[0] for w in ws if "'" in w and w.replace("'","’") in s})
rng=random.Random(170);plain=[w for w in ws if w.isalpha() and len(w)>=5]
rand=[]
for w in rng.sample(plain,1500):
    k=rng.randint(2,len(w));p=w[:k]
    if rng.random()<.3 and len(p)>=4:i=rng.randrange(1,len(p));p=p[:i]+rng.choice('qwertzuiopasdfghjklyxcvbnm')+p[i+1:]
    rand.append(p)
rows=[('twin',p) for p in twins]+[('rand',p) for p in rand]+[('cap','Geht'),('cap','America')]
H='''package ink.satz;
import java.nio.file.*;import java.util.*;
public class RepairReplay{public static void main(String[] a)throws Exception{try(Predictor p=new Predictor(new android.content.Context())){p.context("");
for(String row:Files.readAllLines(Path.of(a[0]))){String w=row.split("\\t")[1];List<float[]> taps=new ArrayList<>();for(int i=0;i<w.length();i++)taps.add(null);
System.out.println(String.join("|",p.suggest(w,true,false,true))+"\\t"+String.join("|",p.suggest(w,true,false,false,taps,null)));}}}}
'''
def run(ref):
    with tempfile.TemporaryDirectory() as t:
        t=Path(t)
        for name in ("TouchDecoder","TouchModel","LetterGeometry","SpaceGate","SpaceGateClean","SpaceGateContext","SpaceGateCleanContext","ShiftGate","ShiftGateContext","PracticeSet"):
            path=f"app/src/ink/satz/{name}.java"
            if ref and subprocess.run(["git","cat-file","-e",f"{ref}:{path}"],cwd=ROOT,stderr=subprocess.DEVNULL).returncode:continue  # a class the baseline lacks (ShiftGate)
            (t/f"{name}.java").write_bytes(subprocess.check_output(["git","show",f"{ref}:{path}"],cwd=ROOT) if ref else (ROOT/path).read_bytes())
        panel=t/'panel.tsv';panel.write_text(''.join(f"x\t{p}\n" for _,p in rows),encoding='utf-8')
        return fr.run_panel(t,panel,H,ref)
import json
base=run(sys.argv[1]);new=run(None)
stats={}
bad=[]
for (g,p),b,c in zip(rows,base,new):
    for path,(x,y) in zip(('plain','touch'),zip(b.split('\t'),c.split('\t'))):
        key=f'{g}-{path}';st=stats.setdefault(key,dict(n=0,changed=0,dups_before=0,dups_after=0))
        st['n']+=1
        fx=[w.lower().replace('’',"'") for w in x.split('|') if w];fy=[w.lower().replace('’',"'") for w in y.split('|') if w]
        st['dups_before']+=len(fx)!=len(set(fx));st['dups_after']+=len(fy)!=len(set(fy))
        if x!=y:
            st['changed']+=1
            if len(fx)==len(set(fx)):bad.append((key,p,x,y))
stats['changed_without_duplicate_before']=len(bad)
head=subprocess.check_output(['git','rev-parse','--short','HEAD'],cwd=ROOT,text=True).strip()
Path(sys.argv[2]).write_text(json.dumps(dict(baseline=sys.argv[1],head=head,groups=stats),indent=2)+'\n',encoding='utf-8')
print(json.dumps(stats))
