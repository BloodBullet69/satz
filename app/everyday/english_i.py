"""Lone English "i" → "I" at the space (SpaceCorrection.englishI): paired replay against a baseline commit.

Run from the repository root with Python and JDK 17 and the render cache (app/qa/render/setup.sh: onnxruntime and android-all jars).
Panels: rows of history (normalized words of the sentence so far), typed "i", expected word. Positive rows are an English pronoun
"I" in mid-sentence typed as "i" (expected "I"); German rows put a lone "i" after every word of German sentences (expected "i",
the rule's firing rate in German text). Only counts leave the run, no text.

  python3 app/everyday/english_i.py --split dev  --ud <dir with en_ewt-ud-dev.conllu, de_gsd-ud-dev.conllu> out.json
  python3 app/everyday/english_i.py --split test19s --tm3 <data_03.json> --dracor <dir with the four TEI plays> out.json
  python3 app/everyday/english_i.py --split test25i --tm3 <data_05.json> --dracor <dir with the three TEI plays> out.json
"""
import argparse, hashlib, json, os, re, subprocess, sys, tempfile, xml.etree.ElementTree as ET
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parent))
import fuzzy_replay as fr

ROOT = fr.ROOT
WORD = re.compile(r"[^\W\d_]+(?:['’][^\W\d_]+)*")
BREAK = re.compile(r"[.!?\n]")
RENDER = Path(os.environ.get("SATZ_RENDER_CACHE", Path.home()/".cache/satz-render"))/"lib"
SOURCES = ("Predictor","EditorMemory","SpaceCorrection","FuzzyRepair","WordMemory","PracticeSet","SpaceGate","SpaceGateClean",
           "SpaceGateContext","SpaceGateCleanContext","ShiftGate","ShiftGateContext","CompoundGate","TouchDecoder","TouchModel","TouchTap","LetterGeometry")
HARNESS = """package ink.satz;
import java.nio.file.*;import java.util.*;
public class EnglishI{public static void main(String[] a)throws Exception{
 try(Predictor p=new Predictor(new android.content.Context(),false)){SpaceCorrection m=p.spellModel();
  for(String row:Files.readAllLines(Path.of(a[0]))){String[] f=row.split("\\t",-1);
   boolean start=f.length>3&&f[3].equals("start");long t=System.nanoTime();
   String r=m.correct(f[1],true,false,Collections.emptySet(),start?"":f[0]);
   if(r==null&&start){java.lang.reflect.Method e=null;try{e=SpaceCorrection.class.getDeclaredMethod("englishStart",String.class);}catch(NoSuchMethodException x){}
    if(e!=null&&(Boolean)e.invoke(m,f[0]))r="I";}
   long ns=System.nanoTime()-t;
   System.out.println((r==null?"-":r)+"\\t"+ns);}}}}
"""
PLAYS = {"buechner-woyzeck.xml":"4b5ad114ace0c871dd8992a2645a0ff50a8c004249dc0b70be962ba75dffa5e0",
         "lessing-emilia-galotti.xml":"65021f1ab582707caf3c98bd14dd1e9bb8c03df9ba33f7a0571f431ea44eaeea",
         "schiller-die-raeuber.xml":"2b9be142b7e901abb4e5829725bacb342fe9f6cdd348939e87bab46c12a8c528",
         "schiller-kabale-und-liebe.xml":"17841859ae294a7d6659723015969e2f3edca64bba5d375fbdd111b6d0620294"}
TM3 = "5e1f15544f259c804438458f34a6c7f00400e30dba7648c37a0b31886c5dd903"
# test25i (09.12.2026, sentence starts): Taskmaster-3 data_05 and three further GerDraCor plays (CC0), one measurement.
TM3_25 = "12e58018be7b42aa16968ab914d03c56af9fae9fb5feec7448e01f738c50d2fe"
PLAYS_25 = {"nestroy-der-talisman.xml":"86ad0273051de7fa8d54073c7b34c5752e27499ea6c7c70efc11332dd0b498fa",
            "kleist-der-zerbrochne-krug.xml":"4a90b9aef41c934fc48a2b85b78e27d7182c2fb0a811a6ebb2493a1eecf8e87d",
            "goethe-iphigenie-auf-tauris.xml":"8d157fb7f0a3e38cef795034258650876c596f2e766b022ef5b0ac2ed2084d98"}


def sentence_rows(text, mode):
    """Rows for one text: the history is the words since the last sentence break, at most 12, as SatzIME.contextOf keeps it."""
    rows = []
    for part in BREAK.split(text):
        tokens = [m.group() for m in WORD.finditer(part)]
        for k, w in enumerate(tokens):
            hist = " ".join(t.lower() for t in tokens[max(0, k-12):k])
            if not hist: continue
            if mode == "en" and w == "I": rows.append((hist, "i", "I"))
            elif mode == "de": rows.append((hist, "i", "i"))
    return rows


def start_rows(texts, mode):
    """Sentence starts (09.12.2026): a lone "i" as the first word of a sentence, with the words of the sentence before it as
    SatzIME.previousSentence gives them (the last 12, normalized). English rows: sentences that begin with the pronoun "I"
    (expected "I"); German rows: every sentence with one before it (expected "i"). Texts are consecutive sentences of one source."""
    rows, prev = [], None
    for text in texts:
        if text is None: prev = None; continue
        for part in BREAK.split(text):
            tokens = [m.group() for m in WORD.finditer(part)]
            if not tokens: continue
            if prev:
                hist = " ".join(t.lower() for t in prev[-12:])
                if mode == "en" and tokens[0] == "I": rows.append((hist, "i", "I", "start"))
                elif mode == "de": rows.append((hist, "i", "i", "start"))
            prev = tokens
    return rows


def conllu_docs(path):
    """The sentence texts of a CoNLL-U file in order, None where a new document begins."""
    out = []
    for l in Path(path).read_text(encoding="utf-8").splitlines():
        if l.startswith("# newdoc"): out.append(None)
        elif l.startswith("# text = "): out.append(l[9:])
    return out


def conllu_texts(path):
    return [l[9:] for l in Path(path).read_text(encoding="utf-8").splitlines() if l.startswith("# text = ")]


def check(path, digest):
    if hashlib.sha256(Path(path).read_bytes()).hexdigest() != digest: raise ValueError(f"unexpected {path}")


def panels(args):
    if args.split == "dev":
        en = [r for t in conllu_texts(Path(args.ud)/"en_ewt-ud-dev.conllu") for r in sentence_rows(t, "en")]
        de = [r for t in conllu_texts(Path(args.ud)/"de_gsd-ud-dev.conllu") for r in sentence_rows(t, "de")]
        return {"en-pronoun": en, "de-any-position": de,
                "en-sentence-start": start_rows(conllu_docs(Path(args.ud)/"en_ewt-ud-dev.conllu"), "en"),
                "de-sentence-start": start_rows(conllu_docs(Path(args.ud)/"de_gsd-ud-dev.conllu"), "de")}
    if args.split == "test25i":
        check(args.tm3, TM3_25)
        en = []
        for d in json.loads(Path(args.tm3).read_text(encoding="utf-8")):
            en += [None] + [u["text"] for u in d["utterances"] if u["speaker"] == "user"]
        de = []
        ns = {"t": "http://www.tei-c.org/ns/1.0"}
        for name, digest in PLAYS_25.items():
            path = Path(args.dracor)/name; check(path, digest); de.append(None)
            for el in ET.parse(path).getroot().iterfind(".//t:sp", ns):
                de.append(None)                                                   # a speech is one text, the next speaker starts afresh
                de += ["".join(line.itertext()) for line in el.iterfind(".//t:p", ns)] + ["".join(line.itertext()) for line in el.iterfind(".//t:l", ns)]
        return {"en-pronoun": [r for t in en if t for r in sentence_rows(t, "en")], "de-any-position": [r for t in de if t for r in sentence_rows(t, "de")],
                "en-sentence-start": start_rows(en, "en"), "de-sentence-start": start_rows(de, "de")}
    check(args.tm3, TM3)
    en = [r for d in json.loads(Path(args.tm3).read_text(encoding="utf-8")) for u in d["utterances"] if u["speaker"] == "user"
          for r in sentence_rows(u["text"], "en")]
    de = []
    for name, digest in PLAYS.items():
        path = Path(args.dracor)/name; check(path, digest)
        ns = {"t": "http://www.tei-c.org/ns/1.0"}
        for el in ET.parse(path).getroot().iterfind(".//t:sp", ns):
            for line in el.iterfind(".//t:p", ns): de += sentence_rows("".join(line.itertext()), "de")
            for line in el.iterfind(".//t:l", ns): de += sentence_rows("".join(line.itertext()), "de")
    return {"en-pronoun": en, "de-any-position": de}


def run(rows, ref):
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        for name in SOURCES:
            path = fr.SRC/(name+".java")
            if ref and subprocess.run(["git","cat-file","-e",f"{ref}:{path.as_posix()}"], cwd=ROOT, stderr=subprocess.DEVNULL).returncode: continue  # a class the baseline lacks (ShiftGate)
            code = subprocess.check_output(["git","show",f"{ref}:{path.as_posix()}"], cwd=ROOT) if ref else (ROOT/path).read_bytes()
            (tmp/path.name).write_bytes(code)
        (tmp/"EnglishI.java").write_text(HARNESS, encoding="utf-8")
        fr.android_stubs(tmp); fr.memory_stubs(tmp)
        (tmp/"AssetManager.java").write_text('package android.content.res; public class AssetManager {public java.io.InputStream open(String name)throws java.io.IOException{return new java.io.FileInputStream("app/assets/"+name);}}')
        cp = os.pathsep.join([str(tmp), str(RENDER/"onnxruntime-1.20.0.jar"), str(RENDER/"android-all-15-robolectric-13954326.jar")])
        env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="")
        subprocess.run(["javac","-nowarn","--release","11","-encoding","UTF-8","-cp",cp,"-d",str(tmp),*map(str,tmp.glob("*.java"))], cwd=ROOT, check=True, env=env)
        panel = tmp/"panel.tsv"; panel.write_text("".join("\t".join(r)+"\n" for r in rows), encoding="utf-8")
        out = subprocess.check_output(["java","-Xmx3g","-cp",cp,"ink.satz.EnglishI",str(panel)], cwd=ROOT, text=True, env=env, stderr=subprocess.DEVNULL)
        return [l.split("\t") for l in out.splitlines()]


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--split", choices=("dev","test19s","test25i"), required=True); ap.add_argument("--ud"); ap.add_argument("--tm3"); ap.add_argument("--dracor")
    ap.add_argument("--baseline", default="c2ae222"); ap.add_argument("output", type=Path)
    args = ap.parse_args()
    head = subprocess.check_output(["git","rev-parse","--short","HEAD"], cwd=ROOT, text=True).strip()
    result = {"split": args.split, "baseline": args.baseline, "candidate": head+("+worktree" if subprocess.run(["git","diff","--quiet","HEAD","--","app/src"],cwd=ROOT).returncode else ""), "groups": {}}
    for group, rows in panels(args).items():
        digest = hashlib.sha256("".join("\t".join(r[:3])+"\n" for r in rows).encode()).hexdigest()
        g = {"n": len(rows), "panel_sha256": digest}
        for label, ref in (("baseline", args.baseline), ("candidate", None)):
            out = run(rows, ref); ns = sorted(int(o[1]) for o in out)
            g[label] = {"became_I": sum(o[0] == "I" for o in out), "other_change": sum(o[0] not in ("-","I") for o in out),
                        "p95_us": round(ns[int(.95*(len(ns)-1))]/1000, 1)}
        result["groups"][group] = g
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, indent=2)+"\n", encoding="utf-8"); print(json.dumps(result, indent=2))


if __name__ == "__main__": main()
