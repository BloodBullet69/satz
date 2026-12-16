package ink.satz;

import android.content.SharedPreferences;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.*;
import android.widget.*;
import java.util.*;
import static ink.satz.Style.*;
import ink.satz.keyboard.R;

/**
 * Settings page "Own design" (Eigenes Design, the maintainer's wish of 2026-12-15): a keyboard design put together from
 * building blocks of the designs. On top the keyboard as it will look; under it one row per block (background, key
 * colours, key form, type, accent), each a row of samples to tap. A tap applies at once. KeyboardTheme.mix keeps every
 * mix readable (a key class that would not read gets a plate, an accent that would not stand out is not offered and
 * gives way to the background's own), and the page says so when keys got a plate. Only ids of designs are stored, as settings.
 */
final class MixPage {
    static final String PAGE="Own design";
    private static final int SAMPLE_W=56,SAMPLE_H=44,DOT=30,RING=2,CAP=30;
    private static final List<String> ACCENTS=Arrays.asList("sage","ice","apricot","lavender","neutral","gold","rose","coral"); // order of R.array.keys_accents
    private static final String[] FAMILIES={"system","system-light","system-medium","serif","mono"};
    private final Settings a;private final SharedPreferences prefs;private final Runnable redraw;private final Random random=new Random();
    MixPage(Settings a,SharedPreferences prefs,Runnable redraw){this.a=a;this.prefs=prefs;this.redraw=redraw;}

    static boolean active(SharedPreferences prefs){return KeyboardTheme.CUSTOM.equals(prefs.getString(KeyboardTheme.PREF_THEME,null));}
    static boolean started(SharedPreferences prefs){return prefs.contains(KeyboardTheme.PREF_MIX_BACK);}
    /** One line naming where the blocks come from, for the design page. */
    static String summary(Settings a,SharedPreferences prefs){
        KeyboardTheme.Mix m=KeyboardTheme.mix(a,prefs);
        return a.getString(R.string.mix_summary,m.back.name(a),m.keys.name(a),m.form.name(a));
    }
    /** The first change starts from the design the keyboard shows: its blocks are written down, then the change. */
    private void start(){
        if(started(prefs))return;
        KeyboardTheme.Mix m=KeyboardTheme.mix(a,prefs);KeyboardTheme.Design d=m.back;KeyboardTheme.Accent accent=m.accent;
        prefs.edit().putString(KeyboardTheme.PREF_MIX_BACK,d.id).putString(KeyboardTheme.PREF_MIX_KEYS,d.id).putString(KeyboardTheme.PREF_MIX_FORM,d.id)
            .putString(KeyboardTheme.PREF_MIX_FONT,d.font.family).putString(KeyboardTheme.PREF_MIX_ACCENT,d.palette.options.isEmpty()?d.id:d.id+":"+accent.id).apply();
    }
    /** The settings as they were when the page opened, so leaving without keeping can put them back; null while no change is pending. */
    private static final String[] WORKING={KeyboardTheme.PREF_THEME,KeyboardTheme.PREF_MIX_BACK,KeyboardTheme.PREF_MIX_KEYS,KeyboardTheme.PREF_MIX_FORM,KeyboardTheme.PREF_MIX_FONT,KeyboardTheme.PREF_MIX_ACCENT};
    private String[] opened;
    private String[] now(){String[] n=new String[WORKING.length];for(int i=0;i<n.length;i++)n[i]=prefs.getString(WORKING[i],null);return n;}
    /** Leaving the page: with changes that are not kept, asks to save or to go back to how it was. Returns true while that question is open; "proceed" then runs once it is answered. */
    /** The page was left another way (the keyboard opened another page, #551): the next visit starts from what is set then. */
    void forget(){opened=null;}
    boolean leave(Kit ui,Runnable proceed){
        if(opened==null||Arrays.equals(opened,now())){opened=null;return false;}
        KeyboardTheme.Saved mine=KeyboardTheme.working(a,prefs,"");for(KeyboardTheme.Saved s:KeyboardTheme.saved(prefs))if(s.same(mine)){opened=null;return false;}
        Kit.Ask ask=ui.ask(a.getString(R.string.mix_leave_title),a.getString(R.string.mix_leave_detail));
        ask.action(a.getString(android.R.string.cancel),Kit.QUIET,null);
        ask.action(a.getString(R.string.mix_leave_discard),Kit.DESTRUCTIVE,()->{
            SharedPreferences.Editor e=prefs.edit();for(int i=0;i<WORKING.length;i++){if(opened[i]==null)e.remove(WORKING[i]);else e.putString(WORKING[i],opened[i]);}
            e.apply();opened=null;proceed.run();
        });
        ask.action(a.getString(R.string.settings_save),Kit.PRIMARY,()->name(ui,KeyboardTheme.saved(prefs),mine,()->{opened=null;proceed.run();}));
        ask.show();return true;
    }
    private void set(String key,String value,View v){
        tick(v);start();prefs.edit().putString(key,value).putString(KeyboardTheme.PREF_THEME,KeyboardTheme.CUSTOM).apply();redraw.run();
    }

    void build(Kit ui,LinearLayout body){
        Theme t=ui.t;if(opened==null)opened=now();
        KeyboardTheme.Mix mix=KeyboardTheme.mix(a,prefs);List<KeyboardTheme.Design> all=KeyboardTheme.all(a);
        ui.subtitle(body,a.getString(R.string.mix_intro));
        LinearLayout card=ui.card(body);
        KeyboardPreview picture=new KeyboardPreview(a,new KeyboardTheme.Look(mix.design,mix.accent));picture.corners(R_INNER);card.addView(picture,Kit.fill());
        if(mix.anyPlated())ui.inlineNotice(card,t.info,a.getString(R.string.mix_plated),a.getString(R.string.mix_plated_detail,mix.keys.name(a),mix.back.name(a)));
        if(started(prefs)&&!active(prefs)){
            LinearLayout actions=ui.column();ui.add(card,actions,GRID_GAP);
            ui.primaryButton(actions,a.getString(R.string.mix_use),()->{prefs.edit().putString(KeyboardTheme.PREF_THEME,KeyboardTheme.CUSTOM).apply();redraw.run();});
        }

        LinearLayout blocks=ui.card(body);
        // Background: every design's own, as it is painted behind the keys.
        LinearLayout row=block(ui,blocks,R.string.mix_back,mix.back.name(a),true);
        for(KeyboardTheme.Design d:all){
            View v=new View(a);v.setBackground(d.palette.background.drawable());
            sample(ui,row,round(v),d.name(a),d==mix.back,x->set(KeyboardTheme.PREF_MIX_BACK,d.id,x));
        }
        // Key colours: one letter key of each design on the chosen background, as the mix would paint it.
        row=block(ui,blocks,R.string.mix_keys,mix.keys.name(a),false);
        for(KeyboardTheme.Design d:all){
            KeyboardTheme.Mix m=KeyboardTheme.mix(mix.back,d,mix.form,mix.design.font,mix.accent);
            sample(ui,row,key(ui,m,true),d.name(a),d==mix.keys,x->set(KeyboardTheme.PREF_MIX_KEYS,d.id,x));
        }
        // Key form: each distinct form once, named after the first design that has it.
        row=block(ui,blocks,R.string.mix_form,mix.form.name(a),false);
        Set<String> seen=new HashSet<>();String mine=signature(mix.form);
        for(KeyboardTheme.Design d:all){
            String s=signature(d);if(!seen.add(s))continue;
            KeyboardTheme.Mix m=KeyboardTheme.mix(mix.back,mix.keys,d,mix.design.font,mix.accent);
            sample(ui,row,key(ui,m,false),d.name(a),s.equals(mine),x->set(KeyboardTheme.PREF_MIX_FORM,d.id,x));
        }
        // Type: the five families a design can use.
        String[] fonts=a.getResources().getStringArray(R.array.mix_fonts);int font=Math.max(0,Arrays.asList(FAMILIES).indexOf(mix.design.font.family));
        row=block(ui,blocks,R.string.mix_font,fonts[font],false);
        for(int i=0;i<FAMILIES.length;i++){
            String family=FAMILIES[i];TextView v=ui.text("Aa",Type.ROW_TITLE,t.textPrimary);v.setGravity(Gravity.CENTER);v.setBackgroundColor(t.surfaceRaised);
            android.graphics.Typeface face=new KeyboardTheme.Font(family,1f).typeface(a);if(face!=null)v.setTypeface(face);
            sample(ui,row,round(v),fonts[i],i==font,x->set(KeyboardTheme.PREF_MIX_FONT,family,x));
        }
        // Accent: every accent of every design that stands out on this background, each colour once.
        row=block(ui,blocks,R.string.mix_accent,null,false);
        Set<Integer> colours=new HashSet<>();String[] accentNames=a.getResources().getStringArray(R.array.keys_accents);
        for(KeyboardTheme.Design d:all){
            List<KeyboardTheme.Accent> options=d.palette.options.isEmpty()?Collections.singletonList(d.palette.accent):d.palette.options;
            for(KeyboardTheme.Accent option:options){
                if(!colours.add(option.color)||!KeyboardTheme.mix(mix.back,mix.keys,mix.form,mix.design.font,option).accentKept)continue;
                String key=d.palette.options.isEmpty()?d.id:d.id+":"+option.id;int named=ACCENTS.indexOf(option.id);
                String say=a.getString(R.string.mix_accent_of,d.name(a));if(!d.palette.options.isEmpty()&&named>=0&&named<accentNames.length)say+=", "+accentNames[named];
                View dot=new View(a);GradientDrawable fill=new GradientDrawable();fill.setShape(GradientDrawable.OVAL);fill.setColor(option.color);dot.setBackground(fill);
                dot(ui,row,dot,say,option.color==mix.accent.color,x->set(KeyboardTheme.PREF_MIX_ACCENT,key,x));
            }
        }
        blocks.setPadding(blocks.getPaddingLeft(),blocks.getPaddingTop(),0,blocks.getPaddingBottom());
        List<KeyboardTheme.Saved> kept=KeyboardTheme.saved(prefs);KeyboardTheme.Saved now=KeyboardTheme.working(a,prefs,"");
        boolean known=false;for(KeyboardTheme.Saved s:kept)known|=s.same(now);
        // Keeping: only a mix that is not kept yet can be kept, so the button is there exactly when it would do something.
        if(!known){
            LinearLayout keep=ui.column();ui.add(card,keep,GRID_GAP);
            // With every place taken the mix can still take the place of a kept one, by its name.
            boolean full=kept.size()>=KeyboardTheme.MIX_SAVED_MAX;
            ui.tonalButton(keep,a.getString(full?R.string.mix_replace:R.string.mix_save),()->name(ui,kept,now,null));
            if(full)ui.caption(card,a.getString(R.string.mix_saved_full,KeyboardTheme.MIX_SAVED_MAX));
        }

        LinearLayout actions=ui.column();ui.add(body,actions,GRID_GAP);
        ui.tonalButton(actions,a.getString(R.string.mix_random),()->{
            start();List<KeyboardTheme.Design> list=KeyboardTheme.all(a);KeyboardTheme.Design b=list.get(random.nextInt(list.size()));
            prefs.edit().putString(KeyboardTheme.PREF_MIX_BACK,b.id).putString(KeyboardTheme.PREF_MIX_KEYS,list.get(random.nextInt(list.size())).id)
                .putString(KeyboardTheme.PREF_MIX_FORM,list.get(random.nextInt(list.size())).id).putString(KeyboardTheme.PREF_MIX_FONT,FAMILIES[random.nextInt(FAMILIES.length)])
                .putString(KeyboardTheme.PREF_MIX_ACCENT,b.id).putString(KeyboardTheme.PREF_THEME,KeyboardTheme.CUSTOM).apply();redraw.run();
        });
        if(!kept.isEmpty()){
            ui.sectionLabel(body,a.getString(R.string.mix_saved_label),kept.size()+" / "+KeyboardTheme.MIX_SAVED_MAX);
            for(int i=0;i<kept.size();i++)ui.add(body,saved(ui,kept,i,kept.get(i).same(now)&&active(prefs)),i==0?GRID_GAP:INLINE_GAP);
        }
        ui.caption(body,a.getString(R.string.mix_footer));
    }
    /** The card that asks for a name. A name that is already there replaces that mix, so a kept design can be updated. */
    private void name(Kit ui,List<KeyboardTheme.Saved> kept,KeyboardTheme.Saved now,Runnable then){
        boolean full=kept.size()>=KeyboardTheme.MIX_SAVED_MAX;
        Kit.Ask ask=ui.ask(a.getString(full?R.string.mix_replace:R.string.mix_save_title),a.getString(full?R.string.mix_replace_detail:R.string.mix_save_detail));
        Set<String> names=new HashSet<>();for(KeyboardTheme.Saved s:kept)names.add(s.name);
        int free=kept.size()+1;while(names.contains(a.getString(R.string.mix_default_name,free)))free++;final int n=free;
        EditText field=ui.field(a.getString(R.string.mix_name));if(!full)field.setText(a.getString(R.string.mix_default_name,n));field.setSingleLine(true);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(KeyboardTheme.MIX_NAME_MAX)});
        ui.add(ask.inset(),field,0);
        ask.action(a.getString(android.R.string.cancel),Kit.QUIET,null);
        ask.action(a.getString(R.string.settings_save),Kit.PRIMARY,()->{
            String typed=field.getText().toString().trim();
            if(full&&!names.contains(typed)){name(ui,kept,now,then);return;} // no place for a new one: ask again
            if(typed.isEmpty())typed=a.getString(R.string.mix_default_name,n); // never the hint "Name": two empty saves must not replace each other (#531)
            List<KeyboardTheme.Saved> next=new ArrayList<>();KeyboardTheme.Saved mine=new KeyboardTheme.Saved(typed,now.back,now.keys,now.form,now.font,now.accent);boolean replaced=false;
            for(KeyboardTheme.Saved s:kept){if(s.name.equals(typed)){next.add(mine);replaced=true;}else next.add(s);}
            if(!replaced)next.add(mine);
            start();KeyboardTheme.keep(prefs,next);if(then!=null)then.run();else redraw.run(); // keeping only keeps: a ready-made design in use stays until "use" (#530)
        });
        ask.typing(field).show();if(!full)field.selectAll();
    }
    /** A kept mix: one of its keys on its background, its name and where its blocks come from; a tap uses it, the cross removes it after a question. */
    private LinearLayout saved(Kit ui,List<KeyboardTheme.Saved> kept,int index,boolean on){
        Theme t=ui.t;KeyboardTheme.Saved s=kept.get(index);KeyboardTheme.Mix m=KeyboardTheme.mix(a,s);
        LinearLayout row=ui.line();row.setPadding(ui.d(GRID_GAP),ui.d(GRID_GAP),0,ui.d(GRID_GAP));
        row.addView(key(ui,m,true),new LinearLayout.LayoutParams(ui.d(SAMPLE_W),ui.d(SAMPLE_H)));
        LinearLayout captions=ui.column();LinearLayout.LayoutParams cl=new LinearLayout.LayoutParams(0,-2,1);cl.setMarginStart(ui.d(ICON_TO_TEXT));row.addView(captions,cl);
        TextView name=ui.text(s.name,Type.ROW_TITLE,t.textPrimary);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);captions.addView(name);
        TextView detail=ui.text(a.getString(R.string.mix_summary,m.back.name(a),m.keys.name(a),m.form.name(a)),Type.BODY_SMALL,t.textSecondary);
        LinearLayout.LayoutParams dl=Kit.fill();dl.topMargin=ui.d(STACK_TIGHT);captions.addView(detail,dl);
        FrameLayout remove=new FrameLayout(a);remove.addView(ui.icon(R.drawable.ic_lucide_x,ICON_INLINE,t.textSecondary),new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER));
        remove.setContentDescription(a.getString(R.string.mix_delete_named,s.name));remove.setBackground(pressable(a,0,R_FULL));
        remove.setOnClickListener(v->{
            Kit.Ask ask=ui.ask(a.getString(R.string.mix_delete_title,s.name),a.getString(R.string.mix_delete_detail));
            ask.action(a.getString(android.R.string.cancel),Kit.QUIET,null);
            ask.action(a.getString(R.string.settings_remove),Kit.DESTRUCTIVE,()->{List<KeyboardTheme.Saved> next=new ArrayList<>(kept);next.remove(index);KeyboardTheme.keep(prefs,next);redraw.run();});
            ask.show();
        });
        row.addView(remove,new LinearLayout.LayoutParams(ui.d(TOUCH_MIN),ui.d(TOUCH_MIN)));
        android.graphics.drawable.RippleDrawable face=(android.graphics.drawable.RippleDrawable)pressable(a,t.surface,R_TILE+4);
        if(on)((GradientDrawable)face.getDrawable(0)).setStroke(ui.d(RING),t.accent);row.setBackground(face);
        row.setSelected(on);if(Build.VERSION.SDK_INT>=30&&on)row.setStateDescription(a.getString(R.string.design_selected));
        row.setClickable(true);row.setFocusable(true);
        row.setOnClickListener(v->{if(on)return;tick(v);KeyboardTheme.use(prefs,s);redraw.run();});
        return row;
    }

    /** Title of a block with the chosen name beside it, and the row its samples stand in (scrolls sideways). */
    private LinearLayout block(Kit ui,LinearLayout parent,int title,String chosen,boolean first){
        // With large type the chosen name goes under the title, whole, instead of being cut beside it (#529).
        Theme t=ui.t;boolean stack=a.getResources().getConfiguration().fontScale>=1.3f;LinearLayout head=stack?ui.column():ui.line();ui.add(parent,head,first?0:SECTION_GAP);
        TextView name=ui.text(a.getString(title),Type.ROW_TITLE,t.textPrimary);name.setAccessibilityHeading(true);head.addView(name);
        if(chosen!=null){TextView value=ui.text(chosen,Type.BODY,t.textSecondary);
            LinearLayout.LayoutParams lp;if(stack){lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=ui.d(STACK_TIGHT);}else{value.setSingleLine(true);value.setEllipsize(android.text.TextUtils.TruncateAt.END);lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMarginStart(ui.d(INLINE_GAP));}
            lp.setMarginEnd(ui.d(CARD_PAD));head.addView(value,lp);}
        HorizontalScrollView scroll=new HorizontalScrollView(a);scroll.setHorizontalScrollBarEnabled(false);scroll.setClipToPadding(false);scroll.setPadding(0,0,ui.d(CARD_PAD),0);
        LinearLayout row=ui.line();scroll.addView(row);ui.add(parent,scroll,GRID_GAP);
        return row;
    }
    /** A sample in its ring: the chosen one wears the app's accent. The ring keeps a gap, so it shows on any sample. */
    private void sample(Kit ui,LinearLayout row,View inner,String name,boolean on,View.OnClickListener tap){
        frame(ui,row,inner,name,on,tap,SAMPLE_W,SAMPLE_H,R_TILE,false);
    }
    private void dot(Kit ui,LinearLayout row,View inner,String name,boolean on,View.OnClickListener tap){
        frame(ui,row,inner,name,on,tap,DOT,DOT,R_FULL,true);
    }
    private void frame(Kit ui,LinearLayout row,View inner,String name,boolean on,View.OnClickListener tap,int w,int h,int radius,boolean oval){
        Theme t=ui.t;int pad=ui.d(RING*2);FrameLayout holder=new FrameLayout(a);holder.setPadding(pad,pad,pad,pad);
        GradientDrawable ring=new GradientDrawable();ring.setColor(0);if(oval)ring.setShape(GradientDrawable.OVAL);else ring.setCornerRadius(ui.d(radius)+pad);
        if(on)ring.setStroke(ui.d(RING),t.accent);holder.setBackground(ring);
        holder.addView(inner,new FrameLayout.LayoutParams(ui.d(w),ui.d(h)));
        holder.setContentDescription(name);holder.setSelected(on);holder.setFocusable(true);holder.setClickable(true);
        if(Build.VERSION.SDK_INT>=30&&on)holder.setStateDescription(a.getString(R.string.design_selected));
        holder.setOnClickListener(x->{if(!on)tap.onClick(x);});pressScale(holder);
        // The touch target is at least TOUCH_MIN high, whatever the sample's size.
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);if(row.getChildCount()>0)lp.setMarginStart(ui.d(oval?INLINE_GAP:STACK_TIGHT));
        holder.setMinimumHeight(ui.d(TOUCH_MIN));holder.setMinimumWidth(ui.d(TOUCH_MIN));row.addView(holder,lp);
        // The chosen sample is in view when the page opens or is drawn again, one sample of what comes before it still showing.
        if(on)row.post(()->{if(row.getParent() instanceof HorizontalScrollView)((HorizontalScrollView)row.getParent()).scrollTo(Math.max(0,holder.getLeft()-ui.d(SAMPLE_W)),0);});
        if(oval){FrameLayout.LayoutParams in=(FrameLayout.LayoutParams)inner.getLayoutParams();in.gravity=Gravity.CENTER;}
    }
    private View round(View v){
        final int r=Style.dp(a,R_TILE);v.setClipToOutline(true);
        v.setOutlineProvider(new ViewOutlineProvider(){@Override public void getOutline(View view,Outline o){o.setRoundRect(0,0,view.getWidth(),view.getHeight(),r);}});
        return v;
    }
    /** One letter key of a mix on its background: with the letter for key colours, without for the form. */
    private View key(Kit ui,KeyboardTheme.Mix m,boolean letter){
        KeyboardTheme.Look look=new KeyboardTheme.Look(m.design,m.accent);KeyboardTheme.Part part=KeyboardTheme.Part.LETTER;
        FrameLayout back=new FrameLayout(a);back.setBackground(look.backdrop());
        TextView cap=new TextView(a);cap.setText(letter?"a":"");cap.setGravity(Gravity.CENTER);cap.setTextColor(look.text(part));cap.setTextSize(TypedValueSp(),Type.ROW_TITLE.size);
        android.graphics.Typeface face=look.typeface(a);if(face!=null)cap.setTypeface(face);cap.setIncludeFontPadding(false);
        GradientDrawable shape=new GradientDrawable();shape.setCornerRadius(ui.d(Math.round(Math.min(look.radius(part),CAP/2f))));
        shape.setColor(look.paintsFill(part)?look.fill(part):0);
        if(look.f.border[part.ordinal()])shape.setStroke(Math.max(1,ui.d(Math.round(look.f.borderWidth))),look.border(part));
        else if(!look.paintsFill(part)&&!letter)shape.setStroke(1,KeyboardTheme.withAlpha(look.text(part),.28f)); // a form without cap: its place, faintly
        cap.setBackground(shape);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(ui.d(CAP),ui.d(CAP+4));lp.gravity=Gravity.CENTER;back.addView(cap,lp);
        return round(back);
    }
    private static int TypedValueSp(){return android.util.TypedValue.COMPLEX_UNIT_SP;}
    private static String signature(KeyboardTheme.Design d){
        KeyboardTheme.Form f=d.form;int l=KeyboardTheme.Part.LETTER.ordinal(),s=KeyboardTheme.Part.SPACE.ordinal();
        return f.radius+"/"+f.gapH+"/"+f.gapV+"/"+f.borderWidth+"/"+f.edgeHeight+"/"+f.hintTop+"/"+f.fill[l]+f.border[l]+f.edge[l]+"/"+f.pill[s]+f.fill[s];
    }
}
