package ink.satz;

/**
 * Milestones (page "Meilensteine"): six strands in plain words, each a number that says something real about one's
 * typing, with a few stages. Reached stages follow from the numbers alone; nothing else is stored for them. A strand
 * with all stages reached is complete: its card wears a gold edge and it unlocks one variant of the effects (Charakter.Unlock).
 *
 * Stages (T, set from public typing studies and the counters' growth, to be checked against real counts on the phone):
 * the first should come within days, the last after months.
 */
final class Milestones {
    private Milestones(){}
    enum Strand {
        /** Words written with Satz (WordMemory, all origins). */
        WRITTEN(1_000,10_000,50_000,100_000),
        /** Typos the space correction fixed and the writer kept (WordMemory, origin CORRECTED). */
        CORRECTED(100,500,2_000),
        /** The writer's own words that Satz learned (list "Gelernte Wörter"). */
        LEARNED(50,200,500),
        /** Share of touches that landed on their key, in percent (touch statistics per key). */
        ACCURATE(80,85,90,95),
        /** Longest run of words without deleting (new number in the Vault). */
        FLOW(25,50,100,250),
        /** Best words per minute over at least thirty seconds (new number in the Vault). */
        TEMPO(30,40,50,65);
        final long[] stages;
        Strand(long... stages){this.stages=stages;}
    }
    /** Touches the accuracy needs before it shows a share. */
    static final int ACCURACY_MIN=500;

    static final class State {
        final Strand strand;final Long value;final int reached;
        State(Strand strand,Long value){
            this.strand=strand;this.value=value;int r=0;
            if(value!=null)for(long s:strand.stages)if(value>=s)r++;
            reached=r;
        }
        boolean known(){return value!=null;}
        boolean complete(){return reached==strand.stages.length;}
        /** The next stage's goal, or -1 when the strand is complete. */
        long next(){return complete()?-1:strand.stages[reached];}
        /** How far the segment up to stage i is filled, 0–1. */
        float progress(int i){
            if(value==null)return 0;if(i<reached)return 1;if(i>reached)return 0;
            long lo=i==0?0:strand.stages[i-1],hi=strand.stages[i];
            return Math.max(0f,Math.min(1f,(value-lo)/(float)(hi-lo)));
        }
    }
    static State state(Strand s,Long value){return new State(s,value);}

    /** The first strand that reached a new stage between two snapshots of reached stages, or null. */
    static Strand newlyReached(int[] before,int[] after){
        if(before==null||after==null)return null;
        for(Strand s:Strand.values())if(after[s.ordinal()]>before[s.ordinal()])return s;
        return null;
    }

    /**
     * Share of touches on their key, in whole percent, from the touch histogram summed over keys (Insights.KeyStats
     * bins, which reach a quarter key beyond each edge): bins whose centre lies within the key count as on it.
     * Null below ACCURACY_MIN touches.
     */
    static Long accuracy(float[] bins,long touches){
        if(bins==null||touches<ACCURACY_MIN)return null;
        int cols=Insights.KeyStats.COLS,rows=Insights.KeyStats.ROWS;float e=Insights.KeyStats.EXTENT;
        double on=0,all=0;
        for(int r=0;r<rows;r++)for(int c=0;c<cols;c++){
            float v=bins[r*cols+c];all+=v;
            double x=-e+(c+.5)*2*e/cols,y=-e+(r+.5)*2*e/rows;
            if(Math.abs(x)<.5&&Math.abs(y)<.5)on+=v;
        }
        return all<=0?null:Math.round(100*on/all);
    }

    /**
     * The six numbers from what Satz holds, in Strand order; null where there is nothing to show (still opening,
     * learning off, too few touches, no best yet). Main thread; engine is the snapshot Insights.Source gave.
     */
    static Long[] values(android.content.Context c,Vault vault,Insights.EngineStats engine){
        Long[] v=new Long[Strand.values().length];
        boolean counting=engine!=null&&!engine.failed&&engine.observations>0;
        if(counting){v[Strand.WRITTEN.ordinal()]=engine.observations;v[Strand.CORRECTED.ordinal()]=engine.corrected;}
        if(vault.ready&&!vault.failed){
            org.json.JSONArray learned=vault.list("learn");long own=0;
            // As the list "Learned words" counts them (Settings.fillWords): own lines from three days on, no known typo.
            for(int i=0;i<learned.length();i++){org.json.JSONObject o=learned.optJSONObject(i);if(o!=null&&o.optString("ctx").isEmpty()&&o.optInt("days")>=3&&!vault.knownMistake(o.optString("text")))own++;}
            if(own>0)v[Strand.LEARNED.ordinal()]=own;
            int streak=vault.best("streak"),tempo=vault.best("tempo");
            if(streak>0)v[Strand.FLOW.ordinal()]=(long)streak;if(tempo>0)v[Strand.TEMPO.ordinal()]=(long)tempo;
        }
        float[] bins=new float[Insights.KeyStats.COLS*Insights.KeyStats.ROWS];long touches=0;
        for(String profile:Insights.source.touchProfiles(c)){
            Insights.TouchStats stats=Insights.source.touchStats(c,profile);if(stats==null)continue;
            for(Insights.KeyStats k:stats.keys.values()){touches+=k.n;for(int i=0;i<bins.length;i++)bins[i]+=k.bins[i];}
        }
        v[Strand.ACCURATE.ordinal()]=accuracy(bins,touches);
        return v;
    }
    /** Reached stages per strand for a set of values. */
    static int[] reached(Long[] values){int[] r=new int[values.length];for(Strand s:Strand.values())r[s.ordinal()]=state(s,values[s.ordinal()]).reached;return r;}
}
