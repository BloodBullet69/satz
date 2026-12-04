package ink.satz;

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.util.*;
import static ink.satz.Style.*;
import ink.satz.keyboard.R;

/**
 * The card "Charakter" on the page "Design", under the design browser: a small keyboard in the chosen design, the
 * stepper Classic / Lively / Playful, a paragraph on what the level does, and the switches of its parts. Choosing a
 * level plays a short demonstration on the small keyboard once (a few taps, a period, sending); nothing moves by itself.
 * Unlocks from completed milestone strands show here as switches too, off until chosen.
 */
final class CharakterCard {
    private final Settings a;private final SharedPreferences prefs;private final Runnable redraw;
    /** Opens the page "Milestones"; null while Settings has no such page. */
    Runnable milestones;
    /** Level whose demonstration plays once after the page is drawn again. */
    private int demo=-1;
    private final Handler main=new Handler(Looper.getMainLooper());

    CharakterCard(Settings a,SharedPreferences prefs,Runnable redraw){this.a=a;this.prefs=prefs;this.redraw=redraw;}
    void detach(){main.removeCallbacksAndMessages(null);}

    static final int[] PART_NAMES={R.string.charakter_part_haptics,R.string.charakter_part_spark,R.string.charakter_part_send,R.string.charakter_part_glow,R.string.charakter_part_waves,
        R.string.charakter_part_punctuation,R.string.charakter_part_heat,R.string.charakter_part_flow,R.string.charakter_part_delete,R.string.charakter_part_trail,R.string.charakter_part_words,R.string.charakter_part_moment};
    static final int[] PART_DETAILS={R.string.charakter_part_haptics_detail,R.string.charakter_part_spark_detail,R.string.charakter_part_send_detail,R.string.charakter_part_glow_detail,
        R.string.charakter_part_waves_detail,R.string.charakter_part_punctuation_detail,R.string.charakter_part_heat_detail,R.string.charakter_part_flow_detail,R.string.charakter_part_delete_detail,
        R.string.charakter_part_trail_detail,R.string.charakter_part_words_detail,R.string.charakter_part_moment_detail};
    static final int[] UNLOCK_NAMES={R.string.charakter_unlock_gold,R.string.charakter_unlock_tail,R.string.charakter_unlock_double_ring,R.string.charakter_unlock_cross,
        R.string.charakter_unlock_color_waves,R.string.charakter_unlock_ember};
    static final int[] STRAND_NAMES={R.string.milestone_written,R.string.milestone_corrected,R.string.milestone_learned,R.string.milestone_accurate,R.string.milestone_flow,R.string.milestone_tempo};

    void build(Kit ui,LinearLayout body){
        Theme t=ui.t;int level=Charakter.level(prefs);String[] names=a.getResources().getStringArray(R.array.charakter_levels);
        LinearLayout card=ui.card(body);
        KeyboardPreview picture=new KeyboardPreview(a,KeyboardTheme.current(a,prefs));picture.corners(R_INNER);
        card.addView(picture,Kit.fill());   // the page is called "Charakter" and the stepper names the level: no header
        ui.stepper(card,names,level,next->{prefs.edit().putInt(Charakter.PREF,next).apply();demo=next;redraw.run();});
        TextView desc=ui.text(a.getString(level==0?R.string.charakter_desc_0:level==1?R.string.charakter_desc_1:R.string.charakter_desc_2),Type.BODY,t.textSecondary);
        desc.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);ui.add(card,desc,STACK_TIGHT);
        boolean still=Charakter.stillVisuals(a);
        if(level>Charakter.CLASSIC&&still)ui.caption(card,a.getString(R.string.charakter_still));
        if(level>Charakter.CLASSIC){
            ui.sectionLabel(body,a.getString(R.string.charakter_parts));
            LinearLayout parts=ui.settingsGroup(body);
            for(Charakter.Part part:Charakter.Part.of(level))
                ui.switchRow(parts,0,a.getString(PART_NAMES[part.ordinal()]),a.getString(PART_DETAILS[part.ordinal()]),prefs.getBoolean(part.pref(),true),
                    on->prefs.edit().putBoolean(part.pref(),on).apply());
            unlocks(ui,body,level);
        }
        if(milestones!=null){LinearLayout more=ui.settingsGroup(body);ui.navRow(more,R.drawable.ic_lucide_milestone,a.getString(R.string.charakter_milestones),a.getString(R.string.charakter_milestones_detail),milestones);}
        if(demo>=0){int playing=demo;demo=-1;if(!still&&!reducedMotion(a))picture.post(()->play(picture,playing));}
    }
    /** Switches for what completed strands unlocked; only in Playful, where they take effect. */
    private void unlocks(Kit ui,LinearLayout body,int level){
        if(level<Charakter.PLAYFUL)return;
        Long[] values=Milestones.values(a,Vault.get(a),Insights.source.engine(a));int[] reached=Milestones.reached(values);
        LinearLayout group=null;
        for(Charakter.Unlock u:Charakter.Unlock.values()){
            if(values[u.strand().ordinal()]==null)continue;   // not known yet (engine or Vault still opening): neither shown nor switched off
            boolean complete=reached[u.strand().ordinal()]>=u.strand().stages.length;
            if(!complete){if(prefs.getBoolean(u.pref(),false))prefs.edit().putBoolean(u.pref(),false).apply();continue;}
            if(group==null){ui.sectionLabel(body,a.getString(R.string.charakter_unlocks));group=ui.settingsGroup(body);}
            ui.switchRow(group,0,a.getString(UNLOCK_NAMES[u.ordinal()]),a.getString(R.string.charakter_unlock_from,a.getString(STRAND_NAMES[u.strand().ordinal()])),
                prefs.getBoolean(u.pref(),false),on->prefs.edit().putBoolean(u.pref(),on).apply());
        }
    }

    /** The demonstration of a level on the small keyboard: a few taps along the middle row, a period, sending. */
    private void play(KeyboardPreview picture,int level){
        if(level==Charakter.CLASSIC||!picture.isAttachedToWindow())return;
        KeyboardPreview.Stage stage=picture.stage();KeyboardTheme.Look look=KeyboardTheme.current(a,prefs);
        EffectLayer fx=new EffectLayer(stage);fx.colors(look.text(KeyboardTheme.Part.LETTER),look.accentColor,look.dark());stage.fx=fx;
        ViewGroup middle=row(stage,3),bottom=row(stage,5);if(middle==null||bottom==null)return;
        View space=keyAt(bottom,3),period=keyAt(bottom,4),send=keyAt(bottom,5);
        boolean playful=level==Charakter.PLAYFUL;
        if(playful){
            Charakter.Rhythm rhythm=new Charakter.Rhythm();fx.heat=rhythm;
            int[] taps={0,3,6,2,7,4,1,5};
            for(int i=0;i<taps.length;i++){View key=keyAt(middle,taps[i]);main.postDelayed(()->{rhythm.key(EffectLayer.now());fx.key(key,true,true);},i*90L);}
            main.postDelayed(()->fx.punctuation('.',period),taps.length*90L+120);
            main.postDelayed(()->fx.send(send,true),taps.length*90L+900);
        }else{
            main.postDelayed(()->fx.spark(space),80);
            main.postDelayed(()->fx.send(send,false),760);
        }
    }
    private static ViewGroup row(ViewGroup stage,int index){return index<stage.getChildCount()&&stage.getChildAt(index) instanceof ViewGroup?(ViewGroup)stage.getChildAt(index):null;}
    /** The index-th key (a view with a cap) of a row, skipping spacers. */
    private static View keyAt(ViewGroup row,int index){
        int seen=0;for(int i=0;i<row.getChildCount();i++){View v=row.getChildAt(i);if(v.getBackground()==null)continue;if(seen++==index)return v;}
        return null;
    }
}
