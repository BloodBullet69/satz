package ink.satz;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Satz-Check (plan A1, maintainer's choice B of 2026-12-16): when a sentence is finished, the sentence that best explains all
 * its taps together. Only offered in the strip, never written without a tap.
 *
 *     cost(sentence) = sum over words of  touch(word | taps)  +  LAMBDA * context(word | the sentence's own previous words)
 *
 * touch is the touch decoder's tap cost without its word prior, context the Space decision's context cost (n-gram share mixed
 * with context.onnx). A word is offered when the best sentence costs more than TAU more with that word put back. The same
 * computation as app/everyday/a1_replay.py, where the parameters were chosen on zw-dev and measured once on test28a
 * (docs/research/satz-check-replay.md): like the replay without the writer's own key centres (TouchModel), which were not
 * measured with it; the geometry follows the umlaut row when it is on (review of #591: "gur" read on the wrong keys). Runs on the prediction worker. Keeps nothing: the taps of the sentence stay in memory
 * until it is checked and are then dropped.
 */
final class SentenceCheck {
    static final double LAMBDA=1.5,OOV=22,TAU=12;
    static final int BEAM=8,MAX_WORDS=40;

    /** A word of the sentence: the letters typed (null if not typed here), their taps (null without), what stands on screen. */
    static final class Word{
        final String typed;final List<float[]> taps;final String screen;
        Word(String typed,List<float[]> taps,String screen){this.typed=typed;this.taps=taps;this.screen=screen;}
    }
    private static final class Cand{final String w;final double spatial;final boolean known;Cand(String w,double s,boolean k){this.w=w;spatial=s;known=k;}}
    private static final class Hyp{final Hyp prev;final String w;final double cost;final String history;
        Hyp(Hyp p,String w,double c,String h){prev=p;this.w=w;cost=c;history=h;}}

    private final SpaceCorrection model;private final Predictor predictor;
    private final Map<String,float[]> shares=new HashMap<>();
    SentenceCheck(SpaceCorrection model,Predictor predictor){this.model=model;this.predictor=predictor;}

    private float[] shares(String history){
        if(shares.containsKey(history))return shares.get(history);
        if(predictor!=null)predictor.context(history);
        float[] s=model.neuralShares(history);shares.put(history,s);return s;
    }
    private double ctx(Cand c,String history){return c.known?model.contextCosts(c.w,c.w,history,shares(history))[0]:OOV;}
    private static String join(String h,String w){
        String j=h.isEmpty()?w:h+" "+w;String[] parts=j.split(" ");
        return parts.length<=Predictor.WINDOW?j:String.join(" ",Arrays.copyOfRange(parts,parts.length-Predictor.WINDOW,parts.length));
    }
    private double score(String[] seq,List<List<Cand>> cands){
        double c=0;String h="";
        for(int i=0;i<seq.length;i++){for(Cand x:cands.get(i))if(x.w.equals(seq[i])){c+=x.spatial+LAMBDA*ctx(x,h);break;}h=join(h,seq[i]);}
        return c;
    }

    /**
     * The checked words (lower case, as the lexicon keeps them), one per word of the sentence; null where the word stays as it
     * is on screen. Null for the whole sentence when nothing is worth offering.
     */
    String[] check(List<Word> sentence,boolean german,boolean umlautKeys){
        int n=sentence.size();if(n==0||n>MAX_WORDS||!model.touchReady())return null;
        TouchDecoder touch=model.touchDecoder();
        String[] screen=new String[n];List<List<Cand>> cands=new ArrayList<>();boolean any=false;
        for(int i=0;i<n;i++){
            Word word=sentence.get(i);screen[i]=Predictor.norm(word.screen);List<Cand> c=new ArrayList<>();cands.add(c);
            String q=word.typed==null?null:Predictor.norm(word.typed);
            boolean located=q!=null&&word.taps!=null&&word.taps.size()==q.length()&&word.taps.stream().allMatch(t->t!=null);
            double[][] cost=null;double literal=0;
            if(located&&q.chars().allMatch(Character::isLetter)&&q.length()<=TouchDecoder.MAX_LENGTH){
                cost=TouchDecoder.costs(q,word.taps,german,umlautKeys);
                for(int t=0;t<q.length()&&cost!=null;t++){int s=TouchDecoder.SYMBOLS.indexOf(q.charAt(t));if(s<0)cost=null;else literal+=cost[t][s];}
            }
            if(cost==null){c.add(new Cand(screen[i],0,model.wordId(screen[i])>=0));continue;}   // not typed here, or not by letters: stays
            List<Double> totals=new ArrayList<>();List<String> found=touch.whole(cost,TouchDecoder.KEEP,totals);
            Set<String> seen=new HashSet<>();
            for(int k=0;k<found.size();k++){String w=found.get(k);int id=model.wordId(w);
                if(id<0||!seen.add(w))continue;c.add(new Cand(w,totals.get(k)+Math.log(model.frequency(id)),true));}
            // The word on screen; the typed letters only where Space left them (Satz-Check never brings back replaced letters).
            if(seen.add(screen[i])){
                double s=screen[i].equals(q)?literal:screen[i].length()==q.length()?TouchDecoder.tapCost(cost,screen[i]):literal+TouchDecoder.EDIT;
                c.add(new Cand(screen[i],s,model.wordId(screen[i])>=0));
            }
            any|=c.size()>1;
        }
        if(!any)return null;
        List<Hyp> hyps=new ArrayList<>();hyps.add(new Hyp(null,null,0,""));
        for(int i=0;i<n;i++){
            List<Hyp> next=new ArrayList<>();
            for(Hyp h:hyps)for(Cand c:cands.get(i))next.add(new Hyp(h,c.w,h.cost+c.spatial+LAMBDA*ctx(c,h.history),join(h.history,c.w)));
            next.sort(Comparator.comparingDouble(x->x.cost));
            hyps=new ArrayList<>(next.subList(0,Math.min(BEAM,next.size())));
        }
        String[] best=new String[n];Hyp h=hyps.get(0);
        for(int i=n-1;i>=0;i--){best[i]=h.w;h=h.prev;}
        double bestCost=score(best,cands);String[] out=new String[n];boolean offered=false;
        for(int i=0;i<n;i++){
            if(best[i].equals(screen[i]))continue;
            String[] back=best.clone();back[i]=screen[i];
            if(score(back,cands)-bestCost>TAU){out[i]=best[i];offered=true;}
        }
        return offered?out:null;
    }

    /** The checked word written as the screen word is: a capital where it has one or the lexicon writes the word with one. */
    static String shaped(SpaceCorrection model,String checked,String screen){
        boolean capital=!screen.isEmpty()&&Character.isUpperCase(screen.codePointAt(0));
        boolean allCaps=screen.length()>1&&screen.equals(screen.toUpperCase(Locale.ROOT))&&!screen.equals(screen.toLowerCase(Locale.ROOT));
        return allCaps?checked.toUpperCase(Locale.ROOT):model.display(checked,capital);
    }
}
