"""Paired replay of the suggestion strip with and without tap positions (Gboard plan step B).

Uses the touch-point panel of touch_bench.py (real TSI tap offsets on the Satz letter geometry).
The baseline replays Predictor.suggest() of a named commit on the resolved letters; the candidate replays
the working tree's Predictor.suggest(..., taps) with the same tap positions SatzIME passes on.
Both see the true previous words as context. The Space decision is not touched by step B.
Only aggregate counts are written; no typed or target text is recorded.
Usage: python touch_strip.py --split dev|test5 --baseline <commit> results/touch-strip/<name>.json
"""
import argparse
import collections
import hashlib
import json
import subprocess
import tempfile
from pathlib import Path

import fuzzy_replay as base
import touch_bench as bench

ROOT = base.ROOT

HARNESS = """package ink.satz;
import java.nio.file.*;
import java.util.*;
public class RepairReplay {
    static List<String> fill(Predictor predictor,List<String> base,String prefix,boolean german){
        LinkedHashMap<String,String> words=new LinkedHashMap<>();
        for(String w:base)words.putIfAbsent(Predictor.norm(w),w);
        if(words.size()<3)for(String w:predictor.wholeWordRepairs(prefix,german)){words.putIfAbsent(Predictor.norm(w),w);if(words.size()==3)break;}
        return new ArrayList<>(words.values());
    }
    public static void main(String[] args) throws Exception {
        boolean touch=args[1].equals("touch");
        try(Predictor predictor=new Predictor(new android.content.Context())){
            predictor.enableNeural(new android.content.Context());
            if(!predictor.neural())throw new IllegalStateException("neural context model did not load");
            predictor.spellModel();
            OVERRIDE
            for(String row:Files.readAllLines(Path.of(args[0]))){
                String[] f=row.split("\\t",-1);
                boolean german=f[0].equals("de");
                predictor.context(f[2]);
                List<float[]> taps=new ArrayList<>();
                if(!f[3].isEmpty())for(String q:f[3].split(";")){
                    if(q.equals("-")){taps.add(null);continue;}
                    String[] xy=q.split(",");taps.add(new float[]{Float.parseFloat(xy[0]),Float.parseFloat(xy[1])});
                }
                StringBuilder out=new StringBuilder(),calls=new StringBuilder();
                for(int i=1;i<=f[1].length();i++){
                    long s=System.nanoTime();
                    List<String> top=TOUCHCALL;
                    calls.append(calls.length()==0?"":",").append(System.nanoTime()-s);
                    out.append(String.join("|",top.subList(0,Math.min(3,top.size()))).toLowerCase(Locale.ROOT)).append('\\t');
                }
                System.out.println(out.append(calls));
            }
        }
    }
}
"""
# As SatzIME.predict(): no repair fill inside suggest(); whole-word repairs fill empty slots afterwards.
PLAIN = "fill(predictor,predictor.suggest(f[1].substring(0,i),german,false,false),f[1].substring(0,i),german)"
TOUCH = "fill(predictor,predictor.suggest(f[1].substring(0,i),german,false,false,taps.subList(0,i)),f[1].substring(0,i),german)"


def serialize(row):
    geo = bench.Geometry(row["lang"])
    width = len(geo.rows[0])
    parts = []
    for tap in row["taps"]:
        if isinstance(tap, str):
            parts.append("-")
            continue
        x, y = tap
        r = min(2, max(0, int(y // 1)))
        parts.append(f"{x / width:.4f},{y - r:.4f}")
    return ";".join(parts)


def replay(rows, ref, touch):
    harness = HARNESS.replace("TOUCHCALL", TOUCH if touch else PLAIN)
    harness = harness.replace("OVERRIDE", "")
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        path = tmp / "panel.tsv"
        path.write_text("".join(f"{r['lang']}\t{r['typed']}\t{r['history']}\t{serialize(r)}\n" for r in rows), encoding="utf-8")
        for name in ("Predictor", "EditorMemory", "SpaceCorrection", "FuzzyRepair", "TouchDecoder", "TouchModel", "LetterGeometry"):
            source = ROOT / base.SRC / (name + ".java")
            if ref:
                code = subprocess.run(["git", "show", f"{ref}:{(base.SRC / (name + '.java')).as_posix()}"], cwd=ROOT, capture_output=True).stdout
            else:
                code = source.read_bytes()
            if code:
                (tmp / source.name).write_bytes(code)
        lines = base.run_panel(tmp, path, harness.replace('args[1].equals("touch")', "true" if touch else "false"), ref)
        return [line.split("\t") for line in lines]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--split", choices=bench.SOURCES, required=True)
    parser.add_argument("--baseline", required=True)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    rows = bench.panel(args.split, bench.offsets(bench.WRITERS[args.split]))
    before = replay(rows, args.baseline, False)
    after = replay(rows, None, True)
    result = aggregate(rows, before, after)
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    dirty = bool(subprocess.check_output(["git", "status", "--porcelain", "app/src"], cwd=ROOT, text=True).strip())
    panel_text = "".join(f"{r['lang']}\t{r['condition']}\t{r['typed']}\t{r['target']}\n" for r in rows)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(dict(split=args.split, baseline=args.baseline, candidate_parent=head, worktree_dirty=dirty,
                                           panel_sha256=hashlib.sha256(panel_text.encode()).hexdigest(),
                                           groups=result), indent=2) + "\n", encoding="utf-8")


def aggregate(rows, before, after):
    groups = collections.defaultdict(collections.Counter)
    slow = collections.defaultdict(list)
    for row, b, a in zip(rows, before, after, strict=True):
        target, clean = row["target"], row["typed"] == row["target"]
        key = f"{row['condition']}-{row['lang']}"
        g = groups[key]
        g["words"] += 1
        g["clean"] += clean
        slow[key, "baseline"].extend(int(v) for v in b[-1].split(",") if v)
        slow[key, "candidate"].extend(int(v) for v in a[-1].split(",") if v)
        sb, sa = b[:-1], a[:-1]
        if not sb:
            continue
        eb, ea = sb[-1].split("|"), sa[-1].split("|")
        part = "clean" if clean else "damaged"
        for side, end in (("baseline", eb), ("candidate", ea)):
            g[f"{side}_top3_end_{part}"] += target in end
            g[f"{side}_first_end"] += bool(end) and end[0] == target
        g[f"gained_{part}"] += target in ea and target not in eb
        g[f"lost_{part}"] += target in eb and target not in ea
        g["first_slot_changed"] += sum(x.split("|")[0] != y.split("|")[0] for x, y in zip(sb, sa))
        g["prefix_strips"] += len(sb)
        if len(target) >= 5 and len(sb) >= 4:
            g["long"] += 1
            g["baseline_top3_by_4_taps"] += target in sb[3].split("|")
            g["candidate_top3_by_4_taps"] += target in sa[3].split("|")
    result = {}
    for key in sorted(groups):
        g = dict(sorted(groups[key].items()))
        for side in ("baseline", "candidate"):
            ts = sorted(slow[key, side])
            g[f"{side}_tap_host_p95_ms"] = round(ts[int(.95 * (len(ts) - 1))] / 1e6, 3)
        result[key] = g
    return result


if __name__ == "__main__":
    main()
