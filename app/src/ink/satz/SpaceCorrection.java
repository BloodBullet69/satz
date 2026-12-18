package ink.satz;

import java.util.Arrays;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;

/** Full-word noisy-channel search over the immutable bilingual lexicon. No editor or user data retained. */
final class SpaceCorrection {
    static final String ALPHABET="abcdefghijklmnopqrstuvwxyzäöüß";

    enum Reason {
        LENGTH, CASING, COMMON_TYPO, UNSUPPORTED_CHARACTERS, KNOWN_WORD,
        SHORT_CONTEXT_RULE, SHORT_CONTEXT_ACCEPTED, SHORT_CONTEXT_DECLINED,
        NO_CANDIDATE, SCORE_ACCEPTED, SCORE_DECLINED, MULTI_ACCEPTED,
        TOUCH_ACCEPTED, TOUCH_DECLINED, UMLAUT_ACCEPTED, COMPOUND_ACCEPTED
    }

    static final class Candidate {
        final String word;
        // The score is context mass for short words and the noisy-channel score otherwise.
        // A spelling rule has no score.
        final Double score,frequency,editLikelihood,contextBoost,contextMass;
        final boolean practiceBoost;

        private Candidate(String word,Double score,Double frequency,Double editLikelihood,
                          Double contextBoost,Double contextMass,boolean practiceBoost){
            this.word=word;
            this.score=score;
            this.frequency=frequency;
            this.editLikelihood=editLikelihood;
            this.contextBoost=contextBoost;
            this.contextMass=contextMass;
            this.practiceBoost=practiceBoost;
        }
    }

    /** Optional caller-owned result of one correction evaluation. */
    static final class Trace {
        Reason reason;
        Candidate first,second;
        /** The compound reading CompoundGate was asked about and its inputs, or null (for fitting and checks). */
        String compound;double[] compoundInputs;
    }

    private static String finish(Trace trace,Reason reason,String replacement){
        if(trace!=null)trace.reason=reason;
        return replacement;
    }

    private final String[] words;
    private final float[] frequency;
    private final double[] cumulative;
    private final boolean[] capital;
    private final long[] histories;
    private final int[] offsets,successors;
    private final float[] mass;
    private final FuzzyRepair fuzzy;
    private final TouchDecoder touch;
    private final float[] base,decay;
    private final int[] trigrams,bigrams;
    /** Lexicon id to the neural model's word index plus 2 (1: not in its vocabulary), or null without the neural context. */
    private final int[] neuralId;
    /** The word shares of one run of the neural context model and the input it ran on. Written by the prediction worker. */
    private static final class Neural {
        final long[] seq;final float[] share;
        Neural(long[] seq,float[] share){this.seq=seq;this.share=share;}
    }
    private volatile Neural neural;
    /** Typing language "English only" (set by Predictor.spellModel): no German rules (und, nicht, ist) and no umlaut repairs. */
    boolean englishOnly;
    /** With englishOnly the English share of each lexicon word (Predictor), 0 for a word that is no English word. */
    float[] english;
    /** Both languages: lang.share as bytes (Predictor.share), or null. */
    byte[] languages;
    SpaceCorrection(String[] words,float[] frequency,boolean[] capital,long[] histories,int[] offsets,int[] successors,float[] mass){
        this(words,frequency,capital,histories,offsets,successors,mass,null);
    }
    SpaceCorrection(String[] words,float[] frequency,boolean[] capital,long[] histories,int[] offsets,int[] successors,float[] mass,FuzzyRepair fuzzy){
        this(words,frequency,capital,histories,offsets,successors,mass,fuzzy,null,null,null);
    }
    SpaceCorrection(String[] words,float[] frequency,boolean[] capital,long[] histories,int[] offsets,int[] successors,float[] mass,FuzzyRepair fuzzy,
                    TouchDecoder touch,float[] base,float[] decay){
        this(words,frequency,capital,histories,offsets,successors,mass,fuzzy,touch,base,decay,null);
    }
    SpaceCorrection(String[] words,float[] frequency,boolean[] capital,long[] histories,int[] offsets,int[] successors,float[] mass,FuzzyRepair fuzzy,
                    TouchDecoder touch,float[] base,float[] decay,int[] neuralId){
        this.neuralId=neuralId;
        this.words=words;this.frequency=frequency;this.capital=capital;this.fuzzy=fuzzy;this.touch=fuzzy==null?null:touch;this.base=base;this.decay=decay;
        trigrams=fuzzy==null?null:new int[SYMBOLS*SYMBOLS*SYMBOLS];bigrams=fuzzy==null?null:new int[SYMBOLS*SYMBOLS];
        if(fuzzy!=null)for(String word:words){
            int a=0,b=0;
            for(int i=0;i<=word.length();i++){
                int c=i<word.length()?symbol(word.charAt(i)):1;
                trigrams[(a*SYMBOLS+b)*SYMBOLS+c]++;bigrams[a*SYMBOLS+b]++;a=b;b=c;
            }
        }
        cumulative=new double[frequency.length+1];
        for(int i=0;i<frequency.length;i++)cumulative[i+1]=cumulative[i]+frequency[i];
        this.histories=histories;this.offsets=offsets;this.successors=successors;this.mass=mass;
    }
    private int lowerBound(String prefix){
        int index=Arrays.binarySearch(words,prefix);
        return index>=0?index:-index-1;
    }
    private double prefixMass(String prefix){
        return cumulative[lowerBound(prefix+"\uffff")]-cumulative[lowerBound(prefix)];
    }
    double touchAdvantage(String prefix,String physical,String neighbor){
        if(prefix.isEmpty()||prefix.length()>24)return 0;
        prefix=prefix.toLowerCase(Locale.ROOT);
        double total=prefixMass(prefix);
        if(total<=0)return 0;
        double floor=total*Math.exp(-5);
        return .035*Math.log(Math.max(floor,prefixMass(prefix+neighbor))/Math.max(floor,prefixMass(prefix+physical)));
    }
    List<String> rankForEdit(List<String> candidates,String literal,String following){
        if(following.isEmpty()||candidates.size()<2)return candidates;
        int next=Arrays.binarySearch(words,following);
        if(next<0)return candidates;
        List<String> ranked=new ArrayList<>(3);
        double[] weights=new double[3];
        for(String candidate:candidates){
            if(candidate.equals(literal))continue;
            int count=ranked.size();
            if(count==3)break;
            double weight=count==0?1:count==1?.5:.3;
            int id=Arrays.binarySearch(words,Predictor.norm(candidate));
            int row=id<0?-1:Arrays.binarySearch(histories,(long)id);
            if(row>=0){
                int edge=Arrays.binarySearch(successors,offsets[row],offsets[row+1],next);
                if(edge>=0)weight*=Math.min(4,Math.sqrt(1+.35*mass[edge]/Math.max(1e-8,frequency[next])));
            }
            int index=count;
            while(index>0&&weight>weights[index-1]){weights[index]=weights[index-1];index--;}
            weights[index]=weight;ranked.add(index,candidate);
        }
        return ranked;
    }
    private final class Match {
        final String typed;final java.util.Set<String> patterns;final int context;
        final Trace trace;
        Match(String typed,java.util.Set<String> patterns,String history,Trace trace){
            this.typed=typed;this.patterns=patterns;this.trace=trace;
            int previous=history.isEmpty()?-1:Arrays.binarySearch(words,Vault.last(history));
            context=previous<0?-1:Arrays.binarySearch(histories,(long)previous);
        }
        int first=-1; double best,second;
        void offerEdge(String word){
            int id=Arrays.binarySearch(words,word);
            if(id<0)return;
            int edge=Arrays.binarySearch(successors,offsets[context],offsets[context+1],id);
            if(edge>=0&&mass[edge]>=.001)offer(word,.35);
        }
        void offer(String word,double likelihood){
            int id=Arrays.binarySearch(words,word);
            if(id<0)return;
            double prior=frequency[id];
            int edge=-1;
            double contextBoost=0;
            if(context>=0){
                edge=Arrays.binarySearch(successors,offsets[context],offsets[context+1],id);
                if(edge>=0){
                    contextBoost=Math.min(3*prior,.1*mass[edge]);
                    prior+=contextBoost;
                }
            }
            double score=prior*likelihood;
            boolean practiceBoost=!patterns.isEmpty()&&patterns.contains(PracticeSet.signature(typed,word));
            if(practiceBoost)score*=2.5;
            if(trace!=null){
                if(score>best){
                    if(id!=first)trace.second=trace.first;
                    trace.first=scoredCandidate(id,score,likelihood,edge,contextBoost,practiceBoost);
                }else if(id!=first&&score>second){
                    trace.second=scoredCandidate(id,score,likelihood,edge,contextBoost,practiceBoost);
                }
            }
            if(id==first){best=Math.max(best,score);return;}
            if(score>best){second=best;best=score;first=id;}
            else second=Math.max(second,score);
        }
        private Candidate scoredCandidate(int id,double score,double likelihood,int edge,
                                           double contextBoost,boolean practiceBoost){
            return new Candidate(words[id],score,(double)frequency[id],likelihood,contextBoost,
                    edge>=0?(double)mass[edge]:null,practiceBoost);
        }
    }
    private boolean accepted(Match m,int length){
        if(m.first<0)return false;
        if(m.best>=.000008&&m.best>=5*m.second)return true;
        // Longer strings uniquely identify many German compounds and inflected forms.
        // Require strong separation when admitting a lower-frequency target.
        return length>=6&&m.best>=(length>=8?.00000065:.0000025)&&m.best>=10*m.second;
    }
    // Whole-word repair of several errors on Space. Thresholds were chosen on UD dev
    // treebanks (app/everyday/space_multi.py) and checked once on held-out panels.
    private static final int SYMBOLS=33;
    private static final double MULTI_MARGIN=80,MULTI_COST_PER_LETTER=25,MULTI_WORDLIKE=-6;
    private static int symbol(char ch){int i=ALPHABET.indexOf(ch);return i<0?32:i+2;}
    /** Least likely letter transition of the input under a lexicon trigram model, 0 = start, 1 = end. */
    double wordlike(String p){
        int a=0,b=0;double least=0;
        for(int i=0;i<=p.length();i++){
            int c=i<p.length()?symbol(p.charAt(i)):1;
            least=Math.min(least,Math.log((trigrams[(a*SYMBOLS+b)*SYMBOLS+c]+.1)/(bigrams[a*SYMBOLS+b]+3.1)));
            a=b;b=c;
        }
        return least;
    }
    /** An unknown German compound or inflection is usually two known parts, optionally with a linking element. */
    boolean compound(String p){
        for(int i=3;i<=p.length()-3;i++){
            if(Arrays.binarySearch(words,p.substring(0,i))<0)continue;
            String rest=p.substring(i);
            if(Arrays.binarySearch(words,rest)>=0)return true;
            for(String link:LINKS)if(rest.length()-link.length()>=3&&rest.startsWith(link)&&Arrays.binarySearch(words,rest.substring(link.length()))>=0)return true;
        }
        return false;
    }
    private static final String[] LINKS={"s","n","en","es","e"};
    private int multiError(String p,boolean german,Trace trace){
        if(fuzzy==null||p.length()<5||compound(p)||wordlike(p)>MULTI_WORDLIKE)return -1;
        double[] scores=new double[3];
        int[] ids=fuzzy.suggest(p,german,scores);
        if(ids.length==0)return -1;
        String best=words[ids[0]];
        // Never drop or append a whole word part (ölgeschäft, herzegowinas), and never turn a typed ß
        // into the Swiss ss spelling that may be the only one in the lexicon (fließgewässer).
        if(best.startsWith(p)||p.startsWith(best)||best.endsWith(p)||p.endsWith(best)
                ||p.indexOf('ß')>=0&&best.indexOf('ß')<0&&best.contains("ss"))return -1;
        double cost=scores[0]-fuzzy.priorCost(ids[0]),margin=ids.length<2?Double.POSITIVE_INFINITY:scores[1]-scores[0];
        if(trace!=null){
            // Scores are on the scale -8 ln p; report them as relative likelihoods like the one-edit search.
            trace.first=new Candidate(words[ids[0]],Math.exp(-scores[0]/8),(double)frequency[ids[0]],Math.exp(-cost/8),null,null,false);
            trace.second=ids.length<2?null:new Candidate(words[ids[1]],Math.exp(-scores[1]/8),(double)frequency[ids[1]],
                    Math.exp(-(scores[1]-fuzzy.priorCost(ids[1]))/8),null,null,false);
        }
        return margin>=MULTI_MARGIN&&cost<=MULTI_COST_PER_LETTER*p.length()?ids[0]:-1;
    }
    // ---- Space decision with tap positions (Gboard plan step C) ----
    // Gate inputs for the decoder's best word other than the typed letters. Costs are in nats.
    static final int F_SPATIAL=0,F_MISSING=1,F_EXTRA=2,F_SWAP=3,F_EDITS=4,F_PRIOR=5,F_CONTEXT=6,F_MARGIN=7,F_KNOWN=8,F_LITERAL_MARGIN=9,
            F_LITERAL_CONTEXT=10,F_WORDLIKE=11,F_COMPOUND=12,F_LENGTH=13,F_TAIL=14,F_HEAD=15,F_FIRST=16,F_LITERAL_SPATIAL=17,FEATURES=18;
    private static final double CAP=30,UNSEEN=1e-9;
    /** The neural model's weight next to the n-gram share, as in Predictor.context(). */
    private static final double NEURAL=1.2;
    /** Called by the prediction worker after each run of the neural context model. */
    void neural(long[] seq,float[] share){neural=new Neural(seq,share);}
    /** The neural shares for exactly this history, or null when the model has not run on it (or does not run at all) and at
     *  the start of a sentence, where it predicts hardly anything (docs/research/kontextmodell-schritt-e.md) and the dev checks
     *  of rare chat words and real misspellings, all typed without history, lost to it (docs/research/leertaste-kontext.md). */
    float[] neuralShares(String history){
        Neural n=neural;
        if(n==null||neuralId==null)return null;
        // At least one word before this one: a history of punctuation alone counts as the start of a sentence.
        if(history.codePoints().noneMatch(Character::isLetter))return null;
        long[] seq=Predictor.sequence(history,words,neuralId);
        if(seq[seq.length-1]==0)return null;
        return Arrays.equals(n.seq,seq)?n.share:null;
    }
    /** For fitting: the context costs (with the neural shares) of a word and of the typed letters, CAP for letters outside the lexicon. */
    double[] contextCosts(String typed,String word,String history,float[] share){
        Ngram context=new Ngram(history,share);int t=Arrays.binarySearch(words,typed.toLowerCase(Locale.ROOT));
        return new double[]{context.cost(Arrays.binarySearch(words,word)),t<0?CAP:context.cost(t)};
    }
    boolean touchReady(){return touch!=null&&base!=null&&decay!=null;}
    /** For Satz-Check (SentenceCheck): the touch decoder, a word's lexicon id (negative if unknown) and its frequency. */
    TouchDecoder touchDecoder(){return touch;}
    int wordId(String w){return Arrays.binarySearch(words,w);}
    String word(int id){return words[id];}
    float frequency(int id){return frequency[id];}
    /** The n-gram share of Predictor.context() for single words, without the neural scorer and the editor words. */
    private final class Ngram {
        final int bi,tri,quad;final double w0,w1,w2;final float[] share;
        Ngram(String history){this(history,null);}
        /** With the neural shares of the same history, the costs are those of Predictor.context() without the text field. */
        Ngram(String history,float[] share){
            this.share=share;
            String[] parts=Predictor.norm(history).split(" ");int older=-1,a=-1,b=-1;
            for(int i=Math.max(0,parts.length-Predictor.WINDOW);i<parts.length;i++){if(parts[i].isEmpty())continue;older=a;a=b;b=Arrays.binarySearch(words,parts[i]);}
            bi=b<0?-1:Arrays.binarySearch(histories,(long)b);
            tri=a<0||b<0?-1:Arrays.binarySearch(histories,((long)(a+1)<<32)|b);
            quad=older<0||a<0||b<0?-1:Arrays.binarySearch(histories,(1L<<60)|((long)older<<40)|((long)a<<20)|b);
            double d1=bi<0?1:decay[bi],d2=tri<0?1:decay[tri],d3=quad<0?1:decay[quad];
            w0=.82*d1*d2*d3;w1=.82*d2*d3;w2=.82*d3;
        }
        private double edge(int row,int id){
            if(row<0)return 0;
            int e=Arrays.binarySearch(successors,offsets[row],offsets[row+1],id);
            return e<0?0:mass[e];
        }
        double cost(int id){
            double counts=w0*base[id]+.18*frequency[id]+w1*edge(bi,id)+w2*edge(tri,id)+.82*edge(quad,id);
            if(share==null)return -Math.log(counts+UNSEEN);
            int n=neuralId[id];
            return -Math.log((counts+NEURAL*(n>=2?share[n-2]:0))/(1+NEURAL)+UNSEEN);
        }
    }
    private static String plain(String w){return w.replace('ä','a').replace('ö','o').replace('ü','u');}
    /** Optimal string alignment distance (one adjacent swap counts once). */
    private static int edits(String a,String b){
        int[] older=null,previous=new int[b.length()+1];
        for(int j=0;j<=b.length();j++)previous[j]=j;
        for(int i=1;i<=a.length();i++){
            int[] row=new int[b.length()+1];row[0]=i;
            for(int j=1;j<=b.length();j++){
                int cost=Math.min(Math.min(previous[j],row[j-1])+1,previous[j-1]+(a.charAt(i-1)==b.charAt(j-1)?0:1));
                if(i>1&&j>1&&a.charAt(i-1)==b.charAt(j-2)&&a.charAt(i-2)==b.charAt(j-1))cost=Math.min(cost,older[j-2]+1);
                row[j]=cost;
            }
            older=previous;previous=row;
        }
        return previous[b.length()];
    }
    /**
     * The most likely intended word other than the letters as typed: tap likelihood (TouchDecoder) times the n-gram
     * context share. Candidates are the decoder's finished words and adjacent swaps of the typed letters.
     * Fills the gate inputs in {@code f} and returns the word's id, or -1 without a candidate. With a personal model the
     * taps are scored around this person's key centres, as in the suggestion strip.
     */
    int touchCandidate(String p,boolean german,boolean umlautKeys,List<float[]> taps,TouchModel personal,String history,double[] f){
        return touchCandidate(p,german,umlautKeys,taps,personal,history,null,f);
    }
    int touchCandidate(String p,boolean german,boolean umlautKeys,List<float[]> taps,TouchModel personal,String history,float[] share,double[] f){
        int n=p.length();
        double[][] cost=TouchDecoder.costs(p,taps,german,umlautKeys,personal);
        List<Double> totals=new ArrayList<>();
        List<String> found=touch.whole(cost,TouchDecoder.KEEP,totals);
        Ngram context=new Ngram(history,share);
        int literal=Arrays.binarySearch(words,p),count=0;
        int[] ids=new int[found.size()+n],kinds=new int[ids.length];
        // olds: each word's rank read straight, without the decoder's swapped taps. The gate was fitted on margins between
        // straight readings, so a competitor that only a swap plus a slip makes cheap does not narrow the margin (issue #61).
        double[] ranks=new double[ids.length],spatials=new double[ids.length],olds=new double[ids.length];
        double literalSpatial=0;
        for(int t=0;t<n;t++)literalSpatial+=cost[t][TouchDecoder.SYMBOLS.indexOf(p.charAt(t))];
        for(int i=0;i<found.size();i++){
            String w=found.get(i);int id=Arrays.binarySearch(words,w);
            // Taps cannot tell a long press from a tap, so a known word never competes with its own umlaut form (hatte, hätte).
            if(id==literal||literal>=0&&plain(w).equals(plain(p)))continue;
            double taken=totals.get(i)-(float)-Math.log(frequency[id]);   // taps plus the cost of a missing or extra tap
            // A word of the tapped length that costs less than its straight sum was read as two taps in the wrong order.
            kinds[count]=w.length()>n?1:w.length()<n?2:taken<TouchDecoder.tapCost(cost,w)-1e-6?3:0;ids[count]=id;
            spatials[count]=taken-(kinds[count]==0?0:TouchDecoder.EDIT);ranks[count]=taken+context.cost(id);
            olds[count]=kinds[count]==3?TouchDecoder.tapCost(cost,w)+context.cost(id):ranks[count];count++;
        }
        // Two taps in the wrong order hit the keys of the typed letters, so a swap costs what the typed letters cost.
        for(int i=0;i+1<n;i++){
            char a=p.charAt(i),b=p.charAt(i+1);
            if(a==b)continue;
            int id=Arrays.binarySearch(words,p.substring(0,i)+b+a+p.substring(i+2));
            if(id<0||frequency[id]<=0)continue;
            double rank=literalSpatial+TouchDecoder.EDIT+context.cost(id);
            int at=0;while(at<count&&ids[at]!=id)at++;
            if(at<count)olds[at]=Math.min(olds[at],rank);
            if(at<count&&ranks[at]<=rank)continue;
            if(at==count){olds[at]=rank;count++;}
            ids[at]=id;kinds[at]=3;spatials[at]=literalSpatial;ranks[at]=rank;
        }
        int best=-1;double second=Double.MAX_VALUE;
        for(int i=0;i<count;i++)if(best<0||ranks[i]<ranks[best])best=i;
        if(best<0)return -1;
        for(int i=0;i<count;i++)if(i!=best&&olds[i]<second)second=olds[i];
        String w=words[ids[best]];
        int first=0;while(first<n&&first<w.length()&&p.charAt(first)==w.charAt(first))first++;
        double literalCost=literal<0?0:context.cost(literal);
        f[F_SPATIAL]=spatials[best];f[F_MISSING]=kinds[best]==1?1:0;f[F_EXTRA]=kinds[best]==2?1:0;f[F_SWAP]=kinds[best]==3?1:0;
        f[F_EDITS]=edits(p,w);f[F_PRIOR]=-Math.log(frequency[ids[best]]);f[F_CONTEXT]=context.cost(ids[best]);
        f[F_MARGIN]=Math.min(CAP,second-ranks[best]);f[F_KNOWN]=literal>=0?1:0;
        f[F_LITERAL_MARGIN]=literal<0?CAP:Math.max(-CAP,Math.min(CAP,literalSpatial+literalCost-ranks[best]));
        f[F_LITERAL_CONTEXT]=literal<0?CAP:literalCost;
        f[F_WORDLIKE]=wordlike(p);f[F_COMPOUND]=compound(p)?1:0;f[F_LENGTH]=n;
        f[F_TAIL]=w.startsWith(p)||p.startsWith(w)?1:0;f[F_HEAD]=w.endsWith(p)||p.endsWith(w)?1:0;
        f[F_FIRST]=(double)first/n;f[F_LITERAL_SPATIAL]=literalSpatial;
        return ids[best];
    }
    boolean known(String typed){return Arrays.binarySearch(words,Predictor.norm(typed))>=0;}
    /** Whether a Shift word the lexicon lacks may become a compound read from the taps as two lexicon words (compoundTouch). */
    static final boolean COMPOUND=true;
    /** Linking elements between the two parts of a compound; the empty one first. */
    private static final String[] JOINTS={"","s","n","en","e","es","er"};
    /** After these endings a German first part takes a linking s (Prüfungsprogramm, Freiheitsstrafe). */
    private static final String[] S_ENDINGS={"ung","heit","keit","schaft","tum","ion","ling","ität"};
    /** Readings whose linking forms are looked up, and what a form costs that the lexicon's compounds do not show. */
    private static final int COMPOUND_TOP=12,ATTEST_SCAN=4000,ATTEST_CAP=9;
    private static final double UNATTESTED=8,S_MISSING=8;
    /** A part's taps may cost this much against its letters, and its first letter this much on the first or second tap. */
    private static final double PART_TAPS=3*TouchDecoder.EDIT,PART_START=12;
    /** How many lexicon words are stem, link and a lexicon noun of four letters or more, counted up to ATTEST_CAP. */
    private int attested(String stem,String link){
        String prefix=stem+link;int at=Arrays.binarySearch(words,prefix);if(at<0)at=-at-1;
        int count=0;
        for(int i=at,seen=0;i<words.length&&seen<ATTEST_SCAN&&words[i].startsWith(prefix);i++,seen++){
            if(words[i].length()-prefix.length()<4)continue;
            int r=Arrays.binarySearch(words,words[i].substring(prefix.length()));
            if(r>=0&&capital[r]&&++count>=ATTEST_CAP)break;
        }
        return count;
    }
    /** Whether the letters as typed are a lexicon word of four letters or more, a linking element and a lexicon word of four or more. */
    private boolean joined(String p){
        int n=p.length();
        for(int cut=4;cut<=n-4;cut++){
            if(Arrays.binarySearch(words,p.substring(cut))<0)continue;
            for(String k:JOINTS){int le=cut-k.length();if(le>=4&&p.startsWith(k,le)&&Arrays.binarySearch(words,p.substring(0,le))>=0)return true;}
        }
        return false;
    }
    /**
     * A compound the lexicon lacks, read from the taps (docs/research/komposita-korrektur.md): the best reading of the tapped
     * letters (8 to 24) as a lexicon word of four letters or more, a linking element and a lexicon noun of four or more, in
     * lower case, with CompoundGate's inputs in g; null when there is none or when the rule abstains. Each part is decoded
     * like a whole word (slips onto neighbouring keys, one missing or extra tap, one swap) within PART_TAPS, its first letter
     * within PART_START of the first or second tap; the linking element is tapped as
     * written, or a linking s was left out. A linking form that the lexicon's own compounds do not show for the first part,
     * while they show another, ranks behind (Prüfungs-, not Prüfung-; Bundes-, not Bunds-), and so does a missing s after an
     * ending that takes one. It abstains when the letters as typed already are two lexicon words (a correct compound the
     * lexicon lacks, Katzenbaum), and when the reading would drop a final s (a genitive: Bürgerzentrums).
     */
    String compoundTouch(String p,double[][] cost,double[] g){
        int n=p.length();
        if(n<8||n>24||touch==null||compound(p)||joined(p))return null;
        Object[][] lefts=new Object[n+1][],rights=new Object[n+1][];
        java.util.Map<String,double[]> best=new java.util.HashMap<>();java.util.Map<String,String[]> parts=new java.util.HashMap<>();
        for(int cut=4;cut<=n-4;cut++){
            if(rights[cut]==null){List<Double> ts=new ArrayList<>();rights[cut]=new Object[]{touch.part(Arrays.copyOfRange(cost,cut,n),TouchDecoder.KEEP,ts,capital,PART_START),ts};}
            List<String> rw=(List<String>)rights[cut][0];List<Double> rt=(List<Double>)rights[cut][1];
            boolean head=false;
            for(int j=0;j<rw.size()&&!head;j++)head=rw.get(j).length()>=4&&rt.get(j)+Math.log(frequency[Arrays.binarySearch(words,rw.get(j))])<=PART_TAPS;
            if(!head)continue;
            for(String k:JOINTS)for(int tapped=k.length();tapped>=0;tapped-=Math.max(1,k.length())){
                if(tapped==0&&!k.isEmpty()&&!k.equals("s"))break;
                int le=cut-tapped;if(le<4)continue;
                double link=0;
                if(tapped>0)for(int i=0;i<tapped;i++)link+=cost[le+i][TouchDecoder.SYMBOLS.indexOf(k.charAt(i))];
                else if(!k.isEmpty())link=TouchDecoder.EDIT;
                if(lefts[le]==null){List<Double> ts=new ArrayList<>();lefts[le]=new Object[]{touch.part(Arrays.copyOfRange(cost,0,le),TouchDecoder.KEEP,ts,null,PART_START),ts};}
                List<String> lw=(List<String>)lefts[le][0];List<Double> lt=(List<Double>)lefts[le][1];
                for(int i=0;i<lw.size();i++){
                    String A=lw.get(i);if(A.length()<4)continue;
                    int a=Arrays.binarySearch(words,A);double pa=-Math.log(frequency[a]),sa=Math.max(0,lt.get(i)-(float)pa);
                    if(sa>PART_TAPS)continue;
                    for(int j=0;j<rw.size();j++){
                        String B=rw.get(j);if(B.length()<4)continue;
                        int b=Arrays.binarySearch(words,B);double pb=-Math.log(frequency[b]),sb=Math.max(0,rt.get(j)-(float)pb);
                        if(sb>PART_TAPS)continue;
                        String c=A+k+B;if(c.equals(p))continue;
                        double rank=sa+sb+link+.5*(pa+pb)+(k.isEmpty()?0:1);
                        double[] old=best.get(c);if(old!=null&&old[0]<=rank)continue;
                        best.put(c,new double[]{rank,sa,sb,link,pa,pb,le,n-cut,capital[a]?1:0,tapped,A.length()-le,B.length()-(n-cut)});
                        parts.put(c,new String[]{A,k});
                    }
                }
            }
        }
        if(best.isEmpty())return null;
        List<String> keys=new ArrayList<>(best.keySet());
        keys.sort((x,y)->{int c=Double.compare(best.get(x)[0],best.get(y)[0]);return c!=0?c:x.compareTo(y);});
        if(keys.size()>COMPOUND_TOP)keys=keys.subList(0,COMPOUND_TOP);
        java.util.Map<String,int[]> seen=new java.util.HashMap<>();
        String first=null;double firstRank=Double.MAX_VALUE,nextRank=Double.MAX_VALUE;int firstOwn=0,firstOther=0;boolean firstEnding=false;
        for(String c:keys){
            String[] t=parts.get(c);int[] counts=seen.get(t[0]);
            if(counts==null){counts=new int[JOINTS.length];for(int q=0;q<JOINTS.length;q++)counts[q]=attested(t[0],JOINTS[q]);seen.put(t[0],counts);}
            int own=0,other=0;for(int q=0;q<JOINTS.length;q++){if(JOINTS[q].equals(t[1]))own=counts[q];else other=Math.max(other,counts[q]);}
            boolean ending=false;for(String e:S_ENDINGS)ending|=t[0].endsWith(e);
            double rank=best.get(c)[0]+(own==0&&other>0?UNATTESTED:0)+(ending&&!t[1].equals("s")?S_MISSING:0);
            if(rank<firstRank){nextRank=firstRank;first=c;firstRank=rank;firstOwn=own;firstOther=other;firstEnding=ending;}
            else if(rank<nextRank)nextRank=rank;
        }
        if(p.charAt(n-1)=='s'&&first.charAt(first.length()-1)!='s')return null;
        double[] v=best.get(first);
        g[0]=v[1];g[1]=v[2];g[2]=v[3];g[3]=v[4];g[4]=v[5];g[5]=v[6];g[6]=v[7];g[7]=v[8];g[8]=firstRank;g[9]=firstOwn;g[10]=firstOther;
        g[11]=Math.min(CAP,nextRank-firstRank);g[12]=n;g[13]=parts.get(first)[1].length();g[14]=v[9];g[15]=edits(p,first);g[16]=v[10];g[17]=v[11];
        g[18]=firstEnding?1:0;g[19]=wordlike(p);
        return first;
    }
    /** A lexicon word usually written in lowercase (will, ernst), not a name or a noun (paul, lena). */
    boolean lowercaseWord(String typed){int id=Arrays.binarySearch(words,Predictor.norm(typed));return id>=0&&!capital[id];}
    private static boolean horizontal(char a,char b,String[] rows){
        for(String row:rows){
            int i=row.indexOf(a),j=row.indexOf(b);
            if(i>=0&&j>=0)return Math.abs(i-j)==1;
        }
        return false;
    }
    private static boolean oneInsertion(String shortWord,String longWord){
        int i=0;
        while(i<shortWord.length()&&shortWord.charAt(i)==longWord.charAt(i))i++;
        return longWord.regionMatches(i+1,shortWord,i,shortWord.length()-i);
    }
    private static boolean shortCompetitor(String p,String w,String[] rows){
        if(w.length()==2)return oneInsertion(w,p);
        if(w.length()==4)return oneInsertion(p,w);
        if(w.length()!=3)return false;
        int i=0;while(i<3&&p.charAt(i)==w.charAt(i))i++;
        if(i==3)return false;
        if(horizontal(p.charAt(i),w.charAt(i),rows)&&p.regionMatches(i+1,w,i+1,2-i))return true;
        return i<2&&p.charAt(i)==w.charAt(i+1)&&p.charAt(i+1)==w.charAt(i)&&p.regionMatches(i+2,w,i+2,1-i);
    }
    private String shortCorrection(String p,boolean german,boolean autoCapital,String history,Trace trace){
        String[] rows=german?new String[]{"qwertzuiop","asdfghjkl","yxcvbnm"}:new String[]{"qwertyuiop","asdfghjkl","zxcvbnm"};
        String last=Vault.last(history);
        int previous=Arrays.binarySearch(words,last);
        int ctx=previous<0?-1:Arrays.binarySearch(histories,(long)previous);
        String winner=null,runnerUp=null;float best=0,second=0,is=0,ist=0;
        int isEdge=-1,istEdge=-1;
        if(ctx>=0)for(int e=offsets[ctx];e<offsets[ctx+1];e++){
            String w=words[successors[e]];float weight=mass[e];
            if(w.equals("is")){is=weight;isEdge=e;}
            if(w.equals("ist")){ist=weight;istEdge=e;}
            if(!shortCompetitor(p,w,rows))continue;
            if(weight>best){
                runnerUp=winner;
                second=best;best=weight;winner=w;
            }else{
                if(weight>second)runnerUp=w;
                second=Math.max(second,weight);
            }
        }
        if(german&&!englishOnly&&p.equals("isz")){
            // A shared noun is weak evidence of a language switch, even with a strong English bigram.
            boolean englishSubject=last.equals("this")||last.equals("that")||last.equals("it")
                    ||last.equals("he")||last.equals("she")||last.equals("there")||last.equals("what")||last.equals("who");
            boolean chooseEnglish=englishSubject&&is>=.02f&&is>=8*ist;
            if(trace!=null){
                Candidate english=new Candidate("is",null,null,null,null,isEdge>=0?(double)is:null,false);
                Candidate germanWord=new Candidate("ist",null,null,null,null,istEdge>=0?(double)ist:null,false);
                trace.first=chooseEnglish?english:germanWord;
                trace.second=chooseEnglish?germanWord:english;
            }
            return finish(trace,Reason.SHORT_CONTEXT_RULE,display(chooseEnglish?"is":"ist",autoCapital));
        }
        if(trace!=null){
            if(winner!=null)trace.first=new Candidate(winner,(double)best,null,null,null,(double)best,false);
            if(runnerUp!=null)trace.second=new Candidate(runnerUp,(double)second,null,null,null,(double)second,false);
        }
        if(best<.02f||best<8*second||winner==null||winner.length()!=3||!winner.regionMatches(0,p,0,2)
                ||!horizontal(p.charAt(2),winner.charAt(2),rows))return finish(trace,Reason.SHORT_CONTEXT_DECLINED,null);
        return finish(trace,Reason.SHORT_CONTEXT_ACCEPTED,display(winner,autoCapital));
    }
    String correct(String typed,boolean german,boolean autoCapital,java.util.Set<String> patterns){
        return correct(typed,german,autoCapital,patterns,"");
    }
    /** A lone "i" stands for the English pronoun "I" (maintainer, 08.12.2026): always when the typing language is English only,
     *  otherwise when the bigram model gives "i" at least I_SHARE of the words after the word before it and the last words are
     *  English enough (englishContext, from lang.share). German words have no "i" after them and German context fails the second
     *  test (war, man, so, also are both), so German text, also with a lone letter i, stays as typed, and so does an "i" with
     *  no word before it in the sentence (the start of a field without an automatic capital). Only the bare letter: "i)", "i." or "i.e." never reach
     *  the space with "i" alone, and a capital the writer typed stays as it is. The thresholds were set on UD dev partitions
     *  (app/everyday/english_i.py). */
    static final float I_SHARE=.001f;
    /** The mean English share the last I_WORDS known words need for that (dev grid in app/everyday/results/englisch-i/dev-grid.json). */
    static final double I_CONTEXT=.7;static final int I_WORDS=3;
    boolean englishI(String history){
        if(englishOnly)return true;
        String last=Vault.last(history==null?"":history);
        if(last.isEmpty()||successorShare(last,"i")<I_SHARE)return false;
        return languages!=null&&englishContext(history)>=I_CONTEXT; // without lang.share no English context can be told: no change
    }
    /** A lone "i" that begins a sentence (no word before it in the sentence) stands for "I" when the words of the sentence
     *  before it (previous, normalized as SatzIME.contextOf keeps them) are English enough by the same test (I_CONTEXT over the
     *  last I_WORDS known words, at least one of them known); always with English only. No bigram test: no word stands before it.
     *  A German sentence before, or none (the start of a field), leaves it as typed: "i" for "ich" in dialect stays (G, 09.12.2026). */
    boolean englishStart(String previous){
        if(englishOnly)return true;
        if(languages==null||previous==null||previous.trim().isEmpty())return false;
        boolean known=false;for(String w:previous.trim().split(" "))if(Arrays.binarySearch(words,w)>=0){known=true;break;}
        return known&&englishContext(previous)>=I_CONTEXT;
    }
    /** The mean English share of the last I_WORDS known words of the history (unknown words do not count; 1 without any). */
    double englishContext(String history){
        String[] h=history.trim().split(" ");double sum=0;int n=0;
        for(int k=h.length-1;k>=0&&n<I_WORDS;k--){int id=Arrays.binarySearch(words,h[k]);if(id<0)continue;sum+=Math.min(1,Predictor.share(languages[id]&255));n++;}
        return n==0?1:sum/n;
    }
    /** How much of the words after last in the bigram model is w (0 when last or w is unknown). */
    float successorShare(String last,String w){
        int previous=Arrays.binarySearch(words,last),ctx=previous<0?-1:Arrays.binarySearch(histories,(long)previous);
        if(ctx<0)return 0;
        for(int e=offsets[ctx];e<offsets[ctx+1];e++)if(words[successors[e]].equals(w))return mass[e];
        return 0;
    }
    boolean capitalWord(String w){int id=Arrays.binarySearch(words,w);return id>=0&&capital[id];}
    String display(String normalized,boolean autoCapital){
        int id=Arrays.binarySearch(words,normalized);
        return autoCapital||(id>=0&&capital[id])?Predictor.upper(normalized):normalized;
    }
    String correct(String typed,boolean german,boolean autoCapital,java.util.Set<String> patterns,String history){
        return correct(typed,german,autoCapital,patterns,history,null);
    }
    /**
     * As above for a word typed with tap positions, one per letter (null for a long-pressed letter without a key of its
     * own). A word with a key tapped at an unknown position is judged by its letters alone, as above.
     * The fixed rules stay: casing, unsupported characters, the common typos, the short context rules and repairs the
     * writer's own practice supports. Every other word, including known words and two-letter words, is decided by the
     * calibrated gate: it replaces only when SpaceGate rates the decoder's best word at least THRESHOLD sure (STRICT for
     * a known or very short word, CAPITALIZED for a known word the lexicon writes with a capital). The letter rules above
     * no longer replace on their own; when they name the same word as the decoder, AGREE is enough,
     * which keeps their repairs of misspellings that were tapped exactly as spelled.
     * A word begun with Shift by hand in mid-sentence is decided by ShiftGate alone, at its own THRESHOLD whatever its length
     * (no STRICT, no AGREE, no second estimate).
     * Below the bar a second estimate decides for letters of four or more that are no known word (SpaceGateClean): how
     * likely the typed letters are what the writer meant. When that is unlikely enough against how sure the candidate
     * is, the word is replaced as well.
     */
    String correct(String typed,boolean german,boolean autoCapital,java.util.Set<String> patterns,String history,Trace trace,
                   List<float[]> taps,boolean umlautKeys){
        return correct(typed,german,autoCapital,patterns,history,trace,taps,umlautKeys,null);
    }
    /** As above with the personal key centres the touch decoder has learned, or null without them. */
    String correct(String typed,boolean german,boolean autoCapital,java.util.Set<String> patterns,String history,Trace trace,
                   List<float[]> taps,boolean umlautKeys,TouchModel personal){
        if(taps==null||taps.size()!=typed.length()||!touchReady()||!located(typed,taps,german,umlautKeys))return correct(typed,german,autoCapital,patterns,history,trace);
        String p=typed.toLowerCase(Locale.ROOT);
        // A word begun with Shift by hand (a German noun or a name in mid-sentence) has a gate of its own (ShiftGate,
        // docs/research/korrektur-sprung.md): the typed form must not be a known word (except for its umlaut form, below), no
        // letter rule and no second question replaces it, and a final s is never dropped (a genitive the lexicon lacks:
        // Feierabends, Wolfgangs). Since docs/research/grossschreibung.md the candidate may also be a word the lexicon writes
        // in lower case.
        boolean shifted=!autoCapital&&!p.equals(typed)&&Predictor.upper(p).equals(typed);
        Trace rules=trace!=null?trace:new Trace();
        String fixed=correct(typed,german,autoCapital||shifted,patterns,history,rules,false);
        // A Shift word that is a known word without its umlaut (Kurze for Kürze, Geraten for Geräten) may still become its umlaut
        // form under the umlaut rule's own margin and only when the lexicon capitalizes that form (docs/research/grossschreibung.md).
        if(shifted&&rules.reason==Reason.KNOWN_WORD&&!umlautKeys&&!englishOnly){int u=umlaut(p,true,history,neuralShares(history));
            if(u>=0){rules.first=new Candidate(words[u],null,(double)frequency[u],null,null,null,false);return finish(rules,Reason.UMLAUT_ACCEPTED,Predictor.upper(words[u]));}}
        if(shifted&&(rules.reason==Reason.KNOWN_WORD||!open(typed,true,rules)))return finish(rules,Reason.CASING,null);
        // English only: a German word typed exactly as spelled (Haus, nicht) stays as it is. It is no word of this mode, so its
        // context falls to unseen and the gate would replace it far more often than in both languages (review of PR #209).
        if(englishOnly&&english!=null&&rules.reason==Reason.KNOWN_WORD){int own=Arrays.binarySearch(words,p);if(own>=0&&english[own]==0)return fixed;}
        if(!open(typed,autoCapital,rules))return fixed;
        double[] f=new double[FEATURES];
        // With the neural model's shares for this history, they join the context of the candidate search and its own gate;
        // without them (model off, slow or not yet run on this history) the decision is the one of 0.7.1.
        float[] share=neuralShares(history);
        int id=touchCandidate(p,german,umlautKeys,taps,personal,history,share,f);
        boolean neural=share!=null;
        // Shift words are mostly German nouns and names; an unknown one is a name or a compound far more often than an unknown
        // word typed in lower case. ShiftGate was fitted on such words and also sees whether the lexicon capitalizes the candidate.
        double sure=id<0?0:shifted?(neural?ShiftGateContext.probability(f,capital[id]):ShiftGate.probability(f,capital[id]))
                :neural?SpaceGateContext.probability(f):SpaceGate.probability(f);
        double threshold=neural?SpaceGateContext.THRESHOLD:SpaceGate.THRESHOLD;
        boolean strict=id>=0&&(f[F_KNOWN]>0||p.length()<=3),agreed=false;
        if(id>=0&&!shifted&&!strict&&sure>=SpaceGate.AGREE&&sure<threshold){
            // Only now the costly search for several errors is worth running.
            if(fixed==null)fixed=correct(typed,german,autoCapital,patterns,history,null,true);
            agreed=fixed!=null&&fixed.toLowerCase(Locale.ROOT).equals(words[id]);
        }
        rules.first=id<0?null:new Candidate(words[id],sure,(double)frequency[id],null,null,Math.exp(-f[F_CONTEXT]),false);
        rules.second=null;
        // A known word the lexicon writes with a capital (a name, a German noun) keeps the stricter bar of 0.6.8.
        int own=strict?Arrays.binarySearch(words,p):-1;
        double bar=shifted?(neural?ShiftGateContext.THRESHOLD:ShiftGate.THRESHOLD):!strict?threshold:own>=0&&capital[own]?(neural?SpaceGateContext.CAPITALIZED:SpaceGate.CAPITALIZED):neural?SpaceGateContext.STRICT:SpaceGate.STRICT;
        // The second question (docs/research/starke-vertipper.md): below the bar the word is still replaced when the typed letters
        // are hardly what the writer meant, so that a miss puts a wrong word where a slip stood, not where a meant word stood.
        // Only for letters that are no word of the lexicon, from four letters, and not for a word begun with Shift (ShiftGate decides it).
        boolean pays=id>=0&&!agreed&&sure<bar&&!shifted&&!strict
                &&SpaceGateClean.pays(sure,neural?SpaceGateCleanContext.probability(f):SpaceGateClean.probability(f));
        // A Shift word may become a word the lexicon writes in lower case too (a German noun that is also a verb or an English word,
        // an English word in a title or name), written with the capital as typed; a final s is still never dropped.
        if(id<0||!agreed&&!pays&&sure<bar||shifted&&p.equals(words[id]+"s")){
            // Missing umlauts (issue #60): the letters were tapped as meant but without the long press (fur for für).
            int u=umlautKeys||englishOnly?-1:umlaut(p,shifted,history,share);
            if(u>=0){rules.first=new Candidate(words[u],null,(double)frequency[u],null,null,null,false);
                return finish(rules,Reason.UMLAUT_ACCEPTED,capital[u]||!p.equals(typed)?Predictor.upper(words[u]):words[u]);}
            // The same for a compound the lexicon lacks (Gemusesuppe for Gemüsesuppe), only for a word begun with Shift.
            String c=shifted&&COMPOUND_UMLAUT&&!umlautKeys&&!englishOnly?compoundUmlaut(p):null;
            if(c!=null){rules.first=new Candidate(c,null,null,null,null,null,false);return finish(rules,Reason.UMLAUT_ACCEPTED,Predictor.upper(c));}
            // A compound the lexicon lacks, read from the taps as two lexicon words (Prüfungorogramme for Prüfungsprogramme): only
            // for a word begun with Shift on the German layout, and CompoundGate decides.
            if(shifted&&COMPOUND&&german&&!umlautKeys&&!englishOnly&&p.length()>=8){
                double[] g=new double[CompoundGate.INPUTS];
                c=compoundTouch(p,TouchDecoder.costs(p,taps,german,umlautKeys,personal),g);
                if(c!=null){
                    double sureCompound=CompoundGate.probability(g);
                    rules.compound=c;rules.compoundInputs=g;
                    if(sureCompound>=CompoundGate.THRESHOLD){rules.first=new Candidate(c,sureCompound,null,null,null,null,false);return finish(rules,Reason.COMPOUND_ACCEPTED,Predictor.upper(c));}
                }
            }
            return finish(rules,Reason.TOUCH_DECLINED,null);
        }
        return finish(rules,Reason.TOUCH_ACCEPTED,capital[id]||!p.equals(typed)?Predictor.upper(words[id]):words[id]);
    }
    /** How much likelier, in log units, the umlaut form must be than the letters as typed, given the history (issue #60). */
    static final double UMLAUT_MARGIN=6;
    /** Extra cost, in log units, of a Shift word typed as a lower-case-only German lexicon word (umlaut()). */
    static final double LOWER_SHIFT=2.5;
    /**
     * The lexicon word that differs from the typed letters only by umlauts (a to ä, o to ö, u to ü) and is the most likely
     * one in this history, when it beats the letters as typed by UMLAUT_MARGIN; -1 otherwise. A typed word the lexicon does
     * not know counts as unseen. A word begun with Shift may only become a word the lexicon capitalizes.
     */
    private int umlaut(String p,boolean shifted,String history,float[] share){
        int n=p.length(),slots=0;
        if(n<3)return -1;
        int[] at=new int[4];
        for(int i=0;i<n;i++){char c=p.charAt(i);if(c=='a'||c=='o'||c=='u'){if(slots==at.length)return -1;at[slots++]=i;}}
        if(slots==0)return -1;
        Ngram context=new Ngram(history,share);
        int literal=Arrays.binarySearch(words,p),best=-1;double bestCost=Double.MAX_VALUE;
        char[] w=new char[n];
        for(int mask=1;mask<1<<slots;mask++){
            p.getChars(0,n,w,0);
            for(int k=0;k<slots;k++)if((mask>>k&1)!=0){char c=w[at[k]];w[at[k]]=c=='a'?'ä':c=='o'?'ö':'ü';}
            int id=Arrays.binarySearch(words,new String(w));
            if(id<0||frequency[id]<=0||shifted&&!capital[id])continue;
            double c=context.cost(id);
            if(c<bestCost){bestCost=c;best=id;}
        }
        if(best<0)return -1;
        double literalCost=literal<0?-Math.log(UNSEEN):context.cost(literal);
        // A Shift word in mid-sentence whose letters the lexicon knows only as a German word in lower case (an adjective or a verb:
        // Kurze, Geraten) is less likely meant as typed than its history says (docs/research/grossschreibung-rest.md). Not for a
        // word with an English share, which is mostly a name here (Forster, Muller, Hauser).
        if(shifted&&literal>=0&&!capital[literal]&&languages!=null&&(languages[literal]&255)==0)literalCost+=LOWER_SHIFT;
        return literalCost-bestCost>=UMLAUT_MARGIN?best:-1;
    }
    /** Whether a Shift word the lexicon lacks may become a compound of two lexicon nouns with umlauts (compoundUmlaut). */
    static final boolean COMPOUND_UMLAUT=true;
    /**
     * Missing umlauts in a compound the lexicon lacks (docs/research/komposita-umlaute.md): the typed letters (8 to 24, a to z
     * and ß, no umlaut, not a lexicon word) split into two parts of at least four letters, the second a lexicon noun, once one
     * or more of a, o, u in them become ä, ö, ü. The first part is a lexicon noun, or a lexicon word as typed, or a lexicon
     * noun followed by a linking s (Gefuhlsausbruch). Returns that compound in lower case, or null. It abstains when any split
     * of the letters as typed is two lexicon words with a noun head (a correct compound the lexicon lacks, Katzenbaum; see below
     * for a head the lexicon writes in lower case; after a linking s any lexicon head still blocks),
     * when the splits allow more than one spelling (an umlaut form of the first part that is no noun counts as one too), and
     * when a part at any split holds more than six of a, o, u.
     */
    String compoundUmlaut(String p){
        int n=p.length();
        if(n<8||n>24||Arrays.binarySearch(words,p)>=0)return null;
        for(int i=0;i<n;i++){char c=p.charAt(i);if((c<'a'||c>'z')&&c!='ß')return null;}
        String only=null;boolean noun=false;
        for(int cut=4;cut<=n-4;cut++){
            String left=p.substring(0,cut),right=p.substring(cut);
            int l=Arrays.binarySearch(words,left),r=Arrays.binarySearch(words,right);
            List<Integer> lefts=umlautForms(left,false),rights=umlautForms(right,true);
            if(lefts==null||rights==null)return null;
            // Two lexicon words as typed are a correct compound only with a noun as its head (Katzenbaum). A head the lexicon
            // knows only in lower case (Wasserflache, Zahnarzte) is no noun as typed; still abstain when that head is English
            // or ends in -en, -er or -ern (nominalized verbs, place names: Punktefahren, Haseldorfer, Freiburgern).
            if(l>=0&&r>=0&&(capital[r]||languages==null||(languages[r]&255)!=0||right.endsWith("en")||right.endsWith("er")||right.endsWith("ern")))return null;
            if(l>=0)lefts.add(l);
            if(r>=0&&capital[r])rights.add(r);
            for(int a:lefts)for(int b:rights){
                String c=words[a]+words[b];
                boolean ok=capital[a]||a==l;
                if(only==null){only=c;noun=ok;}
                else if(!only.equals(c))return null;
                else noun|=ok;
            }
            // A linking s after a noun (Gefuhlsausbruch for Gefühlsausbruch).
            if(cut>=5&&left.charAt(cut-1)=='s'){
                String stem=left.substring(0,cut-1);int st=Arrays.binarySearch(words,stem);
                if(st>=0&&capital[st]&&r>=0)return null;
                List<Integer> stems=umlautForms(stem,true);
                if(stems==null)return null;
                if(st>=0&&capital[st])stems.add(st);
                for(int a:stems)for(int b:rights){
                    String c=words[a]+"s"+words[b];
                    if(only==null)only=c;
                    else if(!only.equals(c))return null;
                    noun=true;
                }
            }
        }
        return only!=null&&noun?only:null;
    }
    /** The lexicon words (nouns only, if asked) that are part with one or more of its a, o, u as ä, ö, ü; null past six of them. */
    private List<Integer> umlautForms(String part,boolean nouns){
        int n=part.length(),slots=0;int[] at=new int[6];List<Integer> out=new ArrayList<>();
        for(int i=0;i<n;i++){char c=part.charAt(i);if(c=='a'||c=='o'||c=='u'){if(slots==at.length)return null;at[slots++]=i;}}
        char[] w=new char[n];
        for(int mask=1;mask<1<<slots;mask++){
            part.getChars(0,n,w,0);
            for(int k=0;k<slots;k++)if((mask>>k&1)!=0){char c=w[at[k]];w[at[k]]=c=='a'?'ä':c=='o'?'ö':'ü';}
            int id=Arrays.binarySearch(words,new String(w));
            if(id>=0&&(!nouns||capital[id]))out.add(id);
        }
        return out;
    }
    private static boolean located(String typed,List<float[]> taps,boolean german,boolean umlautKeys){
        LetterGeometry g=LetterGeometry.of(german,umlautKeys);String keys=g.top.letters+g.middle.letters+g.bottom.letters;
        for(int i=0;i<typed.length();i++)if(taps.get(i)==null&&keys.indexOf(Character.toLowerCase(typed.charAt(i)))>=0)return false;
        return true;
    }
    /** Whether the gate decides the word, given the outcome of the fixed rules. */
    private static boolean open(String typed,boolean autoCapital,Trace rules){
        switch(rules.reason){
            case CASING:case UNSUPPORTED_CHARACTERS:case COMMON_TYPO:case SHORT_CONTEXT_RULE:case SHORT_CONTEXT_ACCEPTED:return false;
            case SCORE_ACCEPTED:return rules.first==null||!rules.first.practiceBoost;
            case LENGTH:
                if(typed.length()!=2)return false;
                String p=typed.toLowerCase(Locale.ROOT);
                if(!p.equals(typed)&&!(autoCapital&&Predictor.upper(p).equals(typed)))return false;
                return ALPHABET.indexOf(p.charAt(0))>=0&&ALPHABET.indexOf(p.charAt(1))>=0;
            default:return true;
        }
    }
    /** For fitting and checks: the gate's candidate and inputs, or null when the fixed rules settle the word or nothing fits. */
    String gateInputs(String typed,boolean german,boolean umlautKeys,List<float[]> taps,String history,double[] f){
        return gateInputs(typed,german,umlautKeys,taps,null,history,f);
    }
    String gateInputs(String typed,boolean german,boolean umlautKeys,List<float[]> taps,TouchModel personal,String history,double[] f){
        return gateInputs(typed,german,umlautKeys,taps,personal,history,null,f);
    }
    String gateInputs(String typed,boolean german,boolean umlautKeys,List<float[]> taps,TouchModel personal,String history,float[] share,double[] f){
        Trace rules=new Trace();
        correct(typed,german,false,java.util.Collections.emptySet(),history,rules,false);
        if(taps.size()!=typed.length()||!located(typed,taps,german,umlautKeys)||!open(typed,false,rules))return null;
        int id=touchCandidate(typed.toLowerCase(Locale.ROOT),german,umlautKeys,taps,personal,history,share,f);
        return id<0?null:words[id];
    }
    /** For fitting and checks: ShiftGate's candidate and inputs for a word begun with Shift, with the candidate's capital flag in
     *  {@code capitalized[0]}; null when the word is not one, the fixed rules settle it or nothing fits. */
    String shiftInputs(String typed,boolean german,boolean umlautKeys,List<float[]> taps,TouchModel personal,String history,float[] share,double[] f,boolean[] capitalized){
        String p=typed.toLowerCase(Locale.ROOT);
        if(p.equals(typed)||!Predictor.upper(p).equals(typed)||taps==null||taps.size()!=typed.length()||!touchReady()||!located(typed,taps,german,umlautKeys))return null;
        Trace rules=new Trace();
        correct(typed,german,true,java.util.Collections.emptySet(),history,rules,false);
        if(rules.reason==Reason.KNOWN_WORD||!open(typed,true,rules)||!open(typed,false,rules))return null;
        int id=touchCandidate(p,german,umlautKeys,taps,personal,history,share,f);
        if(id<0)return null;
        capitalized[0]=capital[id];
        return words[id];
    }
    String correct(String typed,boolean german,boolean autoCapital,java.util.Set<String> patterns,String history,Trace trace){
        return correct(typed,german,autoCapital,patterns,history,trace,true);
    }
    private String correct(String typed,boolean german,boolean autoCapital,java.util.Set<String> patterns,String history,Trace trace,boolean multi){
        if(trace!=null){
            trace.first=null;
            trace.second=null;
        }
        if(typed.equals("i")&&englishI(history)){
            if(trace!=null)trace.first=new Candidate("I",null,null,null,null,null,false);
            return finish(trace,Reason.SHORT_CONTEXT_RULE,"I");
        }
        if(typed.length()<3||typed.length()>24)return finish(trace,Reason.LENGTH,null);
        String p=typed.toLowerCase(Locale.ROOT);
        if(!p.equals(typed)&&!(autoCapital&&Predictor.upper(p).equals(typed)))return finish(trace,Reason.CASING,null);
        String common=null;
        switch(p){
            case "teh":common="the";break;
            case "udn":common=englishOnly?null:"und";break;
            case "nciht":common=englishOnly?null:"nicht";break;
            case "cna":common="can";break;
        }
        if(common!=null){
            if(trace!=null)trace.first=new Candidate(common,null,null,null,null,null,false);
            return finish(trace,Reason.COMMON_TYPO,autoCapital?Predictor.upper(common):common);
        }
        for(int i=0;i<p.length();i++)if(ALPHABET.indexOf(p.charAt(i))<0){
            return finish(trace,Reason.UNSUPPORTED_CHARACTERS,null);
        }
        if(Arrays.binarySearch(words,p)>=0)return finish(trace,Reason.KNOWN_WORD,null);
        if(p.length()==3)return shortCorrection(p,german,autoCapital,history,trace);
        Match match=new Match(p,patterns,history,trace);
        String[] rows=german?new String[]{"qwertzuiop","asdfghjkl","yxcvbnm"}:new String[]{"qwertyuiop","asdfghjkl","zxcvbnm"};
        for(int i=0;i<p.length();i++){
            char ch=p.charAt(i);String left=p.substring(0,i),right=p.substring(i+1);
            if(i+1<p.length()&&ch!=p.charAt(i+1))match.offer(left+p.charAt(i+1)+ch+p.substring(i+2),1);
            if(i>0)match.offer(left+right,ch==p.charAt(i-1)?1:.26);
            if(i>0)for(int j=0;j<ALPHABET.length();j++)match.offer(left+ALPHABET.charAt(j)+p.substring(i),.40);
            for(int r=0;r<rows.length;r++){
                int col=rows[r].indexOf(ch);if(col<0)continue;
                for(int rr=Math.max(0,r-1);rr<=Math.min(2,r+1);rr++){
                    for(int j=Math.max(0,col-1);j<=Math.min(rows[rr].length()-1,col+1);j++){
                        if(rr!=r||j!=col)match.offer(left+rows[rr].charAt(j)+right,.65);
                    }
                }
            }
        }
        // A missing edge letter needs support from both the surrounding phrase and the spelling.
        if(p.length()>=5&&match.context>=0){
            for(int j=0;j<ALPHABET.length();j++){
                char ch=ALPHABET.charAt(j);
                match.offerEdge(p+ch);match.offerEdge(ch+p);
            }
        }
        if(!accepted(match,p.length())){
            // Try uncommon orthographic errors only when the ordinary first pass abstains.
            // Keep the original competitors in the margin calculation.
            if(!englishOnly)for(int i=0;i<p.length();i++){
                int vowel="aou".indexOf(p.charAt(i));
                if(vowel<0)continue;
                String stem=p.substring(0,i)+"\u00e4\u00f6\u00fc".charAt(vowel);
                match.offer(stem+p.substring(i+1),.70);
                if(i+1<p.length()&&p.charAt(i+1)=='e')match.offer(stem+p.substring(i+2),.85);
            }
            if(!accepted(match,p.length())){
                Reason declined=match.first<0?Reason.NO_CANDIDATE:Reason.SCORE_DECLINED;
                Candidate first=trace==null?null:trace.first,second=trace==null?null:trace.second;
                int repair=multi?multiError(p,german,trace):-1;
                if(repair<0){
                    if(trace!=null){trace.first=first;trace.second=second;}
                    return finish(trace,declined,null);
                }
                return finish(trace,Reason.MULTI_ACCEPTED,capital[repair]||!p.equals(typed)?Predictor.upper(words[repair]):words[repair]);
            }
        }
        String word=words[match.first];
        String replacement=capital[match.first]||!p.equals(typed)?Predictor.upper(word):word;
        return finish(trace,Reason.SCORE_ACCEPTED,replacement);
    }
}

