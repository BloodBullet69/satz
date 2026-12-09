"""Checks the daily practice sentences (PracticeSet) on the desktop, stage K/R.

Compiles the real PracticeSet.java (a Predictor stub supplies Predictor.norm only) and checks, for both languages and for
"English only": ten unique sentences a day, the same ten on the same day, no repeat in the first 200 prompts (as
app/qa/PracticeChecks), and for each letter a-z, ä, ö, ü, ß that a focus on it finds at least FOCUSED of the ten sentences
on 100 days. Also lists every word of every sentence that lex.pack lacks (the keyboard would fight it while practising).
Only counts and the missing words are printed, the sentences are original and in the repository.

    python app/everyday/practice_sentences.py [base-ref]
"""
import re, struct, subprocess, sys, tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
STUB = """package ink.satz;
final class Predictor { static String norm(String text){return java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFC).toLowerCase(java.util.Locale.ROOT);} }
"""
CHECK = r"""package ink.satz;
import java.util.*;
public class PracticeSentences{
  public static void main(String[] a){
    for(boolean en:new boolean[]{false,true}){
      PracticeSet.Focus none=PracticeSet.Focus.none(en);String mode=en?"english-only":"both";
      Set<String> all=new TreeSet<>(),seen=new HashSet<>();int bad=0;
      for(int i=0;i<3000;i++)all.add(PracticeSet.prompt(0,i,none));
      for(long d=20000;d<20400;d++){
        List<String> p=PracticeSet.today(d,none);seen.addAll(p);
        if(p.size()!=10||new HashSet<>(p).size()!=10||!p.equals(PracticeSet.today(d,none)))bad++;
        Set<String> u=new HashSet<>();for(int i=0;i<200;i++)if(!u.add(PracticeSet.prompt(d,i,none))){bad++;break;}
      }
      StringBuilder weak=new StringBuilder(),none_=new StringBuilder();
      for(char c:"abcdefghijklmnopqrstuvwxyzäöüß".toCharArray()){
        Map<String,Integer> m=new HashMap<>();m.put(">"+c,3);
        PracticeSet.Focus f=PracticeSet.focus(m,new HashMap<>(),en);
        if(f.isEmpty()){none_.append(c);continue;}
        int min=10;
        for(long d=20000;d<20100;d++){int hits=0;for(String s:PracticeSet.today(d,f))if(s.toLowerCase(Locale.ROOT).indexOf(c)>=0)hits++;min=Math.min(min,hits);}
        if(min<PracticeSet.FOCUSED)weak.append(c).append(min);
      }
      System.out.println("MODE\t"+mode+"\t"+all.size()+"\t"+seen.size()+"\t"+bad+"\t"+none_+"\t"+weak);
      for(String s:all)System.out.println("S\t"+mode+"\t"+s);
    }
  }
}
"""


def run(ref):
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        (tmp / "Predictor.java").write_text(STUB, encoding="utf-8")
        (tmp / "PracticeSentences.java").write_text(CHECK, encoding="utf-8")
        path = "app/src/ink/satz/PracticeSet.java"
        source = subprocess.check_output(["git", "show", f"{ref}:{path}"], cwd=ROOT) if ref else (ROOT / path).read_bytes()
        (tmp / "PracticeSet.java").write_bytes(source)
        subprocess.run(["javac", "--release", "11", "-encoding", "UTF-8", "-d", tmp, *tmp.glob("*.java")], check=True)
        out = subprocess.check_output(["java", "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-cp", tmp, "ink.satz.PracticeSentences"])
    return out.decode("utf-8").splitlines()


def lexicon():
    data = (ROOT / "app/assets/lex.pack").read_bytes();n = struct.unpack(">i", data[:4])[0];at = 4;words = set()
    for _ in range(n):
        size = struct.unpack(">H", data[at:at + 2])[0];at += 3;words.add(data[at:at + size].decode());at += size
    return words


def report(lines, lex, label):
    for line in lines:
        part = line.split("\t")
        if part[0] == "MODE":
            print(f"{label} {part[1]}: {part[2]} sentences, {part[3]} different in 400 days, contract failures {part[4]}, "
                  f"letters without focus: {part[5] or '-'}, letters under 7 of 10 focused: {part[6] or '-'}")
    missing = sorted({w for line in lines if line.startswith("S\t") for w in re.findall(r"[^\W\d_]+", line.split("\t")[2]) if w.lower() not in lex})
    print(f"{label} words missing in lex.pack: {len(missing)} {' '.join(missing)}")
    return missing, [line for line in lines if line.startswith("MODE")]


if __name__ == "__main__":
    lex = lexicon()
    if len(sys.argv) > 1:
        report(run(sys.argv[1]), lex, sys.argv[1])
    missing, modes = report(run(None), lex, "working tree")
    sys.exit(1 if missing or any(m.split("\t")[4] != "0" or m.split("\t")[6] for m in modes) else 0)
