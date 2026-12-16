package ink.satz;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.*;
import static ink.satz.Style.*;
import ink.satz.keyboard.R;

/**
 * Settings page "Design" (the design browser): the current design large, its
 * accent and the pair switch where the design offers them, filter chips by group and a grid of tiles. Every tile is a
 * small keyboard drawn by KeyboardPreview, and a tap chooses it at once. "Zum Ausprobieren" turns the page into a
 * writing field with a row of tiles above the real keyboard, which changes with each tile (SatzIME listens to the
 * setting). What is typed there stays in this page and is never stored.
 */
final class DesignPage {
    private final Settings a;private final SharedPreferences prefs;private final Runnable redraw;
    /** Chosen filter chip (null = all), whether the page is in its try-out form, and the text of the try field (memory only). */
    private String filter;boolean trying;private CharSequence typed="";
    private Kit ui;private FrameLayout overlay;private ViewTreeObserver.OnGlobalLayoutListener keyboardWatch;private boolean keyboardSeen;private long settleUntil;
    private final List<View> tiles=new ArrayList<>();
    static final String[] GROUPS={"schlicht","farbe","verlauf","charakter"};

    /** The card "Charakter" under the browser. */
    final CharakterCard charakter;
    /** Opens the page "Charakter" (Settings); the stepper lives there, not on this page (maintainer's wish of 2026-12-04). */
    Runnable charakterPage;
    /** Opens the page "Swipe trail" (Settings); shown while swipe typing is on. */
    Runnable swipeTrailPage;
    /** Opens the page "Strip design" (StripPage). */
    Runnable stripPage;
    /** Opens the page "Own design" (MixPage). */
    Runnable mixPage;
    DesignPage(Settings a,SharedPreferences prefs,Runnable redraw){this.a=a;this.prefs=prefs;this.redraw=redraw;charakter=new CharakterCard(a,prefs,redraw);}

    void build(Kit ui,LinearLayout body){
        this.ui=ui;tiles.clear();detach();
        if(trying)tryOut(body);else browse(body);
    }
    /** The page is left or rebuilt: the overlay and the keyboard watch go with it. */
    void detach(){
        pickPicture=null;pickChanged=null;charakter.detach();
        if(overlay!=null&&overlay.getParent()!=null)((ViewGroup)overlay.getParent()).removeView(overlay);overlay=null;
        if(keyboardWatch!=null){a.getWindow().getDecorView().getViewTreeObserver().removeOnGlobalLayoutListener(keyboardWatch);keyboardWatch=null;}
    }
    /** Back on the try-out form returns to browsing instead of leaving the page. */
    boolean back(){if(!trying)return false;stopTrying();return true;}
    /** The screen turned or the system changed between light and dark: the page is drawn again, and while trying out
     * the keyboard may hide for a moment during that, which must not end trying. */
    void configured(){keyboardSeen=false;settleUntil=android.os.SystemClock.uptimeMillis()+SETTLE_MS;}
    private static final long SETTLE_MS=1500;

    // ---- browsing ---------------------------------------------------------------------------------

    private void browse(LinearLayout body){
        Theme t=ui.t;KeyboardTheme.Design shown=KeyboardTheme.shown(a,prefs);KeyboardTheme.Look look=KeyboardTheme.current(a,prefs);
        ui.subtitle(body,a.getString(R.string.design_intro));
        LinearLayout hero=ui.card(body);
        FrameLayout frame=new FrameLayout(a);hero.addView(frame,Kit.fill());
        KeyboardPreview picture=new KeyboardPreview(a,look);picture.corners(R_INNER);frame.addView(picture,new FrameLayout.LayoutParams(-1,-2));
        List<KeyboardTheme.Design> all=KeyboardTheme.all(a);// A design of one's own is none of the ready-made ones: no dot is lit, and a swipe goes to the first or the last of them.
        int at=MixPage.active(prefs)?-1:0;for(int i=0;i<all.size();i++)if(all.get(i).id.equals(shown.id))at=i;
        gestures(picture,all,at);
        // DESIGN-TODO: Kit has no page indicator; these dots are the simplest one (position of the design among all).
        Dots dots=new Dots(a,all.size(),at,t.accent,t.outlineEmphasis);ui.add(hero,dots,10);
        legend(hero,shown);
        if(!prefs.getBoolean(GUIDE_SEEN,false))frame.addView(new Guide(a,picture,t),new FrameLayout.LayoutParams(-1,-1));
        TextView name=ui.text(shown.name(a),Type.HERO_TITLE,t.textPrimary);name.setAccessibilityHeading(true);ui.add(hero,name,16);
        boolean own=MixPage.active(prefs);
        ui.add(hero,ui.text(own?MixPage.summary(a,prefs):shown.description(a),Type.BODY,t.textSecondary),STACK_TIGHT);
        if(!shown.palette.options.isEmpty())accents(hero,shown,look);
        KeyboardTheme.Design chosen=KeyboardTheme.design(a,prefs.getString(KeyboardTheme.PREF_THEME,KeyboardTheme.defaultId(a)));
        if(chosen.pair!=null&&!MixPage.active(prefs)){
            KeyboardTheme.Design other=KeyboardTheme.design(a,chosen.pair),light=chosen.dark()?other:chosen,dark=chosen.dark()?chosen:other;
            LinearLayout group=ui.column();ui.add(hero,group,8);
            ui.switchRow(group,0,a.getString(R.string.design_follow_system),a.getString(R.string.design_follow_detail,light.name(a),dark.name(a)),
                prefs.getBoolean(KeyboardTheme.PREF_SYSTEM,false),on->{prefs.edit().putBoolean(KeyboardTheme.PREF_SYSTEM,on).apply();redraw.run();});
            ((View)group.getChildAt(0)).setPadding(0,ui.d(12),0,ui.d(4));
        }
        if(charakterPage!=null){
            String[] levels=a.getResources().getStringArray(R.array.charakter_levels);
            LinearLayout more=ui.settingsGroup(body);ui.navRow(more,R.drawable.ic_lucide_sparkles,a.getString(R.string.charakter_title),levels[Charakter.level(prefs)],charakterPage);
            if(stripPage!=null)ui.navRow(more,R.drawable.ic_lucide_palette,a.getString(R.string.strip_title),StripPage.chosen(a,prefs),stripPage);
            if(swipeTrailPage!=null&&SwipeTrailPage.offered(a,prefs))ui.navRow(more,R.drawable.ic_lucide_waypoints,a.getString(R.string.swipe_trail_title),SwipeTrailPage.chosen(a,prefs),swipeTrailPage);
        }
        if(mixPage!=null){
            // The design of one's own stands before the ready-made ones, as its own entry: a row, not a tile among them.
            LinearLayout mine=ui.settingsGroup(body);
            LinearLayout entry=ui.navRow(mine,R.drawable.ic_lucide_sliders_horizontal,a.getString(R.string.mix_title),a.getString(own?R.string.mix_entry_active:MixPage.started(prefs)?R.string.mix_entry_saved:R.string.mix_entry),mixPage);
            if(own){GradientDrawable ring=new GradientDrawable();ring.setColor(0);ring.setCornerRadius(ui.d(R_CARD));ring.setStroke(ui.d(2),t.accent);mine.setForeground(ring);}
            ui.sectionLabel(body,a.getString(R.string.design_ready),String.valueOf(all.size()));
        }
        chips(body);
        List<KeyboardTheme.Design> list=new ArrayList<>();
        for(KeyboardTheme.Design d:KeyboardTheme.all(a))if(filter==null||filter.equals(d.group))list.add(d);
        LinearLayout grid=ui.column();ui.add(body,grid,12);
        for(int i=0;i<list.size();i+=2){
            LinearLayout line=ui.line();line.setGravity(Gravity.TOP);if(i>0){LinearLayout.LayoutParams lp=Kit.fill();lp.topMargin=ui.d(GRID_GAP);grid.addView(line,lp);}else grid.addView(line,Kit.fill());
            for(int j=i;j<i+2;j++){
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);if(j>i)lp.setMarginStart(ui.d(GRID_GAP));
                if(j<list.size())line.addView(tile(list.get(j),shown,false),lp);else line.addView(new View(a),lp);
            }
        }
        // Room under the last tiles for the try field that floats over the page.
        body.setPadding(body.getPaddingLeft(),body.getPaddingTop(),body.getPaddingRight(),body.getPaddingBottom()+ui.d(TRY_ROOM));
        LinearLayout bar=floating(true);
        TextView field=ui.text(a.getString(R.string.design_try),Type.BODY,t.textSecondary);field.setPadding(ui.d(20),0,ui.d(20),0);
        field.setBackground(pressable(a,t.surfaceRaised,R_FULL));field.setMinHeight(ui.d(BUTTON_H));field.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        field.setOnClickListener(v->startTrying());bar.addView(field,Kit.fill());
    }
    /**
     * The big picture answers three gestures (maintainer, 2026-12-11): sideways across the keys steps to the next or previous design
     * in the order of the grid, sideways across the strip to the next or previous strip preset, and a tap on the dictation key
     * to its next look. Up and down still scroll the page; TalkBack gets the same as actions. The first gesture, like a tap on
     * the guide, puts the guide away for good.
     */
    private void gestures(KeyboardPreview picture,List<KeyboardTheme.Design> all,int here){
        final int slop=android.view.ViewConfiguration.get(a).getScaledTouchSlop();final float[] down=new float[2];final boolean[] mine={false};
        Runnable next=()->{seen();choose(all.get((here+1)%all.size()),picture);},previous=()->{seen();choose(all.get(here<0?all.size()-1:(here-1+all.size())%all.size()),picture);};
        picture.setOnTouchListener((v,e)->{
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:down[0]=e.getX();down[1]=e.getY();mine[0]=false;return true;
                case MotionEvent.ACTION_MOVE:{float dx=e.getX()-down[0],dy=e.getY()-down[1];
                    if(!mine[0]&&Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*SWIPE_SLANT){mine[0]=true;v.getParent().requestDisallowInterceptTouchEvent(true);}return true;}
                case MotionEvent.ACTION_UP:{float dx=e.getX()-down[0],dy=e.getY()-down[1];boolean swipe=mine[0]&&Math.abs(dx)>v.getWidth()*SWIPE_SHARE;mine[0]=false;
                    boolean onStrip=down[1]<=picture.stripArea().bottom;android.graphics.RectF mic=picture.micArea();
                    if(swipe&&onStrip)strip(dx<0?1:-1,v);
                    else if(swipe)(dx<0?next:previous).run();
                    else if(Math.abs(dx)<slop&&Math.abs(dy)<slop&&mic!=null&&mic.contains(down[0],down[1]))voice(v);
                    return true;}
                case MotionEvent.ACTION_CANCEL:mine[0]=false;return true;
                default:return false;
            }
        });
        picture.setContentDescription(here<0?a.getString(R.string.mix_title):all.get(here).name(a));
        boolean mic=VoiceModel.available(a)||VoiceDraft.file(a).exists();
        picture.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){
                super.onInitializeAccessibilityNodeInfo(host,info);
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.design_next,a.getString(R.string.design_next)));
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.design_previous,a.getString(R.string.design_previous)));
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.design_strip_next,a.getString(R.string.design_strip_next)));
                if(mic)info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.design_voice_next,a.getString(R.string.design_voice_next)));
            }
            @Override public boolean performAccessibilityAction(View host,int action,android.os.Bundle args){
                if(action==R.id.design_next){next.run();return true;}if(action==R.id.design_previous){previous.run();return true;}
                if(action==R.id.design_strip_next){strip(1,host);return true;}if(action==R.id.design_voice_next&&mic){voice(host);return true;}
                return super.performAccessibilityAction(host,action,args);
            }
        });
    }
    /** The next (step 1) or previous strip preset; a strip mixed by hand starts again at the default. */
    private void strip(int step,View v){
        int i=StripStyle.preset(prefs),n=StripStyle.PRESETS.length,to=i<0?StripStyle.DEFAULT:(i+step+n)%n;
        tick(v);seen();SharedPreferences.Editor e=prefs.edit();StripStyle.preset(e,to);e.apply();redraw.run();
    }
    /** The dictation key's next look (Classic, Light, Quiet), the rest of the strip unchanged. */
    private void voice(View v){
        String[] looks=StripStyle.VALUES[4];int i=Arrays.asList(looks).indexOf(StripStyle.of(prefs).voice);
        tick(v);seen();StripStyle.set(prefs,StripStyle.VOICE,looks[(i+1)%looks.length]);redraw.run();
    }
    /** The three gestures, always in view under the picture, each with what it changes now. */
    private void legend(LinearLayout hero,KeyboardTheme.Design shown){
        LinearLayout box=ui.column();ui.add(hero,box,12);
        legendLine(box,R.string.design_swipe_keys,shown.name(a));
        legendLine(box,R.string.design_swipe_strip,StripPage.chosen(a,prefs));
        if(VoiceModel.available(a)||VoiceDraft.file(a).exists()){
            String[] names=a.getResources().getStringArray(R.array.strip_voices);int i=Arrays.asList(StripStyle.VALUES[4]).indexOf(StripStyle.of(prefs).voice);
            legendLine(box,R.string.design_tap_mic,names[Math.max(0,i)]);
        }
    }
    private void legendLine(LinearLayout box,int what,String now){
        LinearLayout line=ui.line();if(box.getChildCount()>0){LinearLayout.LayoutParams lp=Kit.fill();lp.topMargin=ui.d(4);box.addView(line,lp);}else box.addView(line,Kit.fill());
        line.addView(ui.text(a.getString(what),Type.BODY_SMALL,ui.t.textSecondary),new LinearLayout.LayoutParams(0,-2,1));
        line.addView(ui.text(now,Type.LABEL,ui.t.textPrimary));
    }
    static final String GUIDE_SEEN="designGuideSeen";
    private void seen(){if(!prefs.getBoolean(GUIDE_SEEN,false))prefs.edit().putBoolean(GUIDE_SEEN,true).apply();}
    /** A swipe counts past this share of the picture's width, and only when it runs this much more sideways than up or down. */
    private static final float SWIPE_SHARE=.18f,SWIPE_SLANT=1.5f;

    /** Where the shown design stands among all: one dot each, the shown one in the accent. */
    private static final class Dots extends View{
        private final int count,at,on,off;private final android.graphics.Paint p=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Dots(Context c,int count,int at,int on,int off){super(c);this.count=count;this.at=at;this.on=on;this.off=off;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onMeasure(int w,int h){setMeasuredDimension(MeasureSpec.getSize(w),dp(getContext(),DESIGN_DOT));}
        @Override protected void onDraw(android.graphics.Canvas c){
            float d=dp(getContext(),DESIGN_DOT),g=dp(getContext(),DESIGN_DOT_GAP),step=Math.min(d+g,getWidth()/(float)Math.max(1,count)),x=(getWidth()-step*(count-1))/2f;
            for(int i=0;i<count;i++){p.setColor(i==at?on:off);c.drawCircle(x+i*step,d/2,d/2,p);}
        }
    }
    /**
     * Shown over the picture until the first gesture or a tap on it: the strip and the dictation key outlined, arrows at the
     * sides of the keys, and what each gesture does.
     */
    private final class Guide extends View{
        private final KeyboardPreview picture;private final Theme t;
        private final android.graphics.Paint line=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),fill=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),text=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Guide(Context c,KeyboardPreview picture,Theme t){
            super(c);this.picture=picture;this.t=t;
            line.setStyle(android.graphics.Paint.Style.STROKE);line.setStrokeWidth(dp(c,COACH_STROKE));line.setColor(t.accent);
            text.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,COACH_TEXT_SP,c.getResources().getDisplayMetrics()));text.setTypeface(Style.sans(c,500));text.setColor(t.textPrimary);
            setContentDescription(c.getString(R.string.design_coach_keys)+". "+c.getString(R.string.design_coach_strip)+". "+c.getString(R.string.design_coach_close));
            setOnClickListener(v->{seen();if(getParent()!=null)((ViewGroup)getParent()).removeView(this);});
        }
        @Override protected void onDraw(android.graphics.Canvas c){
            Context x=getContext();float r=dp(x,R_INNER);
            fill.setColor(COACH_DIM);c.drawRoundRect(0,0,picture.getWidth(),picture.getHeight(),r,r,fill);
            android.graphics.RectF strip=picture.stripArea(),mic=picture.micArea();float in=dp(x,COACH_STROKE)*2,radius=strip.height()/2-in;
            android.graphics.RectF band=new android.graphics.RectF(strip.left+in,strip.top+in,(mic!=null?mic.left:strip.right)-in,strip.bottom-in);
            c.drawRoundRect(band,radius,radius,line);
            if(mic!=null){float m=Math.min(mic.width(),mic.height())/2-in;c.drawCircle(mic.centerX(),mic.centerY(),m,line);}
            float mid=(strip.bottom+picture.getHeight())/2f,a=dp(x,COACH_ARROW),side=dp(x,COACH_ARROW)+in;
            arrow(c,side,mid,a,-1);arrow(c,picture.getWidth()-side,mid,a,1);
            float gap=dp(x,COACH_GAP);
            pill(c,x.getString(R.string.design_coach_strip),band.left,strip.bottom+gap,false);
            if(mic!=null)pill(c,x.getString(R.string.design_coach_mic),mic.right-in,strip.bottom+gap+pillHeight()+gap,true);
            pill(c,x.getString(R.string.design_coach_keys),picture.getWidth()/2f-text.measureText(x.getString(R.string.design_coach_keys))/2f-dp(x,COACH_PAD_H),mid-pillHeight()/2f,false);
            String close=x.getString(R.string.design_coach_close);text.setColor(t.textSecondary);line.setAlpha(0);
            pill(c,close,picture.getWidth()/2f-text.measureText(close)/2f-dp(x,COACH_PAD_H),picture.getHeight()-gap-pillHeight(),false);
            line.setColor(t.accent);text.setColor(t.textPrimary);
        }
        private float pillHeight(){return text.getTextSize()+dp(getContext(),COACH_PAD_V)*2;}
        private void pill(android.graphics.Canvas c,String s,float x,float y,boolean fromRight){
            float h=pillHeight(),w=text.measureText(s)+dp(getContext(),COACH_PAD_H)*2;if(fromRight)x-=w;
            android.graphics.RectF box=new android.graphics.RectF(x,y,x+w,y+h);fill.setColor(t.surface);c.drawRoundRect(box,h/2,h/2,fill);c.drawRoundRect(box,h/2,h/2,line);
            android.graphics.Paint.FontMetrics f=text.getFontMetrics();c.drawText(s,x+dp(getContext(),COACH_PAD_H),y+h/2-(f.ascent+f.descent)/2,text);
        }
        private void arrow(android.graphics.Canvas c,float cx,float cy,float size,int dir){
            android.graphics.Path p=new android.graphics.Path();p.moveTo(cx-dir*size/3,cy-size/2);p.lineTo(cx+dir*size/3,cy);p.lineTo(cx-dir*size/3,cy+size/2);c.drawPath(p,line);
        }
    }
    /** Space kept free under the content for the floating try field (dp). */
    private static final int TRY_ROOM=72,FADE=28;
    private void accents(LinearLayout hero,KeyboardTheme.Design d,KeyboardTheme.Look look){
        LinearLayout line=ui.line();ui.add(hero,line,12);boolean many=d.palette.options.size()>4;
        // Up to four dots stand beside the title; more stand together in one row under it, each cell a share of the width, so the gaps stay small (0.11.4).
        line.addView(ui.text(a.getString(R.string.keys_accent),Type.ROW_TITLE,ui.t.textPrimary),new LinearLayout.LayoutParams(0,-2,1));
        int placed=0;
        String[] names=a.getResources().getStringArray(R.array.keys_accents);List<String> ids=Arrays.asList("sage","ice","apricot","lavender","neutral","gold","rose","coral");
        for(KeyboardTheme.Accent option:d.palette.options){
            if(many&&placed++==0){line=ui.line();ui.add(hero,line,STACK_TIGHT);}
            boolean on=option.id.equals(look.accent.id);
            FrameLayout target=new FrameLayout(a);View dot=new View(a);
            GradientDrawable fill=new GradientDrawable();fill.setShape(GradientDrawable.OVAL);fill.setColor(option.color);
            if(on)fill.setStroke(ui.d(2),ui.t.surface);
            GradientDrawable ring=new GradientDrawable();ring.setShape(GradientDrawable.OVAL);ring.setColor(0);if(on)ring.setStroke(ui.d(2),ui.t.textPrimary);
            dot.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{ring,new android.graphics.drawable.InsetDrawable(fill,ui.d(3))}));
            target.addView(dot,new FrameLayout.LayoutParams(ui.d(30),ui.d(30),Gravity.CENTER));
            int index=ids.indexOf(option.id);String spoken=index>=0&&index<names.length?names[index]:option.id;
            target.setContentDescription(spoken);target.setSelected(on);if(Build.VERSION.SDK_INT>=30&&on)target.setStateDescription(a.getString(R.string.design_selected));
            target.setBackground(pressable(a,ui.t.surface,R_FULL));
            target.setOnClickListener(v->{tick(v);KeyboardTheme.chooseAccent(prefs,d,option);redraw.run();});
            line.addView(target,many?new LinearLayout.LayoutParams(0,ui.d(TOUCH_MIN),1):new LinearLayout.LayoutParams(ui.d(TOUCH_MIN-4),ui.d(TOUCH_MIN)));
        }
    }
    private void chips(LinearLayout body){
        HorizontalScrollView scroll=new HorizontalScrollView(a);scroll.setHorizontalScrollBarEnabled(false);scroll.setClipToPadding(false);
        // The row runs to the screen edges, so a chip that does not fit is visibly cut by the screen, not by the page margin.
        LinearLayout row=ui.line();scroll.addView(row);ui.add(body,scroll,SECTION_GAP);body.setClipToPadding(false);
        LinearLayout.LayoutParams bleed=(LinearLayout.LayoutParams)scroll.getLayoutParams();bleed.leftMargin=bleed.rightMargin=-ui.d(SCREEN_H);
        scroll.setPadding(ui.d(SCREEN_H),0,ui.d(SCREEN_H),0);
        Set<String> present=new HashSet<>();for(KeyboardTheme.Design d:KeyboardTheme.all(a))present.add(d.group);
        chip(row,null,a.getString(R.string.design_all));
        String[] titles=a.getResources().getStringArray(R.array.design_groups);
        for(int i=0;i<GROUPS.length;i++)if(present.contains(GROUPS[i]))chip(row,GROUPS[i],titles[i]);
    }
    private void chip(LinearLayout row,String group,String title){
        boolean on=Objects.equals(group,filter);Theme t=ui.t;
        TextView v=ui.text(title,Type.LABEL,on?t.textOnAccent:t.textSecondary);v.setGravity(Gravity.CENTER);v.setPadding(ui.d(12),0,ui.d(12),0);
        v.setMinHeight(ui.d(36));v.setBackground(pressable(a,on?t.accent:t.surface,R_FULL));v.setSelected(on);
        if(Build.VERSION.SDK_INT>=30&&on)v.setStateDescription(a.getString(R.string.design_selected));
        v.setOnClickListener(x->{if(Objects.equals(filter,group))return;tick(x);filter=group;redraw.run();});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,ui.d(36));if(row.getChildCount()>0)lp.setMarginStart(ui.d(INLINE_GAP));row.addView(v,lp);
    }
    /**
     * A tile: the design as a small keyboard, its name under it. The chosen one wears a ring and a check in the app's
     * accent. The name stays a text, so automation and screen readers find the tile by it.
     */
    /** rail: in the narrow row while trying out, where a name may take two lines; every tile there keeps two lines' height. */
    private LinearLayout tile(KeyboardTheme.Design d,KeyboardTheme.Design shown,boolean rail){
        Theme t=ui.t;LinearLayout tile=ui.column();tile.setPadding(ui.d(8),ui.d(8),ui.d(8),ui.d(10));
        KeyboardPreview picture=new KeyboardPreview(a,new KeyboardTheme.Look(d,KeyboardTheme.accent(d,prefs)));picture.corners(R_SMALL);tile.addView(picture,Kit.fill());
        LinearLayout caption=ui.line();TextView name=ui.text(d.name(a),Type.ROW_TITLE,t.textPrimary);
        // A name is never hyphenated. With very large type it may take two lines, and the tick gives up its room: the ring
        // still marks the chosen tile. Tiles of one grid line are equally high.
        boolean large=a.getResources().getConfiguration().fontScale>=1.5f;name.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        if(rail){name.setLines(2);name.setGravity(Gravity.TOP);}else if(large)name.setMaxLines(2);else name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);caption.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        if(!large){ImageView check=ui.icon(R.drawable.ic_lucide_circle_check,ICON_INLINE,t.accent);caption.addView(check);}
        LinearLayout.LayoutParams lp=Kit.fill();lp.topMargin=ui.d(8);lp.setMarginStart(ui.d(2));tile.addView(caption,lp);
        tile.setTag(d.id);mark(tile,d.id.equals(shown.id));
        tile.setOnClickListener(v->choose(d,v));name.setOnClickListener(v->tile.performClick());name.setClickable(false);
        tile.setContentDescription(d.name(a)+". "+d.description(a));pressScale(tile);tiles.add(tile);
        return tile;
    }
    private void mark(LinearLayout tile,boolean on){
        Theme t=ui.t;GradientDrawable face=new GradientDrawable();face.setColor(t.surface);face.setCornerRadius(ui.d(R_TILE+4));
        if(on)face.setStroke(ui.d(2),t.accent);
        GradientDrawable mask=new GradientDrawable();mask.setColor(0xffffffff);mask.setCornerRadius(ui.d(R_TILE+4));
        tile.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x10ffffff),face,mask));
        View check=((ViewGroup)tile.getChildAt(1)).getChildAt(1);if(check!=null)check.setVisibility(on?View.VISIBLE:View.INVISIBLE);
        tile.setSelected(on);if(Build.VERSION.SDK_INT>=30)tile.setStateDescription(on?a.getString(R.string.design_selected):null);
    }
    /** A tap chooses the design at once. Following the system stays on only for a pair, where it means something. */
    private void choose(KeyboardTheme.Design d,View v){
        tick(v);SharedPreferences.Editor e=prefs.edit().putString(KeyboardTheme.PREF_THEME,d.id);
        // With "switch with the system" on, a tap on the partner the system would not show (Satz Black while the system is
        // light) means the person wants that one now: the switch goes off rather than the tap doing nothing.
        if(prefs.getBoolean(KeyboardTheme.PREF_SYSTEM,false)&&d.pair!=null&&!KeyboardTheme.follows(a,d))e.putBoolean(KeyboardTheme.PREF_SYSTEM,false);
        e.apply();
        if(trying||pickPicture!=null){String shown=KeyboardTheme.shown(a,prefs).id;for(View tile:tiles){boolean on=shown.equals(tile.getTag());if(tile instanceof TextView)mark((TextView)tile,on);else mark((LinearLayout)tile,on);}}
        else redraw.run();
        if(pickPicture!=null){
            // The setup step is drawn in place: the large picture is swapped and the row keeps where it was scrolled to.
            ViewGroup holder=(ViewGroup)pickPicture.getParent();int at=holder.indexOfChild(pickPicture);ViewGroup.LayoutParams lp=pickPicture.getLayoutParams();
            holder.removeViewAt(at);pickPicture=new KeyboardPreview(a,KeyboardTheme.current(a,prefs));pickPicture.corners(R_INNER);
            pickPicture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);holder.addView(pickPicture,at,lp);
            if(pickChanged!=null)pickChanged.run();
        }
    }

    // ---- setup ------------------------------------------------------------------------------------

    /** The large picture of the setup step while it is shown, and what the step updates when a tile is chosen there. */
    private KeyboardPreview pickPicture;private Runnable pickChanged;
    /**
     * The setup step "Choose a design": the design the keyboard shows, large, and under it the row of all designs as
     * the try-out form has it. A tap chooses at once; the step is drawn in place, so the row stays where it was.
     * changed: run after each choice (the step names the design on its button).
     */
    void picker(Kit ui,LinearLayout card,Runnable changed){
        this.ui=ui;tiles.clear();pickChanged=changed;
        KeyboardTheme.Design shown=KeyboardTheme.shown(a,prefs);
        pickPicture=new KeyboardPreview(a,KeyboardTheme.current(a,prefs));pickPicture.corners(R_INNER);
        // The tiles below carry the names for screen readers; the picture repeats the chosen one.
        pickPicture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams pp=Kit.fill();pp.topMargin=ui.d(TITLE_TO_CONTENT);card.addView(pickPicture,pp);
        // The row spans the card's width, so a third tile shows in part and invites a swipe; its edges fade out. With very
        // large type the names stand as chips, as in the try-out row, so they never break inside a word.
        HorizontalScrollView rail=new HorizontalScrollView(a);rail.setHorizontalScrollBarEnabled(false);
        rail.setHorizontalFadingEdgeEnabled(true);rail.setFadingEdgeLength(ui.d(FADE));
        LinearLayout row=ui.line();row.setGravity(Gravity.TOP);rail.addView(row);View current=null;
        boolean chips=a.getResources().getConfiguration().fontScale>=1.5f;
        for(KeyboardTheme.Design d:KeyboardTheme.all(a)){
            View tile=chips?nameChip(d,shown):tile(d,shown,true);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(chips?-2:ui.d(RAIL_TILE),-2);
            if(row.getChildCount()>0)lp.setMarginStart(ui.d(GRID_GAP));row.addView(tile,lp);if(d.id.equals(shown.id))current=tile;
        }
        LinearLayout.LayoutParams rp=Kit.fill();rp.topMargin=ui.d(GRID_GAP);card.addView(rail,rp);
        // The chosen tile stands in view, a little in from the left edge when it is further along.
        View chosen=current;if(chosen!=null)rail.post(()->rail.scrollTo(Math.max(0,chosen.getLeft()-ui.d(RAIL_TILE)/3),0));
    }

    // ---- trying out -------------------------------------------------------------------------------

    private void startTrying(){trying=true;keyboardSeen=false;redraw.run();}
    private void stopTrying(){
        if(!trying)return;trying=false;
        View focus=a.getCurrentFocus();if(focus!=null)((InputMethodManager)a.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(focus.getWindowToken(),0);
        redraw.run();
    }
    private void tryOut(LinearLayout body){
        Theme t=ui.t;
        EditText field=ui.field(a.getString(R.string.design_try_hint));field.setSaveEnabled(false);field.setText(typed);
        // Flat screens (landscape) and very large type leave little room above the keyboard: there the field moves into
        // the bar right above the keyboard, two lines high, and the row shows names only, so what is typed stays in view.
        boolean compact=compact();
        field.setGravity(Gravity.TOP|Gravity.START);field.setMinLines(compact?1:4);if(compact)field.setMaxLines(2);field.setSingleLine(false);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int c,int af){}public void onTextChanged(CharSequence s,int st,int b,int c){}
            public void afterTextChanged(android.text.Editable e){typed=e.toString();}
        });
        if(!compact){ui.add(body,field,8);body.setPadding(body.getPaddingLeft(),body.getPaddingTop(),body.getPaddingRight(),body.getPaddingBottom()+ui.d(RAIL_ROOM));}
        LinearLayout bar=floating(false);
        if(compact){LinearLayout.LayoutParams fp=Kit.fill();fp.bottomMargin=ui.d(8);bar.addView(field,fp);}
        field.setSelection(field.length());
        HorizontalScrollView rail=new HorizontalScrollView(a);rail.setHorizontalScrollBarEnabled(false);rail.setClipToPadding(false);
        LinearLayout row=ui.line();row.setGravity(Gravity.TOP);rail.addView(row);
        KeyboardTheme.Design shown=KeyboardTheme.shown(a,prefs);View current=null;
        for(KeyboardTheme.Design d:KeyboardTheme.all(a)){
            View tile=compact?nameChip(d,shown):tile(d,shown,true);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(compact?-2:ui.d(RAIL_TILE),-2);
            if(row.getChildCount()>0)lp.setMarginStart(ui.d(GRID_GAP));row.addView(tile,lp);if(d.id.equals(shown.id))current=tile;
        }
        // Like the filter row, the rail runs to the screen edges.
        bar.addView(rail,Kit.fill());bar.setClipToPadding(false);rail.setPadding(ui.d(SCREEN_H),0,ui.d(SCREEN_H),0);
        LinearLayout.LayoutParams bleed=(LinearLayout.LayoutParams)rail.getLayoutParams();bleed.leftMargin=bleed.rightMargin=-ui.d(SCREEN_H);
        View chosen=current;if(chosen!=null)rail.post(()->rail.scrollTo(Math.max(0,chosen.getLeft()-ui.d(SCREEN_H)),0));
        // The keyboard comes up for the field; once it goes again (Back, or swiped away), the page returns to browsing.
        field.requestFocus();
        Runnable show=()->{if(field.hasFocus())((InputMethodManager)a.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(field,InputMethodManager.SHOW_IMPLICIT);};
        field.post(show);
        // Turning the screen or a switch between light and dark draws the page again, and the keyboard is rebuilt for
        // the new configuration: it may go and come back. Only a keyboard that goes after that settles ends trying;
        // should it not come back by itself, it is asked for once more.
        long settle=settleUntil-android.os.SystemClock.uptimeMillis();if(settle>0)field.postDelayed(show,settle);
        View decor=a.getWindow().getDecorView();
        keyboardWatch=()->{boolean up=keyboardShown(decor);
            if(up)keyboardSeen=true;else if(keyboardSeen&&trying&&android.os.SystemClock.uptimeMillis()>=settleUntil)decor.post(this::stopTrying);};
        decor.getViewTreeObserver().addOnGlobalLayoutListener(keyboardWatch);
    }
    /** Width of a tile in the row above the keyboard and the room the row keeps free under the field (dp). */
    private static final int RAIL_TILE=136,RAIL_ROOM=150;
    private boolean compact(){
        android.content.res.Configuration c=a.getResources().getConfiguration();
        return c.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE||c.fontScale>=1.5f;
    }
    /** The compact row's entry: the design's name as a chip, filled with the accent when it is the one shown. */
    private TextView nameChip(KeyboardTheme.Design d,KeyboardTheme.Design shown){
        TextView v=ui.text(d.name(a),Type.LABEL,ui.t.textSecondary);v.setGravity(Gravity.CENTER);v.setSingleLine(true);
        v.setPadding(ui.d(14),0,ui.d(14),0);v.setMinHeight(ui.d(TOUCH_MIN));v.setTag(d.id);mark(v,d.id.equals(shown.id));
        v.setOnClickListener(x->choose(d,x));v.setContentDescription(d.name(a)+". "+d.description(a));tiles.add(v);
        return v;
    }
    private void mark(TextView chip,boolean on){
        Theme t=ui.t;chip.setTextColor(on?t.textOnAccent:t.textSecondary);chip.setBackground(pressable(a,on?t.accent:t.surface,R_FULL));
        chip.setSelected(on);if(Build.VERSION.SDK_INT>=30)chip.setStateDescription(on?a.getString(R.string.design_selected):null);
    }
    private boolean keyboardShown(View decor){
        WindowInsets insets=decor.getRootWindowInsets();if(insets==null)return false;
        if(Build.VERSION.SDK_INT>=30)return insets.isVisible(WindowInsets.Type.ime());
        return insets.getSystemWindowInsetBottom()>ui.d(120);
    }
    /**
     * A bar floating at the bottom of the screen over the scrolling page, above the navigation bar and the keyboard.
     * fade: a fade of FADE dp from the page into the bar, so content scrolling under it does not end in a hard line.
     */
    private LinearLayout floating(boolean fade){
        ViewGroup root=(ViewGroup)ui.scroll.getParent();Theme t=ui.t;
        overlay=new FrameLayout(a);LinearLayout holder=ui.column(),bar=ui.column();bar.setBackgroundColor(t.background);
        // The fade lies above the bar only, so the page runs out softly over FADE dp and the bar itself stays solid.
        if(fade){View shade=new View(a);shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{t.background&0x00ffffff,t.background}));holder.addView(shade,new LinearLayout.LayoutParams(-1,ui.d(FADE)));}
        holder.addView(bar,Kit.fill());
        overlay.addView(holder,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        // The navigation bar's room belongs to the solid bar, so nothing of the page shows under the field.
        overlay.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),0,i.getSystemWindowInsetRight(),0);
            bar.setPadding(ui.d(SCREEN_H),ui.d(fade?0:10),ui.d(SCREEN_H),ui.d(12)+i.getSystemWindowInsetBottom());return i;});
        bar.setPadding(ui.d(SCREEN_H),ui.d(fade?0:10),ui.d(SCREEN_H),ui.d(12));
        root.addView(overlay,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));overlay.requestApplyInsets();
        return bar;
    }
}
