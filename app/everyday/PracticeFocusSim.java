package ink.satz;

import java.util.*;

/**
 * Desktop simulation for the daily practice focus (Issue #121), run by practice_focus.py against the real PracticeSet.
 * Synthetic writers with known weak spots (slips with a set rate, keys hit with offset and scatter) practise ten
 * sentences a day for DAYS days, once with random sentences (Focus.NONE, the behaviour before) and once with the focus
 * that Vault.practiceFocus would build from the same kind of data. Both arms of a writer share its weak spots and seed.
 * Everyday typing adds evidence in both arms alike: taps for the histograms and now and then a fixed slip.
 * Reports per arm how often the practice met the writer's weak spots, when the keyboard first used what it learned
 * (touch offset of a weak key, Vault.touchBias; slip pattern, Vault.practicePatterns), how many letters the practice
 * still covered, and how often the focus named something that is not a weak spot (control writers have none).
 * All constants below were set before the first run and not tuned on its output.
 */
public final class PracticeFocusSim {
    static final int DAYS=14,EVERYDAY_TAPS=400;static final double EVERYDAY_FIX=.25;
    static final String LETTERS="abcdefghijklmnopqrstuvwxyzäöüß";
    /** Slips a writer can have: signature typed>meant, as PracticeSet.signature writes them. */
    static final String[] SLIPS={"e>r","r>e","i>o","o>i","n>m","m>n","a>s","s>a","t>z","z>t","u>i","ie>ei","ei>ie",">h",">n",">r","s>","n>","u>ü","o>ö","a>ä"};
    static final class Writer {
        final List<String> slips=new ArrayList<>();final Map<String,Double> rate=new HashMap<>();
        final Map<Character,double[]> keys=new HashMap<>();final Set<Character> weakKeys=new HashSet<>();
        Writer(long seed,boolean control){
            Random r=new Random(seed);
            for(char c:LETTERS.toCharArray())keys.put(c,new double[]{r.nextGaussian()*.05,r.nextGaussian()*.04,.17,.15});
            if(control)return;
            int slipCount=1+r.nextInt(2),keyCount=1+r.nextInt(2);
            while(slips.size()<slipCount){String s=SLIPS[r.nextInt(SLIPS.length)];if(!slips.contains(s)){slips.add(s);rate.put(s,.08+.12*r.nextDouble());}}
            String common="aeinrstdhulcgmobwfkzpv";
            while(weakKeys.size()<keyCount){
                char c=common.charAt(r.nextInt(common.length()));if(!weakKeys.add(c))continue;
                keys.put(c,new double[]{(r.nextBoolean()?1:-1)*(.22+.12*r.nextDouble()),.10*r.nextGaussian(),.26,.22});
            }
        }
    }
    /** What the Vault holds in one arm: fixed slips with their days and words, histograms, practice touch calibration. */
    static final class Store {
        final Map<String,Set<Long>> slipDays=new HashMap<>();final Map<String,Set<String>> slipWords=new HashMap<>();
        final Map<Character,int[]> bins=new HashMap<>();
        final Map<Character,int[]> calibration=new HashMap<>();final Map<Character,Set<Integer>> prompts=new HashMap<>();
        void slip(String sig,String word,long day){slipDays.computeIfAbsent(sig,k->new HashSet<>()).add(day);slipWords.computeIfAbsent(sig,k->new HashSet<>()).add(word);}
        boolean pattern(String sig){return slipWords.getOrDefault(sig,Collections.emptySet()).size()>=2&&slipDays.getOrDefault(sig,Collections.emptySet()).size()>=3;}
        boolean bias(char c){int[] k=calibration.get(c);return k!=null&&k[0]>=12&&prompts.getOrDefault(c,Collections.emptySet()).size()>=3;}
        void tap(char c,double x,double y){
            double e=.75;if(!(x>=-e&&x<=e&&y>=-e&&y<=e))return;
            int col=Math.min(8,(int)((x+e)*9/(2*e))),row=Math.min(6,(int)((y+e)*7/(2*e)));
            bins.computeIfAbsent(c,k->new int[63])[row*9+col]++;
        }
        PracticeSet.Focus focus(long today){
            Map<String,Integer> mistakes=new HashMap<>();
            for(Map.Entry<String,Set<Long>> e:slipDays.entrySet()){int n=0;for(long d:e.getValue())if(d<today)n++;if(n>0)mistakes.put(e.getKey(),n);}
            Map<String,double[]> keys=new HashMap<>();
            for(Map.Entry<Character,int[]> e:bins.entrySet()){
                int[] b=e.getValue();double n=0,sx=0,sy=0,qx=0,qy=0;
                for(int i=0;i<63;i++){if(b[i]==0)continue;double x=(i%9+.5)*(1.5/9)-.75,y=(i/9+.5)*(1.5/7)-.75;n+=b[i];sx+=b[i]*x;sy+=b[i]*y;qx+=b[i]*x*x;qy+=b[i]*y*y;}
                if(n==0)continue;double mx=sx/n,my=sy/n;
                keys.put(String.valueOf(e.getKey()),new double[]{n,mx,my,Math.max(0,qx/n-mx*mx),Math.max(0,qy/n-my*my)});
            }
            return PracticeSet.focus(mistakes,keys);
        }
    }
    static String meant(String sig){return PracticeSet.practiseText(sig);}
    /** The word as typed with this slip at one of the places it can happen, or null. */
    static String apply(String word,String sig,int at){
        int arrow=sig.indexOf('>');String typed=sig.substring(0,arrow),right=sig.substring(arrow+1);
        if(right.isEmpty()){ // extra letter: typed twice
            return word.substring(0,at+1)+typed+word.substring(at+1);
        }
        return word.substring(0,at)+typed+word.substring(at+right.length());
    }
    static final class Arm {
        final Store store=new Store();int[] weakMeetings=new int[DAYS];int slipMeetings,keyMeetings;int[] slipFixes=new int[DAYS];
        int keyBiasDay=-1,patternDay=-1;final Set<Character> letters=new HashSet<>();final Set<String> sentences=new HashSet<>();
        int focusDays,falseTargets,targets;long nanos;
    }
    static Arm run(Writer w,long seed,boolean focused){
        Arm arm=new Arm();Random r=new Random(seed*31+7);
        String freq=String.join(" ",PracticeSet.today(0)).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}]","");
        for(int day=0;day<DAYS;day++){
            long d=1000+day;
            long t0=System.nanoTime();
            PracticeSet.Focus focus=focused?arm.store.focus(d):PracticeSet.Focus.NONE;
            List<String> sentences=PracticeSet.today(d,focus);arm.nanos+=System.nanoTime()-t0;
            if(!focus.isEmpty()){
                arm.focusDays++;
                for(PracticeSet.Target t:focus.targets){
                    arm.targets++;
                    boolean real=t.kind==PracticeSet.Target.Kind.KEY?w.weakKeys.contains(t.text.charAt(0)):w.slips.contains(t.pattern);
                    if(!real)arm.falseTargets++;
                }
            }
            for(String sentence:sentences){
                arm.sentences.add(sentence);int prompt=sentence.hashCode();
                Map<Character,Integer> perKey=new HashMap<>();
                for(String word:sentence.toLowerCase(Locale.ROOT).split("[^\\p{L}]+")){
                    if(word.isEmpty())continue;
                    for(String sig:w.slips){
                        String text=meant(sig);
                        for(int at=word.indexOf(text);at>=0;at=word.indexOf(text,at+1)){
                            arm.weakMeetings[day]++;arm.slipMeetings++;
                            if(r.nextDouble()<w.rate.get(sig)){
                                String wrong=apply(word,sig,at);
                                if(sig.equals(PracticeSet.signature(wrong,word))){arm.store.slip(sig,word,d);arm.slipFixes[day]++;}
                            }
                        }
                    }
                    for(char c:word.toCharArray()){
                        double[] k=w.keys.get(c);if(k==null)continue;
                        if(w.weakKeys.contains(c)){arm.weakMeetings[day]++;arm.keyMeetings++;}
                        arm.letters.add(c);
                        double x=k[0]+k[2]*r.nextGaussian(),y=k[1]+k[3]*r.nextGaussian();arm.store.tap(c,x,y);
                        if(Math.abs(x)<=.75)perKey.merge(c,1,Integer::sum);
                    }
                }
                for(Map.Entry<Character,Integer> e:perKey.entrySet()){
                    int[] k=arm.store.calibration.computeIfAbsent(e.getKey(),x->new int[1]);k[0]=Math.min(512,k[0])+Math.min(8,e.getValue());
                    Set<Integer> p=arm.store.prompts.computeIfAbsent(e.getKey(),x->new HashSet<>());if(p.size()<3)p.add(prompt);
                }
            }
            // Everyday typing, the same in both arms: taps with the writer's hand, and now and then a slip fixed in an everyday word.
            Random everyday=new Random(seed*1009+day);
            for(int i=0;i<EVERYDAY_TAPS;i++){
                char c=freq.charAt(everyday.nextInt(freq.length()));double[] k=w.keys.get(c);
                arm.store.tap(c,k[0]+k[2]*everyday.nextGaussian(),k[1]+k[3]*everyday.nextGaussian());
            }
            for(String sig:w.slips)if(everyday.nextDouble()<EVERYDAY_FIX)arm.store.slip(sig,"everyday"+everyday.nextInt(40),d);
            if(arm.keyBiasDay<0&&!w.weakKeys.isEmpty()){boolean all=true;for(char c:w.weakKeys)all&=arm.store.bias(c);if(all)arm.keyBiasDay=day;}
            if(arm.patternDay<0&&!w.slips.isEmpty()){boolean all=true;for(String s:w.slips)all&=arm.store.pattern(s);if(all)arm.patternDay=day;}
        }
        return arm;
    }
    public static void main(String[] args){
        int first=Integer.parseInt(args[0]),writers=Integer.parseInt(args[1]),controls=Integer.parseInt(args[2]);
        StringBuilder out=new StringBuilder();
        for(int i=0;i<writers+controls;i++){
            long seed=first+i;boolean control=i>=writers;Writer w=new Writer(seed,control);
            for(boolean focused:new boolean[]{false,true}){
                Arm a=run(w,seed,focused);int meet=0;for(int m:a.weakMeetings)meet+=m;int fixes=0;for(int f:a.slipFixes)fixes+=f;
                out.append(seed).append('\t').append(control?"control":"writer").append('\t').append(focused?"focus":"random").append('\t')
                   .append(meet).append('\t').append(fixes).append('\t').append(a.keyBiasDay).append('\t').append(a.patternDay).append('\t')
                   .append(a.letters.size()).append('\t').append(a.sentences.size()).append('\t').append(a.focusDays).append('\t')
                   .append(a.targets).append('\t').append(a.falseTargets).append('\t').append(a.nanos/DAYS).append('\t').append(a.slipMeetings).append('\t').append(a.keyMeetings).append('\n');
            }
        }
        System.out.print(out);
    }
}
