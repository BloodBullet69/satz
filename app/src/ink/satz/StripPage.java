package ink.satz;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.*;
import android.widget.*;
import static ink.satz.Style.*;
import ink.satz.keyboard.R;

/**
 * Settings page "Strip design" (Leiste, the maintainer's choice of 2026-12-11, DECISIONS.md): how the strip above the keys is drawn.
 * On top the keyboard in the chosen design with words in the strip, and the strip with its tools; then four presets
 * (Classic as always, Black, Capsule, Plain) as small strips to tap, and under "Customise" each building block on its own:
 * what the strip stands on with tools and with words, the hairline, the first word and the dictation key. Classic is the
 * default and draws the strip exactly as before. Reached from the page "Design" and from the strip editor's design sign.
 */
final class StripPage {
    static final String PAGE="Strip design";
    private final Settings a;private final SharedPreferences prefs;private final Runnable redraw;
    /** "Customise" stays open while the page is drawn again after a change made in it. */
    private boolean open;

    StripPage(Settings a,SharedPreferences prefs,Runnable redraw){this.a=a;this.prefs=prefs;this.redraw=redraw;}

    /** Name of the chosen preset, or "Custom", for the row that leads here. */
    static String chosen(Context c,SharedPreferences prefs){
        int i=StripStyle.preset(prefs);return i<0?c.getString(R.string.strip_custom):c.getResources().getStringArray(R.array.strip_presets)[i];
    }

    void build(Kit ui,LinearLayout body){
        Theme t=ui.t;KeyboardTheme.Look look=KeyboardTheme.current(a,prefs);StripStyle style=StripStyle.of(prefs);
        LinearLayout card=ui.card(body);
        KeyboardPreview words=new KeyboardPreview(a,look,style,false,false);words.corners(R_INNER);card.addView(words,Kit.fill());
        KeyboardPreview tools=new KeyboardPreview(a,look,style,true,true);tools.corners(R_SMALL);ui.add(card,tools,GRID_GAP);
        ui.caption(card,a.getString(R.string.strip_preview));
        if(style.blackRefused(look))ui.inlineNotice(card,t.warning,a.getString(R.string.strip_black_refused),a.getString(R.string.strip_black_refused_detail));

        ui.sectionLabel(body,a.getString(R.string.strip_presets_label));
        String[] names=a.getResources().getStringArray(R.array.strip_presets),descs=a.getResources().getStringArray(R.array.strip_preset_descriptions);
        int chosen=StripStyle.preset(prefs);
        // One under the other, each strip at its full width, so the four can be told apart at a glance.
        for(int j=0;j<names.length;j++)ui.add(body,tile(ui,look,j,names[j],descs[j],j==chosen),j==0?GRID_GAP:INLINE_GAP);

        LinearLayout group=ui.settingsGroup(body);
        LinearLayout inner=ui.disclosure(group,R.drawable.ic_lucide_sliders_horizontal,a.getString(R.string.strip_customise),chosen<0?a.getString(R.string.strip_custom):null,open||chosen<0,state->open=state);
        String[] values=StripStyle.values(prefs);
        int[] titles={R.string.strip_tools_back,R.string.strip_words_back,R.string.strip_line,R.string.strip_lead,R.string.strip_voice};
        int[] labels={R.array.strip_backs,R.array.strip_backs,R.array.strip_lines,R.array.strip_leads,R.array.strip_voices};
        boolean voice=VoiceModel.available(a)||VoiceDraft.file(a).exists();
        for(int k=0;k<StripStyle.KEYS.length;k++){
            if(k==4&&!voice)continue; // no dictation key without the speech model
            String key=StripStyle.KEYS[k];String[] options=StripStyle.VALUES[k];
            ui.add(inner,ui.text(a.getString(titles[k]),Type.ROW_TITLE,t.textPrimary),k==0?GRID_GAP:SECTION_GAP);
            chips(ui,inner,a.getResources().getStringArray(labels[k]),java.util.Arrays.asList(options).indexOf(values[k]),i->{open=true;StripStyle.set(prefs,key,options[i]);redraw.run();});
        }
        inner.setPadding(inner.getPaddingLeft(),inner.getPaddingTop(),inner.getPaddingRight(),ui.d(CARD_PAD));
        ui.caption(body,a.getString(R.string.strip_footer));
    }

    /** A preset as a tile: its strip in the keyboard's design, its name and one line on it; the chosen one is ringed. */
    private LinearLayout tile(Kit ui,KeyboardTheme.Look look,int index,String name,String desc,boolean on){
        Theme t=ui.t;LinearLayout tile=ui.column();tile.setPadding(ui.d(GRID_GAP),ui.d(GRID_GAP),ui.d(GRID_GAP),ui.d(GRID_GAP));
        SharedPreferences.Editor sample=new Sample();StripStyle.preset(sample,index);
        KeyboardPreview strip=new KeyboardPreview(a,look,((Sample)sample).style(),false,true);strip.corners(R_SMALL);tile.addView(strip,Kit.fill());
        LinearLayout.LayoutParams lp=Kit.fill();lp.topMargin=ui.d(INLINE_GAP);
        TextView title=ui.text(name,Type.ROW_TITLE,t.textPrimary);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);tile.addView(title,lp);
        TextView detail=ui.text(desc,Type.BODY_SMALL,t.textSecondary);LinearLayout.LayoutParams dl=Kit.fill();dl.topMargin=ui.d(STACK_TIGHT);tile.addView(detail,dl);
        android.graphics.drawable.RippleDrawable face=(android.graphics.drawable.RippleDrawable)pressable(a,t.surface,R_TILE+4);
        if(on)((GradientDrawable)face.getDrawable(0)).setStroke(ui.d(2),t.accent);tile.setBackground(face);
        tile.setSelected(on);if(Build.VERSION.SDK_INT>=30&&on)tile.setStateDescription(a.getString(R.string.design_selected));
        tile.setContentDescription(name+". "+desc);tile.setClickable(true);tile.setFocusable(true);pressScale(tile);
        tile.setOnClickListener(v->{if(on)return;tick(v);SharedPreferences.Editor e=prefs.edit();StripStyle.preset(e,index);e.apply();redraw.run();});
        return tile;
    }
    /** A row of choices as chips (as on the page "Swipe trail"); a tap chooses at once. */
    private void chips(Kit ui,LinearLayout parent,String[] names,int chosen,java.util.function.IntConsumer choose){
        Theme t=ui.t;HorizontalScrollView scroll=new HorizontalScrollView(a);scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row=ui.line();scroll.addView(row);ui.add(parent,scroll,INLINE_GAP);
        for(int i=0;i<names.length;i++){
            boolean on=i==chosen;int index=i;
            TextView v=ui.text(names[i],Type.LABEL,on?t.textOnAccent:t.textSecondary);v.setGravity(Gravity.CENTER);v.setPadding(ui.d(CHIP_PAD_H),0,ui.d(CHIP_PAD_H),0);
            v.setMinHeight(ui.d(CHIP_H));v.setBackground(pressable(a,on?t.accent:t.surfaceRaised,R_FULL));v.setSelected(on);
            if(Build.VERSION.SDK_INT>=30&&on)v.setStateDescription(a.getString(R.string.design_selected));
            v.setOnClickListener(x->{if(index==chosen)return;tick(x);choose.accept(index);});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,ui.d(CHIP_H));if(i>0)lp.setMarginStart(ui.d(INLINE_GAP));row.addView(v,lp);
        }
    }
    /** An editor that only collects strings, to draw a preset's strip without storing it. */
    private static final class Sample implements SharedPreferences.Editor,SharedPreferences{
        private final java.util.Map<String,Object> m=new java.util.HashMap<>();
        StripStyle style(){return StripStyle.of(this);}
        @Override public SharedPreferences.Editor putString(String k,String v){m.put(k,v);return this;}
        @Override public SharedPreferences.Editor putStringSet(String k,java.util.Set<String> v){return this;}
        @Override public SharedPreferences.Editor putInt(String k,int v){return this;}
        @Override public SharedPreferences.Editor putLong(String k,long v){return this;}
        @Override public SharedPreferences.Editor putFloat(String k,float v){return this;}
        @Override public SharedPreferences.Editor putBoolean(String k,boolean v){return this;}
        @Override public SharedPreferences.Editor remove(String k){m.remove(k);return this;}
        @Override public SharedPreferences.Editor clear(){m.clear();return this;}
        @Override public boolean commit(){return true;}
        @Override public void apply(){}
        @Override public java.util.Map<String,?> getAll(){return m;}
        @Override public String getString(String k,String d){Object v=m.get(k);return v instanceof String?(String)v:d;}
        @Override public java.util.Set<String> getStringSet(String k,java.util.Set<String> d){return d;}
        @Override public int getInt(String k,int d){return d;}
        @Override public long getLong(String k,long d){return d;}
        @Override public float getFloat(String k,float d){return d;}
        @Override public boolean getBoolean(String k,boolean d){return d;}
        @Override public boolean contains(String k){return m.containsKey(k);}
        @Override public SharedPreferences.Editor edit(){return this;}
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){}
    }
}
