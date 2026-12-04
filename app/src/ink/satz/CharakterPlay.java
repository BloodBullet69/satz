package ink.satz;

import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.View;
import ink.satz.keyboard.R;

/**
 * The keyboard's side of "Charakter" for one text field. SatzIME holds one only while a level above Classic is chosen
 * and the field is not protected (no password, address or other restricted field, not in private mode); in Classic
 * the field stays null and every hook in the input path is a null check, nothing more.
 *
 * It keeps the Rhythm (memory only), plays the haptic signatures, asks the board's paint layer for effects (Stage,
 * once Board provides one) and keeps the two milestone numbers in the Vault: the longest streak when it ends, the
 * best pace when a burst ends. A milestone reached while writing is announced once at the next sentence end; which
 * stages were already seen is kept in memory only.
 */
final class CharakterPlay {
    /** What the keyboard view offers the effects: its paint layer, a key by id, and two short notes in the strip. */
    interface Stage {
        EffectLayer effects();
        View key(String id);
        /** "In the flow ×n" in the strip; 0 takes it away. */
        void flow(int words);
        /** A milestone named in the strip for two seconds. */
        void announce(CharSequence text);
    }
    private final SatzIME s;private final int level;private final boolean haptics;private boolean visuals;private long visualsAt;
    final Charakter.Rhythm rhythm=new Charakter.Rhythm();
    Stage stage;
    private int burstBest;private boolean flowShown;

    private CharakterPlay(SatzIME s,int level){
        this.s=s;this.level=level;visuals=!Charakter.stillVisuals(s);visualsAt=EffectLayer.now();
        haptics=Charakter.on(s.prefs,Charakter.Part.HAPTICS)&&s.prefs.getBoolean("haptic",true)&&!Charakter.saving(s);
    }
    /** The play for a field just started, or null in Classic and in protected fields. */
    static CharakterPlay open(SatzIME s){
        int level=Charakter.level(s.prefs);
        return level==Charakter.CLASSIC||s.secret()?null:new CharakterPlay(s,level);
    }
    private boolean on(Charakter.Part p){return Charakter.on(s.prefs,p);}
    /** Animations off, power saving or TalkBack switched on while the field is open stop the effects within a second. */
    private boolean visuals(){
        long t=EffectLayer.now();if(t-visualsAt<1000)return visuals;visualsAt=t;
        boolean was=visuals;visuals=!Charakter.stillVisuals(s);
        if(was&&!visuals&&stage!=null){EffectLayer fx=stage.effects();if(fx!=null)fx.clear();}
        return visuals;
    }
    private EffectLayer fx(Charakter.Part p){
        if(!visuals()||stage==null||!on(p))return null;EffectLayer fx=stage.effects();if(fx==null)return null;
        fx.gold=Charakter.on(s.prefs,Charakter.Unlock.GOLD);fx.tail=Charakter.on(s.prefs,Charakter.Unlock.TAIL);fx.doubleRing=Charakter.on(s.prefs,Charakter.Unlock.DOUBLE_RING);
        fx.cross=Charakter.on(s.prefs,Charakter.Unlock.CROSS);fx.colorWaves=Charakter.on(s.prefs,Charakter.Unlock.COLOR_WAVES);fx.ember=Charakter.on(s.prefs,Charakter.Unlock.EMBER);
        fx.heat=on(Charakter.Part.HEAT)?rhythm:null;
        return fx;
    }

    // ---- hooks from SatzIME ---------------------------------------------------------------------

    /** A letter was written. */
    void letter(){rhythm.key(EffectLayer.now());}
    /** A key landed (Board, on touch down): afterglow and ripple. */
    void key(View key){
        EffectLayer fx=fx(Charakter.Part.GLOW);boolean waves=on(Charakter.Part.WAVES);
        if(fx==null&&waves)fx=fx(Charakter.Part.WAVES);
        if(fx!=null)fx.key(key,on(Charakter.Part.GLOW),waves);
    }
    /** A word was finished (typed and closed, or set by the correction). */
    void word(String word){
        Charakter.Word w=rhythm.word(word,EffectLayer.now());
        if(w.doubled)signature(Charakter.Signature.DOUBLE);
        if(w.tempo>burstBest)burstBest=w.tempo;
        if(w.trigger!=null){EffectLayer fx=fx(Charakter.Part.WORDS);if(fx!=null)fx.trigger(w.trigger);}
        if(stage!=null&&on(Charakter.Part.FLOW)&&w.flow){stage.flow(w.streak);flowShown=true;}
    }
    /** A separator was written: punctuation has a signature and a movement; a sentence end ends the sentence. */
    void separator(char c){
        if(c=='.'||c=='!'||c=='?'){
            signature(c=='.'?Charakter.Signature.PERIOD:c=='!'?Charakter.Signature.BANG:Charakter.Signature.QUESTION);
            EffectLayer fx=fx(Charakter.Part.PUNCTUATION);if(fx!=null&&stage!=null)fx.punctuation(c,stage.key("Period"));
            rhythm.sentenceEnd();sentenceEnd();
        }else if(c=='\n'){rhythm.sentenceEnd();sentenceEnd();}
    }
    /** The space correction replaced a word: a spark from the space bar to the strip. */
    void corrected(){EffectLayer fx=fx(Charakter.Part.SPARK);if(fx!=null&&stage!=null)fx.spark(stage.key("Space"));}
    /** Delete: the streak ends (its length may be a new best), and pixels are drawn into the key. */
    void deleted(){
        int streak=rhythm.deleted();keepStreak(streak);
        if(flowShown&&stage!=null){stage.flow(0);flowShown=false;}
        EffectLayer fx=fx(Charakter.Part.DELETE);if(fx!=null&&stage!=null)fx.sog(stage.key("Delete"));
    }
    /** Sent: a double tick and a line lifting off (Playful: a row over the keyboard). */
    void send(){
        signature(Charakter.Signature.SEND);
        EffectLayer fx=fx(Charakter.Part.SEND);if(fx!=null&&stage!=null)fx.send(action(),level==Charakter.PLAYFUL);
        rhythm.sentenceEnd();sentenceEnd();
    }
    /** The action key: in a send field its id is "Send" (Board.actionLabel), otherwise "Enter". */
    private View action(){View k=stage.key("Send");return k!=null?k:stage.key("Enter");}
    void emoji(String glyph){
        Charakter.Trigger t=rhythm.emoji(glyph,EffectLayer.now());
        if(t!=null){EffectLayer fx=fx(Charakter.Part.WORDS);if(fx!=null)fx.trigger(t);}
    }
    /** One step of the cursor slid with the space bar: a fine tick, and a trail behind the finger. */
    void cursorStep(View space,float rawX,boolean tick){
        if(tick)signature(Charakter.Signature.CURSOR);
        EffectLayer fx=fx(Charakter.Part.TRAIL);if(fx!=null)fx.trail(space,rawX);
    }
    /** True when Charakter's haptics take the cursor ticks over. */
    boolean cursorHaptics(){return haptics&&amplitude();}
    /** The field ends: the streak so far and the burst's pace are kept if they are a best. */
    void finish(){keepStreak(rhythm.reset());keepTempo();if(stage!=null){EffectLayer fx=stage.effects();if(fx!=null)fx.clear();}}

    // ---- milestones -------------------------------------------------------------------------------

    /** Stages seen since the keyboard process started, memory only: a moment plays for a stage reached while writing,
     *  never for one reached before (nothing about it is stored). */
    private static int[] seen;
    private static final long MILESTONE_LOOK=30000;private long lastLook;
    private void keepStreak(int streak){if(streak>0)s.vault().recordBest("streak",streak);}
    private void keepTempo(){if(burstBest>0)s.vault().recordBest("tempo",burstBest);burstBest=0;}
    /**
     * At a sentence end the bests are kept and the milestones that the keyboard can see cheaply (written, caught, flow,
     * pace) are compared with those already seen; a newly reached stage plays the moment once (Playful).
     */
    private void sentenceEnd(){
        keepStreak(rhythm.streak());keepTempo();
        // Only Playful's moment needs the comparison, and at most every 30 s: reading the engine's sums is work in the typing path.
        if(level!=Charakter.PLAYFUL||!on(Charakter.Part.MOMENT))return;
        long t=EffectLayer.now();if(lastLook!=0&&t-lastLook<MILESTONE_LOOK)return;lastLook=t;
        Vault v=s.vault();if(!v.ready||v.failed)return;
        Long[] values=new Long[Milestones.Strand.values().length];
        Insights.EngineStats engine=Insights.source.engine(s);
        if(engine!=null&&!engine.failed&&engine.observations>0){values[Milestones.Strand.WRITTEN.ordinal()]=engine.observations;values[Milestones.Strand.CORRECTED.ordinal()]=engine.corrected;}
        int streak=v.best("streak"),tempo=v.best("tempo");
        if(streak>0)values[Milestones.Strand.FLOW.ordinal()]=(long)streak;if(tempo>0)values[Milestones.Strand.TEMPO.ordinal()]=(long)tempo;
        // Per strand, the first known value is the baseline: what was reached before it (or before the engine had loaded) is not news.
        int[] reached=Milestones.reached(values),before=seen,now=new int[reached.length];Milestones.Strand news=null;
        for(int i=0;i<now.length;i++){
            int b=before==null?-1:before[i];
            if(values[i]==null){now[i]=b;continue;}
            now[i]=Math.max(reached[i],b);if(b>=0&&reached[i]>b&&news==null)news=Milestones.Strand.values()[i];
        }
        seen=now;if(news==null)return;
        if(level==Charakter.PLAYFUL&&on(Charakter.Part.MOMENT)){
            signature(Charakter.Signature.MILESTONE);
            EffectLayer fx=fx(Charakter.Part.MOMENT);if(fx!=null&&stage!=null)fx.milestone(stage.key("Space"));
            if(stage!=null){Milestones.State st=Milestones.state(news,values[news.ordinal()]);
                stage.announce(s.getString(R.string.milestone_reached,s.getString(CharakterCard.STRAND_NAMES[news.ordinal()]),Kit.number(news.stages[st.reached-1])));}
        }
    }

    // ---- haptics ----------------------------------------------------------------------------------

    private Vibrator vibrator;private Boolean amplitude;
    /** Waveforms need amplitude control; without it the ordinary ticks stay, as in Classic. */
    private boolean amplitude(){
        if(amplitude==null){vibrator=s.getSystemService(Vibrator.class);amplitude=vibrator!=null&&vibrator.hasVibrator()&&vibrator.hasAmplitudeControl()
            &&s.checkSelfPermission(android.Manifest.permission.VIBRATE)==android.content.pm.PackageManager.PERMISSION_GRANTED;}
        return amplitude;
    }
    private void signature(Charakter.Signature sig){
        if(!haptics||!amplitude())return;   // without amplitude control the ordinary key tick stays, as in Classic
        // Usage as for the key tick (SatzIME.feedback): stated, so the strength follows the same system setting.
        try{
            VibrationEffect effect=VibrationEffect.createWaveform(Charakter.timings(sig),Charakter.amplitudes(sig,SatzIME.hapticLevel(s.prefs)),-1);
            if(Build.VERSION.SDK_INT>=33)vibrator.vibrate(effect,android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_UNKNOWN));else vibrator.vibrate(effect);
        }catch(RuntimeException ignored){}   // a vibrator that refuses the pattern leaves the ordinary tick
    }
}
