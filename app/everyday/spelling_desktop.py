"""Compare pinned Java correctors on a context-free TSV using the release lexicon and a local JDK."""
import argparse
import json
from pathlib import Path
import subprocess
import tempfile

REPO = Path(__file__).resolve().parents[2]
SPELL = "app/src/ink/satz/SpaceCorrection.java"
BASELINE = "7f3f4070a3670517ae0d6d7f8203bcbb40c2a00a"

# All test terms are lowercase ASCII. No personal patterns or history enter this study.
HARNESS = r'''package ink.satz;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

final class Predictor {
    static String norm(String text){return text.toLowerCase(Locale.ROOT);}
    static String upper(String text){return text.substring(0,1).toUpperCase(Locale.ROOT)+text.substring(1);}
}
final class Vault { static String last(String text){throw new AssertionError("Unexpected history");} }
final class PracticeSet { static String signature(String a,String b){throw new AssertionError("Unexpected personal evidence");} }
class SpellingStudy {
    static int distance(String a,String b){
        int[][] cost=new int[a.length()+1][b.length()+1];
        for(int i=0;i<=a.length();i++)cost[i][0]=i;
        for(int j=0;j<=b.length();j++)cost[0][j]=j;
        for(int i=1;i<=a.length();i++)for(int j=1;j<=b.length();j++){
            cost[i][j]=Math.min(cost[i-1][j]+1,Math.min(cost[i][j-1]+1,
                cost[i-1][j-1]+(a.charAt(i-1)==b.charAt(j-1)?0:1)));
            if(i>=2&&j>=2&&a.charAt(i-1)==b.charAt(j-2)&&a.charAt(i-2)==b.charAt(j-1))
                cost[i][j]=Math.min(cost[i][j],cost[i-2][j-2]+1);
        }
        return cost[a.length()][b.length()];
    }
    public static void main(String[] args) throws Exception {
        SpaceCorrection model;
        try(DataInputStream data=new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(args[0]))))){
            int n=data.readInt();String[] words=new String[n];boolean[] caps=new boolean[n];float[] prior=new float[n];
            for(int i=0;i<n;i++){
                int length=data.readUnsignedShort();caps[i]=data.readBoolean();
                words[i]=new String(data.readNBytes(length),StandardCharsets.UTF_8);
            }
            data.skipNBytes(4L*n);
            for(int i=0;i<n;i++)prior[i]=data.readFloat();
            model=new SpaceCorrection(words,prior,caps,new long[0],new int[]{0},new int[0],new float[0]);
        }
        Map<String,int[]> counts=new TreeMap<>();
        for(String line:Files.readAllLines(Path.of(args[1]))){
            String[] row=line.split("\t");
            if(args.length>2&&args[2].equals("capitals")){
                if(!row[0].equals("de")||!Character.isUpperCase(row[1].charAt(0)))continue;
                for(boolean suggest:new boolean[]{false,true}){
                    String result=model.correct(row[1],true,suggest,Set.of());
                    int[] n=counts.computeIfAbsent(suggest?"suggestion_candidate":"space",k->new int[4]);n[0]++;
                    if(result!=null)n[result.equalsIgnoreCase(row[2])?1:2]++;
                    if(model.correct(row[2],true,suggest,Set.of())!=null)n[3]++;
                }
                continue;
            }
            if(!row[0].equals("en"))throw new IllegalArgumentException("Expected English panel");
            String result=model.correct(row[1],false,false,Set.of());
            boolean cleanChanged=model.correct(row[2],false,false,Set.of())!=null;
            String bucket=!model.known(row[2])?"target_absent":model.known(row[1])?"typed_is_known":
                distance(row[1],row[2])==1?"single_edit":"multiple_edits";
            for(String group:List.of("all",bucket)){
                int[] n=counts.computeIfAbsent(group,k->new int[4]);n[0]++;
                if(result!=null)n[result.equalsIgnoreCase(row[2])?1:2]++;
                if(cleanChanged)n[3]++;
            }
        }
        counts.forEach((g,n)->System.out.printf("%s %d %d %d %d%n",g,n[0],n[1],n[2],n[3]));
    }
}
'''


def evaluate(source, panel, mode="english"):
    with tempfile.TemporaryDirectory() as name:
        tmp = Path(name)
        (tmp/"SpaceCorrection.java").write_bytes(source)
        (tmp/"SpellingStudy.java").write_text(HARNESS, encoding="utf-8")
        subprocess.run(["javac", "-encoding", "UTF-8", "-d", tmp, tmp/"SpaceCorrection.java", tmp/"SpellingStudy.java"], check=True)
        result = subprocess.check_output(["java", "-cp", tmp, "ink.satz.SpellingStudy", REPO/"app/assets/lex.pack", panel, mode], text=True)
    columns = ["cases", "correct", "wrong", "clean_target_changed"]
    return {group: dict(zip(columns, map(int, values), strict=True))
            for group, *values in (line.split() for line in result.splitlines())}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("panel", type=Path)
    parser.add_argument("--manual-capitals", action="store_true", help="Use the LibreOffice TSV to compare German title-case decisions")
    args = parser.parse_args()
    if args.manual_capitals:
        print(json.dumps(evaluate((REPO/SPELL).read_bytes(), args.panel, "capitals"), indent=2))
        raise SystemExit
    baseline = subprocess.check_output(["git", "-C", REPO, "show", f"{BASELINE}:{SPELL}"])
    print(json.dumps({"0.4.1": evaluate(baseline, args.panel), "current": evaluate((REPO/SPELL).read_bytes(), args.panel)}, indent=2))
