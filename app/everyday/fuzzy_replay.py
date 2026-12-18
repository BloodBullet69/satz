"""Replay frozen public spelling panels through the lexical completion and repair path.

Run from any directory with Python and JDK 17. Pass --ref to replay another Git revision.
Inputs stay in the local development cache. No input text is recorded in the results.
"""
import argparse
import collections
import hashlib
import json
import os
import random
import re
import sys
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
CACHE = Path(os.environ.get("KEYBOARD_CACHE", ROOT.parents[1] / "work"))
SRC = Path("app/src/ink/satz")

HARNESS = """package ink.satz;
import java.nio.file.*;
import java.util.*;
public class RepairReplay {
    public static void main(String[] args) throws Exception {
        try(Predictor predictor=new Predictor(new android.content.Context())){
            predictor.context("");
            for(String row:Files.readAllLines(Path.of(args[0]))){
                String[] pair=row.split("\\t");
                long start=System.nanoTime();
                List<String> strip=predictor.suggest(pair[1],true,false,true);
                long elapsed=System.nanoTime()-start;
                int rank=0;
                for(int i=0;i<strip.size();i++)if(strip.get(i).equalsIgnoreCase(pair[2]))rank=i+1;
                System.out.println(rank+" "+elapsed);
            }
        }
    }
}
"""


def edit_distance(a,b):
    # Optimal string alignment distance, including one adjacent transposition.
    prev2 = None
    prev = list(range(len(b)+1))
    for i,x in enumerate(a,1):
        curr = [i]
        for j,y in enumerate(b,1):
            cost=min(prev[j]+1,curr[-1]+1,prev[j-1]+(x!=y))
            if i>=2 and j>=2 and x==b[j-2] and a[i-2]==y:
                cost=min(cost,prev2[j-2]+1)
            curr.append(cost)
        prev2,prev=prev,curr
    return prev[-1]


def simulated_panel(lang):
    """Three distinct physical edits on held-out UD word types. One edit hits the first letter."""
    layout = ["qwertzuiop","asdfghjkl","yxcvbnm"]
    text=(CACHE/f"{lang}-test.conllu").read_text(encoding="utf-8")
    tokens={line.split("\t")[1].lower() for line in text.splitlines()
            if re.match(r"^\d+\t",line) and re.fullmatch(r"[a-zA-Z]{7,18}",line.split("\t")[1])}
    def digest(word):
        return hashlib.sha256(("satz-fuzzy-v1:"+word).encode()).digest()
    for word in sorted(tokens,key=digest)[:250]:
        rng=random.Random(digest(word))
        chars=list(word)
        second,third=sorted(rng.sample(range(1,len(word)-1),2))
        for index,op in [(third,rng.choice(["drop","insert","neighbor"])),(second,"neighbor"),(0,"neighbor")]:
            letter=chars[index]
            row=next(row for row in layout if letter in row)
            col=row.index(letter)
            neighbor=rng.choice([row[j] for j in (col-1,col+1) if 0<=j<len(row)])
            if op=="drop": chars.pop(index)
            elif op=="insert": chars.insert(index,neighbor)
            else: chars[index]=neighbor
        yield ("synthetic-ud",lang,"".join(chars),word)


def android_stubs(tmp):
    """The parts of android.content a desktop replay compiles Predictor against: assets from app/assets, nothing else works."""
    (tmp/"Context.java").write_text("package android.content; public class Context {public android.content.res.AssetManager getAssets(){return new android.content.res.AssetManager();}"
                                    "public java.io.File getNoBackupFilesDir(){return new java.io.File(\".\");}public Context getApplicationContext(){return this;}"
                                    # What Predictor's safety net (0.8.7) asks of a real Context; the replays never call it.
                                    "public static final int MODE_PRIVATE=0;public String getPackageName(){return \"ink.satz\";}"
                                    "public android.content.pm.PackageManager getPackageManager(){throw new UnsupportedOperationException();}"
                                    "public SharedPreferences getSharedPreferences(String name,int mode){throw new UnsupportedOperationException();}}")
    (tmp/"SharedPreferences.java").write_text("package android.content; public interface SharedPreferences {String getString(String k,String d);Editor edit();"
                                              "interface Editor {Editor putString(String k,String v);void apply();}}")
    (tmp/"PackageManager.java").write_text("package android.content.pm; public class PackageManager {public PackageInfo getPackageInfo(String p,int f)throws Exception{throw new Exception();}}")
    (tmp/"PackageInfo.java").write_text("package android.content.pm; public class PackageInfo {public long getLongVersionCode(){return 0;}}")


def memory_stubs(tmp):
    """What WordMemory needs from Vault and android.util, when it is among the copied sources."""
    if (tmp/"WordMemory.java").exists():  # what WordMemory needs from Vault and android.util; the replays never construct it
        (tmp/"AtomicFile.java").write_text("package android.util; public class AtomicFile {public AtomicFile(java.io.File f){}"
            "public java.io.File getBaseFile(){throw new UnsupportedOperationException();}public java.io.FileOutputStream startWrite(){throw new UnsupportedOperationException();}"
            "public void finishWrite(java.io.FileOutputStream o){}public void failWrite(java.io.FileOutputStream o){}"
            "public byte[] readFully()throws java.io.IOException{throw new java.io.FileNotFoundException();}public void delete(){}}")
        (tmp/"Vault.java").write_text("""package ink.satz;
final class Vault {
    static final String ALIAS="replay";
    static javax.crypto.SecretKey key(String alias){throw new IllegalStateException("no vault in the replay");}
    static long day(){return java.time.LocalDate.now().toEpochDay();}
    static String last(String h){int i=h.lastIndexOf(' ');return Predictor.norm(h.substring(i+1));}
}
""",encoding="utf-8")


def run_panel(tmp, panel, harness, ref=None):
    # Predictor needs WordMemory since stage 1; WordMemory needs SwipeExtra and SpaceCorrection PracticeSet (both plain Java),
    # copied from the same revision so the replay no longer depends on a prebuilt satz.jar for them.
    for name in ("Predictor","EditorMemory","SpaceCorrection","FuzzyRepair","WordMemory","SwipeExtra","PracticeSet","SecretShape"):
        path=SRC/(name+".java")
        if ref:
            obj=f"{ref}:{path.as_posix()}"
            if name in ("FuzzyRepair","WordMemory","SwipeExtra","PracticeSet","SecretShape") and subprocess.run(["git","cat-file","-e",obj],cwd=ROOT,stderr=subprocess.DEVNULL).returncode:
                continue
            code=subprocess.check_output(["git","show",obj],cwd=ROOT)
        elif (ROOT/path).exists():
            code=(ROOT/path).read_bytes()
        else:
            continue
        (tmp/path.name).write_bytes(code)
    (tmp/"RepairReplay.java").write_text(harness,encoding="utf-8")
    android_stubs(tmp)
    memory_stubs(tmp)
    (tmp/"AssetManager.java").write_text('package android.content.res; public class AssetManager {public java.io.InputStream open(String name)throws java.io.IOException{return new java.io.FileInputStream("app/assets/"+name);}}')
    cp=os.pathsep.join(map(str,[tmp,CACHE/"phase3/build/satz.jar",CACHE/"phase2/ort/classes.jar",CACHE/"phase2/sdk/platforms/android-35/android.jar"]))
    subprocess.run(["javac","--release","11","-encoding","UTF-8","-cp",cp,"-d",tmp,*tmp.glob("*.java")],cwd=ROOT,check=True)
    return subprocess.check_output(["java","-cp",cp,"ink.satz.RepairReplay",panel],cwd=ROOT,text=True).splitlines()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ref")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        reference = tmp / "reference.tsv"
        external = tmp / "external.tsv"
        subprocess.run([sys.executable, ROOT/"app/everyday/spelling_reference.py", CACHE/"phone-feedback", reference], check=True)
        subprocess.run([sys.executable, ROOT/"app/everyday/spelling_external.py", CACHE/"042/words.csv", external, reference], check=True)
        rows = []
        for source,path in [("libreoffice",reference),("crate",external)]:
            for line in path.read_text(encoding="utf-8").splitlines():
                lang,typed,target=line.split("\t")
                rows.append((source,lang,typed,target))
        for lang in ("de","en"):
            rows.extend(simulated_panel(lang))
        # Read only the explicitly supplied product examples. Report aggregate hits.
        for line in (ROOT/"docs/design/BRIEF-2026-11.md").read_text(encoding="utf-8").splitlines():
            if line.startswith("* ") and " → " in line:
                typed,target=line[2:].strip().split(" → ")
                if typed.isalpha() and target.isalpha():
                    rows.append(("owner-smoke","de",typed,target))
        panel=tmp/"panel.tsv"
        panel.write_text("".join(f"{lang}\t{typed}\t{target}\n" for _,lang,typed,target in rows),encoding="utf-8")
        output=run_panel(tmp,panel,HARNESS,args.ref)
        groups=collections.defaultdict(list)
        for (source,lang,typed,target),line in zip(rows,output,strict=True):
            rank,ns=map(int,line.split())
            groups[f"{source}-{lang}"].append((rank,ns))
            if edit_distance(typed.lower(),target.lower())>=2:
                groups[f"{source}-{lang}-multi"].append((rank,ns))
            if typed.lower()[:2]!=target.lower()[:2]:
                groups[f"{source}-{lang}-changed-prefix"].append((rank,ns))
        results={}
        for name,cases in groups.items():
            times=sorted(ns for _,ns in cases)
            results[name]=dict(n=len(cases),top1=sum(r==1 for r,_ in cases),top3=sum(r>0 for r,_ in cases),
                               host_p95_ms=round(times[int(.95*(len(times)-1))]/1e6,3))
        args.output.write_text(json.dumps(dict(layout="QWERTZ",panel_sha256=hashlib.sha256(panel.read_bytes()).hexdigest(),groups=results),indent=2)+"\n",encoding="utf-8")

if __name__=="__main__":
    main()
