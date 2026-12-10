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
        KeyboardPreview picture=new KeyboardPreview(a,look);picture.corners(R_INNER);hero.addView(picture,Kit.fill());
        TextView name=ui.text(shown.name(a),Type.HERO_TITLE,t.textPrimary);name.setAccessibilityHeading(true);ui.add(hero,name,16);
        ui.add(hero,ui.text(shown.description(a),Type.BODY,t.textSecondary),STACK_TIGHT);
        if(!shown.palette.options.isEmpty())accents(hero,shown,look);
        KeyboardTheme.Design chosen=KeyboardTheme.design(a,prefs.getString(KeyboardTheme.PREF_THEME,KeyboardTheme.defaultId(a)));
        if(chosen.pair!=null){
            KeyboardTheme.Design other=KeyboardTheme.design(a,chosen.pair),light=chosen.dark()?other:chosen,dark=chosen.dark()?chosen:other;
            LinearLayout group=ui.column();ui.add(hero,group,8);
            ui.switchRow(group,0,a.getString(R.string.design_follow_system),a.getString(R.string.design_follow_detail,light.name(a),dark.name(a)),
                prefs.getBoolean(KeyboardTheme.PREF_SYSTEM,false),on->{prefs.edit().putBoolean(KeyboardTheme.PREF_SYSTEM,on).apply();redraw.run();});
            ((View)group.getChildAt(0)).setPadding(0,ui.d(12),0,ui.d(4));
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
        if(charakterPage!=null){
            String[] levels=a.getResources().getStringArray(R.array.charakter_levels);
            LinearLayout more=ui.settingsGroup(body);ui.navRow(more,R.drawable.ic_lucide_sparkles,a.getString(R.string.charakter_title),levels[Charakter.level(prefs)],charakterPage);
            if(swipeTrailPage!=null&&SwipeTrailPage.offered(a,prefs))ui.navRow(more,R.drawable.ic_lucide_waypoints,a.getString(R.string.swipe_trail_title),SwipeTrailPage.chosen(a,prefs),swipeTrailPage);
        }
        // Room under the last tiles for the try field that floats over the page.
        body.setPadding(body.getPaddingLeft(),body.getPaddingTop(),body.getPaddingRight(),body.getPaddingBottom()+ui.d(TRY_ROOM));
        LinearLayout bar=floating(true);
        TextView field=ui.text(a.getString(R.string.design_try),Type.BODY,t.textSecondary);field.setPadding(ui.d(20),0,ui.d(20),0);
        field.setBackground(pressable(a,t.surfaceRaised,R_FULL));field.setMinHeight(ui.d(BUTTON_H));field.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        field.setOnClickListener(v->startTrying());bar.addView(field,Kit.fill());
    }
    /** Space kept free under the content for the floating try field (dp). */
    private static final int TRY_ROOM=72,FADE=28;
    private void accents(LinearLayout hero,KeyboardTheme.Design d,KeyboardTheme.Look look){
        LinearLayout line=ui.line();ui.add(hero,line,12);
        line.addView(ui.text(a.getString(R.string.keys_accent),Type.ROW_TITLE,ui.t.textPrimary),new LinearLayout.LayoutParams(0,-2,1));
        String[] names=a.getResources().getStringArray(R.array.keys_accents);List<String> ids=Arrays.asList("sage","ice","apricot","lavender");
        for(KeyboardTheme.Accent option:d.palette.options){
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
            line.addView(target,new LinearLayout.LayoutParams(ui.d(TOUCH_MIN-4),ui.d(TOUCH_MIN)));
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
