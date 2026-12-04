package ink.satz;

import android.content.Context;
import ink.satz.keyboard.R;
import java.util.*;

/**
 * Data contracts between the engine and the design views (Kit / Charts / Settings).
 *
 * The views only read these objects. To supply real data, implement {@link Source} and assign it to
 * {@link #source}. The default source reads touch statistics, optional daily totals and the engine's totals from the
 * encrypted Vault and its counting memory.
 * Correction diagnostics reflect the current in-memory observation.
 *
 * Rules (DESIGN_SYSTEM.md section 9): only locally recorded, clearly defined values; nothing leaves the device;
 * private / excluded fields never contribute; every structure must be deletable by the user.
 * Never return demo or placeholder values from a production Source.
 *
 * Field-by-field documentation: docs/design/DESIGN_HANDOFF.md, section "Datenverträge".
 */
final class Insights {
    private Insights(){}

    /** Implemented by the engine. Every method may return null = "not recorded / not available". */
    interface Source {
        /** Aggregated touch statistics for one keyboard profile ("DE/46/1/10"), or null. */
        TouchStats touchStats(Context c,String profile);
        /** Profiles that have touch statistics, most samples first (may be empty, never null). */
        List<String> touchProfiles(Context c);
        /** Daily aggregate counters, oldest day first, covering the last {@code days} days, or null. */
        LearningDailyLog dailyLog(Context c,int days);
        /** The most recent autocorrection decision of this process (volatile, never persisted), or null. */
        CorrectionDecision lastDecision();
        /**
         * The last snapshot of the personal engine's totals: null while the counting memory is still opening,
         * {@link EngineStats#failed} when it cannot be read. Never waits for the memory; when a different snapshot
         * arrives, {@link #engineListeners} run on the main thread.
         */
        default EngineStats engine(Context c){return null;}
    }

    static volatile Source source=new VaultTouchSource();
    /** Run on the main thread when {@link Source#engine} has a different snapshot than before. */
    static final List<Runnable> engineListeners=new java.util.concurrent.CopyOnWriteArrayList<>();

    static class Stub implements Source {
        public TouchStats touchStats(Context c,String profile){return null;}
        public List<String> touchProfiles(Context c){return Collections.emptyList();}
        public LearningDailyLog dailyLog(Context c,int days){return null;}
        public CorrectionDecision lastDecision(){return null;}
    }

    private static final class VaultTouchSource extends Stub {
        @Override public LearningDailyLog dailyLog(Context c,int days){return Vault.get(c).dailyLog(days);}
        @Override public CorrectionDecision lastDecision(){return CorrectionDiagnostics.latest();}
        @Override public TouchStats touchStats(Context c,String profile){return Vault.get(c).touchStats(profile);}
        @Override public List<String> touchProfiles(Context c){return Vault.get(c).touchProfiles();}
        // WordMemory guards its numbers with the lock it also holds while it loads and rebuilds, and Settings shares its
        // main thread with the keyboard. So the totals are read on a background thread and the main thread only swaps
        // snapshots: every call hands out the last one and asks for a new one, a different one tells the listeners.
        private final java.util.concurrent.ExecutorService reader=java.util.concurrent.Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"Satz insights");t.setPriority(Thread.MIN_PRIORITY);t.setDaemon(true);return t;});
        private final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper());
        private volatile EngineStats engine;private boolean reading,again;   // reading, again: main thread only
        @Override public EngineStats engine(Context c){
            if(reading){again=true;return engine;}
            reading=true;again=false;Context app=c.getApplicationContext();WordMemory memory=Vault.get(app).memory;
            reader.execute(()->{
                EngineStats next;
                try{
                    next=EngineStats.read(memory);
                    // Still opening: wait for it here, off the main thread, for at most ENGINE_WAIT_MS.
                    for(int waited=0;next==null&&waited<ENGINE_WAIT_MS;waited+=ENGINE_POLL_MS){
                        try{Thread.sleep(ENGINE_POLL_MS);}catch(InterruptedException stop){break;}
                        next=EngineStats.read(memory);
                    }
                }catch(RuntimeException unreadable){next=EngineStats.unreadable();}   // the answer must come back, or no later call would read again
                EngineStats result=next;
                main.post(()->{
                    reading=false;boolean same=EngineStats.same(engine,result);engine=result;
                    if(!same)for(Runnable listener:engineListeners)listener.run();
                    else if(again)engine(app);
                });
            });
            return engine;
        }
    }
    private static final int ENGINE_WAIT_MS=10_000,ENGINE_POLL_MS=100;

    // ---------------------------------------------------------------------------------------------
    /**
     * Totals of the personal engine's counting memory (WordMemory, file memory.v1). Numbers only: no word, no order,
     * no time of day. Everything here is erased with "Reset learned words" (the shadow rows also with the activity counters).
     */
    static final class EngineStats {
        /** Finished words counted since the memory started (typed, chosen, predicted, corrected and restored together). */
        final long observations;
        /** Of those, words the space correction set and the writer kept (origin CORRECTED); for the milestones. */
        final long corrected;
        /** Distinct words and word pairs the memory holds right now (pruned ones are gone). */
        final int words,pairs;
        /** Epoch day of shadow[0]. */
        final long firstDay;
        /**
         * Shadow counters per day, oldest first, WordMemory.SHADOW_DAYS rows: for the strip before the first letter,
         * after one and after two typed letters ([k*4 + outcome]) how often the finished word stood among the first
         * three with learning and without (BOTH), only without (GENERAL), only with (PERSONAL) or not at all (NEITHER).
         * All zero unless the user switched on "Count learning activity".
         */
        final int[][] shadow;
        /** True when the memory file cannot be read (null means it is still opening): pages say so instead of waiting. */
        final boolean failed;
        EngineStats(long observations,int words,int pairs,long firstDay,int[][] shadow){this(observations,0,words,pairs,firstDay,shadow,false);}
        EngineStats(long observations,long corrected,int words,int pairs,long firstDay,int[][] shadow){this(observations,corrected,words,pairs,firstDay,shadow,false);}
        private EngineStats(long observations,long corrected,int words,int pairs,long firstDay,int[][] shadow,boolean failed){
            this.observations=observations;this.corrected=corrected;this.words=words;this.pairs=pairs;this.firstDay=firstDay;this.shadow=shadow;this.failed=failed;
        }
        static EngineStats unreadable(){return new EngineStats(0,0,0,0,Vault.day(),new int[0][],true);}
        static boolean same(EngineStats a,EngineStats b){
            if(a==null||b==null)return a==b;
            return a.failed==b.failed&&a.observations==b.observations&&a.corrected==b.corrected&&a.words==b.words&&a.pairs==b.pairs&&a.firstDay==b.firstDay&&Arrays.deepEquals(a.shadow,b.shadow);
        }
        /** Reads the totals under the memory's lock: call it off the main thread (the real source does). */
        static EngineStats read(WordMemory memory){
            if(memory==null)return null;
            if(memory.failed())return unreadable();
            if(!memory.ready())return null;
            int days=WordMemory.SHADOW_DAYS;long first=Vault.day()-days+1;int[][] shadow=new int[days][];
            for(int i=0;i<days;i++)shadow[i]=memory.shadow(first+i);
            return new EngineStats(memory.total(),memory.total(WordMemory.Origin.CORRECTED),memory.words(),memory.pairs(),first,shadow);
        }
        /** The effect of learning over the last {@code days} days (at most the rows held). */
        Effect effect(int days){
            int[] sum=new int[WordMemory.SHADOW];
            for(int i=Math.max(0,shadow.length-days);i<shadow.length;i++)for(int k=0;k<sum.length;k++)sum[k]+=shadow[i][k];
            return new Effect(Math.min(days,shadow.length),sum);
        }
    }
    /**
     * How often the finished word already stood in the suggestion strip, with and without what Satz has learned.
     * Index 0 = before the first letter, 1 = after one letter, 2 = after two. Shares are of {@link #n} words each;
     * "without" is the same request answered by the general model alone, on the same words.
     */
    static final class Effect {
        final int days;final int[] n=new int[3];final float[] with=new float[3],without=new float[3];
        Effect(int days,int[] sum){
            this.days=days;
            for(int k=0;k<3;k++){
                int both=sum[k*4+WordMemory.BOTH],general=sum[k*4+WordMemory.GENERAL],personal=sum[k*4+WordMemory.PERSONAL];
                n[k]=both+general+personal+sum[k*4+WordMemory.NEITHER];
                if(n[k]>0){with[k]=(both+personal)/(float)n[k];without[k]=(both+general)/(float)n[k];}
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    /** Touch statistics of one profile. Keys are lower-case letters as on the keyboard ("a", "ä"). */
    static final class TouchStats {
        final String profile;final Map<String,KeyStats> keys;
        TouchStats(String profile,Map<String,KeyStats> keys){this.profile=profile;this.keys=keys;}
        int samples(){int n=0;for(KeyStats k:keys.values())n+=k.n;return n;}
    }
    /**
     * Aggregated touches on one key, relative to the key centre (no raw points, no timestamps).
     * x is in key widths (positive = right), y in key heights (positive = down).
     * bins: 2D histogram COLS × ROWS covering x,y ∈ [-EXTENT, +EXTENT] (key area plus margin), row-major,
     * bins[row*COLS+col]; values are (possibly decayed) counts ≥ 0. Means and variances are
     * estimated from bin centres and weights.
     */
    static final class KeyStats {
        static final int COLS=9,ROWS=7;static final float EXTENT=.75f;
        final int n;final float meanX,meanY,varX,varY;final float[] bins;
        KeyStats(int n,float meanX,float meanY,float varX,float varY,float[] bins){
            this.n=n;this.meanX=meanX;this.meanY=meanY;this.varX=varX;this.varY=varY;
            this.bins=bins!=null&&bins.length==COLS*ROWS?bins:new float[COLS*ROWS];
        }
        static int bin(double x,double y){
            // This range check also rejects NaN and infinity.
            if(!(x>=-EXTENT&&x<=EXTENT&&y>=-EXTENT&&y<=EXTENT))return -1;
            int col=Math.min(COLS-1,(int)((x+EXTENT)*COLS/(2*EXTENT)));
            int row=Math.min(ROWS-1,(int)((y+EXTENT)*ROWS/(2*EXTENT)));
            return row*COLS+col;
        }
    }

    // ---------------------------------------------------------------------------------------------
    /** Rolling daily counters (30–90 days). All arrays have the same length; index 0 = firstDay. */
    static final class LearningDailyLog {
        /** Epoch day (LocalDate.toEpochDay) of index 0. */
        final long firstDay;
        /** Suggestions the user tapped. */
        final int[] acceptedSuggestions;
        /** Automatic corrections applied on Space and not undone immediately. */
        final int[] appliedCorrections;
        /** Automatic corrections undone immediately (Backspace right after). */
        final int[] undoneCorrections;
        /** Words that became eligible as learned vocabulary on that day. */
        final int[] learnedWords;
        /** Touch samples recorded for the touch statistics on that day. */
        final int[] touchSamples;
        LearningDailyLog(long firstDay,int[] acceptedSuggestions,int[] appliedCorrections,int[] undoneCorrections,int[] learnedWords,int[] touchSamples){
            this.firstDay=firstDay;this.acceptedSuggestions=acceptedSuggestions;this.appliedCorrections=appliedCorrections;
            this.undoneCorrections=undoneCorrections;this.learnedWords=learnedWords;this.touchSamples=touchSamples;
        }
        int days(){return acceptedSuggestions.length;}
        static int sum(int[] a,int from){int s=0;for(int i=Math.max(0,from);i<a.length;i++)s+=a[i];return s;}
    }

    // ---------------------------------------------------------------------------------------------
    /** The last autocorrection decision. Volatile (process memory only); null in private/password fields. */
    static final class CorrectionDecision {
        /** What the user typed (the token under evaluation). */
        final String input;
        /** Up to three ranked candidates with the engine's internal score scaled to 0..1 (not a probability). */
        final List<Candidate> candidates;
        /** True when Satz replaced the input on Space. */
        final boolean applied;
        /** Short machine reason, e.g. "below-threshold", "literal-kept", "undone", "applied". Shown verbatim-mapped. */
        final String reason;
        /** Evaluation time in milliseconds. */
        final double millis;
        /** Signal name → state ("evaluated", "available", "not-available"). Suggested names: fuzzy, touch, personal-errors, context. */
        final LinkedHashMap<String,String> signals;
        /** System.currentTimeMillis() of the decision. */
        final long at;
        CorrectionDecision(String input,List<Candidate> candidates,boolean applied,String reason,double millis,LinkedHashMap<String,String> signals,long at){
            this.input=input;this.candidates=candidates;this.applied=applied;this.reason=reason;this.millis=millis;this.signals=signals;this.at=at;
        }
    }
    static final class Candidate {
        final String word;final float score;
        Candidate(String word,float score){this.word=word;this.score=score;}
    }

    // ---------------------------------------------------------------------------------------------
    /** Module states the design layer can already derive honestly from preferences and permissions. */
    enum ModuleState {ACTIVE,OFF,LIMITED}
    static final class Module {
        final String name;final ModuleState state;final String detail;
        Module(String name,ModuleState state,String detail){this.name=name;this.state=state;this.detail=detail;}
    }
    // One instance per IME lifecycle. Retired background work can only update its own instance.
    static final class RuntimeHealth {
        enum Prediction { STARTING, HYBRID, LEXICAL, UNAVAILABLE }
        volatile Prediction prediction=Prediction.STARTING;
        volatile boolean recognitionFailed;
    }
    static volatile RuntimeHealth current;

    static List<Module> modules(Context c){
        android.content.SharedPreferences p=c.getSharedPreferences("preferences",Context.MODE_PRIVATE);
        boolean learn=p.getBoolean("learn",true),priv=p.getBoolean("private",false);
        boolean mic=c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED;
        List<Module> m=new ArrayList<>();
        RuntimeHealth health=current;
        RuntimeHealth.Prediction engine=health==null?RuntimeHealth.Prediction.STARTING:health.prediction;
        boolean personal=p.getBoolean("touchPersonal",false)||p.getBoolean("touchEverydayStats",true),context=p.getBoolean("touchContext",false);
        int learning=priv?R.string.module_private:!learn?R.string.module_learning_off:0;
        int touchReason=priv?R.string.module_private:personal?learning:0;
        m.add(module(c,"touch",personal||context,touchReason));
        boolean missing=engine==RuntimeHealth.Prediction.UNAVAILABLE;
        m.add(module(c,"correction",p.getBoolean("autocorrect",true),missing?R.string.module_dictionary_failed:0));
        int prediction=missing?R.string.module_dictionary_failed:
            engine==RuntimeHealth.Prediction.LEXICAL?R.string.module_lexical:learning;
        m.add(module(c,"prediction",true,prediction));
        // Without the speech model dictation is simply not set up: optional, shown as off, not as a fault to fix.
        if(!VoiceModel.available(c)){m.add(new Module("dictation",ModuleState.OFF,c.getString(R.string.module_voice_model)));return m;}
        int voice=!mic?R.string.module_microphone:health!=null&&health.recognitionFailed?R.string.module_voice_failed:0;
        m.add(module(c,"dictation",true,voice));
        return m;
    }
    private static Module module(Context c,String name,boolean enabled,int reason){
        ModuleState state=!enabled?ModuleState.OFF:reason==0?ModuleState.ACTIVE:ModuleState.LIMITED;
        return new Module(name,state,enabled&&reason!=0?c.getString(reason):null);
    }
}
