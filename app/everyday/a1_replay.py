"""Satz-Check (plan A1) as a desktop replay: decode a whole typed sentence again when it is finished.

Every word is first decided at Space as in the app (SpaceCorrection.correct with the tap positions, the neural context
model on the words already on screen). When the sentence ends, a beam search looks for the sentence that best explains
all taps together:

    cost(sentence) = sum over words of  touch(word | taps)  +  LAMBDA * context(word | the sentence's own previous words)

touch is the touch decoder's tap cost (TouchDecoder.whole, without its word prior), context is the cost of the Space
decision's context model (n-gram share mixed with context.onnx, SpaceCorrection.contextCosts). Because the context of
word i+1 depends on word i, later words can change an earlier choice, which the Space decision cannot. Candidates per
word: the decoder's KEEP cheapest words, the typed letters and what Space left on screen. Typed letters outside the
lexicon cost OOV instead of a context cost.

Satz-Check would only ever offer the result on a tap (plan A1); the replay writes, per sentence, the screen after Space,
the best sentence and the margin cost(screen) - cost(best). The offer threshold TAU is applied here in Python, so one
run serves every threshold. Only aggregate counts are written, never typed or target text.

Abort point (plan A1): fewer than about 1 extra repaired sentence per 50 sentences with mistakes, or more than 1 false
change per 20 repairs -> stop.

Usage: KEYBOARD_CACHE=... python a1_replay.py --set zw-dev [--sentences N] [--lambda 1.0] [--oov 14] [--beam 8]
       [--tau 0,1,2,4] results/satz-check/<name>.json
"""
import argparse
import collections
import json
import subprocess
import tempfile
from pathlib import Path

import fuzzy_replay as base
import touch_bench as bench
import touch_space as ts
import tipp_zwilling as zw
import zwilling_replay as zr

ROOT = base.ROOT

HARNESS = r"""package ink.satz;
import java.nio.file.*;
import java.util.*;
public class RepairReplay {
    static SpaceCorrection model;static Predictor predictor;static TouchDecoder touch;static String[] words;static float[] frequency;
    static final Map<String,float[]> SHARES=new HashMap<>();
    static float[] shares(String history){
        if(SHARES.containsKey(history))return SHARES.get(history);
        predictor.context(history);float[] s=model.neuralShares(history);
        SHARES.put(history,s);return s;
    }
    static final class Cand{final String w;final double spatial;final boolean known;Cand(String w,double s,boolean k){this.w=w;spatial=s;known=k;}}
    static final class Hyp{final Hyp prev;final String w;final double cost;final String history;
        Hyp(Hyp p,String w,double c,String h){prev=p;this.w=w;cost=c;history=h;}}
    static double lambda,oov;static int beam;
    static double ctx(Cand c,String history){
        if(!c.known)return oov;
        float[] share=shares(history);
        return model.contextCosts(c.w,c.w,history,share)[0];
    }
    static String join(String h,String w){return h.isEmpty()?w:h+" "+w;}
    static double score(String[] seq,List<List<Cand>> cands){
        double c=0;String h="";
        for(int i=0;i<seq.length;i++){for(Cand x:cands.get(i))if(x.w.equals(seq[i])){c+=x.spatial+lambda*ctx(x,h);break;}h=join(h,seq[i]);}
        return c;
    }
    public static void main(String[] args) throws Exception {
        lambda=Double.parseDouble(System.getProperty("a1.lambda","1"));oov=Double.parseDouble(System.getProperty("a1.oov","14"));
        beam=Integer.getInteger("a1.beam",8);
        try(Predictor p=new Predictor(new android.content.Context())){
            predictor=p;model=p.spellModel();
            p.enableNeural(new android.content.Context());
            if(!p.neural())throw new IllegalStateException("neural context model did not load");
            java.lang.reflect.Field f=SpaceCorrection.class.getDeclaredField("touch");f.setAccessible(true);touch=(TouchDecoder)f.get(model);
            f=SpaceCorrection.class.getDeclaredField("words");f.setAccessible(true);words=(String[])f.get(model);
            f=SpaceCorrection.class.getDeclaredField("frequency");f.setAccessible(true);frequency=(float[])f.get(model);
            for(String row:Files.readAllLines(Path.of(args[0]))){
                String[] cells=row.split("\t",-1);boolean german=cells[0].equals("de");
                int n=(cells.length-1)/2;
                String[] typed=new String[n],screen=new String[n];List<List<float[]>> taps=new ArrayList<>();
                SHARES.clear();   // shares are only reused within a sentence (they are vocabulary-sized arrays)
                long start=System.nanoTime();
                // 1. Space, word by word, on the words already on screen (as the app does).
                String history="";
                for(int i=0;i<n;i++){
                    typed[i]=cells[1+2*i];List<float[]> t=new ArrayList<>();
                    if(!cells[2+2*i].isEmpty())for(String q:cells[2+2*i].split(";")){
                        if(q.equals("-")){t.add(null);continue;}
                        String[] xy=q.split(",");t.add(new float[]{Float.parseFloat(xy[0]),Float.parseFloat(xy[1])});
                    }
                    taps.add(t);
                    if(t.isEmpty()){screen[i]=typed[i].toLowerCase(Locale.ROOT);history=join(history,screen[i]);continue;}  // not typed (skip)
                    shares(history);
                    String fixed=model.correct(typed[i],german,false,Collections.emptySet(),history,null,t,false);
                    screen[i]=(fixed==null?typed[i]:fixed).toLowerCase(Locale.ROOT);
                    history=join(history,screen[i]);
                }
                long space=System.nanoTime();
                // 2. Candidates per word.
                List<List<Cand>> cands=new ArrayList<>();
                for(int i=0;i<n;i++){
                    String q=typed[i].toLowerCase(Locale.ROOT);List<Cand> c=new ArrayList<>();
                    boolean located=taps.get(i).size()==q.length()&&taps.get(i).stream().allMatch(Objects::nonNull);
                    if(!located||!q.chars().allMatch(Character::isLetter)){   // punctuation, digits, untapped: keep what is there
                        c.add(new Cand(screen[i],0,Arrays.binarySearch(words,screen[i])>=0));cands.add(c);continue;
                    }
                    double[][] cost=TouchDecoder.costs(q,taps.get(i),german,false);
                    List<Double> totals=new ArrayList<>();List<String> found=touch.whole(cost,TouchDecoder.KEEP,totals);
                    double literal=0;boolean ok=true;
                    for(int t=0;t<q.length();t++){int s=TouchDecoder.SYMBOLS.indexOf(q.charAt(t));if(s<0){ok=false;break;}literal+=cost[t][s];}
                    if(!ok){c.add(new Cand(screen[i],0,Arrays.binarySearch(words,screen[i])>=0));cands.add(c);continue;}
                    Set<String> seen=new HashSet<>();
                    for(int k=0;k<found.size();k++){String w=found.get(k);int id=Arrays.binarySearch(words,w);
                        if(id<0||!seen.add(w))continue;c.add(new Cand(w,totals.get(k)+Math.log(frequency[id]),true));}
                    // The typed letters only when Space left them: Satz-Check offers words, it never brings back letters Space replaced.
                    for(String w:new String[]{screen[i]}){
                        if(!seen.add(w))continue;
                        double s=w.equals(q)?literal:w.length()==q.length()?TouchDecoder.tapCost(cost,w):literal+TouchDecoder.EDIT;
                        c.add(new Cand(w,s,Arrays.binarySearch(words,w)>=0));
                    }
                    cands.add(c);
                }
                // 3. Beam search over the sentence; the screen sentence is scored alone with the same costs.
                List<Hyp> hyps=new ArrayList<>(List.of(new Hyp(null,null,0,"")));
                double screenCost=0;String sh="";
                for(int i=0;i<n;i++){
                    for(Cand c:cands.get(i))if(c.w.equals(screen[i])){screenCost+=c.spatial+lambda*ctx(c,sh);break;}
                    sh=join(sh,screen[i]);
                    List<Hyp> next=new ArrayList<>();
                    for(Hyp h:hyps)for(Cand c:cands.get(i))next.add(new Hyp(h,c.w,h.cost+c.spatial+lambda*ctx(c,h.history),join(h.history,c.w)));
                    next.sort(Comparator.comparingDouble(x->x.cost));
                    hyps=new ArrayList<>(next.subList(0,Math.min(beam,next.size())));
                }
                String[] best=new String[n];Hyp h=hyps.get(0);
                for(int i=n-1;i>=0;i--){best[i]=h.w;h=h.prev;}
                // Per changed word: what the best sentence would cost more with that word put back to the screen's.
                double bestCost=score(best,cands);StringBuilder margins=new StringBuilder();
                for(int i=0;i<n;i++){
                    double m=0;
                    if(!best[i].equals(screen[i])){String[] back=best.clone();back[i]=screen[i];m=score(back,cands)-bestCost;}
                    margins.append(i==0?"":",").append((float)m);
                }
                long end=System.nanoTime();
                System.out.println(String.join(" ",screen)+"\t"+String.join(" ",best)+"\t"+(screenCost-bestCost)+"\t"+(space-start)+"\t"+(end-space)+"\t"+margins);
            }
        }
    }
}
"""


def sentences_of(manifest_sentences):
    """Per sentence: language, the words (target, typed, serialized taps, kinds, name) of the typed words."""
    out = []
    for s in manifest_sentences:
        width = len(bench.Geometry(s["lang"]).rows[0])
        ws = []
        for w in s["words"]:
            taps = [t if isinstance(t, str) else (t[0] * width, t[1]) for t in w.get("taps", [])]
            ws.append(dict(target=w["target"], typed=w.get("typed", w["target"]), taps=ts.serialize(dict(lang=s["lang"], taps=taps)),
                           kinds=w.get("kinds", []), name=bool(w.get("name")), skip=bool(w.get("skip"))))
        out.append(dict(lang=s["lang"], typist=s["typist"], words=ws))
    return out


def run(sents, lam, oov, beam):
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        panel = tmp / "panel.tsv"
        panel.write_text("".join(s["lang"] + "".join(f"\t{w['typed']}\t{w['taps']}" for w in s["words"]) + "\n" for s in sents),
                         encoding="utf-8")
        for name in ("TouchDecoder", "LetterGeometry", "SpaceGate", "SpaceGateContext", "SpaceGateClean", "SpaceGateCleanContext",
                     "ShiftGate", "ShiftGateContext", "CompoundGate", "TouchModel"):
            source = ROOT / base.SRC / (name + ".java")
            if source.exists():
                (tmp / source.name).write_bytes(source.read_bytes())
        import os
        old = os.environ.get("JAVA_TOOL_OPTIONS", "")
        os.environ["JAVA_TOOL_OPTIONS"] = f"{old} -Da1.lambda={lam} -Da1.oov={oov} -Da1.beam={beam}"
        try:
            return [line.split("\t") for line in base.run_panel(tmp, panel, HARNESS) if not line.startswith("Picked up")]
        finally:
            os.environ["JAVA_TOOL_OPTIONS"] = old


def evaluate(sents, outs, tau, untagged=False):
    """Counts for the offer threshold tau. A sentence is offered when the best sentence differs from the screen and the
    margin is above tau. Compared in lower case, words marked skip (not typed) are left out of the word counts."""
    g = collections.Counter()
    for s, (screen, best, _margin, _space, _check, margins) in zip(sents, outs, strict=True):
        screen, best = screen.split(" "), best.split(" ")
        margins = [float(m) for m in margins.split(",")]
        targets = [w["target"].lower() for w in s["words"]]
        # Satz-Check offers each changed word whose own margin is above tau (the rest of the best sentence stays as on screen).
        best = [b if m > tau else a for a, b, m in zip(screen, best, margins)]
        offered = best != screen
        wrong_before = any(a != t for a, t, w in zip(screen, targets, s["words"]) if not w["skip"])
        g["sentences"] += 1
        g["sentences_wrong_after_space"] += wrong_before
        if not offered:
            continue
        g["offers"] += 1
        after = best
        changed = fixed = broken = wrong_to_wrong = name_broken = 0
        for a, b, t, w in zip(screen, after, targets, s["words"]):
            if w["skip"] or a == b:
                continue
            changed += 1
            if a == t and b != t:
                broken += 1
                name_broken += w["name"]
            elif a != t and b == t:
                fixed += 1
            else:
                wrong_to_wrong += 1
        right_after = all(b == t for b, t, w in zip(after, targets, s["words"]) if not w["skip"])
        g["words_changed"] += changed
        g["words_repaired"] += fixed
        g["words_broken"] += broken
        g["words_broken_names"] += name_broken
        g["words_wrong_to_other_wrong"] += wrong_to_wrong
        g["sentences_repaired"] += wrong_before and right_after
        g["sentences_offer_with_break"] += broken > 0
        g["offers_on_right_sentences"] += not wrong_before
    g = dict(g)
    wrong = g.get("sentences_wrong_after_space", 0)
    g["repaired_sentences_per_50_wrong"] = round(50 * g.get("sentences_repaired", 0) / wrong, 2) if wrong else None
    rep = g.get("words_repaired", 0)
    # Names count double; a set without name tags (untagged) counts every falsely changed word double, as any could be a name.
    harm = 2 * g.get("words_broken", 0) if untagged else g.get("words_broken", 0) + g.get("words_broken_names", 0)
    g["false_changes_per_20_repairs"] = round(20 * harm / rep, 2) if rep else None
    # Exact integer comparison (50 * repaired >= wrong, 20 * harm <= repairs); rounding is for the printed ratios only (#587).
    g["passes_abort_point"] = bool(wrong and 50 * g.get("sentences_repaired", 0) >= wrong and 50 * g.get("sentences_repaired", 0) > 0
                                   and rep and 20 * harm <= rep)
    return g


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--set", required=True)
    parser.add_argument("--sentences", type=int)
    parser.add_argument("--skip", type=int, default=0, help="leave out the first N sentences per language and typist (a second dev slice)")
    parser.add_argument("--typists")
    parser.add_argument("--lambda", dest="lam", type=float, default=1.0)
    parser.add_argument("--oov", type=float, default=14.0)
    parser.add_argument("--beam", type=int, default=8)
    parser.add_argument("--tau", default="0,1,2,3,4,6,8")
    parser.add_argument("--untagged", action="store_true", help="the set has no name tags: every falsely changed word counts double")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    manifest, raw = zw.load(args.set)
    if args.typists:
        raw = [s for s in raw if s["typist"] in args.typists.split(",")]
    if args.sentences or args.skip:
        seen, kept = collections.Counter(), []
        for s in raw:
            seen[s["lang"], s["typist"]] += 1
            if args.skip < seen[s["lang"], s["typist"]] <= args.skip + (args.sentences or 10**9):
                kept.append(s)
        raw = kept
    sents = sentences_of(raw)
    outs = run(sents, args.lam, args.oov, args.beam)
    space_ms = sorted(int(o[3]) / 1e6 for o in outs)
    check_ms = sorted(int(o[4]) / 1e6 for o in outs)
    p95 = lambda v: round(v[min(len(v) - 1, int(.95 * len(v)))], 1) if v else None
    result = dict(set=args.set, set_sha256=manifest["set_sha256"], partial=bool(args.sentences or args.skip or args.typists), skip=args.skip,
                  sentences=len(sents), parameters=dict(lam=args.lam, oov=args.oov, beam=args.beam), untagged=args.untagged,
                  code=subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip(),
                  context="screen after Space as history, neural context model on", host_ms_p95=dict(space=p95(space_ms), check=p95(check_ms)),
                  by_tau={})
    for tau in [float(t) for t in args.tau.split(",")]:
        groups = {"all": evaluate(sents, outs, tau, args.untagged)}
        for key in sorted({s["lang"] for s in sents} | {s["typist"] for s in sents}):
            idx = [i for i, s in enumerate(sents) if key in (s["lang"], s["typist"])]
            groups[key] = evaluate([sents[i] for i in idx], [outs[i] for i in idx], tau, args.untagged)
        result["by_tau"][str(tau)] = groups
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    for tau, groups in result["by_tau"].items():
        a = groups["all"]
        print(tau, {k: a.get(k) for k in ("sentences_wrong_after_space", "offers", "sentences_repaired", "words_repaired",
                                         "words_broken", "words_broken_names", "words_wrong_to_other_wrong",
                                         "repaired_sentences_per_50_wrong", "false_changes_per_20_repairs", "passes_abort_point")})
    print("p95 ms", result["host_ms_p95"])


if __name__ == "__main__":
    main()
