"""Next-word replay with only editor text preceding the caret. Never persist raw passages."""
import collections
import gzip
import hashlib
import json
from pathlib import Path
import re
import sys
import tempfile

from fuzzy_replay import CACHE, ROOT, run_panel
sys.path.insert(0,str(ROOT/"app/engine2"))
from corpus import segments, digest

HARNESS = """package ink.satz;
import java.nio.file.*;
import java.util.*;
public class RepairReplay {
    public static void main(String[] args) throws Exception {
        try(Predictor p=new Predictor(new android.content.Context())){
            for(String line:Files.readAllLines(Path.of(args[0]))){
                String[] fields=line.split("\\t");
                p.context(fields[0],EditorMemory.bounded(fields[1]));
                List<String> options=p.suggest("",true,false,false);
                int rank=0;
                for(int i=0;i<options.size();i++)if(options.get(i).equalsIgnoreCase(fields[2]))rank=i+1;
                System.out.println(rank);
            }
        }
    }
}
"""


def natural():
    panels=collections.defaultdict(list)
    with gzip.open(CACHE/"engine2/oasst.gz","rt",encoding="utf-8") as source:
        for line in source:
            m=json.loads(line)
            lang=m["lang"]
            if lang not in ("de","en") or m["deleted"] or m["synthetic"] or not m.get("review_result"):
                continue
            if int(digest(m["message_tree_id"])[:8],16)%12!=0:
                continue
            labels=m.get("labels") or {}
            flags=dict(zip(labels.get("name",[]),labels.get("value",[])))
            if any(flags.get(k,0)>.1 for k in ("pii","spam","hate_speech","sexual_content")):
                continue
            previous=""
            for sentence in segments(m["text"]):
                words=sentence.split()
                for i in range(2,len(words)):
                    cue=" ".join(words[i-2:i]).lower()
                    history=" ".join(words[max(0,i-12):i]).lower()
                    editor=(previous+" ".join(words[:i])+" ")[-1024:]
                    if re.search(r"(?<!\w)"+re.escape(cue)+r"\s+[\w’'-]+",editor[:-len(cue)-1],re.I):
                        panels[lang].append((history,editor,words[i]))
                previous=(previous+sentence+". ")[-1024:]
    for lang,panel in panels.items():
        for row in sorted(set(panel), key=lambda r:digest(repr(r)))[:750]:
            yield "public-repeated-cue-"+lang,row


def main():
    rows=list(natural())
    for cue, targets, name in [
        ("I need",["Zugangsberechtigung","Ersatzlieferung","Prüfprotokoll","Änderungswünsche"],"en-de"),
        ("ich prüfe",["backpressure","checkpointing","autoscaling","namespacing"],"de-en"),
    ]:
        for word in targets:
            rows.append(("constructed-switch-"+name,(cue.lower(),f"{cue} {word}. {cue} ",word)))
    with tempfile.TemporaryDirectory() as tmp:
        tmp=Path(tmp);panel=tmp/"panel.tsv"
        panel.write_text("".join("\t".join(row)+"\n" for _,row in rows),encoding="utf-8")
        results={"panel_sha256":hashlib.sha256(panel.read_bytes()).hexdigest()}
        baseline=[]
        for name,ref in [("baseline",sys.argv[1]),("candidate",None)]:
            groups=collections.defaultdict(collections.Counter)
            scores=run_panel(tmp,panel,HARNESS,ref)
            if ref: baseline=scores
            for (group,_),rank,old in zip(rows,scores,baseline,strict=True):
                c=groups[group];c["n"]+=1;c["top1"]+=rank=="1";c["top3"]+=rank!="0"
                if ref is None:
                    c["gained_top3"]+=old=="0" and rank!="0"
                    c["lost_top3"]+=old!="0" and rank=="0"
            results[name]=groups
    Path(sys.argv[2]).write_text(json.dumps(results,indent=2)+"\n",encoding="utf-8")


if __name__=="__main__":
    main()
