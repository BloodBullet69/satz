package ink.satz;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Counting memory of the personal engine, stage 0 (docs/research/persoenlichkeits-engine.md, sections 5 and 10).
 * It only collects: per word the number of observations by origin and by kind of field, per word pair (with the
 * sentence start as its own cue) the number of observations, and per day the shadow counters of section 5.4.
 * No text and no time of day are kept: a snapshot holds totals only, written whole and encrypted with the Vault key.
 * Since stage 1 it also holds per word a count that fades with every word written (the short horizon), so it shows
 * roughly which words came lately, but not in which order or when. Stage 1 reads them through an immutable View: the strip's scores in Predictor.context() follow them.
 * Every change runs in order on the memory's own thread, after the snapshot is loaded, so the keyboard's thread never
 * waits for a growing table, a pruning pass or a forget; the readers are for checks and wait with drain() first.
 * Not final only so the desktop checks (app/everyday/MemoryBench.java) can supply a key without the Android keystore.
 */
class WordMemory {
    /** How a word got into the text: typed and kept, chosen from the strip after letters, chosen without letters,
     *  set by the space correction and kept, typed again after the space correction was taken back, swiped and kept
     *  (since file version 4; a swiped word the writer took back or replaced from the strip is not counted as swiped). */
    enum Origin { TYPED, CHOSEN, PREDICTED, CORRECTED, RESTORED, SWIPED }
    /** Kind of text field, from the editor's input type and action. */
    enum Field { CHAT, MAIL, SEARCH, NOTE, OTHER }
    /** Cue for a word that begins a sentence. Not a word, so it never collides with one. */
    static final String START="\u0002";
    static final int MAX_WORDS=32768,MAX_PAIRS=131072,SHADOW_DAYS=30;
    /** Shadow counters per day: for the strip before the first letter, after one and after two letters, whether the
     *  finished word was among the first three with personal learning, without it, in both or in neither. */
    static final int BOTH=0,GENERAL=1,PERSONAL=2,NEITHER=3,SHADOW=12;
    private static final int MAGIC=0x53574d31,VERSION=4;
    private static final int ORIGINS=6,FIELDS=5,CAPITAL=ORIGINS+FIELDS,STRIDE=CAPITAL+1;
    /** Origins in the files up to version 3 (without SWIPED). */
    private static final int ORIGINS_V3=5;
    private static final Pattern WORD=Pattern.compile("[\\p{L}][\\p{L}\\p{M}’'\\-]{0,39}");

    private final AtomicFile file;
    private final ScheduledExecutorService io=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"Satz memory");t.setPriority(Thread.MIN_PRIORITY);t.setDaemon(true);return t;});
    private boolean ready,failed,dirty,adopted,saveQueued;
    private final HashMap<String,Integer> ids=new HashMap<>();
    private String[] names=new String[256];
    private int[] counts=new int[256*STRIDE];
    private int size;
    private final HashMap<Integer,String> display=new HashMap<>();
    private Pairs pairs=new Pairs(1024);
    private final long[] totals=new long[ORIGINS];
    private final TreeMap<Long,int[]> shadow=new TreeMap<>();
    private List<String[]> legacy;
    /** Stage 1: how much one observation counts for the strip, by origin (section 5.2, start values, T): typed, chosen
     *  after letters, predicted without letters, set by the space correction and kept, typed again after an Undo,
     *  swiped and kept. A swiped word counts half: the keyboard chose it from a trace, and a wrong one the writer
     *  overlooked must not strengthen itself (docs/research/swipe-tippen.md, section Lernen). */
    static final float[] WEIGHT={1,1,.5f,.25f,1,.5f};
    /** A word outside the lexicon becomes the writer's own word once typed by hand (typed or restored) this often. */
    static final int OWN_TYPED=2;
    private java.util.function.ToIntFunction<String> lexicon;
    /** The German words for swiping only (SwipeExtra), while swiping is loaded: one of them chosen in the strip OWN_TYPED
     *  times becomes the writer's own word too (maintainer's approval of 09.12.2026, docs/research/swipe-gemischt-lernen.md). */
    private java.util.function.Predicate<String> extra;
    /** Where the memory reads that list itself when it needs it and the keyboard has not handed it over (swiping off,
     *  or Settings alone): once, on its own thread, only when a word outside the lexicon was chosen OWN_TYPED times. */
    private volatile java.util.function.Supplier<java.util.function.Predicate<String>> extraSource;private boolean extraLoading;
    /** Told once the memory has read that list itself (Settings redraws "Learned words"). */
    volatile Runnable extraLoaded;
    /** Per word its id in the lexicon of the view, cached: 0 not yet looked up, -1 not in the lexicon, else id + 1. */
    private int[] resolved=new int[256];
    private boolean publishQueued;
    private volatile View view;
    /** Short horizon (approach A step 4, maintainer's approval of 30.11.2026): per word a count that halves every HALF_LIFE
     *  words written, so the file shows roughly which words came lately, but no order within that and no time. Kept in
     *  units of inflate, which grows by one step per word and is folded back in now and then. */
    static final double HALF_LIFE=5000,STEP=Math.pow(2,1/HALF_LIFE);
    /** Below this a recent count is dropped on save (about 6.6 half-lives, 33,000 words). */
    static final float RECENT_FLOOR=.01f;
    private float[] recent=new float[256];
    private double inflate=1,recentTotal;

    WordMemory(Context c){
        this(new AtomicFile(new File(c.getNoBackupFilesDir(),"memory.v1")));
        Context app=c.getApplicationContext()!=null?c.getApplicationContext():c;
        extraSource=()->{try(java.io.InputStream in=app.getAssets().open(SwipeExtra.ASSET)){SwipeExtra e=SwipeExtra.load(in);return e.size()==0?null:e::contains;}catch(java.io.IOException|RuntimeException|OutOfMemoryError e){return null;}};
    }
    WordMemory(AtomicFile file){this.file=file;io.execute(this::load);}
    /** Loads the snapshot on the memory's thread. An unreadable file stays untouched and nothing is counted. */
    private boolean load(){
        try{
            byte[] plain=null;
            if(file.getBaseFile().exists()||new File(file.getBaseFile()+".bak").exists()){
                byte[] blob=file.readFully();
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Arrays.copyOf(blob,12)));
                plain=cipher.doFinal(blob,12,blob.length-12);
            }
            synchronized(this){reset();if(plain!=null)read(plain);ready=true;failed=false;trimShadow();if(legacy!=null)adoptNow();}
            publish();return true;
        }catch(Exception e){synchronized(this){reset();ready=false;failed=true;}publish();return false;}
    }
    private void reset(){ids.clear();names=new String[256];counts=new int[256*STRIDE];recent=new float[256];resolved=new int[256];inflate=1;recentTotal=0;size=0;display.clear();pairs=new Pairs(1024);Arrays.fill(totals,0);shadow.clear();adopted=false;dirty=false;}
    /** Runs a change in order on the memory's thread once the snapshot is loaded. */
    private void later(Runnable change){io.execute(()->{synchronized(this){if(ready)change.run();}publishSoon();});}
    /** Runs a forget once the snapshot is loaded. If the file could not be read, one more load is tried; if that fails
     *  too, the file is deleted: a forgotten word must not come back, and an unreadable file counts for nothing. */
    private void erase(Runnable change){
        io.execute(()->{
            if(!ready()&&!load())synchronized(this){file.delete();reset();ready=true;failed=false;if(legacy!=null)adoptNow();}
            synchronized(this){change.run();}
            publish();
        });
    }
    /** The Vault key; a test replaces it. */
    javax.crypto.SecretKey key()throws Exception{return Vault.key(Vault.ALIAS);}

    synchronized boolean ready(){return ready;}
    synchronized boolean failed(){return failed;}

    /** One finished word. cue: the word before it in the same sentence (normalized), START, or null when unknown. */
    void observe(String cue,String word,Origin origin,Field field){
        if(word==null||!WORD.matcher(word).matches()||SecretShape.word(word))return;
        String kept=cue!=null&&!START.equals(cue)&&SecretShape.word(cue)?null:cue; // second guard only (plan F3): SatzIME.appendLearningCue already drops a secret cue
        later(()->observeNow(kept,word,origin,field));
    }
    private void observeNow(String cue,String word,Origin origin,Field field){
        String key=Predictor.norm(word);
        int id=id(key,true),base=id*STRIDE;
        counts[base+origin.ordinal()]++;counts[base+ORIGINS+field.ordinal()]++;totals[origin.ordinal()]++;
        inflate*=STEP;double w=WEIGHT[origin.ordinal()]*inflate;recent[id]=(float)(recent[id]+w);recentTotal+=w;
        if(inflate>1e6)fold();
        boolean known=cue!=null&&(START.equals(cue)||WORD.matcher(cue).matches());
        // Capitals mid-sentence say how the word is written; at the start of a sentence they come from the shift.
        if(known&&!START.equals(cue)&&Character.isUpperCase(word.codePointAt(0)))counts[base+CAPITAL]++;
        if(!word.equals(key)&&!word.equals(Predictor.upper(key))&&word.length()>1)display.put(id,word);
        if(known){
            int prev=START.equals(cue)?-1:id(Predictor.norm(cue),true);
            boolean assisted=origin==Origin.PREDICTED||origin==Origin.CORRECTED||origin==Origin.SWIPED;
            pairs.add(key(prev,id),assisted?0:1,assisted?1:0);
        }
        changed();
    }
    /** The file keeps a recent count only in steps of a quarter of a halving (1,250 words): exact values would tell how
     *  many words ago a word written once came, and so the order of such words. In memory it stays exact. */
    static byte coarse(float r){if(r<=0)return Byte.MIN_VALUE;return (byte)Math.max(-127,Math.min(127,Math.round(-4*Math.log(r)/Math.log(2))));}
    static float fine(byte q){return q==Byte.MIN_VALUE?0:(float)Math.pow(2,-q/4.0);}
    /** Brings the recent counts back to inflate 1; counts below the floor go. */
    private void fold(){
        for(int i=0;i<size;i++){float r=(float)(recent[i]/inflate);recent[i]=r<RECENT_FLOOR?0:r;}
        // The total keeps the share of words already pruned or below the floor, as the counts' totals do.
        recentTotal=recentTotal/inflate;inflate=1;
    }
    /** Shadow counters of one finished word: for 0, 1 and 2 typed letters one of BOTH, GENERAL, PERSONAL, NEITHER or -1. */
    void countShadow(long day,int[] outcome){
        if(outcome==null||outcome.length!=3)return;
        int[] copy=outcome.clone();later(()->countShadowNow(day,copy));
    }
    private void countShadowNow(long day,int[] outcome){
        int[] row=null;
        for(int k=0;k<3;k++){
            if(outcome[k]<0||outcome[k]>NEITHER)continue;
            if(row==null){row=shadow.get(day);if(row==null){row=new int[SHADOW];shadow.put(day,row);}}
            row[k*4+outcome[k]]++;
        }
        while(!shadow.isEmpty()&&(shadow.firstKey()<=day-SHADOW_DAYS||shadow.size()>SHADOW_DAYS))shadow.pollFirstEntry();
        if(row!=null)changed();
    }
    synchronized int[] shadow(long day){int[] row=shadow.get(day);return row==null?new int[SHADOW]:row.clone();}
    /** Drops the shadow counters, with the daily learning activity they belong to. */
    void clearShadow(){erase(()->{if(!shadow.isEmpty()){shadow.clear();dirty=true;}saveSoon(0);});}

    /** Legacy rows of Vault "learn" (ctx, text, days), adopted once: a word's distinct days count as typed observations. */
    void adopt(List<String[]> rows){io.execute(()->{synchronized(this){legacy=rows;if(ready)adoptNow();}publishSoon();});}
    private void adoptNow(){
        List<String[]> rows=legacy;legacy=null;
        if(adopted||rows==null)return;
        adopted=true;
        for(String[] row:rows){
            String ctx=row[0],text=row[1];int days;
            try{days=Math.max(1,Math.min(365,Integer.parseInt(row[2])));}catch(NumberFormatException e){continue;}
            if(!WORD.matcher(text).matches())continue;
            String key=Predictor.norm(text);
            if(ctx.isEmpty()){int base=id(key,true)*STRIDE;counts[base+Origin.TYPED.ordinal()]+=days;counts[base+ORIGINS+Field.OTHER.ordinal()]+=days;totals[0]+=days;
                // The rows keep the spelling as written but not where in the sentence: a capital counts as the word's own.
                if(Character.isUpperCase(text.codePointAt(0)))counts[base+CAPITAL]+=days;
                if(!text.equals(key)&&!text.equals(Predictor.upper(key))&&text.length()>1)display.put(id(key,true),text);}
            else if(ctx.indexOf(' ')<0&&WORD.matcher(ctx).matches())pairs.add(key(id(Predictor.norm(ctx),true),id(key,true)),days,0);
        }
        changed();
    }

    synchronized int count(String word){Integer id=ids.get(Predictor.norm(word));if(id==null)return 0;int n=0;for(int k=0;k<ORIGINS;k++)n+=counts[id*STRIDE+k];return n;}
    synchronized int count(String word,Origin origin){Integer id=ids.get(Predictor.norm(word));return id==null?0:counts[id*STRIDE+origin.ordinal()];}
    synchronized int count(String word,Field field){Integer id=ids.get(Predictor.norm(word));return id==null?0:counts[id*STRIDE+ORIGINS+field.ordinal()];}
    synchronized int capitalized(String word){Integer id=ids.get(Predictor.norm(word));return id==null?0:counts[id*STRIDE+CAPITAL];}
    synchronized String display(String word){Integer id=ids.get(Predictor.norm(word));return id==null?null:display.get(id);}
    /** Observations of the pair; cue START for the sentence start. [0] typed or chosen after letters, [1] predicted or corrected. */
    synchronized int[] pair(String cue,String word){
        Integer w=ids.get(Predictor.norm(word)),p=START.equals(cue)?Integer.valueOf(-1):ids.get(Predictor.norm(cue));
        if(w==null||p==null)return new int[2];
        int slot=pairs.find(key(p,w));return slot<0?new int[2]:new int[]{pairs.manual[slot],pairs.assisted[slot]};
    }
    synchronized long total(){long n=0;for(long t:totals)n+=t;return n;}
    /** Finished words of one origin counted since the memory started (pruned words included). */
    synchronized long total(Origin origin){return totals[origin.ordinal()];}
    synchronized int words(){int n=0;for(int i=0;i<size;i++)if(names[i]!=null)n++;return n;}
    synchronized int pairs(){return pairs.size;}

    /** What the strip reads in stage 1 (docs/research/persoenlichkeits-engine.md, section 10.2). Immutable, built on the
     *  memory's thread after every change and read by the prediction thread. */
    static final class View {
        /** Lexicon ids of the words seen (in no particular order) with their weighted counts. */
        final int[] lex;final float[] count;
        /** Words outside the lexicon, sorted, with spelling and weighted count: the writer's own words (typed by hand
         *  OWN_TYPED times) and, with a count of zero, other words that came lately. */
        final String[] own,ownDisplay;final float[] ownCount;
        /** Weighted number of all words written, pruned words included. */
        final double total;
        /** Short horizon: the recent counts of the lexicon words and of the words outside it, and their sum. */
        final float[] lexRecent,ownRecent;final double recentTotal;
        /** Letters to type before an own word shows: OWN_PREFIX for the writer's own words, RECENT_PREFIX for a word
         *  that only came lately (perhaps a typo left once), as for words of the text field seen once. */
        final int[] ownPrefix;
        /** Stage 2, word pairs (approach A step 3): per cue one row of the words that followed it in the same sentence.
         *  A row's targets are lexicon ids, or -(j+1) for own[j]; words neither in the lexicon nor in own are left out of
         *  the targets but stay in the row's total and number of kinds. cueLex (sorted lexicon ids) and ownRow (per own
         *  word) give the row of a cue, startRow that of the sentence start; -1 for none. */
        final int[] cueLex,cueLexRow,ownRow,rowStart,rowTarget,rowKinds;final float[] rowCount,rowTotal;final int startRow;
        View(int[] lex,float[] count,float[] lexRecent,String[] own,String[] ownDisplay,float[] ownCount,float[] ownRecent,int[] ownPrefix,double total,double recentTotal,
             int[] cueLex,int[] cueLexRow,int[] ownRow,int startRow,int[] rowStart,int[] rowTarget,float[] rowCount,float[] rowTotal,int[] rowKinds){
            this.lex=lex;this.count=count;this.lexRecent=lexRecent;this.own=own;this.ownDisplay=ownDisplay;this.ownCount=ownCount;this.ownRecent=ownRecent;this.ownPrefix=ownPrefix;
            this.total=total;this.recentTotal=recentTotal;
            this.cueLex=cueLex;this.cueLexRow=cueLexRow;this.ownRow=ownRow;this.startRow=startRow;this.rowStart=rowStart;this.rowTarget=rowTarget;this.rowCount=rowCount;this.rowTotal=rowTotal;this.rowKinds=rowKinds;
        }
        /** A view without word pairs (stage 1); for the desktop checks. */
        View(int[] lex,float[] count,float[] lexRecent,String[] own,String[] ownDisplay,float[] ownCount,float[] ownRecent,int[] ownPrefix,double total,double recentTotal){
            this(lex,count,lexRecent,own,ownDisplay,ownCount,ownRecent,ownPrefix,total,recentTotal,new int[0],new int[0],new int[own.length],-1,new int[1],new int[0],new float[0],new float[0],new int[0]);
            Arrays.fill(ownRow,-1);
        }
        /** The row of the cue: a lexicon id (negative if not in the lexicon) with its normalized word, or START. */
        int row(int lexId,String cue){
            if(START.equals(cue))return startRow;
            if(lexId>=0){int k=Arrays.binarySearch(cueLex,lexId);return k<0?-1:cueLexRow[k];}
            int j=cue==null?-1:Arrays.binarySearch(own,cue);return j<0?-1:ownRow[j];
        }
    }
    /** The current view, or null before the memory and the lexicon are loaded, or when nothing is counted. */
    View view(){return view;}
    /** The lexicon of the prediction model (a word's id or a negative number); from now on the memory publishes views. */
    void lexicon(java.util.function.ToIntFunction<String> index){io.execute(()->{synchronized(this){lexicon=index;Arrays.fill(resolved,0);}publish();});}
    /** Counting a word republishes within PUBLISH_DELAY: a view costs a pass over all words, and a second does not
     *  matter for a word that already counts. Loading, forgetting and clearing publish at once. */
    /** The swipe-only words (SwipeExtra.contains); a chosen one counts as described at extra. */
    void extra(java.util.function.Predicate<String> words){io.execute(()->{synchronized(this){extra=words;}publish();});}
    /** Drops the swipe-only words if they are still these. */
    void releaseExtra(java.util.function.Predicate<String> words){if(words!=null)io.execute(()->{synchronized(this){if(extra!=words)return;extra=null;extraLoading=false;}publish();});}
    private void loadExtra(){
        java.util.function.Supplier<java.util.function.Predicate<String>> source=extraSource;java.util.function.Predicate<String> words=source==null?null:source.get();
        synchronized(this){if(extra!=null||words==null)return;extra=words;}
        publish();Runnable told=extraLoaded;if(told!=null)told.run();
    }
    /** The writer's own words that are theirs only by being chosen as swipe-only words, as shown; "Learned words"
     *  lists them, so each can be forgotten on its own. Empty until the memory and that list are loaded; only words the
     *  lexicon is known not to have (resolved), so a lexicon word chosen twice never asks for the list; without a
     *  lexicon (no keyboard in this process yet) the list itself decides, as its words are never lexicon words. */
    synchronized List<String> chosenOwn(){
        List<String> out=new ArrayList<>();
        for(int i=0;i<size;i++)if(names[i]!=null&&(resolved[i]<0||lexicon==null&&resolved[i]==0)&&!forgetting.contains(names[i])&&counts[i*STRIDE+Origin.TYPED.ordinal()]+counts[i*STRIDE+Origin.RESTORED.ordinal()]<OWN_TYPED&&chosenExtra(i))out.add(shown(i));
        return out;
    }
    /** Drops the lexicon if it is still this one (a newer keyboard may already have handed over its own). */
    void release(java.util.function.ToIntFunction<String> index){if(index!=null)io.execute(()->{synchronized(this){if(lexicon!=index)return;lexicon=null;Arrays.fill(resolved,0);}publish();});}
    private void publishSoon(){
        synchronized(this){if(publishQueued)return;publishQueued=true;}
        io.schedule(this::publish,PUBLISH_DELAY,TimeUnit.MILLISECONDS);
    }
    static final long PUBLISH_DELAY=1000;
    private void publish(){
        View next;
        synchronized(this){publishQueued=false;next=ready&&lexicon!=null?build():null;}
        view=next;
    }
    private View build(){
        double total=0;for(int k=0;k<ORIGINS;k++)total+=WEIGHT[k]*totals[k];
        if(total<=0)return null;
        int[] lex=new int[size];float[] count=new float[size],lexRecent=new float[size];int n=0;
        List<Integer> own=new ArrayList<>();
        for(int i=0;i<size;i++){
            if(names[i]==null)continue;
            float c=0;for(int k=0;k<ORIGINS;k++)c+=WEIGHT[k]*counts[i*STRIDE+k];
            if(c<=0)continue;
            float r=(float)(recent[i]/inflate);if(r<RECENT_FLOOR)r=0;
            if(resolved[i]==0){int found=lexicon.applyAsInt(names[i]);resolved[i]=found>=0?found+1:nearLexicon(names[i])?NEAR:FAR;}
            int id=resolved[i]-1;
            if(id>=0){lex[n]=id;count[n]=c;lexRecent[n++]=r;}
            else if(resolved[i]==NEAR?ownWord(i)&&confirmed(i):r>0||ownWord(i))own.add(i);
        }
        own.sort(Comparator.comparing(i->names[i]));
        String[] keys=new String[own.size()],shown=new String[own.size()];float[] weights=new float[own.size()],ownRecent=new float[own.size()];int[] prefix=new int[own.size()];
        for(int j=0;j<own.size();j++){
            int i=own.get(j);keys[j]=names[i];
            ownRecent[j]=(float)(recent[i]/inflate);if(ownRecent[j]<RECENT_FLOOR)ownRecent[j]=0;
            if(ownWord(i))for(int k=0;k<ORIGINS;k++)weights[j]+=WEIGHT[k]*counts[i*STRIDE+k];
            prefix[j]=ownWord(i)?OWN_PREFIX:RECENT_PREFIX;
            shown[j]=shown(i);
        }
        // Stage 2: the pairs grouped by their cue in two passes (count, then place), without sorting the table.
        int[] ownAt=new int[size];Arrays.fill(ownAt,-1);for(int j=0;j<own.size();j++)ownAt[own.get(j)]=j;
        int[] rowOf=new int[size+1];Arrays.fill(rowOf,-1);int[] fill=new int[size+1];int rows=0;
        for(int s=0;s<pairs.keys.length;s++){long k=pairs.keys[s];if(k==-1)continue;int c=first(k)+1;if(rowOf[c]<0)rowOf[c]=rows++;fill[c]++;}
        int[] rowStart=new int[rows+1],rowKinds=new int[rows];float[] rowTotal=new float[rows];
        for(int c=0;c<=size;c++)if(rowOf[c]>=0)rowKinds[rowOf[c]]=fill[c];
        for(int r=0;r<rows;r++)rowStart[r+1]=rowStart[r]+rowKinds[r];
        int[] at=Arrays.copyOf(rowStart,rows),target=new int[rowStart[rows]];float[] weight=new float[rowStart[rows]];int placed=0;
        for(int s=0;s<pairs.keys.length;s++){
            long k=pairs.keys[s];if(k==-1)continue;
            int r=rowOf[first(k)+1],w=second(k);float c=PAIR_MANUAL*pairs.manual[s]+PAIR_ASSISTED*pairs.assisted[s];
            rowTotal[r]+=c;
            if(resolved[w]==0&&names[w]!=null){int found=lexicon.applyAsInt(names[w]);resolved[w]=found>=0?found+1:nearLexicon(names[w])?NEAR:FAR;}
            int code=resolved[w]>0?resolved[w]-1:ownAt[w]>=0?-(ownAt[w]+1):Integer.MIN_VALUE;
            if(code==Integer.MIN_VALUE||c<=0)continue;
            // Kept in the order of the table within a row: Predictor only adds per target, the order does not matter.
            int i=at[r]++;target[i]=code;weight[i]=c;placed++;
        }
        // Compact: rows keep their kinds and totals, only the placed targets stay.
        int[] start=new int[rows+1];int[] t2=new int[placed];float[] w2=new float[placed];
        for(int r=0,o=0;r<rows;r++){start[r]=o;int m=at[r]-rowStart[r];System.arraycopy(target,rowStart[r],t2,o,m);System.arraycopy(weight,rowStart[r],w2,o,m);o+=m;start[r+1]=o;}
        int cues=0;
        for(int c=1;c<=size;c++)if(rowOf[c]>=0){
            int w=c-1;if(resolved[w]==0&&names[w]!=null){int found=lexicon.applyAsInt(names[w]);resolved[w]=found>=0?found+1:nearLexicon(names[w])?NEAR:FAR;}
            if(resolved[w]>0)cues++;
        }
        int[] cueLex=new int[cues];long[] sorted=new long[cues];int q=0;
        for(int c=1;c<=size;c++)if(rowOf[c]>=0&&resolved[c-1]>0)sorted[q++]=((long)(resolved[c-1]-1)<<32)|rowOf[c];
        Arrays.sort(sorted);int[] cueLexRow=new int[cues];
        for(int k=0;k<cues;k++){cueLex[k]=(int)(sorted[k]>>>32);cueLexRow[k]=(int)sorted[k];}
        int[] ownRow=new int[own.size()];for(int j=0;j<own.size();j++)ownRow[j]=rowOf[own.get(j)+1];
        return new View(Arrays.copyOf(lex,n),Arrays.copyOf(count,n),Arrays.copyOf(lexRecent,n),keys,shown,weights,ownRecent,prefix,total,recentTotal/inflate,
            cueLex,cueLexRow,ownRow,rowOf[0],start,t2,w2,rowTotal,rowKinds);
    }
    /** How much one observation of a pair counts (stage 2): typed or chosen after letters, predicted without letters or
     *  set by the space correction, or swiped. The latter as a word predicted without letters (WEIGHT, section 5.2, T). */
    static final float PAIR_MANUAL=1,PAIR_ASSISTED=.5f;
    /** A word outside the lexicon one edit away from a lexicon word (a letter left out, added, changed, or two swapped)
     *  is often a typo the writer repeats ("politker", typed again and again). It shows as an own word only once the
     *  writer took the space correction back and kept it (RESTORED), as the writer's word is learned in Gboard, and
     *  never through the short horizon. Chosen on dev9p tune (section 10.2): three hand-typed uses still let 1.06 typos
     *  per 1,000 words into the strip, this rule none beyond those of the text field, for 0.05 points of saved letters. */
    static final int OWN_PREFIX=0,RECENT_PREFIX=3;
    private static final int FAR=-1,NEAR=-2;
    private static final String LETTERS="abcdefghijklmnopqrstuvwxyzäöüß";
    private boolean confirmed(int i){return counts[i*STRIDE+Origin.RESTORED.ordinal()]>0||chosenExtra(i);}
    /** A swipe-only word the writer chose in the strip OWN_TYPED times: a real word, picked on purpose each time. */
    private boolean chosenExtra(int i){
        if(counts[i*STRIDE+Origin.CHOSEN.ordinal()]<OWN_TYPED)return false;
        if(extra==null){if(extraSource!=null&&!extraLoading){extraLoading=true;io.execute(this::loadExtra);}return false;}
        return extra.test(names[i]);
    }
    private boolean nearLexicon(String w){
        StringBuilder b=new StringBuilder(w.length()+1);
        for(int i=0;i<=w.length();i++){
            if(i<w.length()){b.setLength(0);b.append(w,0,i).append(w,i+1,w.length());if(b.length()>0&&lexicon.applyAsInt(b.toString())>=0)return true;}
            if(i+1<w.length()){b.setLength(0);b.append(w,0,i).append(w.charAt(i+1)).append(w.charAt(i)).append(w,i+2,w.length());if(lexicon.applyAsInt(b.toString())>=0)return true;}
            for(int k=0;k<LETTERS.length();k++){
                char c=LETTERS.charAt(k);
                b.setLength(0);b.append(w,0,i).append(c).append(w,i,w.length());if(lexicon.applyAsInt(b.toString())>=0)return true;
                if(i<w.length()&&w.charAt(i)!=c){b.setLength(0);b.append(w,0,i).append(c).append(w,i+1,w.length());if(lexicon.applyAsInt(b.toString())>=0)return true;}
            }
        }
        return false;
    }
    private String shown(int i){
        String d=display.get(i);if(d!=null)return d;
        // Capitals mid-sentence say how the word is written: a name shows with its capital.
        int seen=weight(i),slot=pairs.find(key(-1,i)),middle=seen-(slot<0?0:pairs.manual[slot]+pairs.assisted[slot]);
        return middle>0&&2*counts[i*STRIDE+CAPITAL]>=middle?Predictor.upper(names[i]):names[i];
    }
    private boolean ownWord(int i){return counts[i*STRIDE+Origin.TYPED.ordinal()]+counts[i*STRIDE+Origin.RESTORED.ordinal()]>=OWN_TYPED||chosenExtra(i);}

    /** Removes the word with every pair it is part of. */
    /** Words being forgotten on the memory's thread: chosenOwn leaves them out meanwhile, so a list redrawn at once does not show them again. */
    private final Set<String> forgetting=new HashSet<>();
    void forget(String word){String key=Predictor.norm(word);synchronized(this){forgetting.add(key);}erase(()->{forgetNow(word);forgetting.remove(key);});}
    private void forgetNow(String word){
        Integer id=ids.remove(Predictor.norm(word));if(id==null)return;
        for(int k=0;k<ORIGINS;k++)totals[k]-=counts[id*STRIDE+k];
        Arrays.fill(counts,id*STRIDE,id*STRIDE+STRIDE,0);names[id]=null;display.remove(id);recentTotal=Math.max(0,recentTotal-recent[id]);recent[id]=0;
        final int gone=id;pairs=pairs.filter(k->first(k)!=gone&&second(k)!=gone);
        changed();saveSoon(0);
    }
    /** Removes one pair; cue is the word before (its last word if it holds two). */
    void forgetPair(String cue,String word){erase(()->{
        Integer w=ids.get(Predictor.norm(word)),p=START.equals(cue)?Integer.valueOf(-1):ids.get(Vault.last(cue));
        if(w==null||p==null)return;
        long gone=key(p,w);pairs=pairs.filter(k->k!=gone);changed();saveSoon(0);
    });}
    /** A learned word renamed in the settings: its counts and pairs move to the new spelling. */
    void rename(String from,String to){erase(()->renameNow(from,to));}
    private void renameNow(String from,String to){
        if(!WORD.matcher(to).matches()){forgetNow(from);return;}
        Integer old=ids.get(Predictor.norm(from));if(old==null)return;
        if(Predictor.norm(from).equals(Predictor.norm(to))){
            // Only the capitals changed: the counts stay, the spelling to show follows the new one.
            if(!to.equals(Predictor.norm(to))&&!to.equals(Predictor.upper(Predictor.norm(to))))display.put(old,to);else display.remove(old);
            changed();saveSoon(0);return;
        }
        int target=id(Predictor.norm(to),true);
        for(int k=0;k<STRIDE;k++)counts[target*STRIDE+k]+=counts[old*STRIDE+k];
        recent[target]+=recent[old];recent[old]=0;
        if(!to.equals(Predictor.norm(to))&&!to.equals(Predictor.upper(Predictor.norm(to))))display.put(target,to);
        Pairs moved=new Pairs(pairs.keys.length);int from0=old;
        pairs.each((k,m,a)->{int p=first(k),w=second(k);moved.add(key(p==from0?target:p,w==from0?target:w),m,a);});
        pairs=moved;ids.remove(Predictor.norm(from));Arrays.fill(counts,old*STRIDE,old*STRIDE+STRIDE,0);names[old]=null;display.remove(old);
        changed();saveSoon(0);
    }
    /** Forgets everything, including the shadow counters, and deletes the file; also recovers an unreadable file. */
    void clear(){
        // Queued after the load and every earlier change, so nothing counted before the clear comes back.
        io.execute(()->{synchronized(this){reset();legacy=null;adopted=true;ready=true;failed=false;file.delete();}publish();});
    }

    /** Writes the snapshot if anything changed; called when a field is left, not while typing. */
    void save(){io.execute(()->{synchronized(this){if(ready)trimShadow();saveSoon(0);}});}
    /** Shadow counters older than SHADOW_DAYS go when the memory loads or saves, also when none are counted any more. */
    private void trimShadow(){
        long today=Vault.day();
        while(!shadow.isEmpty()&&shadow.firstKey()<=today-SHADOW_DAYS){shadow.pollFirstEntry();dirty=true;}
    }
    private void saveSoon(long delay){
        if(!dirty||!ready||saveQueued)return;
        saveQueued=true;io.schedule(this::write,delay,TimeUnit.MILLISECONDS);
    }
    private void changed(){
        dirty=true;
        if(size>MAX_WORDS+MAX_WORDS/8||pairs.size>MAX_PAIRS+MAX_PAIRS/8)prune();
    }
    private void write(){
        byte[] bytes;
        synchronized(this){saveQueued=false;if(!dirty||!ready)return;bytes=bytes();dirty=false;}
        FileOutputStream out=null;
        try{
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());
            byte[] encrypted=cipher.doFinal(bytes);
            out=file.startWrite();out.write(cipher.getIV());out.write(encrypted);file.finishWrite(out);
        }catch(Exception e){if(out!=null)file.failWrite(out);synchronized(this){dirty=true;}}
        finally{Arrays.fill(bytes,(byte)0);}
    }
    /** Waits until every queued write has finished and publishes the view; for tests and the replay. */
    void drain()throws Exception{io.submit(()->{}).get();io.submit(()->{}).get();io.submit(this::publish).get();}

    private int id(String key,boolean create){
        Integer id=ids.get(key);if(id!=null)return id;if(!create)return -1;
        if(size==names.length){names=Arrays.copyOf(names,size*2);counts=Arrays.copyOf(counts,size*2*STRIDE);recent=Arrays.copyOf(recent,size*2);resolved=Arrays.copyOf(resolved,size*2);}
        names[size]=key;resolved[size]=0;ids.put(key,size);return size++;
    }
    private static long key(int prev,int word){return ((long)(prev+1)<<32)|word;}
    private static int first(long key){return (int)(key>>>32)-1;}
    private static int second(long key){return (int)key;}
    private int weight(int id){int n=0;for(int k=0;k<ORIGINS;k++)n+=counts[id*STRIDE+k];return n;}

    /** Runs once a cap is passed by an eighth and keeps seven eighths of it, the most observed entries: first pairs, then words (with the pairs they are part of). */
    private void prune(){
        if(pairs.size>MAX_PAIRS){
            int[] all=new int[pairs.size];int[] n={0};pairs.each((k,m,a)->all[n[0]++]=m+a);
            int keep=MAX_PAIRS*7/8;Arrays.sort(all);int floor=all[pairs.size-keep],above=0;for(int v:all)if(v>floor)above++;
            Pairs kept=new Pairs(MAX_PAIRS*2);int[] ties={keep-above};
            // Ties at the floor go in key order, so the result does not depend on hash order.
            pairs.sorted((k,m,a)->{if(m+a>floor||m+a==floor&&ties[0]-->0)kept.add(k,m,a);});
            pairs=kept;
        }
        if(words()>MAX_WORDS){
            List<Integer> live=new ArrayList<>();for(int i=0;i<size;i++)if(names[i]!=null)live.add(i);
            live.sort(Comparator.comparingInt((Integer i)->weight(i)).thenComparing(i->names[i]));
            boolean[] gone=new boolean[size];
            // The totals keep counting pruned words: they stand for everything written, which stage 1 divides by.
            for(int i=0,drop=live.size()-MAX_WORDS*7/8;i<drop;i++){int id=live.get(i);gone[id]=true;
                ids.remove(names[id]);names[id]=null;display.remove(id);}
            pairs=pairs.filter(k->(first(k)<0||!gone[first(k)])&&!gone[second(k)]);
        }
        compact();dirty=true;
    }
    /** Renumbers the words without gaps in the order of their spelling, so the numbers keep no trace of when a word came. */
    private void compact(){
        List<Integer> live=new ArrayList<>(size);for(int i=0;i<size;i++)if(names[i]!=null)live.add(i);
        live.sort(Comparator.comparing(i->names[i]));
        int[] map=new int[size];Arrays.fill(map,-1);int n=0;
        String[] nn=new String[Math.max(256,Integer.highestOneBit(Math.max(1,size))*2)];int[] nc=new int[nn.length*STRIDE];float[] nr=new float[nn.length];int[] nl=new int[nn.length];
        HashMap<Integer,String> nd=new HashMap<>();
        for(int i:live){
            map[i]=n;nn[n]=names[i];System.arraycopy(counts,i*STRIDE,nc,n*STRIDE,STRIDE);nr[n]=recent[i];nl[n]=resolved[i];ids.put(names[i],n);
            String d=display.get(i);if(d!=null)nd.put(n,d);n++;
        }
        Pairs moved=new Pairs(Math.max(1024,pairs.size*2));
        pairs.each((k,m,a)->{int p=first(k),w=map[second(k)];if(w>=0&&(p<0||map[p]>=0))moved.add(key(p<0?-1:map[p],w),m,a);});
        names=nn;counts=nc;recent=nr;resolved=nl;size=n;display.clear();display.putAll(nd);pairs=moved;
    }

    private byte[] bytes(){
        fold();compact();
        try{
            ByteArrayOutputStream buffer=new ByteArrayOutputStream(64+size*12+pairs.size*6);DataOutputStream out=new DataOutputStream(buffer);
            // Until a word was swiped the file keeps format 3, which the versions before swipe typing read as well
            // (review of PR #267): only the count of swiped words, the last origin, is left out.
            int swiped=Origin.SWIPED.ordinal();boolean plain=totals[swiped]==0;for(int i=0;plain&&i<size;i++)plain=counts[i*STRIDE+swiped]==0;
            int origins=plain?ORIGINS_V3:ORIGINS;
            out.writeInt(MAGIC);out.writeInt(plain?3:VERSION);out.writeBoolean(adopted);
            for(int k=0;k<origins;k++)out.writeLong(totals[k]);
            out.writeDouble(recentTotal);
            out.writeInt(size);
            for(int i=0;i<size;i++){out.writeUTF(names[i]);for(int k=0;k<STRIDE;k++)if(k<origins||k>=ORIGINS)varint(out,counts[i*STRIDE+k]);out.writeByte(coarse(recent[i]));}
            out.writeInt(display.size());
            for(Map.Entry<Integer,String> e:new TreeMap<>(display).entrySet()){varint(out,e.getKey());out.writeUTF(e.getValue());}
            out.writeInt(pairs.size);
            // Sorted keys: the file shows no trace of the order in which pairs arrived.
            IOException[] failure={null};
            pairs.sorted((k,m,a)->{try{varint(out,first(k)+1);varint(out,second(k));varint(out,m);varint(out,a);}catch(IOException e){failure[0]=e;}});
            if(failure[0]!=null)throw failure[0];
            out.writeInt(shadow.size());
            for(Map.Entry<Long,int[]> e:shadow.entrySet()){out.writeLong(e.getKey());for(int v:e.getValue())varint(out,v);}
            out.flush();return buffer.toByteArray();
        }catch(IOException e){throw new IllegalStateException(e);}
    }
    private void read(byte[] plain)throws IOException{
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(plain));
        int version;
        if(in.readInt()!=MAGIC||(version=in.readInt())<1||version>VERSION)throw new IOException("memory format");
        adopted=in.readBoolean();
        // Up to version 3 there was no count of swiped words: it starts at zero, the other counts keep their place.
        int origins=version>=4?ORIGINS:ORIGINS_V3;
        for(int k=0;k<origins;k++)totals[k]=in.readLong();
        // Version 1 (stage 0) had no recent counts; they start at zero.
        if(version>=2)recentTotal=in.readDouble();
        int n=in.readInt();if(n<0||n>4*MAX_WORDS)throw new IOException("memory size");
        for(int i=0;i<n;i++){int id=id(in.readUTF(),true);for(int k=0;k<STRIDE;k++)counts[id*STRIDE+k]=k>=origins&&k<ORIGINS?0:varint(in);if(version==2)recent[id]=in.readFloat();else if(version>=3)recent[id]=fine(in.readByte());}
        for(int i=in.readInt();i>0;i--){int id=varint(in);String d=in.readUTF();if(id<size)display.put(id,d);}
        int m=in.readInt();if(m<0||m>4*MAX_PAIRS)throw new IOException("memory size");
        pairs=new Pairs(Math.max(1024,m*2));
        for(int i=0;i<m;i++){int p=varint(in)-1,w=varint(in),a=varint(in),b=varint(in);if(w>=0&&w<size&&p<size)pairs.add(key(p,w),a,b);}
        for(int i=in.readInt();i>0;i--){long day=in.readLong();int[] row=new int[SHADOW];for(int k=0;k<SHADOW;k++)row[k]=varint(in);shadow.put(day,row);}
    }
    private static void varint(DataOutputStream out,int v)throws IOException{while((v&~0x7f)!=0){out.writeByte((v&0x7f)|0x80);v>>>=7;}out.writeByte(v);}
    private static int varint(DataInputStream in)throws IOException{int v=0;for(int shift=0;shift<35;shift+=7){int b=in.readUnsignedByte();v|=(b&0x7f)<<shift;if((b&0x80)==0)return v;}throw new IOException("varint");}

    interface PairVisitor { void visit(long key,int manual,int assisted); }
    /** Open addressing from a pair key to two counts. Removal rebuilds the table (it only happens when forgetting). */
    static final class Pairs {
        long[] keys;int[] manual,assisted;int size;
        Pairs(int capacity){int c=Integer.highestOneBit(Math.max(16,capacity-1))<<1;keys=new long[c];Arrays.fill(keys,-1);manual=new int[c];assisted=new int[c];}
        int find(long key){int mask=keys.length-1;for(int i=mix(key)&mask;;i=(i+1)&mask){if(keys[i]==key)return i;if(keys[i]==-1)return -1;}}
        void add(long key,int m,int a){
            if(2*(size+1)>keys.length)grow();
            int mask=keys.length-1,i=mix(key)&mask;
            while(keys[i]!=-1&&keys[i]!=key)i=(i+1)&mask;
            if(keys[i]==-1){keys[i]=key;size++;}
            manual[i]=sat(manual[i]+m);assisted[i]=sat(assisted[i]+a);
        }
        private void grow(){Pairs bigger=new Pairs(keys.length*2);each(bigger::add);keys=bigger.keys;manual=bigger.manual;assisted=bigger.assisted;}
        void each(PairVisitor v){for(int i=0;i<keys.length;i++)if(keys[i]!=-1)v.visit(keys[i],manual[i],assisted[i]);}
        void sorted(PairVisitor v){
            long[] order=new long[size];int n=0;for(long k:keys)if(k!=-1)order[n++]=k;Arrays.sort(order);
            for(long k:order){int i=find(k);v.visit(k,manual[i],assisted[i]);}
        }
        Pairs filter(java.util.function.LongPredicate keep){Pairs out=new Pairs(keys.length);each((k,m,a)->{if(keep.test(k))out.add(k,m,a);});return out;}
        private static int mix(long key){key*=0x9E3779B97F4A7C15L;return (int)(key^(key>>>29));}
        private static int sat(long v){return (int)Math.min(Integer.MAX_VALUE,v);}
    }
}
