package ink.satz;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;

/**
 * "Charakter": how much the keyboard plays along (page "Design", docs/research/spielerische-persoenlichkeit.md).
 * Three levels: Classic (the keyboard as it always was, the default), Lively (meaningful haptics, the correction spark,
 * the send line) and Playful (small, quiet pixel effects on a paint layer over the keys). Each part has its own switch;
 * a completed milestone strand unlocks one extra variant, off until chosen.
 *
 * Effects only paint: they never change sizes, touch areas, order or text. In Classic nothing here runs and nothing is
 * counted. The Rhythm below lives in memory only; just two numbers leave it (longest streak, best tempo, see Vault).
 */
final class Charakter {
    private Charakter(){}
    static final String PREF="charakter";
    static final int CLASSIC=0,LIVELY=1,PLAYFUL=2;

    /** One building block of a level, with its own switch (on by default once its level is chosen). */
    enum Part {
        HAPTICS(LIVELY),SPARK(LIVELY),SEND(LIVELY),
        GLOW(PLAYFUL),WAVES(PLAYFUL),PUNCTUATION(PLAYFUL),HEAT(PLAYFUL),FLOW(PLAYFUL),DELETE(PLAYFUL),TRAIL(PLAYFUL),WORDS(PLAYFUL),MOMENT(PLAYFUL);
        final int level;
        Part(int level){this.level=level;}
        String pref(){return PREF+"."+name().toLowerCase(Locale.ROOT);}
        /** The parts a level brings, its own and those of the levels below. */
        static List<Part> of(int level){List<Part> l=new ArrayList<>();for(Part p:values())if(p.level<=level)l.add(p);return l;}
    }
    /** What a completed milestone strand unlocks, in the order of Milestones.Strand. Only additions, nothing is locked away. */
    enum Unlock {
        GOLD,TAIL,DOUBLE_RING,CROSS,COLOR_WAVES,EMBER;
        String pref(){return PREF+".unlock."+name().toLowerCase(Locale.ROOT);}
        Milestones.Strand strand(){return Milestones.Strand.values()[ordinal()];}
    }

    static int level(SharedPreferences p){return Math.max(CLASSIC,Math.min(PLAYFUL,p.getInt(PREF,CLASSIC)));}
    static boolean on(SharedPreferences p,Part part){return level(p)>=part.level&&p.getBoolean(part.pref(),true);}
    /** An unlock works in Playful once switched on; its switch only shows while its strand is complete (MilestonesPage turns it off otherwise). */
    static boolean on(SharedPreferences p,Unlock u){return level(p)==PLAYFUL&&p.getBoolean(u.pref(),false);}

    /**
     * Visual effects are off, whatever is chosen, when the system asks for less motion ("Remove animations"), in battery
     * saver and with touch exploration (TalkBack). Haptics stay with TalkBack, where they help, but not in battery saver.
     */
    static boolean stillVisuals(Context c){
        float scale=android.provider.Settings.Global.getFloat(c.getContentResolver(),android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,1f);
        android.view.accessibility.AccessibilityManager a=c.getSystemService(android.view.accessibility.AccessibilityManager.class);
        return scale==0||saving(c)||a!=null&&a.isTouchExplorationEnabled();
    }
    static boolean saving(Context c){android.os.PowerManager pm=c.getSystemService(android.os.PowerManager.class);return pm!=null&&pm.isPowerSaveMode();}

    // ---- haptics with meaning (L1) ------------------------------------------------------------------

    /** Shapes of the haptic signatures: amplitude steps of HAPTIC_STEP ms each, 0 = pause (as drawn in the mockup). */
    enum Signature {
        PERIOD(1,.55f,.25f,.1f),BANG(1,1,.2f),QUESTION(.35f,0,0,.75f),SEND(.6f,0,0,.6f),DOUBLE(.45f,0,.45f,0,0,.2f),
        WORD_DELETE(.5f,.3f),CURSOR(.18f),MILESTONE(.5f,0,.75f,0,1,.8f,.5f,.3f,.15f);
        final float[] steps;
        Signature(float... steps){this.steps=steps;}
    }
    static final int HAPTIC_STEP=38;
    /** The waveform of a signature at the user's strength (hapticLevel 0–4), or null without amplitude control. */
    static long[] timings(Signature s){long[] t=new long[s.steps.length];Arrays.fill(t,HAPTIC_STEP);return t;}
    static int[] amplitudes(Signature s,int level){
        float scale=.35f+.65f*Math.max(0,Math.min(4,level))/4f;int[] a=new int[s.steps.length];
        for(int i=0;i<a.length;i++)a[i]=s.steps[i]<=0?0:Math.max(1,Math.min(255,Math.round(255*s.steps[i]*scale)));
        return a;
    }

    // ---- rhythm of typing, memory only ------------------------------------------------------------

    /** What a finished word brought. */
    static final class Word {
        final int streak;final boolean flow,doubled;final int tempo;final Trigger trigger;
        Word(int streak,boolean flow,boolean doubled,int tempo,Trigger trigger){this.streak=streak;this.flow=flow;this.doubled=doubled;this.tempo=tempo;this.trigger=trigger;}
    }
    /** The few words and emoji that set off a small reaction (V11). Checked in memory against this list only. */
    enum Trigger {
        RAIN("regen","rain"),CONFETTI("konfetti","confetti"),LAUGH("haha","hahaha"),HUSH("psst","pst","shh"),NIGHT(),HEART();
        final Set<String> words;
        Trigger(String... words){this.words=new HashSet<>(Arrays.asList(words));}
        static Trigger word(String w,String previous){
            if((w.equals("nacht")&&previous.equals("gute"))||(w.equals("night")&&previous.equals("good")))return NIGHT;
            for(Trigger t:values())if(t.words.contains(w))return t;
            return null;
        }
        static Trigger emoji(String e){
            String s=e.replace("️","");
            switch(s){case "🎉":case "🎊":return CONFETTI;case "😂":case "🤣":return LAUGH;case "❤":return HEART;default:return null;}
        }
    }
    static final int FLOW_FROM=10;
    static final long HEAT_WINDOW=2000,TEMPO_WINDOW=30_000,TEMPO_PAUSE=8000,TRIGGER_REST=60_000;

    /**
     * The rhythm of the current typing: key beats of the last two seconds for the heat, the streak of words without
     * deleting, the words of the current burst for the tempo (a pause over TEMPO_PAUSE starts a new one) and when each
     * trigger last played. Only counts and times of the last seconds, never a word beyond the previous one.
     */
    static final class Rhythm {
        private final long[] beats=new long[32];private int beatCount,beatHead;
        private final ArrayDeque<Long> burst=new ArrayDeque<>();private long burstStart=-1,lastWord=-1;
        private int streak;private String previous="";
        private final long[] played=new long[Trigger.values().length];
        Rhythm(){Arrays.fill(played,Long.MIN_VALUE/2);}

        void key(long t){beats[beatHead]=t;beatHead=(beatHead+1)%beats.length;beatCount=Math.min(beats.length,beatCount+1);}
        /** 0 below five keys in two seconds, 1 from eighteen. */
        float heat(long t){
            int n=0;for(int i=0;i<beatCount;i++){long b=beats[(beatHead-1-i+beats.length)%beats.length];if(t-b<HEAT_WINDOW&&t>=b)n++;}
            return Math.min(1f,Math.max(0f,(n-4)/14f));
        }
        Word word(String raw,long t){
            String w=raw.toLowerCase(Locale.ROOT);
            boolean doubled=!previous.isEmpty()&&previous.equals(w);
            Trigger trigger=Trigger.word(w,previous);
            if(trigger!=null){if(t-played[trigger.ordinal()]<TRIGGER_REST)trigger=null;else played[trigger.ordinal()]=t;}
            previous=w;streak++;
            if(lastWord<0||t-lastWord>TEMPO_PAUSE){burst.clear();burstStart=t;}
            lastWord=t;burst.addLast(t);
            while(!burst.isEmpty()&&burst.peekFirst()<=t-TEMPO_WINDOW)burst.pollFirst();
            int tempo=t-burstStart>=TEMPO_WINDOW?(int)Math.round(burst.size()*60_000.0/TEMPO_WINDOW):0;
            return new Word(streak,streak>=FLOW_FROM,doubled,tempo,trigger);
        }
        /** A trigger from an emoji, under the same rest as words. */
        Trigger emoji(String e,long t){
            Trigger trigger=Trigger.emoji(e);if(trigger==null||t-played[trigger.ordinal()]<TRIGGER_REST)return null;
            played[trigger.ordinal()]=t;return trigger;
        }
        void sentenceEnd(){previous="";}
        int streak(){return streak;}
        /** Deleting ends the streak: returns its length (0 if none was running). */
        int deleted(){int s=streak;streak=0;previous="";return s;}
        /** A new field: everything in the rhythm starts over, the streak's length is returned to be kept. */
        int reset(){int s=streak;streak=0;previous="";beatCount=0;burst.clear();burstStart=-1;lastWord=-1;return s;}
    }
}
