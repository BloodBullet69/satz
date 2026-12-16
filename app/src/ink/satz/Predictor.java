package ink.satz;

import android.content.Context;
import ai.onnxruntime.*;
import java.io.*;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Owned by the prediction worker. Only committed history changes the score vector. */
final class Predictor implements AutoCloseable {
    static final int WINDOW=12;
    private final String[] words;
    private final boolean[] capitalize;
    private FuzzyRepair fuzzy;
    private TouchDecoder touch;
    private final float[] base, prior, decay, mass;
    private float[] scores;
    private final int[] offsets, successors, surface, neuralId;
    private final long[] keys;
    private OrtEnvironment env;
    private OrtSession session;
    private String cache=null;
    private String cachedEditor="";
    private String[] extraKeys={},extraDisplay={};
    private double[] extraWeights={};
    private int[] minimumPrefix={};
    private int slow;
    /** The marker of enableNeural and what it holds (versionCode:strikes); null once the first run of this process has returned. */
    private File firstRun;private String build;
    // Personal engine, stage 1 (docs/research/persoenlichkeits-engine.md, approach A steps 1 and 2, section 10.2).
    private WordMemory.View view,cachedView;
    private Set<String> blocked=Collections.emptySet(),cachedBlocked=blocked;
    private boolean keepGeneral;
    /** general holds the scores of the cached history and text field before the personal memory was applied. */
    private boolean plainKept;
    private float[] general;
    private String[] generalKeys={},generalDisplay={};private double[] generalWeights={};private int[] generalPrefix={};
    private double priorTotal=-1;
    /** The word before the one being typed (normalized, its lexicon id or negative), or WordMemory.START at a sentence start. */
    private String cue=WordMemory.START;private int cueId=-1;
    /** The factor of step 1 per weight a, cached (one for the strip after letters, one before the first letter). */
    private final float[][] factor=new float[2][];private final double[] factorTotal=new double[2];
    private float[] nextScores;private boolean swapped;
    /** The switch "Suggestions at sentence start": off, the sentence start is no cue (the strip there is as in stage 1). */
    private boolean sentenceStarts=true;
    static String norm(String text){return java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFC).toLowerCase(Locale.ROOT);}
    /**
     * Typing language "English only" (pref languages, Lang.java): a word's weight in the lexicon prior, the training counts
     * and the neural model's shares is multiplied by its English share from assets/lang.share (app/tools/language_share.py).
     * The prior then holds exactly the English part of the German plus English wordfreq frequency the pack was built from.
     * Below ENGLISH_MIN a word counts as German only and gets weight 0, so it is never suggested or put in by a correction;
     * typed as it is, it stays a known word and is left alone. Chosen on dev (UD English-EWT and German-GSD train): 0.02 % of
     * the English tokens fall below it (weil, vom, spiel in English text), 76 % of the German ones.
     * Null with both languages: every array keeps the values of the pack, nothing else changes.
     */
    static final double ENGLISH_MIN=.002;
    private final float[] english;
    Predictor(Context context) throws IOException {this(context,false);}
    Predictor(Context context,boolean englishOnly) throws IOException {
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(context.getAssets().open("lex.pack"),131072))){
            int n=in.readInt();words=new String[n];capitalize=new boolean[n];scores=new float[n];
            neuralId=new int[n];Arrays.fill(neuralId,1);
            for(int i=0;i<n;i++){
                byte[] b=new byte[in.readUnsignedShort()];capitalize[i]=in.readBoolean();in.readFully(b);
                words[i]=new String(b,StandardCharsets.UTF_8);
            }
            // These German nouns each occur capitalized only once mid-sentence in the
            // training corpus. The pack requires two observations for its display flag.
            for(String noun:new String[]{"kontingent","kontingenz","paketstation"}){
                int id=Arrays.binarySearch(words,noun);
                if(id>=0)capitalize[id]=true;
            }
            base=readFloats(in,n);prior=readFloats(in,n);
            surface=new int[in.readInt()];
            for(int i=0;i<surface.length;i++){surface[i]=in.readInt();neuralId[surface[i]]=i+2;}
            int m=in.readInt(),count=in.readInt();keys=new long[m];decay=new float[m];offsets=new int[m+1];
            successors=new int[count];mass=new float[count];
            for(int i=0;i<m;i++){
                keys[i]=in.readLong();decay[i]=in.readFloat();int end=offsets[i]+in.readInt();offsets[i+1]=end;
                for(int j=offsets[i];j<end;j++)successors[j]=in.readInt();
                for(int j=offsets[i];j<end;j++)mass[j]=in.readFloat();
            }
        }
        english=englishOnly?englishShares(context,words.length):null;
        languages=english!=null?null:languageBytes(context,words.length);
        starts=startTable(context);
        if(english!=null){
            for(int i=0;i<english.length;i++){base[i]*=english[i];prior[i]*=english[i];}
            for(int j=0;j<successors.length;j++)mass[j]*=english[successors[j]];
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(context.getAssets().open("lang.share")))){
                in.skipBytes(4+words.length);int m=in.readInt();for(int k=0;k<m;k++)capitalize[in.readInt()]=false;
            }
        }
    }
    /** General sentence starts (assets/starts.txt, app/tools/sentence_starts.py): lexicon id and share of counted starts,
     *  German in [0], English in [1]; empty without the file. Only offered in the strip after a finished sentence. */
    private final int[][] startIds=new int[2][];private final float[][] startShares=new float[2][];private final boolean starts;
    private boolean startTable(Context context){
        List<int[]> ids=new ArrayList<>();List<float[]> shares=new ArrayList<>();
        for(int l=0;l<2;l++){startIds[l]=new int[0];startShares[l]=new float[0];}
        try(BufferedReader in=new BufferedReader(new InputStreamReader(context.getAssets().open("starts.txt"),StandardCharsets.UTF_8))){
            List<List<Integer>> id=Arrays.asList(new ArrayList<>(),new ArrayList<>());List<List<Float>> share=Arrays.asList(new ArrayList<>(),new ArrayList<>());
            for(String line;(line=in.readLine())!=null;){
                String[] f=line.split("\t");if(f.length!=3||line.startsWith("#"))continue;
                int l=f[0].equals("en")?1:0,w=Arrays.binarySearch(words,norm(f[1]));if(w<0)continue;
                id.get(l).add(w);share.get(l).add(Float.parseFloat(f[2]));
            }
            for(int l=0;l<2;l++){int n=id.get(l).size();startIds[l]=new int[n];startShares[l]=new float[n];for(int i=0;i<n;i++){startIds[l][i]=id.get(l).get(i);startShares[l][i]=share.get(l).get(i);}}
            return startIds[0].length+startIds[1].length>0;
        }catch(IOException|RuntimeException e){return false;}
    }
    /** How many words of the sentence before are read for its language (as SpaceCorrection.I_WORDS). */
    static final int START_WORDS=3;
    /** At most n general sentence starts for the strip after a finished sentence (decision of 15.12.2026), the most frequent
     *  first, German and English weighted by the language of the sentence before (previous, normalized as SatzIME.contextOf
     *  keeps it: the mean English share of its last START_WORDS known words); without a known word there the layout decides
     *  (german). With English only always English. Words as the lexicon writes them, "i" as "I". */
    List<String> generalStarts(String previous,boolean german,int n){
        if(!starts||n<=0)return Collections.emptyList();
        double en=english!=null?1:german?0:1;
        if(english==null){double text=englishShare(previous);if(text>=0)en=text;}
        Map<Integer,Double> score=new HashMap<>();
        for(int l=0;l<2;l++){double weight=l==1?en:1-en;if(weight<=0)continue;for(int i=0;i<startIds[l].length;i++)score.merge(startIds[l][i],weight*startShares[l][i],Double::sum);}
        List<Map.Entry<Integer,Double>> ranked=new ArrayList<>(score.entrySet());
        ranked.sort((a,b)->b.getValue().compareTo(a.getValue())!=0?b.getValue().compareTo(a.getValue()):Integer.compare(a.getKey(),b.getKey()));
        List<String> out=new ArrayList<>();
        for(Map.Entry<Integer,Double> e:ranked){if(out.size()==n)break;String w=words[e.getKey()];out.add(w.equals("i")||capitalize[e.getKey()]?upper(w):w);}
        return out;
    }
    /** The mean English share of the last START_WORDS known words of a text (normalized as SatzIME.contextOf keeps it), -1
     *  without a known word there or without lang.share. */
    double englishShare(String text){
        if(languages==null||text==null)return -1;
        String[] h=text.trim().split(" ");double sum=0;int k=0;
        for(int i=h.length-1;i>=0&&k<START_WORDS;i--){int id=h[i].isEmpty()?-1:Arrays.binarySearch(words,h[i]);if(id<0)continue;sum+=Math.min(1,share(languages[id]&255));k++;}
        return k>0?sum/k:-1;
    }
    /** Both languages: the English share of every word as stored in lang.share (one byte each, see share()), for the lone "i"
     *  (SpaceCorrection.englishI); null when the file does not belong to this lex.pack, then that rule never changes a word. */
    private final byte[] languages;
    private static byte[] languageBytes(Context context,int n){
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(context.getAssets().open("lang.share")))){
            if(in.readInt()!=n)return null;byte[] q=new byte[n];in.readFully(q);return q;
        }catch(IOException e){return null;}
    }
    /** A stored byte of lang.share as the English share it stands for (0 for 0). */
    static double share(int q){return q==0?0:Math.pow(2,(q-255)/16.0);}
    /** The English share of every word (0 below ENGLISH_MIN); lang.share must belong to this lex.pack. */
    private static float[] englishShares(Context context,int n)throws IOException{
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(context.getAssets().open("lang.share")))){
            if(in.readInt()!=n)throw new IOException("lang.share does not match lex.pack");
            float[] share=new float[n];
            for(int i=0;i<n;i++){int q=in.readUnsignedByte();double v=share(q);share[i]=v<ENGLISH_MIN?0:(float)v;}
            return share;
        }
    }
    boolean englishOnly(){return english!=null;}
    // Built on the loading thread before the model is handed to the IME, so both threads share one immutable index.
    SpaceCorrection spellModel(){spell=new SpaceCorrection(words,prior,capitalize,keys,offsets,successors,mass,fuzzy(),touch(),base,decay,neuralId);spell.englishOnly=english!=null;spell.english=english;spell.languages=languages;return spell;}
    /** The Space decision of the model handed out last; each run of the neural model leaves its word shares there (#59). */
    private SpaceCorrection spell;
    /** The neural model's input for a history: the ids of its last WINDOW words, unknown words hashed by their last letters. */
    static long[] sequence(String history,String[] words,int[] neuralId){
        String[] parts=norm(history).split(" ");long[] seq=new long[WINDOW];
        for(int i=Math.max(0,parts.length-WINDOW);i<parts.length;i++){
            if(parts[i].isEmpty())continue;
            int b=Arrays.binarySearch(words,parts[i]);
            int id=b<0?1:neuralId[b];
            if(id==1){int hash=0;String word=parts[i];int[] tail=word.codePoints().toArray();
                for(int j=Math.max(0,tail.length-3);j<tail.length;j++)hash=(31*hash+tail[j])&2047;
                id=16384+hash;}
            seq[i+WINDOW-parts.length]=id;
        }
        return seq;
    }
    /** Without a marker: for the replays and checks, which run the model in their own process. */
    void enableNeural(Context ctx){enableNeural(ctx,null);}
    /** Unfinished brackets of one build after which the model stays off: a crash that repeats, not one ended process. */
    static final int STRIKES=2;
    /**
     * A native fault in the runtime ends the process, no catch stops it (0.8.6 with ONNX Runtime 1.23.2 on SME1-only cores:
     * the keyboard vanished at the first letter). With a build (the app's versionCode), creating the session and the first
     * run of each process are each bracketed by a marker file "build:strikes". Found at the next start, one of them never
     * returned. After STRIKES such starts in a row this build keeps the lexical prediction, an update tries again; a bracket
     * that returns removes the file, so a process ended once for another reason (memory, force stop) costs nothing lasting.
     * Between the two brackets the file is absent, so an ordinary end of the process changes nothing either.
     */
    void enableNeural(Context ctx,String build){
        File marker=build==null?null:marker(ctx);
        int strikes=marker==null?0:strikes(marker,build);
        if(strikes>=STRIKES)return;
        this.build=build==null?null:build+":"+(strikes+1);
        try(InputStream f=ctx.getAssets().open("context.onnx");ByteArrayOutputStream data=new ByteArrayOutputStream();
            OrtSession.SessionOptions options=new OrtSession.SessionOptions()){
            byte[] buf=new byte[32768];int n;while((n=f.read(buf))!=-1)data.write(buf,0,n);
            // One intra-op thread: the model runs on the prediction worker itself. A pool of two was no faster and its second
            // thread kept spinning on a core after every run, competing with the rest of context() (app/everyday/ort_bench.py).
            env=OrtEnvironment.getEnvironment();options.setIntraOpNumThreads(1);options.setInterOpNumThreads(1);
            // Plain MLAS kernels on every CPU: KleidiAI chose SME2 code on cores that have SME only (SIGILL on the
            // Snapdragon 8 Elite Gen 5), and the model is small enough that its speed-up does not matter here.
            options.addConfigEntry("mlas.disable_kleidiai","1");
            if(marker!=null)mark(marker);
            session=env.createSession(data.toByteArray(),options);cache=null;firstRun=marker;
        }catch(Exception|LinkageError unavailable){session=null;firstRun=null;}
        finally{if(marker!=null)marker.delete();}
    }
    private static File marker(Context ctx){return new File(ctx.getNoBackupFilesDir(),"context-run.v1");}
    /** Unfinished brackets of this build the marker counts: 0 without a file or with another build's, STRIKES if damaged. */
    private static int strikes(File marker,String build){
        if(!marker.exists())return 0;
        String left="";
        try(InputStream in=new FileInputStream(marker)){byte[] b=new byte[32];int n=in.read(b);left=n>0?new String(b,0,n,StandardCharsets.US_ASCII):"";}
        catch(IOException unreadable){}
        int colon=left.indexOf(':');
        if(colon<=0||!left.substring(0,colon).equals(build))return 0;
        try{return Integer.parseInt(left.substring(colon+1).trim());}catch(NumberFormatException damaged){return STRIKES;}
    }
    /** The installed build as enableNeural gets it from SatzIME; null if the package manager does not answer. */
    static String build(Context ctx){
        try{return String.valueOf(ctx.getPackageManager().getPackageInfo(ctx.getPackageName(),0).getLongVersionCode());}
        catch(Exception unknown){return null;}
    }
    /** The safety net keeps the model off for the installed build. Only reads the marker; the app shows it, the IME acts on it. */
    static boolean pausedBySafetyNet(Context ctx){String build=build(ctx);return build!=null&&strikes(marker(ctx),build)>=STRIKES;}
    /**
     * The one-time notice in the app (maintainer, 04.12.2026): due while the model is paused for this build and the notice was not
     * yet dismissed for it. An update that pauses again shows it again; the preference holds only a versionCode.
     */
    static boolean pauseNoticeDue(Context ctx){
        if(!pausedBySafetyNet(ctx))return false;
        return !build(ctx).equals(ctx.getSharedPreferences("preferences",Context.MODE_PRIVATE).getString("contextPauseNoticeSeen",""));
    }
    static void pauseNoticeSeen(Context ctx){
        String build=build(ctx);
        if(build!=null)ctx.getSharedPreferences("preferences",Context.MODE_PRIVATE).edit().putString("contextPauseNoticeSeen",build).apply();
    }
    /** Best effort: without a writable file the model still runs, only without the safety net. */
    private void mark(File marker){
        try(FileOutputStream out=new FileOutputStream(marker)){out.write(build.getBytes(StandardCharsets.US_ASCII));out.getFD().sync();}
        catch(IOException unwritable){}
    }
    private static float[] readFloats(DataInputStream in,int n)throws IOException{
        float[] result=new float[n];for(int i=0;i<n;i++)result[i]=in.readFloat();return result;
    }
    private void add(int k,float weight){
        if(k>=0)for(int i=offsets[k];i<offsets[k+1];i++)scores[successors[i]]+=weight*mass[i];
    }
    void clear(){cache=null;cachedEditor="";plainKept=false;extraKeys=new String[0];extraDisplay=new String[0];extraWeights=new double[0];minimumPrefix=new int[0];
        generalKeys=extraKeys;generalDisplay=extraDisplay;generalWeights=extraWeights;generalPrefix=minimumPrefix;}
    /** A lexicon word's id, or a negative number; safe on any thread (the word list never changes). */
    int lexiconId(String key){return Arrays.binarySearch(words,key);}
    /** What the personal memory has counted (null: nothing), and the writer's known typos that never show as own words.
     *  keepGeneral also keeps the scores without it, for the shadow counters (suggestGeneral). */
    void personal(WordMemory.View view,Set<String> blocked,boolean keepGeneral){
        this.view=view;this.blocked=blocked==null?Collections.emptySet():blocked;
        if(keepGeneral&&!this.keepGeneral)cache=null;
        this.keepGeneral=keepGeneral;
    }
    boolean neural(){return session!=null;}
    void sentenceStarts(boolean on){if(on!=sentenceStarts){sentenceStarts=on;cache=null;}}
    /** Stage 2: the memory has seen sentences begin, so the strip may suggest a first word before a letter is typed. */
    boolean knowsSentenceStarts(){WordMemory.View v=view;return v!=null&&v.startRow>=0;}
    void context(String history){
        context(history,"");
    }
    void context(String history,String editor){
        if(history.equals(cache)&&editor.equals(cachedEditor)){
            if(view==cachedView&&blocked==cachedBlocked)return;
            // Only the memory changed (a new view after a counted word): the general part stays, no new run of the model.
            if(plainKept){
                cachedView=view;cachedBlocked=blocked;total=-1;System.arraycopy(general,0,scores,0,scores.length);
                extraKeys=generalKeys;extraDisplay=generalDisplay;extraWeights=generalWeights;minimumPrefix=generalPrefix;
                applyPersonal();return;
            }
        }
        cache=history;cachedEditor=editor;cachedView=view;cachedBlocked=blocked;total=-1;plainKept=false;
        String[] parts=norm(history).split(" ");long[] seq=sequence(history,words,neuralId);int older=-1,a=-1,b=-1;cue=WordMemory.START;cueId=-1;
        for(int i=Math.max(0,parts.length-WINDOW);i<parts.length;i++){
            if(parts[i].isEmpty())continue;
            older=a;a=b;b=Arrays.binarySearch(words,parts[i]);cue=parts[i];cueId=b;
        }
        int bi=b<0?-1:Arrays.binarySearch(keys,(long)b);
        int tri=a<0||b<0?-1:Arrays.binarySearch(keys,((long)(a+1)<<32)|b);
        int quad=older<0||a<0||b<0?-1:Arrays.binarySearch(keys,(1L<<60)|((long)older<<40)|((long)a<<20)|b);
        float d1=bi<0?1:decay[bi],d2=tri<0?1:decay[tri],d3=quad<0?1:decay[quad];
        for(int i=0;i<scores.length;i++)scores[i]=.82f*d1*d2*d3*base[i]+.18f*prior[i];
        add(bi,.82f*d2*d3);add(tri,.82f*d3);add(quad,.82f);
        addEditorWords(editor,history);
        neural(seq);
        if(keepGeneral||view!=null){
            if(general==null)general=new float[scores.length];plainKept=true;
            System.arraycopy(scores,0,general,0,scores.length);
            generalKeys=extraKeys;generalDisplay=extraDisplay;generalWeights=extraWeights;generalPrefix=minimumPrefix;
        }
        applyPersonal();
    }
    private void neural(long[] seq){
        if(session==null)return;
        long start=System.nanoTime();
        if(firstRun!=null)mark(firstRun);
        try(OnnxTensor input=OnnxTensor.createTensor(env,LongBuffer.wrap(seq),new long[]{1,WINDOW});
            OrtSession.Result r=session.run(Collections.singletonMap("history",input))){
            float[] logits=((float[][])r.get(0).getValue())[0];float max=-Float.MAX_VALUE;double sum=0;
            for(int i=2;i<logits.length;i++)max=Math.max(max,logits[i]);
            for(int i=2;i<logits.length;i++){logits[i]=(float)Math.exp(logits[i]-max);sum+=logits[i];}
            float[] share=new float[surface.length];
            for(int i=0;i<surface.length;i++){float w=english==null?1:english[surface[i]];scores[surface[i]]+=(float)(1.2*w*logits[i+2]/sum);share[i]=(float)(w*logits[i+2]/sum);}
            if(spell!=null)spell.neural(seq,share);
            slow=System.nanoTime()-start>60000000L?slow+1:0;
            if(slow>=3)close();
        }catch(OrtException failure){close();}
        finally{if(firstRun!=null){firstRun.delete();firstRun=null;}}
    }
    /** Weight a of the frequency factor and the head start in words of the writer's own words outside the lexicon,
     *  chosen on the tune half of dev9p in app/everyday/personal_bench.py (section 7.2 of the research document). */
    static final double PERSONAL_A=.3,OWN_WARM=1500;
    /** Share of the short horizon (step 4) once warm, and its warm-up in recent words; chosen on tune like the above. */
    static final double RECENT_SHARE=.05,RECENT_WARM=50;
    /** Step 3, word pairs (stage 2): trust mu in the general model after a cue and the discount D of every pair, chosen
     *  on tune (section 7.2, grids ngram and recall). */
    static final double PAIR_MU=30,PAIR_D=.9;
    /** Approach A, steps 1 to 4 (step 3, the word pairs, since stage 2). A lexicon word typed c times where the lexicon prior expects e = C*U gets the factor
     *  (c+a)/(e+a): words the writer uses rise, common words the writer never uses fall, rare unused ones stay. Own words
     *  outside the lexicon take the share c/(C+OWN_WARM) of all scores. Instead of rescaling every score to the old sum,
     *  the extras of the text field and the own words are divided by the same factor; the ranking is the same.
     *  Step 4, the short horizon: words that came lately, also once and outside the lexicon, share RECENT_SHARE of all
     *  scores in proportion to their fading counts. */
    private void applyPersonal(){applyPersonal(PERSONAL_A);}
    private void applyPersonal(double weight){
        WordMemory.View v=view;
        if(v==null||v.total<=0)return;
        if(priorTotal<0){double sum=0;for(float p:prior)sum+=p;priorTotal=Math.max(sum,1e-12);}
        // The factor of the words never written depends only on the number of words written. It is computed again once
        // that number has grown by a hundredth, not for every view: a pass of divisions over the lexicon costs more than
        // the rest of the step, and a hundredth more words moves no factor by more than a hundredth.
        int which=weight==PERSONAL_A?0:1;float[] f=factor[which];
        if(f==null||v.total>factorTotal[which]*1.01||v.total<factorTotal[which]){
            if(f==null)f=factor[which]=new float[scores.length];
            double expect=v.total/priorTotal;
            for(int i=0;i<f.length;i++)f[i]=(float)(weight/(expect*prior[i]+weight));
            factorTotal[which]=v.total;
        }
        double before=0,after=0;
        for(int i=0;i<scores.length;i++){before+=scores[i];scores[i]*=f[i];after+=scores[i];}
        for(int j=0;j<v.lex.length;j++){
            int i=v.lex[j];float s=scores[i];
            scores[i]=(float)(s*(v.count[j]+weight)/weight);after+=scores[i]-s;
        }
        double share=0,recent=v.recentTotal>0?RECENT_SHARE*v.recentTotal/(v.recentTotal+RECENT_WARM):0;
        // Step 3: after the cue, word w followed c(v,w) times out of c(v); it gets max(c(v,w)-D,0)/(c(v)+mu) and the rest
        // keeps the share back = (mu+D*kinds)/(c(v)+mu), as interpolated Kneser-Ney smoothing does.
        int row=!sentenceStarts&&WordMemory.START.equals(cue)?-1:v.row(cueId,cue);double back=1,rowMass=0;
        if(row>=0){double c=v.rowTotal[row];back=(PAIR_MU+PAIR_D*v.rowKinds[row])/(c+PAIR_MU);rowMass=c+PAIR_MU;}
        double[] own=new double[v.own.length];
        for(int j=0;j<v.own.length;j++)if(!blocked.contains(v.own[j])){
            own[j]=v.ownCount[j]/(v.total+OWN_WARM);share+=own[j];
            own[j]=own[j]*back*(1-recent)+(recent>0?recent*v.ownRecent[j]/v.recentTotal:0);
        }
        double keep=before/Math.max(after,1e-12)*Math.max(1-share,1e-6)*back*(1-recent);
        if(recent>0)for(int j=0;j<v.lex.length;j++)if(v.lexRecent[j]>0)scores[v.lex[j]]+=(float)(before*recent*v.lexRecent[j]/v.recentTotal/keep);
        if(row>=0)for(int k=v.rowStart[row];k<v.rowStart[row+1];k++){
            double p=Math.max(v.rowCount[k]-PAIR_D,0)/rowMass*(1-recent);if(p<=0)continue;
            int t=v.rowTarget[k];
            if(t>=0)scores[t]+=(float)(before*p/keep);
            else if(!blocked.contains(v.own[-t-1]))own[-t-1]+=p;
        }
        // Merge the own words into the sorted extras of the text field; a word in both takes the larger weight and no minimum prefix.
        int e=extraKeys.length,o=v.own.length,n=0;
        String[] keys=new String[e+o],display=new String[e+o];double[] weights=new double[e+o];int[] prefix=new int[e+o];
        for(int a=0,b=0;;){
            while(b<o&&own[b]==0)b++;
            if(a>=e&&b>=o)break;
            int c=b>=o?-1:a>=e?1:extraKeys[a].compareTo(v.own[b]);
            if(c<0){keys[n]=extraKeys[a];display[n]=extraDisplay[a];weights[n]=extraWeights[a]/keep;prefix[n++]=minimumPrefix[a++];}
            else if(c>0){keys[n]=v.own[b];display[n]=v.ownDisplay[b];weights[n]=before*own[b]/keep;prefix[n++]=v.ownPrefix[b];b++;}
            else{keys[n]=extraKeys[a];display[n]=extraDisplay[a];weights[n]=Math.max(extraWeights[a],before*own[b])/keep;prefix[n++]=Math.min(minimumPrefix[a],v.ownPrefix[b]);a++;b++;}
        }
        extraKeys=Arrays.copyOf(keys,n);extraDisplay=Arrays.copyOf(display,n);extraWeights=Arrays.copyOf(weights,n);minimumPrefix=Arrays.copyOf(prefix,n);
    }
    /** Runs a strip request on the scores without the personal memory (kept by personal(..., true)); for the shadow counters. */
    <T> T withGeneral(java.util.function.Supplier<T> request){
        if(!keepGeneral||general==null||view==null)return request.get();
        float[] s=scores;String[] k=extraKeys,d=extraDisplay;double[] w=extraWeights;int[] m=minimumPrefix;double t=total;
        scores=general;extraKeys=generalKeys;extraDisplay=generalDisplay;extraWeights=generalWeights;minimumPrefix=generalPrefix;total=-1;swapped=true;
        try{return request.get();}
        finally{scores=s;extraKeys=k;extraDisplay=d;extraWeights=w;minimumPrefix=m;total=t;swapped=false;}
    }
    /** Weight a of step 1 for the strip before the first letter (stage 2): there the context decides, and the
     *  writer's frequent words should not push out the words that fit it. Chosen on tune (section 10.3). */
    static final double NEXT_A=10;
    /** Runs a strip request before the first letter on the memory with the weight NEXT_A, from the kept general scores. */
    private <T> T beforeFirstLetter(java.util.function.Supplier<T> request){
        float[] s=scores;String[] k=extraKeys,d=extraDisplay;double[] w=extraWeights;int[] m=minimumPrefix;double t=total;
        if(nextScores==null)nextScores=new float[s.length];
        System.arraycopy(general,0,nextScores,0,s.length);scores=nextScores;
        extraKeys=generalKeys;extraDisplay=generalDisplay;extraWeights=generalWeights;minimumPrefix=generalPrefix;total=-1;swapped=true;
        try{applyPersonal(NEXT_A);if(sentenceStarts&&WordMemory.START.equals(cue))onlyLearnedStarts();return request.get();}
        finally{scores=s;extraKeys=k;extraDisplay=d;extraWeights=w;minimumPrefix=m;total=t;swapped=false;}
    }
    /** How often (weighted as in WordMemory) a word must have begun a sentence to be offered there; chosen on tune from 1 and 2 (same saved letters there; the stricter one, nearer to "only learned", section 10.3). */
    static final float START_MIN=2;
    /** At a sentence start the strip offers only learned sentence starts (decision of 02.12.2026): every word
     *  that did not begin a sentence at least START_MIN times loses its score, also the words of the text field. */
    private void onlyLearnedStarts(){
        WordMemory.View v=view;int row=v==null?-1:v.startRow;
        int from=row<0?0:v.rowStart[row],to=row<0?0:v.rowStart[row+1];
        int[] ids=new int[to-from];float[] keep=new float[to-from];int n=0;Set<String> own=new HashSet<>();
        for(int k=from;k<to;k++){if(v.rowCount[k]<START_MIN)continue;int t=v.rowTarget[k];if(t>=0){ids[n]=t;keep[n++]=scores[t];}else own.add(v.own[-t-1]);}
        Arrays.fill(scores,0);for(int i=0;i<n;i++)scores[ids[i]]=keep[i];
        int m=0;for(String k:extraKeys)if(own.contains(k))m++;
        String[] k2=new String[m],d2=new String[m];double[] w2=new double[m];int[] p2=new int[m];m=0;
        for(int i=0;i<extraKeys.length;i++)if(own.contains(extraKeys[i])){k2[m]=extraKeys[i];d2[m]=extraDisplay[i];w2[m]=extraWeights[i];p2[m]=0;m++;}
        extraKeys=k2;extraDisplay=d2;extraWeights=w2;minimumPrefix=p2;
    }
    /** Multi-word phrases (roadmap M1, docs/research/mehrwort-wendungen.md): a word is carried on to the next one only
     *  where that follows it with at least this share, and a phrase has at most PHRASE_WORDS words. Chosen on the tune
     *  half of dev9p (app/everyday/personal_bench.py --java --phrase-min/--phrase-mu/--phrase-words). Only ever offered in the strip, never inserted. */
    static double PHRASE_MIN=.45,PHRASE_MU=3;static int PHRASE_WORDS=2;static boolean PHRASE_NEURAL=true; // not final only so that the desktop harness can try other values
    private boolean phrases=true;private double baseTotal=-1;
    private static final java.util.regex.Pattern LETTERS=java.util.regex.Pattern.compile("[\\p{L}\\p{M}]+(?:['’][\\p{L}\\p{M}]+)*");
    /** The switch "Suggest phrases" (pref phrases, off by default). */
    void phrases(boolean on){phrases=on;}
    /** The strip's first word carried on by the words that follow it almost always, after the history of the last
     *  context(): "Vielen" → "Vielen Dank". Null for none. The share of a next word mixes the n-gram counts of lex.pack
     *  after the cue and the word with one more run of the neural model on the history and the word (cached per text; it
     *  runs when the strip's first word changes and that word is sure enough for a phrase at all), as context() mixes them; the writer's own word pairs come in as in
     *  applyPersonal (step 3), but with the smaller trust PHRASE_MU in the general model: a pair the writer has used
     *  a dozen times with nothing else after the word is enough. Only words of letters, never a known typo. */
    String phrase(List<String> strip,String prefix){
        if(!phrases||strip.isEmpty()||PHRASE_WORDS<2)return null;
        String first=strip.get(0),key=norm(first);
        if(key.indexOf(' ')>=0||!key.startsWith(norm(prefix))||key.length()>24)return null;
        // The phrase must be likely as a whole: the first word's share among the words that begin with the letters typed
        // (the strip's own scores) times the share of every next word.
        int id=Arrays.binarySearch(words,key);double whole=firstShare(id,key,norm(prefix));
        if(PHRASE_MIN/Math.max(whole,1e-12)>1)return null; // the first word alone is too unsure: no run of the model (review #158)
        StringBuilder out=new StringBuilder(first);
        String before=cue;int a=cueId,b=Arrays.binarySearch(words,key);String word=key;String text=(cache==null?"":cache)+" "+key;
        for(int n=1;n<PHRASE_WORDS;n++){
            int next=next(WordMemory.START.equals(before)?-1:a,b,word,text,PHRASE_MIN/Math.max(whole,1e-12));if(next==Integer.MIN_VALUE)break;whole*=nextShare;
            String w=next>=0?words[next]:view.own[-next-1],shown=next>=0?(capitalize[next]?upper(w):w):view.ownDisplay[-next-1];
            out.append(' ').append(shown);before=word;a=b;b=next>=0?next:-1;word=w;text=text+" "+w;
        }
        return out.indexOf(" ")<0?null:out.toString();
    }
    private String neuralText;private float[] neuralShare;
    /** The neural model's share of every surface word after text (cached for the last text); null without the model. */
    private float[] neuralNext(String text){
        if(session==null)return null;if(text.equals(neuralText))return neuralShare;
        try(OnnxTensor input=OnnxTensor.createTensor(env,LongBuffer.wrap(sequence(text,words,neuralId)),new long[]{1,WINDOW});
            OrtSession.Result r=session.run(Collections.singletonMap("history",input))){
            float[] logits=((float[][])r.get(0).getValue())[0];float max=-Float.MAX_VALUE;double sum=0;
            for(int i=2;i<logits.length;i++)max=Math.max(max,logits[i]);
            for(int i=2;i<logits.length;i++){logits[i]=(float)Math.exp(logits[i]-max);sum+=logits[i];}
            float[] share=new float[surface.length];for(int i=0;i<surface.length;i++)share[i]=(float)((english==null?1:english[surface[i]])*logits[i+2]/sum);
            neuralText=text;neuralShare=share;return share;
        }catch(OrtException failure){return null;}
    }
    private double nextShare;
    /** The word that follows (a, b) with a share of at least need (left in nextShare): a lexicon id, an own word as -index-1, or MIN_VALUE. */
    private int next(int a,int b,String bWord,String text,double need){
        if(baseTotal<0){double s=0;for(float x:base)s+=x;baseTotal=Math.max(s,1e-12);}
        if(priorTotal<0){double s=0;for(float p:prior)s+=p;priorTotal=Math.max(s,1e-12);}
        int bi=b<0?-1:Arrays.binarySearch(keys,(long)b),tri=a<0||b<0?-1:Arrays.binarySearch(keys,((long)(a+1)<<32)|b);
        if(bi<0)bi=-1;if(tri<0)tri=-1;
        double d1=bi<0?1:decay[bi],d2=tri<0?1:decay[tri];
        double total=.82*d1*d2*baseTotal+.18*priorTotal;
        HashMap<Integer,Double> share=new HashMap<>();
        for(int k:new int[]{bi,tri})if(k>=0){double w=k==bi?.82*d2:.82;
            for(int i=offsets[k];i<offsets[k+1];i++){share.merge(successors[i],w*mass[i],Double::sum);total+=w*mass[i];}}
        for(Map.Entry<Integer,Double> e:share.entrySet()){int s=e.getKey();e.setValue((e.getValue()+.82*d1*d2*base[s]+.18*prior[s])/total);}
        // With the neural model the share is that of the strip's scores: n-grams plus 1.2 times the model, over 2.2.
        float[] nn=PHRASE_NEURAL?neuralNext(text):null;
        if(nn!=null){
            for(Map.Entry<Integer,Double> e:share.entrySet())e.setValue(e.getValue()/2.2);
            for(int i=0;i<nn.length;i++)if(nn[i]>.05f)share.merge(surface[i],1.2*nn[i]/2.2+(share.containsKey(surface[i])?0:(.82*d1*d2*base[surface[i]]+.18*prior[surface[i]])/total/2.2),Double::sum);
        }
        WordMemory.View v=view;int row=v==null?-1:v.row(b,bWord);
        HashMap<Integer,Double> own=new HashMap<>();
        if(row>=0){
            double c=v.rowTotal[row],back=(PHRASE_MU+PAIR_D*v.rowKinds[row])/(c+PHRASE_MU);
            for(Map.Entry<Integer,Double> e:share.entrySet())e.setValue(e.getValue()*back);
            for(int k=v.rowStart[row];k<v.rowStart[row+1];k++){
                double p=Math.max(v.rowCount[k]-PAIR_D,0)/(c+PHRASE_MU);if(p<=0)continue;int t=v.rowTarget[k];
                if(t>=0)share.merge(t,p,Double::sum);else if(!blocked.contains(v.own[-t-1]))own.merge(t,p,Double::sum);
            }
        }
        int best=Integer.MIN_VALUE;double top=need;if(top>1)return best;
        for(Map<Integer,Double> m:Arrays.asList(share,own))for(Map.Entry<Integer,Double> e:m.entrySet()){
            int t=e.getKey();if(e.getValue()<top)continue;
            String w=t>=0?words[t]:v.own[-t-1];if(!LETTERS.matcher(w).matches()||blocked.contains(w))continue;
            best=t;top=e.getValue();
        }
        nextShare=top;return best;
    }
    /** The share of word id (or of the text field's or own word key) among all words that begin with p, in the scores of the strip. */
    private double firstShare(int id,String key,String p){
        double all=0,word=0;
        int i=Arrays.binarySearch(words,p);if(i<0)i=-i-1;
        for(;i<words.length&&words[i].startsWith(p);i++)all+=scores[i];
        if(id>=0)word=scores[id];
        i=Arrays.binarySearch(extraKeys,p);if(i<0)i=-i-1;
        for(;i<extraKeys.length&&extraKeys[i].startsWith(p);i++){if(p.length()<minimumPrefix[i])continue;all+=extraWeights[i];if(id<0&&extraKeys[i].equals(key))word=extraWeights[i];}
        return all<=0?0:word/all;
    }
    /** A word with the typographic apostrophe folded to the straight one: the lexicon holds both spellings of many words
     *  (geht's and geht’s), and the strip shows only one of them (#170). */
    static String fold(String w){return w.indexOf('\u2019')<0?w:w.replace('\u2019','\'');}
    private String foldKey(int id){return fold(id<words.length?words[id]:extraKeys[id-words.length]);}
    /** The three best ids. Spellings that differ only in the apostrophe count as one word, the higher weight keeps the slot. */
    private final class Best{
        int[] ids={-1,-1,-1};double[] weights=new double[3];
        void put(int id,double w){
            if(w<=weights[2])return;
            String key=null;
            for(int j=0;j<3;j++){
                if(ids[j]==id||ids[j]>=0&&(key==null?key=foldKey(id):key).equals(foldKey(ids[j]))){if(w<=weights[j])return;for(int k=j;k<2;k++){ids[k]=ids[k+1];weights[k]=weights[k+1];}ids[2]=-1;weights[2]=0;break;}
            }
            for(int j=0;j<3;j++)if(w>weights[j]){
                for(int k=2;k>j;k--){ids[k]=ids[k-1];weights[k]=weights[k-1];}
                ids[j]=id;weights[j]=w;break;
            }
        }
    }
    private void addEditorWords(String editor,String history){
        Map<String,EditorMemory.Entry> entries=EditorMemory.read(editor,history);
        ArrayList<String> novel=new ArrayList<>();
        for(Map.Entry<String,EditorMemory.Entry> e:entries.entrySet()){
            int i=Arrays.binarySearch(words,e.getKey());
            if(i<0)novel.add(e.getKey());else scores[i]=(float)(scores[i]+e.getValue().weight);
        }
        extraKeys=novel.toArray(new String[0]);extraDisplay=new String[novel.size()];
        extraWeights=new double[novel.size()];minimumPrefix=new int[novel.size()];
        for(int i=0;i<novel.size();i++){
            EditorMemory.Entry e=entries.get(novel.get(i));extraDisplay[i]=e.display;
            extraWeights[i]=e.weight;minimumPrefix[i]=e.matchedPair||e.matching>=2?0:e.observations>=2?2:3;
        }
    }
    private void collect(String p,double weight,Best best){
        int i=Arrays.binarySearch(words,p);if(i<0)i=-i-1;
        while(i<words.length && words[i].startsWith(p)){best.put(i,weight*scores[i]);i++;}
        i=Arrays.binarySearch(extraKeys,p);if(i<0)i=-i-1;
        while(i<extraKeys.length&&extraKeys[i].startsWith(p)){
            if(p.length()>=minimumPrefix[i])best.put(words.length+i,weight*extraWeights[i]);
            i++;
        }
    }
    List<String> suggest(String prefix,boolean german){
        return suggest(prefix,german,false);
    }
    List<String> suggest(String prefix,boolean german,boolean umlautKeys){
        return suggest(prefix,german,umlautKeys,true);
    }
    List<String> suggest(String prefix,boolean german,boolean umlautKeys,boolean repairEmptySlots){
        if(prefix.isEmpty()&&!swapped&&plainKept&&view!=null&&NEXT_A!=PERSONAL_A)return beforeFirstLetter(()->suggest(prefix,german,umlautKeys,repairEmptySlots));
        String p=norm(prefix);Best best=new Best();collect(p,1,best);
        if(p.length()>=3 && p.length()<=28){
            String[] rows=german?new String[]{umlautKeys?"qwertzuiopü":"qwertzuiop",umlautKeys?"asdfghjklöä":"asdfghjkl","yxcvbnm"}:new String[]{"qwertyuiop","asdfghjkl","zxcvbnm"};
            for(int i=0;i<p.length();i++){
                String left=p.substring(0,i),right=p.substring(i+1);
                for(int r=0;r<rows.length;r++){String row=rows[r];int j=row.indexOf(p.charAt(i));if(j<0)continue;
                    for(int k=Math.max(0,j-1);k<=Math.min(row.length()-1,j+1);k++)if(k!=j)
                        collect(left+row.charAt(k)+right,.065,best);
                    for(int nr=Math.max(0,r-1);nr<=Math.min(rows.length-1,r+1);nr++)if(nr!=r)
                        for(int k=Math.max(0,j-1);k<=Math.min(rows[nr].length()-1,j+1);k++)collect(left+rows[nr].charAt(k)+right,.055,best);
                }
                if(p.length()>=4){
                    collect(left+right,i>0&&p.charAt(i)==p.charAt(i-1)?.045:.015,best);
                    if(i>=1)for(char c:INSERT)collect(left+c+p.substring(i),.014,best);
                }
                if(english==null)for(int j=0;j<FROM.length;j++)if(p.startsWith(FROM[j],i))collect(left+TO[j]+p.substring(i+FROM[j].length()),.42,best);
                if(i+1<p.length() && p.charAt(i)!=p.charAt(i+1))collect(p.substring(0,i)+p.charAt(i+1)+p.charAt(i)+p.substring(i+2),.075,best);
            }
        }
        List<String> out=new ArrayList<>();
        for(int id:best.ids)if(id>=0){String w=id<words.length?words[id]:extraDisplay[id-words.length];
            if((id<words.length&&capitalize[id])||(!prefix.isEmpty()&&Character.isUpperCase(prefix.codePointAt(0))))w=upper(w);
            out.add(w);}
        if(repairEmptySlots&&out.size()<3){
            for(String candidate:wholeWordRepairs(prefix,german)){
                if(!containsFolded(out,candidate))out.add(candidate);
                if(out.size()==3)break;
            }
        }
        return out;
    }
    private static boolean containsFolded(List<String> words,String w){String k=fold(norm(w));for(String o:words)if(fold(norm(o)).equals(k))return true;return false;}
    List<String> wholeWordRepairs(String prefix){return wholeWordRepairs(prefix,true);}
    List<String> wholeWordRepairs(String prefix,boolean german){
        String p=norm(prefix);
        if(p.length()<5||p.length()>24||Arrays.binarySearch(words,p)>=0)return Collections.emptyList();
        String anchor=p.substring(0,2);
        int i=Arrays.binarySearch(words,anchor);
        if(i<0)i=-i-1;
        Best repairs=new Best();
        for(;i<words.length&&words[i].startsWith(anchor);i++){
            String word=words[i];
            if(Math.abs(word.length()-p.length())>2)continue;
            int edits=editingCost(p,2,word,2,2);
            if(edits<=2)repairs.put(i,scores[i]*(edits==1?1:.1));
        }
        List<String> out=new ArrayList<>(3);
        boolean uppercase=Character.isUpperCase(prefix.codePointAt(0));
        for(int id:repairs.ids){
            if(id<0)break;
            out.add(capitalize[id]||uppercase?upper(words[id]):words[id]);
        }
        if(out.size()<3){
            for(int id:fuzzy().suggest(p,german)){
                String display=capitalize[id]||uppercase?upper(words[id]):words[id];
                if(!containsFolded(out,display))out.add(display);
                if(out.size()==3)break;
            }
        }
        return out;
    }
    /** Lexicon words one edit away from a word the cursor went back into (same first letter), most likely in the current
     *  context first, at most n; for the free places of the strip, never written by themselves. */
    /** Lowest prior of a neighbour: "otter" (1.8e-6) stays; the stumps "othe", "eac", "strass" and the errors "becuase", "ther",
     *  "theyr" (6e-8 to 8.3e-7) go. Chosen by looking at these words, not on a test set. */
    static final float NEIGHBOUR_MIN=1e-6f;
    List<String> neighbours(String word,int n){
        String p=norm(word);List<String> out=new ArrayList<>(n);
        if(p.length()<3||p.length()>24||n<1)return out;
        String anchor=p.substring(0,1);int[] ids=new int[n];double[] best=new double[n];Arrays.fill(ids,-1);
        // A known word keeps its language: "Otter" is no alternative for the English "other".
        int own=languages==null?-1:Arrays.binarySearch(words,p);double ownShare=own<0?-1:share(languages[own]&255);
        int i=Arrays.binarySearch(words,anchor);if(i<0)i=-i-1;
        for(;i<words.length&&words[i].startsWith(anchor);i++){
            String w=words[i];if(Math.abs(w.length()-p.length())>1||w.equals(p)||fold(w).equals(fold(p))||editingCost(p,1,w,1,1)>1)continue;
            if(ownShare>=0&&Math.abs(share(languages[i]&255)-ownShare)>.5)continue;
            // The lexicon also holds stumps and typing errors ("othe", "eac", "becuase"), all rare: a rare word is left out.
            if(prior[i]<NEIGHBOUR_MIN)continue;
            double s=scores[i];if(s<=best[n-1])continue;
            int j=n-1;while(j>0&&s>best[j-1]){best[j]=best[j-1];ids[j]=ids[j-1];j--;}best[j]=s;ids[j]=i;
        }
        boolean uppercase=Character.isUpperCase(word.codePointAt(0));
        for(int id:ids)if(id>=0)out.add(capitalize[id]||uppercase?upper(words[id]):words[id]);
        return out;
    }
    /** Shortest shared beginning of a related word. Chosen by looking at the words of the maintainer's finding of 16.12.2026
     *  (Straftatbestand, offensichtlich, außerhalb) and the review of #554, not on a test set. */
    static final int RELATIVE_MIN=4;
    /** A word the lexicon knows well enough to stand on its own: the floor of the neighbours. */
    boolean known(String word){int id=Arrays.binarySearch(words,norm(word));return id>=0&&prior[id]>=NEIGHBOUR_MIN;}
    /** Lexicon words that begin like a word the cursor went back into, the longest shared beginning first and the most likely
     *  in the current context first within one ("Straftatbestand": "Straftaten", "Straftäter"), down to four letters, at most n.
     *  A long word has few forms and no word one letter away: these fill the free places of the strip, never written by themselves.
     *  A word the lexicon does not know takes the language of the text before it (context), only where that is clear; otherwise
     *  none ("Startmasse" got "Started", an English "theonereasonwhy" got "Theorie", #555): an empty place is better. Forms that
     *  differ only in the apostrophe count once (#170). */
    static final double RELATIVE_CLEAR=.2;
    List<String> relatives(String word,String context,int n){
        String p=norm(word);List<String> out=new ArrayList<>(n);
        if(p.length()<RELATIVE_MIN+1||p.length()>24||n<1)return out;
        int own=languages==null?-1:Arrays.binarySearch(words,p);double ownShare=languages==null?-1:own>=0?share(languages[own]&255):-1;
        if(languages!=null&&own<0){double text=englishShare(context);if(text<0||text>RELATIVE_CLEAR&&text<1-RELATIVE_CLEAR)return out;ownShare=text<.5?0:1;}
        HashSet<Integer> seen=new HashSet<>();HashSet<String> folded=new HashSet<>();
        for(int len=p.length()-1;len>=RELATIVE_MIN&&out.size()<n;len--){
            String stem=p.substring(0,len);List<Integer> found=new ArrayList<>();
            int i=Arrays.binarySearch(words,stem);if(i<0)i=-i-1;
            for(;i<words.length&&words[i].startsWith(stem);i++){
                if(!seen.add(i))continue;String w=words[i];
                // A beginning of the word itself is no offer (#515): "Frank" for "Frankreich", "Straftat" for "Straftatbestand".
                if(w.equals(p)||fold(w).equals(fold(p))||p.startsWith(w)||prior[i]<NEIGHBOUR_MIN)continue;
                if(ownShare>=0&&Math.abs(share(languages[i]&255)-ownShare)>.5)continue;
                found.add(i);
            }
            found.sort((a,b)->Float.compare(scores[b],scores[a]));
            for(int id:found){if(out.size()>=n)break;if(!folded.add(fold(words[id])))continue;out.add(capitalize[id]||Character.isUpperCase(word.codePointAt(0))?upper(words[id]):words[id]);}
        }
        return out;
    }
    /** A decoder word that does not continue the letters as typed needs a joint cost within this many nats of the best
     *  continuation that does (chosen on the dev split from 0, 3, 4, 5, 6 and unbounded: the smallest margin that lost no word at word end); otherwise its slot stays with the ordinary suggestions. */
    static final double CORRECTION_MARGIN=6;
    /** Decoder words kept per view before the context ranks them, and the head start in nats of a finished word that is
     *  not the letters as typed and of the letters as typed over completions. Chosen on dev8 of app/everyday/context_bench.py
     *  (16 of 8, 16, 32; 2 of 0 to 8; 4 of 0 to 6: most letters saved while typed words keep their place at the word end). */
    static final int CANDIDATES=16;
    static final double FINISHED=2,LITERAL=4;
    private double total=-1;
    TouchDecoder touch(){if(touch==null)touch=new TouchDecoder(words,prior);return touch;}
    /** ln of a word's share in the context scores over its share in the lexicon prior. Added to a decoder cost, it puts the context in the place of the prior. */
    private double contextGain(int id){
        if(total<0){double sum=0;for(float v:scores)sum+=v;total=Math.max(sum,1e-12);}
        return Math.log(Math.max(scores[id],1e-12f)/total)-Math.log(Math.max(prior[id],1e-12f));
    }
    /** Strip suggestions with tap positions: the first ordinary suggestion and words outside the lexicon stay in place, the other slots go to the words with the lowest joint cost of taps and context. */
    List<String> suggest(String prefix,boolean german,boolean umlautKeys,boolean repairEmptySlots,List<float[]> taps){
        return suggest(prefix,german,umlautKeys,repairEmptySlots,taps,null);
    }
    /** As above; a personal model scores every tap around the key centres this person's confirmed taps have shown. */
    List<String> suggest(String prefix,boolean german,boolean umlautKeys,boolean repairEmptySlots,List<float[]> taps,TouchModel personal){
        List<String> base=suggest(prefix,german,umlautKeys,repairEmptySlots);
        if(taps==null||prefix.isEmpty()||prefix.length()>TouchDecoder.MAX_LENGTH||taps.size()!=prefix.length())return base;
        for(int i=0;i<prefix.length();i++)if(TouchDecoder.SYMBOLS.indexOf(Character.toLowerCase(prefix.charAt(i)))<0)return base;
        String p=norm(prefix);
        double[][] cost=TouchDecoder.costs(prefix,taps,german,umlautKeys,personal);
        // Both decoder views (the word is finished, the word goes on) and the ordinary continuations compete on one scale:
        // tap cost plus the context in place of the lexicon prior. The decoder itself still searches with the prior.
        String[] whole=new String[CANDIDATES],more=new String[CANDIDATES];double[] wholeCost=new double[CANDIDATES],moreCost=new double[CANDIDATES];
        touch().views(cost,whole,wholeCost,more,moreCost);
        HashMap<String,Double> joint=new HashMap<>();
        for(int i=0;i<CANDIDATES;i++){
            if(whole[i]!=null)joint.merge(whole[i],wholeCost[i]-contextGain(Arrays.binarySearch(words,whole[i]))-(whole[i].equals(p)?LITERAL:FINISHED),Math::min);
            if(more[i]!=null)joint.merge(more[i],moreCost[i]-contextGain(Arrays.binarySearch(words,more[i])),Math::min);
        }
        for(int b=1;b<base.size();b++){String w=norm(base.get(b));int id=Arrays.binarySearch(words,w);
            if(id<0)continue;
            String typed=spelled(w,p);double tap=typed!=null?TouchDecoder.tapCost(cost,typed):Double.MAX_VALUE;
            if(tap<Double.MAX_VALUE)joint.merge(w,tap-Math.log(Math.max(prior[id],1e-12f))-contextGain(id),Math::min);}
        List<Map.Entry<String,Double>> ranked=new ArrayList<>(joint.entrySet());
        ranked.sort((x,y)->{int c=Double.compare(x.getValue(),y.getValue());return c!=0?c:x.getKey().compareTo(y.getKey());});
        double literal=Double.MAX_VALUE;
        for(Map.Entry<String,Double> e:ranked)if(spelled(e.getKey(),p)!=null){literal=e.getValue();break;}
        boolean upper=Character.isUpperCase(prefix.codePointAt(0));
        LinkedHashMap<String,String> out=new LinkedHashMap<>();
        if(!base.isEmpty())out.put(fold(norm(base.get(0))),base.get(0));
        int next=0;
        for(int b=out.size();b<3;b++){
            // A word outside the lexicon (it can only come from the text field) has no joint cost and keeps its place.
            if(b<base.size()&&Arrays.binarySearch(words,norm(base.get(b)))<0){out.putIfAbsent(fold(norm(base.get(b))),base.get(b));continue;}
            while(next<ranked.size()){String w=ranked.get(next).getKey();double c=ranked.get(next++).getValue();
                if(!(spelled(w,p)!=null&&!w.equals(p))&&c>literal+CORRECTION_MARGIN)continue;
                int id=Arrays.binarySearch(words,w);if(out.putIfAbsent(fold(w),upper||id>=0&&capitalize[id]?upper(w):w)==null)break;}
        }
        for(String w:base)out.putIfAbsent(fold(norm(w)),w);
        return new ArrayList<>(out.values());
    }
    // What reading a swipe needs (SwipeWords, docs/research/swipe-tippen.md): the lexicon and the scores of the context last
    // given to context(). Predictor itself knows nothing of swiping, so the replays that compile it alone stay as they are.
    String[] lexicon(){return words;}
    boolean weighted(int id){return prior[id]>0;}
    boolean capital(int id){return capitalize[id];}
    boolean bilingual(){return english==null;}
    /** With both languages: the word's English share (lang.share), or -1 without the file. */
    double english(int id){return languages==null?-1:Math.min(1,share(languages[id]&255));}
    double corpus(int id){return base[id];}
    float[] contextScores(){return scores;}
    double contextTotal(){if(total<0){double sum=0;for(float v:scores)sum+=v;total=Math.max(sum,1e-12);}return total;}
    /** The writer's own words outside the lexicon: keys, as shown, and weights on the scale of contextScores. */
    String[] ownKeys(){return extraKeys;}
    String[] ownShown(){return extraDisplay;}
    double[] ownWeights(){return extraWeights;}
    /** The spelling of w that the letters p begin: w itself, or w with every ß as ss (a German word typed without the long
     *  press: "ausse" goes on as "außerdem", Issue #279); null when p begins neither. Only lexicon words with a prior take
     *  the ss way: those are the ß forms app/tools/eszett_prior.py gave weight, not old spellings ("daß", "muß") that the
     *  training sentences hold but the frequency list does not. */
    String spelled(String w,String p){
        if(w.startsWith(p))return w;
        if(w.indexOf('ß')<0)return null;
        String ss=w.replace("ß","ss");if(!ss.startsWith(p))return null;
        int id=Arrays.binarySearch(words,w);return id>=0&&prior[id]>0?ss:null;
    }
    FuzzyRepair fuzzy(){if(fuzzy==null)fuzzy=new FuzzyRepair(words,prior,english);return fuzzy;}
    static boolean personalTwoEdits(String typed,String word){
        return typed.length()>=6&&typed.length()<=24&&Math.abs(typed.length()-word.length())<=2&&
            typed.regionMatches(0,word,0,2)&&editingCost(typed,2,word,2,2)==2;
    }
    // Consume matching runs in place. At most two mismatches can open branches.
    private static int editingCost(String a,int i,String b,int j,int remaining){
        while(i<a.length()&&j<b.length()&&a.charAt(i)==b.charAt(j)){i++;j++;}
        if(i==a.length()||j==b.length())return a.length()-i+b.length()-j;
        if(remaining==0||Math.abs((a.length()-i)-(b.length()-j))>remaining)return 3;
        int next=remaining-1;
        int cost=Math.min(editingCost(a,i+1,b,j+1,next),
            Math.min(editingCost(a,i+1,b,j,next),editingCost(a,i,b,j+1,next)));
        if(i+1<a.length()&&j+1<b.length()&&a.charAt(i)==b.charAt(j+1)&&a.charAt(i+1)==b.charAt(j))
            cost=Math.min(cost,editingCost(a,i+2,b,j+2,next));
        return 1+cost;
    }
    static String upper(String s){return s.isEmpty()?s:s.substring(0,1).toUpperCase(Locale.ROOT)+s.substring(1);}
    private static final char[] INSERT="abcdefghijklmnopqrstuvwxyzäöüß".toCharArray();
    private static final String[] FROM={"a","o","u","ae","oe","ue","ss"},TO={"ä","ö","ü","ä","ö","ü","ß"};
    @Override public void close(){if(session!=null){try{session.close();}catch(OrtException ignored){}session=null;}cache=null;}
}

