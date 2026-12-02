"""Evaluate additional Space replacements on inputs the current spelling engine leaves alone."""
import argparse
import collections
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile

from fuzzy_replay import CACHE, ROOT, edit_distance, run_panel

HARNESS = """package ink.satz;
import java.nio.file.*;
import java.util.*;
public class RepairReplay {
    public static void main(String[] args) throws Exception {
        try(Predictor predictor=new Predictor(new android.content.Context())){
            SpaceCorrection model=predictor.spellModel();
            for(String line:Files.readAllLines(Path.of(args[0]))){
                String typed=line.split("\\t")[1];
                if(model.known(typed)||model.correct(typed,true,false,Collections.emptySet(),"")!=null){
                    System.out.println("protected");continue;
                }
                List<String> options=predictor.wholeWordRepairs(typed,true);
                System.out.println(String.join("\\t",options));
            }
        }
    }
}
"""


def neighbors(a, b):
    # Narrow rule for QWERTZ: only immediate horizontal neighbors, no length changes.
    rows = ("qwertzuiop", "asdfghjkl", "yxcvbnm")
    return any(a in row and b in row and abs(row.index(a)-row.index(b)) == 1 for row in rows)


def controls(lang):
    path = CACHE / f"{lang}-test.conllu"
    unique = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        cols = line.split("\t")
        if len(cols) < 10 or not cols[0].isdigit() or not cols[1].isalpha():
            continue
        if "Typo=Yes" in cols[5] or "CorrectForm=" in cols[9]:
            continue
        word = cols[1].lower()
        if 5 <= len(word) <= 24:
            unique.setdefault(word, cols[3])
    # Lowercase simulates intentional input without the protection of a manual capital.
    for word in sorted(unique, key=lambda w: hashlib.sha256(w.encode()).digest())[:2000]:
        yield ("clean-"+lang, word, word)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        reference, external = tmp/"reference.tsv", tmp/"external.tsv"
        for script, inputs in [
            ("spelling_reference.py", [CACHE/"phone-feedback", reference]),
            ("spelling_external.py", [CACHE/"042/words.csv", external, reference]),
        ]:
            subprocess.run([sys.executable, ROOT/"app/everyday"/script, *inputs], check=True)
        rows = list(controls("de")) + list(controls("en"))
        for source, path in [("reference", reference), ("external", external)]:
            for line in path.read_text(encoding="utf-8").splitlines():
                lang, typed, word = line.split("\t")
                if typed.lower() != word.lower() and edit_distance(typed.lower(),word.lower()) >= 2:
                    rows.append((source+"-"+lang, typed, word))
        panel = tmp/"panel.tsv"
        panel.write_text("".join("\t".join(row)+"\n" for row in rows),encoding="utf-8")
        results = collections.defaultdict(collections.Counter)
        for (group, typed, intended), output in zip(rows, run_panel(tmp,panel,HARNESS), strict=True):
            count=results[group]
            count["inputs"] += 1
            if output=="protected" or not typed.islower():
                continue
            count["eligible"] += 1
            options=output.lower().split("\t") if output else []
            if not options:
                continue
            top=options[0]
            outcome="rescued" if top==intended.lower() else "wrong"
            count["first_"+outcome] += 1
            if len(options)==1:
                count["sole_"+outcome] += 1
            if len(typed)==len(top) and len(typed)>=7:
                diffs=[(a,b) for a,b in zip(typed,top) if a!=b]
                if len(diffs)==2 and all(neighbors(a,b) for a,b in diffs):
                    count["two_neighbors_"+outcome] += 1
        args.output.write_text(json.dumps({"panel_sha256":hashlib.sha256(panel.read_bytes()).hexdigest(),
                                          "groups":results},indent=2)+"\n",encoding="utf-8")


if __name__=="__main__":
    main()
