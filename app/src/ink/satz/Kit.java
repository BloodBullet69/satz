package ink.satz;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.TextUtils;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import ink.satz.keyboard.R;
import static ink.satz.Style.*;

/**
 * Satz UI kit: the only way app screens should build UI (see docs/design/DESIGN_HANDOFF.md and DESIGN_SYSTEM.md in the design package).
 *
 * Usage:  Kit ui=new Kit(activity);  LinearLayout body=ui.screen(activity);
 *         ui.screenTitle(body,"Settings");  LinearLayout g=ui.settingsGroup(body);
 *         ui.navRow(g,R.drawable.ic_lucide_keyboard,"Keyboard","Layout and input",()->open());
 *
 * Every factory that takes a parent appends the new view with the correct spacing (gridGap between cards,
 * sectionGap above section labels …) and returns it. Names follow DESIGN_SYSTEM.md section 6.
 * Colors, sizes and fonts come from Style tokens; never pass hex or dp literals from screen code.
 */
final class Kit {
    final Context c;final Theme t;
    Kit(Context c){this.c=c;this.t=theme(c);}
    int d(float dp){return Math.round(c.getResources().getDisplayMetrics().density*dp);}

    // ---- layout helpers ------------------------------------------------------------------------

    static LinearLayout.LayoutParams fill(){return new LinearLayout.LayoutParams(-1,-2);}
    /** Adds child to a vertical parent; top margin = gap (dp) unless it is the first child. */
    <V extends View> V add(ViewGroup parent,V child,int gapDp){
        LinearLayout.LayoutParams lp=fill();if(parent.getChildCount()>0)lp.topMargin=d(gapDp);parent.addView(child,lp);return child;
    }
    LinearLayout column(){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout line(){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    TextView text(CharSequence s,Type type,int color){return Style.text(c,s,type,color);}
    /** Fixed square spacer (a bare View would expand to fill an AT_MOST measure spec). */
    View space(int dp){View v=new View(c);v.setLayoutParams(new LinearLayout.LayoutParams(d(dp),d(dp)));return v;}

    /** Lucide icon (res/drawable/ic_lucide_*), tinted by role. Decorative by default. */
    ImageView icon(int drawable,int sizeDp,int color){
        ImageView v=new ImageView(c);v.setImageResource(drawable);v.setImageTintList(ColorStateList.valueOf(color));
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        v.setLayoutParams(new LinearLayout.LayoutParams(d(sizeDp),d(sizeDp)));return v;
    }

    // ---- screen scaffold -----------------------------------------------------------------------

    /** Scroll container of the current screen (scroll position, compact bar). Null until screen() ran. */
    ScrollView scroll;
    /** Told the new scroll position of the page, for a page that loads more as its end comes near. */
    java.util.function.IntConsumer onScroll;
    private LinearLayout bar;private TextView barTitle;private ViewGroup titleRow;
    /** True for the one screen build that follows a navigation: metrics count up and charts draw in once (DESIGN_SYSTEM 8). */
    boolean entering;

    /**
     * Black edge-to-edge scrolling screen. Sets the content view and returns the content column. Above the scrolling
     * content sits a compact bar (back, title) that fades in once the large title of topBar() has scrolled away, so
     * the way back stays within reach on long pages.
     */
    LinearLayout screen(Activity a){
        a.getWindow().setStatusBarColor(t.background);a.getWindow().setNavigationBarColor(t.background);
        FrameLayout root=new FrameLayout(c);root.setBackgroundColor(t.background);
        // Any touch on the page, also one that starts on a row, ends a scroll position still being restored.
        scroll=new ScrollView(c){
            @Override public boolean dispatchTouchEvent(MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_DOWN)restoring=-1;return super.dispatchTouchEvent(e);}
        };scroll.setFillViewport(true);root.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout body=capped(LinearLayout.VERTICAL);body.setPadding(d(SCREEN_H),d(SCREEN_TOP),d(SCREEN_H),d(SCREEN_TOP+8));
        scroll.addView(body,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_HORIZONTAL));
        // While it fades in, the bar is only a picture: touches go to the page under it. From BAR_ACTIVE on it takes them
        // all, so a tap on the bar never reaches a row it covers.
        bar=new LinearLayout(c){
            @Override public boolean dispatchTouchEvent(MotionEvent e){if(getAlpha()<BAR_ACTIVE)return false;super.dispatchTouchEvent(e);return true;}
        };
        bar.setOrientation(LinearLayout.VERTICAL);bar.setBackgroundColor(t.background);bar.setAlpha(0);bar.setVisibility(View.INVISIBLE);
        bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout row=capped(LinearLayout.HORIZONTAL);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(d(SCREEN_H),0,d(SCREEN_H),0);bar.setGravity(Gravity.CENTER_HORIZONTAL);
        barTitle=text("",Type.BAR_TITLE,t.textPrimary);barTitle.setSingleLine();barTitle.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(barTitle,new LinearLayout.LayoutParams(0,-2,1));bar.addView(row,new LinearLayout.LayoutParams(-1,d(TOP_BAR)));
        View rule=new View(c);rule.setBackgroundColor(t.outline);bar.addView(rule,new LinearLayout.LayoutParams(-1,Math.max(1,d(1))));
        root.addView(bar,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
        root.setOnApplyWindowInsetsListener((v,i)->{
            scroll.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            bar.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),0);return i;});
        scroll.setOnScrollChangeListener((v,x,y,ox,oy)->{syncBar(y);if(onScroll!=null)onScroll.accept(y);});
        a.setContentView(root);return body;
    }
    /** A row or column no wider than CONTENT_MAX plus its padding; its parent places it (the screen: in the middle). */
    private LinearLayout capped(int orientation){
        LinearLayout l=new LinearLayout(c){
            @Override protected void onMeasure(int w,int h){
                int max=d(CONTENT_MAX)+getPaddingLeft()+getPaddingRight();
                if(MeasureSpec.getSize(w)>max)w=MeasureSpec.makeMeasureSpec(max,MeasureSpec.getMode(w)==MeasureSpec.UNSPECIFIED?MeasureSpec.AT_MOST:MeasureSpec.getMode(w));
                super.onMeasure(w,h);
            }
        };l.setOrientation(orientation);return l;
    }
    /** Compact bar opacity: 0 while the large title is fully visible, 1 once it has left the top of the screen. */
    private void syncBar(int y){
        if(bar==null||titleRow==null||titleRow.getHeight()==0)return;
        float from=titleRow.getTop(),to=titleRow.getBottom()-d(BAR_FADE),a=Math.max(0,Math.min(1,(y-from)/Math.max(1,to-from)));
        bar.setAlpha(a);bar.setVisibility(a>0?View.VISIBLE:View.INVISIBLE);
        // The large title goes as the bar comes, so a page that rests halfway shows no second title through the bar.
        // Its parts fade, not the row: the row's own opacity belongs to the screen entrance.
        for(int i=0;i<titleRow.getChildCount();i++)titleRow.getChildAt(i).setAlpha(1-a);
        // Screen readers hear one back button and one title: the bar's once it has taken over, the large row's before.
        boolean active=a>=BAR_ACTIVE;int barMode=active?View.IMPORTANT_FOR_ACCESSIBILITY_YES:View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS;
        if(bar.getImportantForAccessibility()!=barMode){
            bar.setImportantForAccessibility(barMode);titleRow.setImportantForAccessibility(active?View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS:View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        }
    }
    /** Scroll position still to be restored (-1 when none): the page may not be laid out, or not yet tall enough. */
    private int restoring=-1;
    /**
     * Restores a scroll position once the new content is laid out (same page redrawn, or back to its parent). Content
     * that grows after the first layout (numbers read off the main thread) is followed until the position is reached
     * or the user touches the page.
     */
    void restoreScroll(int y){
        if(scroll==null||y<=0)return;
        restoring=y;
        scroll.addOnLayoutChangeListener(new View.OnLayoutChangeListener(){
            public void onLayoutChange(View v,int l,int tp,int r,int b,int ol,int ot,int or,int ob){
                if(restoring<0){scroll.removeOnLayoutChangeListener(this);return;}
                scroll.scrollTo(0,restoring);syncBar(scroll.getScrollY());
                if(scroll.getScrollY()>=restoring){restoring=-1;scroll.removeOnLayoutChangeListener(this);}
            }
        });
    }
    /**
     * Where the page stands, for drawing it again: a position still being restored counts as reached. A page rebuilt
     * before its first layout (new data right after Back) would otherwise be remembered at the top.
     */
    int scrollY(){return scroll==null?0:restoring>=0?restoring:scroll.getScrollY();}
    /**
     * Screen entrance after a navigation (DESIGN_SYSTEM 8). Forward: the blocks of the page fade in and rise 8dp one
     * after the other (40 ms apart, the first STAGGER_MAX staggered). Back: the page settles from the left, quickly.
     * A page redrawn in place gets no entrance, unless it is rebuilt while still entering (the store opens a moment
     * after a cold start): then elapsedMs lets the new blocks continue where the old ones were instead of popping in.
     * Skipped with reduced motion.
     */
    void enter(ViewGroup body,boolean forward,long elapsedMs){
        if(reducedMotion(c))return;
        if(!forward){
            float p=Math.min(1,elapsedMs/(float)MS_SHORT);if(p>=1)return;float e=Style.enter().getInterpolation(p);
            body.setAlpha(e);body.setTranslationX(-d(BACK_OFFSET)*(1-e));
            body.animate().alpha(1).translationX(0).setDuration((long)(MS_SHORT*(1-p))).setInterpolator(Style.enter()).start();return;
        }
        for(int i=0;i<body.getChildCount();i++){
            long delay=(long)Math.min(i,STAGGER_MAX)*MS_STAGGER;float p=Math.max(0,Math.min(1,(elapsedMs-delay)/(float)MS_MEDIUM));if(p>=1)continue;
            View v=body.getChildAt(i);float e=Style.enter().getInterpolation(p);v.setAlpha(e);v.setTranslationY(d(ENTER_OFFSET)*(1-e));
            v.animate().alpha(1).translationY(0).setStartDelay(Math.max(0,delay-elapsedMs)).setDuration((long)(MS_MEDIUM*(1-p))).setInterpolator(Style.enter()).start();
        }
    }
    /** How long a forward entrance runs until its last block stands (ms). */
    static final int ENTER_WINDOW=MS_MEDIUM+STAGGER_MAX*MS_STAGGER;
    /** Whole number in the user's locale ("12.480"). */
    static String number(long value){return String.format(java.util.Locale.getDefault(),"%,d",value);}
    /** Shows a real count; on the screen's entrance it counts up to it once (MS_LONG), otherwise it stands at once. */
    void count(TextView v,long value){
        String end=number(value);v.setText(end);
        if(!entering||value<=0||reducedMotion(c))return;
        // While it counts, the view keeps the width of the final number: a frame then swaps the text without a layout of the page.
        v.setWidth((int)Math.ceil(v.getPaint().measureText(end))+v.getCompoundPaddingLeft()+v.getCompoundPaddingRight());
        android.animation.ValueAnimator a=android.animation.ValueAnimator.ofFloat(0,1);a.setDuration(MS_LONG);a.setInterpolator(Style.enter());
        a.addUpdateListener(x->v.setText(number(Math.round(value*(double)(float)x.getAnimatedValue()))));
        a.addListener(new android.animation.AnimatorListenerAdapter(){@Override public void onAnimationEnd(android.animation.Animator animation){v.setText(end);v.setMinWidth(0);v.setMaxWidth(Integer.MAX_VALUE);}});
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View view){} public void onViewDetachedFromWindow(View view){a.cancel();}
        });
        a.start();
    }
    /** A clickable container whose title label forwards programmatic clicks to it (automation clicks labels). */
    private void forward(TextView label,View target){label.setOnClickListener(v->target.performClick());label.setClickable(false);}
    private FrameLayout backTarget(String description,Runnable back){
        FrameLayout target=new FrameLayout(c);target.setContentDescription(description);target.setBackground(pressable(c,t.background,R_FULL));
        target.setOnClickListener(v->back.run());
        target.addView(icon(R.drawable.ic_lucide_chevron_left,ICON_ACTION,t.textPrimary),new FrameLayout.LayoutParams(d(ICON_ACTION),d(ICON_ACTION),Gravity.CENTER));
        return target;
    }
    /**
     * Top bar: optional back chevron (48dp target, contentDescription = backDescription), screenTitle, optional
     * trailing action icon. Returns the title view (e.g. to add a byline span). The same title and back target also
     * feed the compact bar of screen().
     */
    TextView topBar(ViewGroup parent,CharSequence title,String backDescription,Runnable back,int actionIcon,String actionDescription,Runnable action){
        LinearLayout bar=line();
        if(back!=null){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(d(TOUCH_MIN),d(TOUCH_MIN));lp.setMarginStart(-d(12));lp.setMarginEnd(d(2));bar.addView(backTarget(backDescription,back),lp);
        }
        TextView name=new FitTitle(c);name.setText(title);name.setTextColor(t.textPrimary);Style.type(name,Type.SCREEN_TITLE);name.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        name.setAccessibilityHeading(true);bar.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        if(back!=null){
            // A title that wraps (large font) keeps the chevron on its first line, not between the lines.
            View chevron=bar.getChildAt(0);
            name.addOnLayoutChangeListener((v,l,tp,r,b,ol,ot,or,ob)->{
                android.text.Layout lines=name.getLayout();if(lines==null)return;
                float first=name.getTop()+name.getTotalPaddingTop()+(lines.getLineTop(0)+lines.getLineBottom(0))/2f;
                chevron.setTranslationY(lines.getLineCount()>1?first-(chevron.getTop()+chevron.getHeight()/2f):0);
            });
        }
        if(actionIcon!=0){
            FrameLayout target=new FrameLayout(c);target.setContentDescription(actionDescription);
            if(action!=null){target.setBackground(pressable(c,t.background,R_FULL));target.setOnClickListener(v->action.run());}
            target.addView(icon(actionIcon,ICON_ACTION,action!=null?t.textSecondary:t.accent),new FrameLayout.LayoutParams(d(ICON_ACTION),d(ICON_ACTION),Gravity.CENTER));
            bar.addView(target,new LinearLayout.LayoutParams(d(TOUCH_MIN),d(TOUCH_MIN)));
        }
        bar.setMinimumHeight(d(TOUCH_MIN));add(parent,bar,0);
        if(this.bar!=null){
            titleRow=bar;barTitle.setText(title.toString());LinearLayout compact=(LinearLayout)this.bar.getChildAt(0);
            if(back!=null&&compact.getChildCount()==1){
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(d(TOUCH_MIN),d(TOUCH_MIN));lp.setMarginStart(-d(12));lp.setMarginEnd(d(2));compact.addView(backTarget(backDescription,back),0,lp);
            }
        }
        return name;
    }
    /**
     * Screen title in the largest of TITLE_STEPS (30, 26, 24 sp) that fits on one line; it wraps only if the smallest
     * does not fit either. The size is chosen while measuring, so the row is never laid out for a size it does not keep.
     */
    private static final class FitTitle extends TextView {
        private int step=-1;
        FitTitle(Context c){super(c);}
        @Override protected void onMeasure(int w,int h){
            int room=MeasureSpec.getSize(w)-getCompoundPaddingLeft()-getCompoundPaddingRight();
            if(MeasureSpec.getMode(w)!=MeasureSpec.UNSPECIFIED&&room>0){
                android.text.TextPaint probe=new android.text.TextPaint(getPaint());float sp=getResources().getDisplayMetrics().scaledDensity;int fit=TITLE_STEPS.length-1;
                for(int i=0;i<TITLE_STEPS.length;i++){probe.setTextSize(TITLE_STEPS[i]*sp);if(probe.measureText(getText(),0,length())<=room){fit=i;break;}}
                if(fit!=step){
                    step=fit;setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,TITLE_STEPS[fit]);
                    setLineHeight(Math.round(TITLE_STEPS[fit]*1.2f*sp));
                }
            }
            super.onMeasure(w,h);
        }
    }
    TextView screenTitle(ViewGroup parent,CharSequence title){return topBar(parent,title,null,null,0,null,null);}
    /** Optional line under the screen title (body, secondary). */
    TextView subtitle(ViewGroup parent,CharSequence s){TextView v=text(s,Type.BODY,t.textSecondary);v.setTag(R.id.kit_role,"title");add(parent,v,STACK_TIGHT);return v;}
    /** Overline above the screen title ("YOUR KEYBOARD, EVOLVING"). */
    TextView eyebrow(ViewGroup parent,CharSequence s){TextView v=text(s,Type.OVERLINE,t.textSecondary);add(parent,v,0);return v;}

    // ---- cards ---------------------------------------------------------------------------------

    private LinearLayout surface(int color,int padDp){
        // No setClipToOutline here: outline clipping around animated shader views (VoiceTrace) crashed the emulator renderer.
        LinearLayout card=column();card.setBackground(bg(color,R_CARD,c));card.setPadding(d(padDp),d(padDp),d(padDp),d(padDp));return card;
    }
    /** Standard card (6.1): surface, radius 24, padding 20, no border, no shadow. */
    LinearLayout card(ViewGroup parent){return add(parent,surface(t.surface,CARD_PAD),firstGap(parent));}
    /** The single accent hero card per screen (surfaceAccent). */
    LinearLayout heroCard(ViewGroup parent){return add(parent,surface(t.surfaceAccent,CARD_PAD),firstGap(parent));}
    /** Clickable card: pressed overlay + 0.98 scale. */
    LinearLayout clickableCard(ViewGroup parent,Runnable onClick){
        LinearLayout card=card(parent);card.setBackground(pressable(c,t.surface,R_CARD));card.setOnClickListener(v->onClick.run());pressScale(card);return card;
    }
    /** The hero card as one large target (home → Intelligence): accent surface, pressed overlay + 0.98 scale. */
    LinearLayout clickableHero(ViewGroup parent,Runnable onClick){
        LinearLayout card=heroCard(parent);card.setBackground(pressable(c,t.surfaceAccent,R_CARD));card.setOnClickListener(v->onClick.run());pressScale(card);return card;
    }
    /**
     * Header line of a visual card: title (sectionTitle) on the left, status with dot on the right, optional chevron.
     * Returns the status TextView (update with setStatus), or null without a status.
     */
    TextView visualHeader(ViewGroup card,CharSequence title,CharSequence status,int statusDotColor,boolean pulse,boolean chevron){
        TextView name=text(title,Type.SECTION_TITLE,t.textPrimary);name.setAccessibilityHeading(true);TextView state=null;LinearLayout line=null;
        if(status!=null){
            line=line();line.addView(statusDot(statusDotColor,pulse));line.addView(space(6));
            state=text(status,Type.BODY_SMALL,t.textSecondary);line.addView(state);
        }
        add(card,new Beside(c,name,line,chevron?chevron():null,d(INLINE_GAP),d(INLINE_GAP),d(STACK_TIGHT),false),0);return state;
    }
    /**
     * Two parts beside each other: main on the left, side on the right, then an optional chevron. When they do not fit
     * on one line (large font, a long status, long words), side moves under main instead of squeezing it. In a row the
     * chevron stays centred on the whole height and the part under main keeps clear of it.
     */
    private static final class Beside extends ViewGroup {
        private final View main,side,chevron;private final int gap,endGap,stackGap;private final boolean row;private boolean stacked;private int first,top;
        /** Told before side is measured whether it stands under main, so it can align its own lines to that. */
        java.util.function.Consumer<Boolean> onStack;
        Beside(Context c,View main,View side,View chevron,int gap,int endGap,int stackGap,boolean row){
            super(c);this.main=main;this.side=side;this.chevron=chevron;this.gap=gap;this.endGap=endGap;this.stackGap=stackGap;this.row=row;
            addView(main);if(side!=null)addView(side);if(chevron!=null)addView(chevron);
        }
        @Override protected void onMeasure(int w,int h){
            int width=MeasureSpec.getSize(w),free=MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED),end=0,beside=0;
            if(chevron!=null){measureChild(chevron,w,free);end=chevron.getMeasuredWidth()+endGap;}
            if(side!=null){side.measure(free,free);beside=side.getMeasuredWidth()+gap;}
            main.measure(free,free);stacked=side!=null&&main.getMeasuredWidth()+beside+end>width;
            if(onStack!=null&&side!=null){onStack.accept(stacked);side.measure(free,free);}
            main.measure(MeasureSpec.makeMeasureSpec(Math.max(0,width-end-(stacked?0:beside)),MeasureSpec.AT_MOST),free);
            if(stacked)side.measure(MeasureSpec.makeMeasureSpec(Math.max(0,width-(row?end:0)),MeasureSpec.AT_MOST),free);
            first=Math.max(main.getMeasuredHeight(),Math.max(chevron==null?0:chevron.getMeasuredHeight(),stacked||side==null?0:side.getMeasuredHeight()));
            int content=first+(stacked?stackGap+side.getMeasuredHeight():0),height=Math.max(content,getSuggestedMinimumHeight());
            top=(height-content)/2;setMeasuredDimension(width,height);
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
            int width=r-l,end=width;place(main,0,top+(first-main.getMeasuredHeight())/2);
            if(chevron!=null){place(chevron,width-chevron.getMeasuredWidth(),row?(b-t-chevron.getMeasuredHeight())/2:top+(first-chevron.getMeasuredHeight())/2);end=width-chevron.getMeasuredWidth()-endGap;}
            if(side==null)return;
            if(stacked)place(side,0,top+first+stackGap);else place(side,end-side.getMeasuredWidth(),top+(first-side.getMeasuredHeight())/2);
        }
        private static void place(View v,int x,int y){v.layout(x,y,x+v.getMeasuredWidth(),y+v.getMeasuredHeight());}
    }
    /**
     * Slim one-line status (52dp, fully round): dot, statement, value on the right. For a state that is fine and
     * needs no decision ("Active keyboard · QWERTZ"); a state that needs the user gets a card with a button instead.
     */
    LinearLayout statusStrip(ViewGroup parent,int dotColor,CharSequence statement,CharSequence value,Runnable onClick){
        LinearLayout strip=line();strip.setMinimumHeight(d(STATUS_STRIP));strip.setPadding(d(CARD_PAD),0,d(ROW_PAD_H),0);
        strip.addView(statusDot(dotColor,false));strip.addView(space(10));
        TextView name=text(statement,Type.ROW_TITLE,t.textPrimary);strip.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        if(value!=null){strip.addView(space(INLINE_GAP));strip.addView(text(value,Type.DATA_SMALL,t.textSecondary));}
        if(onClick!=null){strip.addView(space(4));strip.addView(chevron());strip.setBackground(pressable(c,t.surface,R_CARD));strip.setOnClickListener(v->onClick.run());forward(name,strip);}
        else strip.setBackground(bg(t.surface,R_CARD,c));
        return add(parent,strip,firstGap(parent));
    }
    /**
     * Link line inside a card: title, optional value (dataSmall) and chevron, 48dp. The pressed shape reaches 8dp
     * past the text on both sides so it does not hug the label. Returns the value view (may be updated later).
     */
    TextView linkRow(ViewGroup card,CharSequence title,CharSequence value,Runnable onClick){
        LinearLayout row=line();row.setMinimumHeight(d(TOUCH_MIN));row.setPadding(d(8),0,d(4),0);
        TextView name=text(title,Type.ROW_TITLE,t.textPrimary);row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
        TextView v=text(value==null?"":value,Type.DATA_SMALL,t.textSecondary);row.addView(v);row.addView(space(4));row.addView(chevron());
        row.setBackground(pressable(c,0,R_TILE));row.setOnClickListener(x->onClick.run());forward(name,row);
        LinearLayout.LayoutParams lp=fill();lp.setMarginStart(-d(8));lp.setMarginEnd(-d(8));card.addView(row,lp);return v;
    }
    private int firstGap(ViewGroup parent){
        int n=parent.getChildCount();if(n==0)return 0;
        Object last=parent.getChildAt(n-1).getTag(R.id.kit_role);
        if("section".equals(last))return OVERLINE_TO_CARD;
        if("title".equals(last))return TITLE_TO_CONTENT;
        return GRID_GAP;
    }
    /** 1dp outline divider across the full inner width of a card. */
    View divider(ViewGroup card,int gapDp){
        View rule=new View(c);rule.setBackgroundColor(t.outline);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,Math.max(1,d(1)));
        lp.topMargin=d(gapDp);lp.bottomMargin=d(gapDp);card.addView(rule,lp);return rule;
    }
    /** Two-column grid row for tiles (gridGap 10 between and above). Add tiles with statTile/featureTile. */
    LinearLayout grid(ViewGroup parent){return add(parent,new Grid(c,d(GRID_GAP)),firstGap(parent));}
    private LinearLayout gridCell(LinearLayout grid){
        LinearLayout cell=surface(t.surface,TILE_PAD);grid.addView(cell,new LinearLayout.LayoutParams(0,-1,1));return cell;
    }
    /** Tiles side by side in equal columns. When a word of a tile would not fit its column (large font), the tiles stack instead of breaking words. */
    private static final class Grid extends LinearLayout {
        private final int gap;
        Grid(Context c,int gap){super(c);this.gap=gap;setGravity(Gravity.TOP);setBaselineAligned(false);}
        @Override protected void onMeasure(int w,int h){
            int n=getChildCount();
            if(n>0&&MeasureSpec.getMode(w)!=MeasureSpec.UNSPECIFIED){
                int column=(MeasureSpec.getSize(w)-getPaddingLeft()-getPaddingRight()-(n-1)*gap)/n;boolean fits=true;
                for(int i=0;i<n;i++){View cell=getChildAt(i);fits&=widestWord(cell)<=column-cell.getPaddingLeft()-cell.getPaddingRight();}
                setOrientation(fits?HORIZONTAL:VERTICAL);
                for(int i=0;i<n;i++){
                    LayoutParams lp=(LayoutParams)getChildAt(i).getLayoutParams();lp.width=fits?0:LayoutParams.MATCH_PARENT;lp.height=fits?LayoutParams.MATCH_PARENT:LayoutParams.WRAP_CONTENT;
                    lp.weight=fits?1:0;lp.setMarginStart(fits&&i>0?gap:0);lp.resolveLayoutDirection(getLayoutDirection());lp.topMargin=fits||i==0?0:gap;
                }
            }
            super.onMeasure(w,h);
        }
    }
    /** Width of the longest single word in a view's texts: what a column must offer so that no word is broken. */
    private static float widestWord(View v){
        float widest=0;
        if(v instanceof TextView){TextView label=(TextView)v;for(String word:label.getText().toString().split("\\s+"))widest=Math.max(widest,label.getPaint().measureText(word));return widest+label.getPaddingLeft()+label.getPaddingRight();}
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)widest=Math.max(widest,widestWord(g.getChildAt(i)));}
        return widest;
    }

    // ---- section label & text ------------------------------------------------------------------

    /** Overline section label above a group ("PERSONAL EXPERIENCE"). */
    TextView sectionLabel(ViewGroup parent,CharSequence s){
        TextView v=text(s,Type.OVERLINE,t.textSecondary);v.setAccessibilityHeading(true);v.setTag(R.id.kit_role,"section");
        add(parent,v,parent.getChildCount()>0?SECTION_GAP:0);return v;
    }
    /** Section label with the number of rows under it on the right ("LEARNED … 12"). */
    TextView sectionLabel(ViewGroup parent,CharSequence s,CharSequence count){
        LinearLayout head=line();head.setTag(R.id.kit_role,"section");
        TextView v=text(s,Type.OVERLINE,t.textSecondary);v.setAccessibilityHeading(true);head.addView(v,new LinearLayout.LayoutParams(0,-2,1));
        head.addView(text(count,Type.DATA_SMALL,t.textTertiary));
        add(parent,head,parent.getChildCount()>0?SECTION_GAP:0);return v;
    }
    /** Explanatory paragraph (body, secondary). Inside a card it sits 8dp below the previous element. */
    TextView paragraph(ViewGroup parent,CharSequence s){
        TextView v=text(s,Type.BODY,t.textSecondary);boolean inCard=parent.getBackground()!=null;
        add(parent,v,inCard?INLINE_GAP:GRID_GAP);return v;
    }
    /** Caption / footnote under a visualisation: what + period + sample (label, secondary). */
    TextView caption(ViewGroup parent,CharSequence s){TextView v=text(s,Type.LABEL,t.textSecondary);add(parent,v,12);return v;}
    void markTitle(View v){v.setTag(R.id.kit_role,"title");}

    // ---- icon tile, header ---------------------------------------------------------------------

    /** Icon tile (6.2): 40dp, radius 12, accentContainer, 22dp glyph in accent. hero = 48dp / radius 14 / 26dp. */
    FrameLayout iconTile(int drawable,boolean hero,int color){
        int size=hero?ICON_TILE_HERO:ICON_TILE,glyph=hero?ICON_TILE_HERO_GLYPH:ICON_TILE_GLYPH;
        FrameLayout tile=new FrameLayout(c);tile.setBackground(bg(t.accentContainer,hero?R_INNER:R_TILE,c));
        tile.addView(icon(drawable,glyph,color),new FrameLayout.LayoutParams(d(glyph),d(glyph),Gravity.CENTER));
        tile.setLayoutParams(new LinearLayout.LayoutParams(d(size),d(size)));return tile;
    }
    /**
     * Card header (6.4): [tile] title / status … [trailing]. Returns the status TextView (may be updated later).
     * A trailing word that does not fit beside the captions (large font) moves under them, in line with the title.
     */
    TextView cardHeader(ViewGroup card,int drawable,CharSequence title,CharSequence status,int statusDotColor,View trailing){
        LinearLayout row=line();
        if(drawable!=0){row.addView(iconTile(drawable,true,t.accent));}
        boolean word=trailing instanceof TextView;
        LinearLayout captions=column();captions.setPadding(drawable!=0?d(ICON_TO_TEXT):0,0,word?0:d(INLINE_GAP),0);
        captions.addView(text(title,Type.SECTION_TITLE,t.textPrimary));
        TextView state=null;
        if(status!=null){
            LinearLayout line=line();if(statusDotColor!=0){line.addView(statusDot(statusDotColor,false));line.addView(space(6));}
            state=text(status,Type.BODY_SMALL,t.textSecondary);line.addView(state);
            if(statusDotColor!=0)alignToFirstLine(line.getChildAt(0),state);
            LinearLayout.LayoutParams lp=fill();lp.topMargin=d(STACK_TIGHT);captions.addView(line,lp);
        }
        row.addView(captions,new LinearLayout.LayoutParams(0,-2,1));
        if(word){
            int inset=drawable!=0?d(ICON_TILE_HERO+ICON_TO_TEXT):0;Beside both=new Beside(c,row,trailing,null,d(INLINE_GAP),0,d(STACK_TIGHT),false);
            both.onStack=under->trailing.setPadding(under?inset:0,0,0,0);add(card,both,INLINE_GAP);return state;
        }
        if(trailing!=null)row.addView(trailing);
        add(card,row,INLINE_GAP);return state;
    }

    /**
     * A status that wraps (large font) keeps its dot beside the first line instead of between the lines.
     * One line stays centred by the row's gravity, so headers at normal size do not move by a pixel.
     */
    static void alignToFirstLine(View dot,TextView text){
        text.addOnLayoutChangeListener((v,l,top,r,b,ol,ot,or,ob)->{
            android.text.Layout lay=text.getLayout();float y=0;
            if(lay!=null&&lay.getLineCount()>1){Paint.FontMetricsInt fm=text.getPaint().getFontMetricsInt();
                y=text.getTop()+text.getTotalPaddingTop()+lay.getLineBaseline(0)+(fm.top+fm.bottom)/2f-(dot.getTop()+dot.getHeight()/2f);}
            dot.setTranslationY(Math.round(y));
        });
    }
    /** Updates a status line created by cardHeader/statusLine: new text and dot color (dot is the sibling before it). */
    static void setStatus(TextView status,CharSequence s,int dotColor){
        status.setText(s);ViewParent p=status.getParent();
        if(p instanceof ViewGroup&&((ViewGroup)p).getChildCount()>2){View dot=((ViewGroup)p).getChildAt(0);if(dot.getBackground() instanceof GradientDrawable)((GradientDrawable)dot.getBackground().mutate()).setColor(dotColor);}
    }

    // ---- settings group & rows -----------------------------------------------------------------

    /** List group (6.3): several rows in one card, 1dp outline between rows. */
    LinearLayout settingsGroup(ViewGroup parent){
        LinearLayout group=column();group.setBackground(bg(t.surface,R_CARD,c));group.setClipToOutline(true);
        group.setTag(R.id.kit_role,"group");return add(parent,group,firstGap(parent));
    }
    /**
     * Core row: [icon tile | bare icon | none] title / subtitle … trailing. onClick may be null for static rows.
     * The title forwards programmatic clicks to the row (so automation that clicks a label still works) while touches
     * go to the row, which owns ripple and accessibility.
     */
    LinearLayout row(ViewGroup group,int drawable,boolean bare,CharSequence title,CharSequence subtitle,View trailing,Runnable onClick){
        LinearLayout captions=column();captions.setGravity(Gravity.CENTER_VERTICAL);
        TextView name=text(title,Type.ROW_TITLE,t.textPrimary);captions.addView(name);
        if(subtitle!=null&&subtitle.length()>0){TextView sub=text(subtitle,Type.BODY_SMALL,t.textSecondary);LinearLayout.LayoutParams lp=fill();lp.topMargin=d(2);captions.addView(sub,lp);}
        return row(group,drawable,bare,name,captions,subtitle==null?56:ROW_MIN,trailing,onClick);
    }
    /** The row around its captions: rule above, lead icon, trailing part, click. name is the title label inside captions. */
    private LinearLayout row(ViewGroup group,int drawable,boolean bare,TextView name,ViewGroup captions,int minHeight,View trailing,Runnable onClick){
        if(group.getChildCount()>0&&"group".equals(group.getTag(R.id.kit_role))||"disclosure".equals(group.getTag(R.id.kit_role))){
            View rule=new View(c);rule.setBackgroundColor(t.outline);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,Math.max(1,d(1)));
            lp.setMarginStart(d(ROW_PAD_H));lp.setMarginEnd(d(ROW_PAD_H));group.addView(rule,lp);
        }
        LinearLayout row=line();row.setMinimumHeight(d(minHeight));row.setPadding(d(ROW_PAD_H),d(12),d(ROW_PAD_H),d(12));row.setTag(R.id.kit_role,"row");
        if(drawable!=0){
            View lead=bare?icon(drawable,ICON_INLINE,t.accent):iconTile(drawable,false,t.accent);
            row.addView(lead);row.addView(space(bare?LEAD_GAP:ICON_TO_TEXT));
        }
        captions.setTag(R.id.kit_role,"captions");row.addView(captions,new LinearLayout.LayoutParams(0,-2,1));
        if(trailing!=null){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMarginStart(d(INLINE_GAP));row.addView(trailing,lp);}
        if(onClick!=null){
            row.setBackground(pressable(c,t.surface,0));row.setOnClickListener(v->onClick.run());
            name.setOnClickListener(v->row.performClick());name.setClickable(false);
        }
        group.addView(row,fill());return row;
    }
    /**
     * Disabled state of a row (6.3): it no longer reacts, its title steps back to tertiary, lead icon and trailing
     * control fade. The subtitle stays readable, because it has to say why the row cannot be used right now. Pass the
     * row itself or a view inside it (the Switch that switchRow returned). Returns the row, or null if there is none.
     */
    LinearLayout disable(View rowOrPart){
        View v=rowOrPart;while(!"row".equals(v.getTag(R.id.kit_role))&&v.getParent() instanceof View)v=(View)v.getParent();
        if(!"row".equals(v.getTag(R.id.kit_role)))return null;
        LinearLayout row=(LinearLayout)v;row.setOnClickListener(null);row.setClickable(false);row.setEnabled(false);row.setBackground(null);
        for(int i=0;i<row.getChildCount();i++){
            View part=row.getChildAt(i);
            if("captions".equals(part.getTag(R.id.kit_role))){
                ViewGroup captions=(ViewGroup)part;
                View first=captions.getChildAt(0);if(first instanceof Beside&&!(captions instanceof Beside))first=((Beside)first).getChildAt(0);  // statusRow: title beside its status word
                if(first instanceof TextView){TextView name=(TextView)first;name.setTextColor(t.textTertiary);name.setOnClickListener(null);name.setClickable(false);}
                // In a value row the value and the chevron live beside the title; they fade like any trailing part.
                if(captions instanceof Beside)for(int k=1;k<captions.getChildCount();k++)captions.getChildAt(k).setAlpha(DISABLED_ALPHA);
            }else{part.setAlpha(DISABLED_ALPHA);part.setEnabled(false);}
        }
        return row;
    }
    /** Puts a view of its own before the title of a row that was built without a lead icon (a tool's glyph as the keyboard draws it). */
    void lead(LinearLayout row,View lead){row.addView(lead,0);row.addView(space(LEAD_GAP),1);}
    /** Recolors the leading icon of a row (e.g. a semantic status color instead of accent). */
    void tintLead(LinearLayout row,int color){
        View lead=row.getChildAt(0);ImageView glyph=lead instanceof ImageView?(ImageView)lead:lead instanceof FrameLayout&&((FrameLayout)lead).getChildAt(0) instanceof ImageView?(ImageView)((FrameLayout)lead).getChildAt(0):null;
        if(glyph!=null)glyph.setImageTintList(ColorStateList.valueOf(color));
    }
    ImageView chevron(){return icon(R.drawable.ic_lucide_chevron_right,CHEVRON,t.textTertiary);}
    /** Navigation row with icon tile and trailing chevron. Pass bare=true for the free 20dp icon variant. */
    LinearLayout navRow(ViewGroup group,int drawable,CharSequence title,CharSequence subtitle,Runnable onClick){
        return row(group,drawable,false,title,subtitle,chevron(),onClick);
    }
    LinearLayout bareRow(ViewGroup group,int drawable,CharSequence title,CharSequence subtitle,Runnable onClick){
        return row(group,drawable,true,title,subtitle,onClick==null?null:chevron(),onClick);
    }
    /** Row with a current value on the right (dataSmall, secondary) that opens a picker. */
    LinearLayout valueRow(ViewGroup group,int drawable,CharSequence title,CharSequence value,Runnable onClick){
        return valueRow(group,drawable,title,text(value,Type.DATA_SMALL,t.textSecondary),onClick);
    }
    /** Value row whose value is a small view of its own (a colour dot before the name of the colour). */
    LinearLayout valueRow(ViewGroup group,int drawable,CharSequence title,View value,Runnable onClick){
        TextView name=text(title,Type.ROW_TITLE,t.textPrimary);
        // Title and value share the line; when they do not fit (long value, large font), the value moves under the title in full.
        return row(group,drawable,true,name,new Beside(c,name,value,chevron(),d(INLINE_GAP),d(STACK_TIGHT),d(2),true),56,null,onClick);
    }
    /** The value label of a row made by valueRow (to update it later). */
    static TextView value(LinearLayout valueRow){return (TextView)captions(valueRow).getChildAt(1);}
    /** Row with a status word on the right (e.g. "Local", "Ready"). */
    LinearLayout statusRow(ViewGroup group,int drawable,CharSequence title,CharSequence subtitle,CharSequence status){
        // Title and status share the first line; when they do not fit (large font), the status moves under the title
        // instead of squeezing it, and the subtitle keeps the full width.
        TextView name=text(title,Type.ROW_TITLE,t.textPrimary);LinearLayout captions=column();captions.setGravity(Gravity.CENTER_VERTICAL);
        captions.addView(new Beside(c,name,statusWord(status),null,d(INLINE_GAP),0,d(2),false),fill());
        if(subtitle!=null&&subtitle.length()>0){TextView sub=text(subtitle,Type.BODY_SMALL,t.textSecondary);LinearLayout.LayoutParams lp=fill();lp.topMargin=d(2);captions.addView(sub,lp);}
        return row(group,drawable,true,name,captions,subtitle==null?56:ROW_MIN,null,null);
    }
    /** Switch row: the whole row toggles; announced as a switch. Listener receives the new state. */
    Switch switchRow(ViewGroup group,int drawable,CharSequence title,CharSequence subtitle,boolean checked,java.util.function.Consumer<Boolean> onChange){
        Switch sw=satzSwitch();sw.setChecked(checked);sw.setClickable(false);sw.setFocusable(false);sw.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        sw.setOnCheckedChangeListener((v,on)->onChange.accept(on));
        LinearLayout row=row(group,drawable,true,title,subtitle,sw,()->{sw.toggle();tick(sw);});
        row.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host,AccessibilityNodeInfo info){
                super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName(Switch.class.getName());info.setCheckable(true);info.setChecked(sw.isChecked());
            }
        });
        return sw;
    }
    /** Destructive action as the last row of a group: negative title, trash icon, no chevron. Always confirm with a dialog. */
    LinearLayout destructiveRow(ViewGroup group,CharSequence title,Runnable onClick){
        LinearLayout row=row(group,R.drawable.ic_lucide_trash_2,true,title,null,null,onClick);tintLead(row,t.negative);
        ((TextView)((ViewGroup)row.getChildAt(2)).getChildAt(0)).setTextColor(t.negative);return row;
    }
    private static ViewGroup captions(LinearLayout row){
        for(int i=0;i<row.getChildCount();i++)if("captions".equals(row.getChildAt(i).getTag(R.id.kit_role)))return (ViewGroup)row.getChildAt(i);
        throw new IllegalArgumentException("not a Kit row");
    }
    /** Action as a row (6.3): accent title, optional accent icon, no chevron. "Add word" above a list, "Show all" under it. */
    LinearLayout actionRow(ViewGroup group,int drawable,CharSequence title,Runnable onClick){
        LinearLayout row=row(group,drawable,true,title,null,null,onClick);((TextView)captions(row).getChildAt(0)).setTextColor(t.accent);return row;
    }
    /**
     * Disclosure row (6.28): a row of a group that opens and closes the rows under it in place. The chevron points down
     * while closed and up while open. The rows under it start where its title starts, their rules too, so they read as
     * part of it; each stays pressable to the edge. Returns the box to add those rows to (with row(), like a group).
     * open is the state to start in, onToggle hears each change. Screen readers hear a button that expands or collapses.
     */
    LinearLayout disclosure(ViewGroup group,int drawable,CharSequence title,CharSequence subtitle,boolean open,java.util.function.Consumer<Boolean> onToggle){
        ImageView chevron=icon(R.drawable.ic_lucide_chevron_right,CHEVRON,t.textTertiary);chevron.setRotation(open?-90:90);
        LinearLayout inner=column();inner.setVisibility(open?View.VISIBLE:View.GONE);
        int indent=d(drawable!=0?ICON_INLINE+LEAD_GAP:0);
        inner.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener(){
            @Override public void onChildViewAdded(View parent,View child){
                if("row".equals(child.getTag(R.id.kit_role)))child.setPaddingRelative(child.getPaddingStart()+indent,child.getPaddingTop(),child.getPaddingEnd(),child.getPaddingBottom());
                else if(child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams){ViewGroup.MarginLayoutParams lp=(ViewGroup.MarginLayoutParams)child.getLayoutParams();lp.setMarginStart(lp.getMarginStart()+indent);child.setLayoutParams(lp);}
            }
            @Override public void onChildViewRemoved(View parent,View child){}
        });
        // row() draws a rule above every inner row, the first one included: it parts the inner rows from the disclosure row.
        inner.setTag(R.id.kit_role,"disclosure");
        boolean[] state={open};LinearLayout[] head={null};
        head[0]=row(group,drawable,true,title,subtitle,chevron,()->{
            state[0]=!state[0];inner.setVisibility(state[0]?View.VISIBLE:View.GONE);tick(head[0]);
            float to=state[0]?-90:90;boolean calm=reducedMotion(c);
            if(calm)chevron.setRotation(to);else chevron.animate().rotation(to).setDuration(MS_SHORT).setInterpolator(Style.move()).start();
            // What opens below the screen's edge is brought into view, the row itself kept on screen.
            if(state[0])inner.post(()->head[0].requestRectangleOnScreen(new Rect(0,0,head[0].getWidth(),head[0].getHeight()+inner.getHeight()),calm));
            if(onToggle!=null)onToggle.accept(state[0]);
        });
        head[0].setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host,AccessibilityNodeInfo info){
                super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName(Button.class.getName());
                info.addAction(state[0]?AccessibilityNodeInfo.AccessibilityAction.ACTION_COLLAPSE:AccessibilityNodeInfo.AccessibilityAction.ACTION_EXPAND);
                if(android.os.Build.VERSION.SDK_INT>=30)info.setStateDescription(c.getString(state[0]?R.string.kit_expanded:R.string.kit_collapsed));
            }
            @Override public boolean performAccessibilityAction(View host,int action,android.os.Bundle args){
                if(action==AccessibilityNodeInfo.ACTION_EXPAND&&!state[0]||action==AccessibilityNodeInfo.ACTION_COLLAPSE&&state[0])return host.performClick();
                return super.performAccessibilityAction(host,action,args);
            }
        });
        group.addView(inner,fill());return inner;
    }
    /**
     * Row whose title is something typed literally (a shortcut): the technical voice instead of the UI voice. The
     * subtitle (what it stands for) keeps to two lines.
     */
    LinearLayout typedRow(ViewGroup group,CharSequence typed,CharSequence subtitle,View trailing,Runnable onClick){
        LinearLayout row=row(group,0,true,typed,subtitle,trailing,onClick);ViewGroup captions=captions(row);
        Style.type((TextView)captions.getChildAt(0),Type.WORD);
        if(captions.getChildCount()>1){TextView sub=(TextView)captions.getChildAt(1);sub.setMaxLines(2);sub.setEllipsize(TextUtils.TruncateAt.END);}
        return row;
    }
    /**
     * A learned correction as a row (6.25): the typed word above the word it becomes, both in the technical voice and
     * compared letter by letter like proof(): dropped letters struck through in negative, added ones underlined in
     * positive. Up to two short facts stand right-aligned beside the pair. description is what a screen reader says.
     */
    LinearLayout pairRow(ViewGroup group,String typed,String target,CharSequence fact,CharSequence second,CharSequence description,Runnable onClick){
        boolean[][] kept=common(typed,target);LinearLayout facts=column(),pair=column();
        for(CharSequence line:new CharSequence[]{fact,second})if(line!=null){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.gravity=Gravity.END;lp.topMargin=facts.getChildCount()>0?d(STACK_TIGHT):0;
            facts.addView(text(line,Type.DATA_SMALL,facts.getChildCount()>0?t.textTertiary:t.textSecondary),lp);
        }
        TextView from=text(marked(typed,kept[0],t.negative,true),Type.WORD,t.textSecondary),to=text(marked(target,kept[1],t.positiveText,false),Type.WORD,t.textPrimary);
        pair.addView(from);LinearLayout.LayoutParams under=fill();under.topMargin=d(2);pair.addView(to,under);
        Beside captions=new Beside(c,pair,facts.getChildCount()>0?facts:null,null,d(ICON_TO_TEXT),0,d(INLINE_GAP),true);
        // Beside the pair the facts end on the row's right edge; under it they start where the words start.
        captions.onStack=stacked->{for(int i=0;i<facts.getChildCount();i++)((LinearLayout.LayoutParams)facts.getChildAt(i).getLayoutParams()).gravity=stacked?Gravity.START:Gravity.END;};
        LinearLayout row=row(group,0,true,from,captions,ROW_MIN,null,onClick);row.setContentDescription(description);return row;
    }
    /**
     * Stepper (Stufenregler, DECISIONS 2026-12-04): a few named stops on a rail of square pixels, the language of the
     * dictation strip. The rail fills in the accent up to the chosen stop; the stop itself is a larger pixel with a soft
     * edge. Drag or tap snaps to a stop and ticks; each name under the rail is a button of its own. Announced as a
     * range with the name of the stop. First used by "Charakter", later by the correction strength (roadmap M3).
     */
    LinearLayout stepper(ViewGroup parent,String[] names,int value,java.util.function.IntConsumer onChange){
        LinearLayout box=column();Stepper rail=new Stepper(names,value);box.addView(rail,new LinearLayout.LayoutParams(-1,d(STEPPER_H)));
        LinearLayout labels=line();labels.setGravity(Gravity.TOP);box.addView(labels,fill());
        java.util.List<TextView> views=new java.util.ArrayList<>();
        Runnable paint=()->{for(int i=0;i<views.size();i++){TextView v=views.get(i);boolean on=i==rail.value;v.setTextColor(on?t.textPrimary:t.textSecondary);v.setSelected(on);
            if(android.os.Build.VERSION.SDK_INT>=30)v.setStateDescription(on?c.getString(R.string.design_selected):null);}};
        for(int i=0;i<names.length;i++){
            int stop=i;TextView v=text(names[i],Type.LABEL,t.textSecondary);v.setMinHeight(d(TOUCH_MIN));
            v.setGravity((i==0?Gravity.START:i==names.length-1?Gravity.END:Gravity.CENTER_HORIZONTAL)|Gravity.CENTER_VERTICAL);
            v.setBackground(pressable(c,t.surface,R_SMALL));v.setOnClickListener(x->rail.choose(stop,true));
            labels.addView(v,new LinearLayout.LayoutParams(0,-2,1));views.add(v);
        }
        rail.moved=paint;rail.changed=onChange::accept;paint.run();
        add(parent,box,STEPPER_GAP);return box;
    }
    private final class Stepper extends View {
        final String[] names;int value;java.util.function.IntConsumer changed;Runnable moved;private final Paint paint=new Paint();
        /** While a finger drags the rail only the picture follows; the choice is reported when it lifts (a redraw would take the rail away mid-drag). */
        private boolean dragging;private int reported;
        Stepper(String[] names,int value){
            super(c);this.names=names;this.value=Math.max(0,Math.min(names.length-1,value));reported=this.value;setFocusable(true);setClickable(true);
            setContentDescription(null);
        }
        /** Inset of the end stops: half the thumb, its halo and the focus ring with its stroke, so the thumb at either end stays whole (seen cut on the phone, 0.8.8). */
        private float pad(){return d(STEPPER_THUMB)/2f+2*d(STEPPER_PIXEL)+d(SELECT_STROKE);}
        private float x(int stop){float pad=pad();return pad+stop*(getWidth()-2*pad)/(names.length-1);}
        void choose(int stop,boolean touched){
            stop=Math.max(0,Math.min(names.length-1,stop));if(stop==value)return;value=stop;if(touched)tick(this);invalidate();
            sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SELECTED);if(moved!=null)moved.run();if(!dragging)report();
        }
        private void report(){if(value==reported)return;reported=value;if(changed!=null)changed.accept(value);}
        /** Where the finger landed; the rail takes the touch only once it moves sideways, so a vertical swipe still scrolls the page (E, PR #344). */
        private float downX,downY;private boolean vertical;
        @Override public boolean onTouchEvent(MotionEvent e){
            int a=e.getActionMasked();float span=(getWidth()-2*pad())/(names.length-1);
            if(a==MotionEvent.ACTION_DOWN){downX=e.getX();downY=e.getY();dragging=false;vertical=false;return true;}
            if(vertical)return false;                                      // a vertical swipe the page could not scroll must not pick a step on lifting (E, 0.9.4)
            if(a==MotionEvent.ACTION_MOVE&&!dragging){
                float dx=Math.abs(e.getX()-downX),dy=Math.abs(e.getY()-downY),slop=ViewConfiguration.get(c).getScaledTouchSlop();
                if(dx<slop&&dy<slop)return true;
                if(dy>=dx){vertical=true;return false;}                                   // up or down: the page scrolls and takes the touch
                getParent().requestDisallowInterceptTouchEvent(true);dragging=true;
            }
            if(a==MotionEvent.ACTION_MOVE||a==MotionEvent.ACTION_UP){
                choose(Math.round((e.getX()-pad())/span),true);
                if(a==MotionEvent.ACTION_UP){dragging=false;performClick();report();}return true;
            }
            if(a==MotionEvent.ACTION_CANCEL){dragging=false;report();return true;}
            return super.onTouchEvent(e);
        }
        @Override public boolean performClick(){return super.performClick();}
        @Override protected void onDraw(Canvas canvas){
            float cy=getHeight()/2f,grid=d(STEPPER_GRID),px=d(STEPPER_PIXEL),on=x(value);
            for(float x=x(0);x<=x(names.length-1)+.5f;x+=grid){
                boolean lit=x<=on;paint.setColor(lit?t.accent:t.outlineStrong);canvas.drawRect(x-px/2,cy-px/2,x+px/2,cy+px/2,paint);
            }
            for(int i=0;i<names.length;i++){float x=x(i),s=d(STEPPER_STOP);paint.setColor(i<=value?t.accent:t.outlineStrong);canvas.drawRect(x-s/2,cy-s/2,x+s/2,cy+s/2,paint);}
            float k=d(STEPPER_THUMB),halo=d(STEPPER_PIXEL);
            paint.setColor(t.accent);paint.setAlpha(Math.round(255*FX_HALO_ALPHA));canvas.drawRect(on-k/2-halo,cy-k/2-halo,on+k/2+halo,cy+k/2+halo,paint);
            paint.setAlpha(255);canvas.drawRect(on-k/2,cy-k/2,on+k/2,cy+k/2,paint);
            if(isFocused()){paint.setColor(t.textPrimary);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(d(SELECT_STROKE));
                canvas.drawRect(on-k/2-halo*2,cy-k/2-halo*2,on+k/2+halo*2,cy+k/2+halo*2,paint);paint.setStyle(Paint.Style.FILL);}
        }
        @Override public boolean onKeyDown(int code,KeyEvent e){
            if(code==KeyEvent.KEYCODE_DPAD_LEFT){choose(value-1,true);return true;}if(code==KeyEvent.KEYCODE_DPAD_RIGHT){choose(value+1,true);return true;}
            return super.onKeyDown(code,e);
        }
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(info);info.setClassName(SeekBar.class.getName());
            info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,0,names.length-1,value));
            if(android.os.Build.VERSION.SDK_INT>=30)info.setStateDescription(names[value]);else info.setText(names[value]);
            if(value>0)info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
            if(value<names.length-1)info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        }
        @Override public boolean performAccessibilityAction(int action,android.os.Bundle args){
            if(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD){choose(value+1,false);return true;}
            if(action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD){choose(value-1,false);return true;}
            return super.performAccessibilityAction(action,args);
        }
    }
    /** Switch styled per 6.14: on = accent track / background thumb; off = surfaceHigh track / tertiary thumb. */
    Switch satzSwitch(){
        // Material proportions: track 52×32dp; thumb 24dp when on, 16dp when off; track visible around the thumb.
        Switch sw=new Switch(c);int[] on={android.R.attr.state_checked};
        GradientDrawable trackOn=new GradientDrawable();trackOn.setColor(t.accent);trackOn.setCornerRadius(d(16));trackOn.setSize(d(52),d(32));
        GradientDrawable trackOff=new GradientDrawable();trackOff.setColor(t.surfaceHigh);trackOff.setStroke(d(2),t.outlineStrong);trackOff.setCornerRadius(d(16));trackOff.setSize(d(52),d(32));
        StateListDrawable track=new StateListDrawable();track.addState(on,trackOn);track.addState(new int[0],trackOff);
        // The thumb draws its own circle. Switch derives the travel from the thumb's padding, and the former inset thumbs
        // reported 5dp of padding in both states, which pushed the checked circle 4dp past the right end of the track.
        Drawable thumb=new Drawable(){
            final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);boolean checked;int alpha=255;
            @Override public boolean isStateful(){return true;}
            @Override protected boolean onStateChange(int[] state){
                boolean now=false;for(int s:state)if(s==android.R.attr.state_checked)now=true;
                if(now==checked)return false;checked=now;invalidateSelf();return true;
            }
            @Override public int getIntrinsicWidth(){return d(26);} @Override public int getIntrinsicHeight(){return d(32);}
            @Override public void draw(Canvas canvas){
                // Position along the track (0 = off, 1 = on), read from where Switch placed this drawable, so the circle follows drags and the toggle animation.
                Rect at=getBounds(),rail=track.getBounds();int range=rail.width()-at.width();
                float f=range>0?Math.max(0f,Math.min(1f,(at.left-rail.left)/(float)range)):checked?1f:0f;
                float h=rail.height()>0?rail.height():at.height(),left=rail.width()>0?rail.left:at.left,span=rail.width()>0?rail.width():at.width()*2;
                // Material proportions: 16dp circle centred 16dp from the left end when off, 24dp circle 16dp from the right end when on.
                float cx=left+h/2f+f*(span-h),cy=at.exactCenterY(),r=d(8)+f*(d(12)-d(8));
                paint.setColor(checked?t.background:t.textTertiary);paint.setAlpha(paint.getAlpha()*alpha/255);canvas.drawCircle(cx,cy,r,paint);
            }
            @Override public void setAlpha(int value){alpha=value;invalidateSelf();}
            @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);}
            @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        };
        sw.setThumbDrawable(thumb);sw.setTrackDrawable(track);sw.setThumbTintList(null);sw.setTrackTintList(null);
        sw.setSwitchMinWidth(d(52));sw.setShowText(false);sw.setBackground(null);
        return sw;
    }

    // ---- status --------------------------------------------------------------------------------

    /** 6dp status dot (6.7). pulse only while the represented process is really running. */
    View statusDot(int color,boolean pulse){
        View dot=new View(c);dot.setBackground(bg(color,R_FULL,c));dot.setLayoutParams(new LinearLayout.LayoutParams(d(STATUS_DOT),d(STATUS_DOT)));
        if(pulse&&!reducedMotion(c)){
            android.animation.ObjectAnimator a=android.animation.ObjectAnimator.ofFloat(dot,"alpha",1f,.35f);
            a.setDuration(MS_AMBIENT/2);a.setRepeatMode(android.animation.ValueAnimator.REVERSE);a.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            dot.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
                public void onViewAttachedToWindow(View v){a.start();} public void onViewDetachedFromWindow(View v){a.cancel();}
            });
        }
        return dot;
    }
    /** Dot + text status line ("● Actively learning"). */
    LinearLayout statusLine(ViewGroup parent,int dotColor,CharSequence s,boolean pulse){
        LinearLayout l=line();l.addView(statusDot(dotColor,pulse));l.addView(space(INLINE_GAP));l.addView(text(s,Type.BODY_SMALL,t.textSecondary));
        return add(parent,l,INLINE_GAP);
    }
    /** Pill (6.8): 28dp, fully round, surfaceHigh, dataSmall secondary ("On-device"). */
    TextView pill(CharSequence s){
        TextView v=text(s,Type.DATA_SMALL,t.textSecondary);v.setGravity(Gravity.CENTER);v.setMinHeight(d(PILL_H));v.setPadding(d(12),0,d(12),0);
        v.setBackground(bg(t.surfaceHigh,R_FULL,c));return v;
    }
    /** Status word without background ("Ready", "Local"). */
    TextView statusWord(CharSequence s){return text(s,Type.DATA_SMALL,t.textSecondary);}

    // ---- metrics -------------------------------------------------------------------------------

    /**
     * Stat tile (6.5) in a grid row. labelFirst=false: icon → value → label (dashboard); true: icon → label → value.
     * value null shows "—" (no data). Text values ("Available") pass medium=true.
     */
    LinearLayout statTile(LinearLayout grid,int drawable,int iconColor,CharSequence value,CharSequence label,boolean labelFirst,boolean medium){
        LinearLayout cell=gridCell(grid);
        if(drawable!=0){ImageView i=icon(drawable,ICON_TILE_GLYPH,iconColor);cell.addView(i);}
        TextView v=text(value==null?"—":value,medium?Type.METRIC_MEDIUM:Type.METRIC_LARGE,value==null?t.textTertiary:t.textPrimary);
        TextView l=text(label,Type.LABEL,t.textSecondary);
        LinearLayout.LayoutParams first=fill();first.topMargin=d(drawable!=0?12:0);
        LinearLayout.LayoutParams second=fill();second.topMargin=d(labelFirst?6:4);
        if(labelFirst){cell.addView(l,first);cell.addView(v,second);}else{cell.addView(v,first);cell.addView(l,second);}
        cell.setContentDescription(label+": "+(value==null?"—":value));cell.setFocusable(true);return cell;
    }
    /** Row of 2–3 compact metrics inside a card (value metricMedium over label). Add cells with miniMetric. */
    LinearLayout metricRow(ViewGroup card){return add(card,new MetricRow(c,d(INLINE_GAP)),16);}
    /** Metrics side by side in equal columns, each ending in a gap. When a value or one word of a label would not fit its column (large font), they stack instead of running into each other. */
    private static final class MetricRow extends LinearLayout {
        private final int gap;
        MetricRow(Context c,int gap){super(c);this.gap=gap;setGravity(Gravity.TOP);setBaselineAligned(false);}
        @Override protected void onMeasure(int w,int h){
            int n=getChildCount(),free=MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED);
            if(n>0&&MeasureSpec.getMode(w)!=MeasureSpec.UNSPECIFIED){
                int column=(MeasureSpec.getSize(w)-getPaddingLeft()-getPaddingRight())/n;boolean fits=true;
                for(int i=0;i<n;i++){
                    View cell=getChildAt(i),value=cell instanceof ViewGroup&&((ViewGroup)cell).getChildCount()>0?((ViewGroup)cell).getChildAt(0):cell;
                    value.measure(free,free);fits&=Math.max(value.getMeasuredWidth(),widestWord(cell))+gap<=column;
                }
                setOrientation(fits?HORIZONTAL:VERTICAL);
                for(int i=0;i<n;i++){
                    LayoutParams lp=(LayoutParams)getChildAt(i).getLayoutParams();lp.width=fits?0:LayoutParams.MATCH_PARENT;lp.weight=fits?1:0;lp.topMargin=fits||i==0?0:2*gap;
                    lp.setMarginEnd(fits?gap:0);lp.resolveLayoutDirection(getLayoutDirection());
                }
            }
            super.onMeasure(w,h);
        }
    }
    /** One compact metric: value (metricMedium; "—" when null) over label (label, secondary). */
    LinearLayout miniMetric(LinearLayout row,CharSequence value,CharSequence label){
        LinearLayout cell=column();
        cell.addView(text(value==null?"—":value,Type.METRIC_MEDIUM,value==null?t.textTertiary:t.textPrimary));
        LinearLayout.LayoutParams lp=fill();lp.topMargin=d(4);cell.addView(text(label,Type.LABEL,t.textSecondary),lp);
        cell.setContentDescription(label+": "+(value==null?"—":value));cell.setFocusable(true);
        row.addView(cell,new LinearLayout.LayoutParams(0,-2,1));return cell;
    }
    /** One compact metric from a real count: counts up once on the screen's entrance; null shows "—" (not available). */
    LinearLayout miniCount(LinearLayout row,Long value,CharSequence label){
        LinearLayout cell=miniMetric(row,value==null?null:number(value),label);
        if(value!=null)count((TextView)cell.getChildAt(0),value);return cell;
    }
    /**
     * Trend line inside a card: label over the period's real sum on the left, a sparkline of the daily values on the
     * right. Every row has its own scale, so a large series does not flatten a small one; rows compare by shape, the
     * sums by their numbers.
     */
    LinearLayout trendRow(ViewGroup card,CharSequence label,long sum,float[] daily,int color){
        LinearLayout row=line();LinearLayout captions=column();captions.addView(text(label,Type.LABEL,t.textSecondary));
        TextView v=text("",Type.METRIC_MEDIUM,t.textPrimary);count(v,sum);LinearLayout.LayoutParams lp=fill();lp.topMargin=d(4);captions.addView(v,lp);
        row.addView(captions,new LinearLayout.LayoutParams(0,-2,1));row.addView(space(INLINE_GAP));row.addView(new Charts.Sparkline(c,daily,color),new LinearLayout.LayoutParams(d(TREND_W),d(TREND_H)));
        row.setContentDescription(label+": "+number(sum));row.setFocusable(true);return add(card,row,18);
    }
    /** Metric header (6.6): label → large value + optional delta on the same baseline. delta only with a defined basis. */
    LinearLayout metricHeader(ViewGroup parent,CharSequence label,CharSequence value,CharSequence delta,boolean deltaPositive){
        LinearLayout box=column();box.addView(text(label,Type.LABEL,t.textSecondary));
        LinearLayout line=line();line.setGravity(Gravity.BOTTOM);
        line.addView(text(value,Type.METRIC_LARGE,t.textPrimary));
        if(delta!=null){TextView dv=text(delta,Type.DATA_SMALL,deltaPositive?t.positive:t.negative);dv.setPadding(d(INLINE_GAP),0,0,d(4));line.addView(dv);}
        LinearLayout.LayoutParams lp=fill();lp.topMargin=d(8);box.addView(line,lp);return add(parent,box,INLINE_GAP);
    }

    // ---- bars & lists --------------------------------------------------------------------------

    /** 6dp rounded bar with track; fraction 0..1. */
    View scoreBar(float fraction,int fill){
        View bar=new View(c){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas){
                float h=getHeight(),w=getWidth(),r=h/2f;p.setColor(t.track);canvas.drawRoundRect(0,0,w,h,r,r,p);
                float f=Math.max(0,Math.min(1,fraction));if(f>0){p.setColor(fill);canvas.drawRoundRect(0,0,Math.max(h,w*f),h,r,r,p);}
            }
        };
        bar.setLayoutParams(new LinearLayout.LayoutParams(-1,d(BAR_H)));bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return bar;
    }
    /** Ranking row (6.9): "01" · word · score; bar below (rank 1 accentStrong, others accentMuted). */
    LinearLayout rankingRow(ViewGroup card,int rank,CharSequence word,CharSequence scoreText,float fraction){
        LinearLayout box=column();LinearLayout head=line();
        head.addView(text(String.format(java.util.Locale.ROOT,"%02d",rank),Type.DATA_SMALL,t.textTertiary));head.addView(space(INLINE_GAP));
        head.addView(text(word,Type.ROW_TITLE,t.textPrimary),new LinearLayout.LayoutParams(0,-2,1));
        head.addView(text(scoreText,Type.DATA_SMALL,t.accent));box.addView(head);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,d(BAR_H));lp.topMargin=d(8);View bar=scoreBar(fraction,rank==1?t.accentStrong:t.accentMuted);box.addView(bar,lp);
        box.setContentDescription(rank+". "+word+", "+scoreText);box.setFocusable(true);return add(card,box,14);
    }
    /** Distribution row (6.9): name left, value right, bar in category color. */
    LinearLayout distributionRow(ViewGroup card,CharSequence name,CharSequence valueText,float fraction,int color){
        LinearLayout box=column();LinearLayout head=line();
        head.addView(text(name,Type.ROW_TITLE,t.textPrimary),new LinearLayout.LayoutParams(0,-2,1));head.addView(text(valueText,Type.DATA_SMALL,t.textPrimary));
        box.addView(head);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,d(BAR_H));lp.topMargin=d(8);box.addView(scoreBar(fraction,color),lp);
        box.setContentDescription(name+", "+valueText);box.setFocusable(true);return add(card,box,14);
    }
    /** Signal row (6.10): name (body, primary) left, state (dataSmall, tertiary) right. Missing capabilities are shown. */
    View signalRow(ViewGroup card,CharSequence name,CharSequence state){
        // Like factRow: the state moves under the name when both do not fit on one line.
        Beside l=new Beside(c,text(name,Type.BODY,t.textPrimary),text(state,Type.DATA_SMALL,t.textTertiary),null,d(INLINE_GAP),0,d(2),false);
        l.setMinimumHeight(d(32));return add(card,l,STACK_TIGHT);
    }
    /** Key/value line inside a card for compact facts ("Taps · 37"). */
    View factRow(ViewGroup card,CharSequence name,CharSequence value){
        // The value stands at the right end; when name and value do not fit on one line (large font), it moves under the name.
        Beside l=new Beside(c,text(name,Type.BODY,t.textSecondary),text(value,Type.DATA_SMALL,t.textPrimary),null,d(INLINE_GAP),0,d(2),false);
        l.setMinimumHeight(d(28));return add(card,l,STACK_TIGHT);
    }
    /**
     * Legend items side by side (dot and label each, made with line()), hgapDp apart. An item that no longer fits on
     * the line starts the next one (large font), instead of squeezing its label into a narrow column.
     */
    ViewGroup legend(int hgapDp){return new Flow(c,d(hgapDp),d(STACK_TIGHT));}
    private static final class Flow extends ViewGroup {
        private final int hgap,vgap;
        Flow(Context c,int hgap,int vgap){super(c);this.hgap=hgap;this.vgap=vgap;}
        @Override protected void onMeasure(int w,int h){
            int width=MeasureSpec.getSize(w),x=0,y=0,lineH=0,child=MeasureSpec.makeMeasureSpec(width,MeasureSpec.AT_MOST),free=MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED);
            for(int i=0;i<getChildCount();i++){View v=getChildAt(i);v.measure(child,free);
                if(x>0&&x+v.getMeasuredWidth()>width){x=0;y+=lineH+vgap;lineH=0;}
                x+=v.getMeasuredWidth()+hgap;lineH=Math.max(lineH,v.getMeasuredHeight());}
            setMeasuredDimension(width,y+lineH);
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
            int width=r-l,x=0,y=0,start=0;
            while(start<getChildCount()){
                int end=start,lineH=0,w=0;
                while(end<getChildCount()){int cw=getChildAt(end).getMeasuredWidth();if(end>start&&w+cw>width)break;w+=cw+hgap;lineH=Math.max(lineH,getChildAt(end).getMeasuredHeight());end++;}
                x=0;for(int i=start;i<end;i++){View v=getChildAt(i);int top=y+(lineH-v.getMeasuredHeight())/2;v.layout(x,top,x+v.getMeasuredWidth(),top+v.getMeasuredHeight());x+=v.getMeasuredWidth()+hgap;}
                y+=lineH+vgap;start=end;
            }
        }
    }

    // ---- sequences, proofs ---------------------------------------------------------------------

    /** Step states for step(). */
    static final int STEP_DONE=0,STEP_NOW=1,STEP_LATER=2;
    /**
     * One step of a real sequence (setup): numbered marker (done = check, now = number on accent, later = number in
     * outline) and title; the current step also shows its explanation. Returns the column under the title, where the
     * current step's buttons go.
     */
    LinearLayout step(ViewGroup card,int number,int state,CharSequence title,CharSequence body){
        LinearLayout row=line();row.setGravity(Gravity.TOP);
        FrameLayout mark=new FrameLayout(c);GradientDrawable disc=bg(state==STEP_NOW?t.accent:state==STEP_DONE?t.surfaceHigh:t.surface,R_FULL,c);
        if(state==STEP_LATER)disc.setStroke(Math.max(1,d(1)),t.outlineStrong);mark.setBackground(disc);
        if(state==STEP_DONE)mark.addView(icon(R.drawable.ic_lucide_check,ICON_SMALL,t.positive),new FrameLayout.LayoutParams(d(ICON_SMALL),d(ICON_SMALL),Gravity.CENTER));
        else{TextView n=text(String.valueOf(number),Type.DATA_SMALL,state==STEP_NOW?t.textOnAccent:t.textTertiary);n.setTypeface(mono(c,700));n.setGravity(Gravity.CENTER);mark.addView(n,new FrameLayout.LayoutParams(-1,-1));}
        row.addView(mark,new LinearLayout.LayoutParams(d(STEP_MARK),d(STEP_MARK)));row.addView(space(14));
        LinearLayout captions=column();TextView name=text(title,state==STEP_NOW?Type.SECTION_TITLE:Type.ROW_TITLE,state==STEP_NOW?t.textPrimary:t.textSecondary);
        name.setMinHeight(d(STEP_MARK));captions.addView(name);
        if(state==STEP_NOW&&body!=null){TextView b=text(body,Type.BODY,t.textSecondary);LinearLayout.LayoutParams lp=fill();lp.topMargin=d(STACK_TIGHT);captions.addView(b,lp);}
        row.addView(captions,new LinearLayout.LayoutParams(0,-2,1));
        row.setContentDescription(number+". "+title+(state==STEP_DONE?", "+c.getString(R.string.step_done):""));add(card,row,20);return captions;
    }
    /**
     * Proof of a correction: the typed word above the candidate in the technical voice, compared letter by letter.
     * Letters that were dropped or replaced are struck through in negative in the typed word; letters that were added
     * or put in their place are underlined in positive in the candidate; letters that stayed are primary. target may be
     * null (no candidate): then only the typed word is shown.
     */
    LinearLayout proof(ViewGroup card,CharSequence typedLabel,String typed,CharSequence targetLabel,String target){
        LinearLayout box=column();boolean[][] kept=target==null?null:common(typed,target);
        box.addView(text(typedLabel,Type.LABEL,t.textSecondary));
        LinearLayout.LayoutParams wp=fill();wp.topMargin=d(6);box.addView(text(marked(typed,kept==null?null:kept[0],t.negative,true),Type.WORD_LARGE,t.textPrimary),wp);
        if(target!=null){
            LinearLayout.LayoutParams lp=fill();lp.topMargin=d(14);box.addView(text(targetLabel,Type.LABEL,t.textSecondary),lp);
            LinearLayout.LayoutParams tp=fill();tp.topMargin=d(6);box.addView(text(marked(target,kept[1],t.positiveText,false),Type.WORD_LARGE,t.textPrimary),tp);
        }
        box.setContentDescription(typedLabel+": "+typed+(target==null?"":". "+targetLabel+": "+target));box.setFocusable(true);return add(card,box,INLINE_GAP);
    }
    private static CharSequence marked(String word,boolean[] kept,int color,boolean strike){
        android.text.SpannableString out=new android.text.SpannableString(word);if(kept==null)return out;
        for(int i=0;i<word.length();i++)if(!kept[i]){
            out.setSpan(new android.text.style.ForegroundColorSpan(color),i,i+1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            out.setSpan(strike?new android.text.style.StrikethroughSpan():new android.text.style.UnderlineSpan(),i,i+1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return out;
    }
    /** Longest common subsequence of two words: [0][i] = letter i of a also stands in b, [1][j] = letter j of b also stands in a. */
    static boolean[][] common(String a,String b){
        int n=a.length(),m=b.length();int[][] len=new int[n+1][m+1];
        for(int i=n-1;i>=0;i--)for(int j=m-1;j>=0;j--)len[i][j]=a.charAt(i)==b.charAt(j)?len[i+1][j+1]+1:Math.max(len[i+1][j],len[i][j+1]);
        boolean[][] kept={new boolean[n],new boolean[m]};
        for(int i=0,j=0;i<n&&j<m;){
            if(a.charAt(i)==b.charAt(j)){kept[0][i++]=true;kept[1][j++]=true;}
            else if(len[i+1][j]>=len[i][j+1])i++;else j++;
        }
        return kept;
    }

    /** The two lines of a writing sheet: the sentence to copy and the user's own line under it. */
    static final class Sheet {
        final TextView model;final EditText line;
        private final android.text.style.ForegroundColorSpan lit,flaw;
        Sheet(TextView model,EditText line,int litColor,int flawColor){
            this.model=model;this.line=line;lit=new android.text.style.ForegroundColorSpan(litColor);flaw=new android.text.style.ForegroundColorSpan(flawColor);
        }
        /** Puts a new sentence on the sheet, unlit. */
        void model(CharSequence sentence){model.setText(sentence,TextView.BufferType.SPANNABLE);}
        /** Lights the first n characters of the model and marks [from,to) of the typed line as differing (from < 0: nothing). */
        void proof(int n,int from,int to){
            android.text.Spannable m=(android.text.Spannable)model.getText();m.removeSpan(lit);
            if(n>0)m.setSpan(lit,0,Math.min(n,m.length()),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            android.text.Editable e=line.getText();e.removeSpan(flaw);
            if(from>=0&&from<to&&to<=e.length())e.setSpan(flaw,from,to,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }
    /**
     * Writing sheet (6.24): the sentence to copy above, the user's own line below, in one card. Both are set in the
     * same type with the same insets, so what is typed stands letter for letter under the model. The model starts
     * unlit (secondary); Sheet.proof lights what is typed correctly in the accent and marks a differing word in the
     * typed line in negative. The caller sets input type and listeners on Sheet.line.
     */
    Sheet sheet(ViewGroup parent,CharSequence hint){
        LinearLayout card=column();card.setBackground(bg(t.surface,R_CARD,c));
        TextView model=text("",Type.SENTENCE,t.textSecondary);model.setPadding(d(CARD_PAD),d(CARD_PAD),d(CARD_PAD),d(ROW_PAD_V));card.addView(model,fill());
        EditText line=new EditText(c);line.setHint(hint);line.setTextColor(t.textPrimary);line.setHintTextColor(t.textTertiary);Style.type(line,Type.SENTENCE);
        GradientDrawable ground=new GradientDrawable();ground.setColor(t.surfaceRaised);float r=d(R_CARD);ground.setCornerRadii(new float[]{0,0,0,0,r,r,r,r});
        line.setBackground(ground);line.setPadding(d(CARD_PAD),d(ROW_PAD_V),d(CARD_PAD),d(CARD_PAD));line.setGravity(Gravity.START|Gravity.TOP);
        caret(line);card.addView(line,fill());
        // The own line is as tall as the model, so the sheet does not jump when the typed text wraps.
        model.addOnLayoutChangeListener((v,l,tp,rt,b,ol,ot,or,ob)->{int n=Math.max(1,model.getLineCount());if(line.getMinLines()!=n)line.post(()->line.setMinLines(n));});
        add(parent,card,firstGap(parent));return new Sheet(model,line,t.accent,t.negative);
    }

    // ---- notices, insight, footer, empty -------------------------------------------------------

    /** Inline notice (6.11): circle-alert + title in severity color, explanation below. No colored surface. */
    LinearLayout inlineNotice(ViewGroup parent,int severityColor,CharSequence title,CharSequence body){
        LinearLayout box=column();LinearLayout head=line();head.addView(icon(R.drawable.ic_lucide_circle_alert,ICON_SMALL,severityColor));head.addView(space(INLINE_GAP));
        head.addView(text(title,Type.ROW_TITLE,severityColor),new LinearLayout.LayoutParams(0,-2,1));box.addView(head);
        if(body!=null){TextView b=text(body,Type.BODY,t.textSecondary);LinearLayout.LayoutParams lp=fill();lp.topMargin=d(6);box.addView(b,lp);}
        return add(parent,box,12);
    }
    /** Insight card (6.12): label → title → explanation. Only for statistically covered statements. */
    LinearLayout insightCard(ViewGroup parent,CharSequence label,CharSequence title,CharSequence body){
        LinearLayout card=card(parent);card.addView(text(label,Type.LABEL,t.textSecondary));
        TextView ti=text(title,Type.SECTION_TITLE,t.textPrimary);LinearLayout.LayoutParams lp=fill();lp.topMargin=d(8);card.addView(ti,lp);
        if(body!=null){TextView b=text(body,Type.BODY,t.textSecondary);LinearLayout.LayoutParams bp=fill();bp.topMargin=d(6);card.addView(b,bp);}
        return card;
    }
    /** Privacy footer (6.13): centered shield + concrete statement of what stays local. */
    LinearLayout privacyFooter(ViewGroup parent,CharSequence s){
        LinearLayout l=line();l.setGravity(Gravity.CENTER);l.addView(icon(R.drawable.ic_lucide_shield_check,ICON_SMALL,t.textSecondary));l.addView(space(INLINE_GAP));
        TextView v=new SnugText(c);v.setText(s);v.setTextColor(t.textSecondary);Style.type(v,Type.LABEL);v.setGravity(Gravity.CENTER);l.addView(v);l.setPadding(0,d(4),0,d(4));return add(parent,l,FOOTER_TOP);
    }
    /** Text only as wide as its longest line, so the icon next to it stays attached to the block when the text wraps. */
    private static final class SnugText extends TextView {
        SnugText(Context c){super(c);}
        @Override protected void onMeasure(int w,int h){
            super.onMeasure(w,h);android.text.Layout lines=getLayout();if(lines==null||lines.getLineCount()<2)return;
            float widest=0;for(int i=0;i<lines.getLineCount();i++)widest=Math.max(widest,lines.getLineWidth(i));
            int snug=(int)Math.ceil(widest)+getCompoundPaddingLeft()+getCompoundPaddingRight();
            if(snug<getMeasuredWidth())super.onMeasure(MeasureSpec.makeMeasureSpec(snug,MeasureSpec.EXACTLY),h);
        }
    }
    /** Empty state (6.16) inside a card: tertiary icon, title, one line on what appears here and how. */
    LinearLayout emptyState(ViewGroup parent,int drawable,CharSequence title,CharSequence body){
        LinearLayout box=column();box.setGravity(Gravity.CENTER_HORIZONTAL);
        if(drawable!=0)box.addView(icon(drawable,ICON_ACTION,t.textTertiary));
        if(title!=null){TextView ti=text(title,Type.SECTION_TITLE,t.textPrimary);ti.setGravity(Gravity.CENTER);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.topMargin=d(drawable!=0?12:0);box.addView(ti,lp);}
        if(body!=null){TextView b=text(body,Type.BODY,t.textSecondary);b.setGravity(Gravity.CENTER);LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);bp.topMargin=d(6);box.addView(b,bp);}
        box.setPadding(d(8),d(12),d(8),d(12));return add(parent,box,12);
    }

    // ---- app header, feature tile ----------------------------------------------------------------

    /** App header card (6.15): letter tile, name, claim, version on the right. */
    LinearLayout appHeaderCard(ViewGroup parent,CharSequence letter,CharSequence name,CharSequence claim,CharSequence version){
        LinearLayout card=card(parent);card.setPadding(d(16),d(16),d(CARD_PAD),d(16));LinearLayout row=line();
        TextView tile=text(letter,Type.HERO_TITLE,t.accent);tile.setGravity(Gravity.CENTER);tile.setBackground(bg(t.accentContainer,R_INNER,c));
        row.addView(tile,new LinearLayout.LayoutParams(d(ICON_TILE_HERO),d(ICON_TILE_HERO)));row.addView(space(ICON_TO_TEXT));
        LinearLayout captions=column();captions.addView(text(name,Type.HERO_TITLE,t.textPrimary));
        if(claim!=null){LinearLayout.LayoutParams lp=fill();lp.topMargin=d(2);captions.addView(text(claim,Type.BODY_SMALL,t.textSecondary),lp);}
        row.addView(captions,new LinearLayout.LayoutParams(0,-2,1));
        if(version!=null)row.addView(text(version,Type.DATA_SMALL,t.textSecondary));
        card.addView(row);return card;
    }
    /** Feature tile (6.15) in a grid row: feature-colored icon, arrow-up-right, title, subtitle. */
    LinearLayout featureTile(LinearLayout grid,int drawable,int color,CharSequence title,CharSequence subtitle,Runnable onClick){
        LinearLayout cell=gridCell(grid);LinearLayout top=line();top.addView(icon(drawable,ICON_TILE_GLYPH,color));top.addView(space(0),new LinearLayout.LayoutParams(0,1,1));
        if(onClick!=null)top.addView(icon(R.drawable.ic_lucide_arrow_up_right,ICON_SMALL,t.textTertiary));cell.addView(top);
        TextView name=text(title,Type.ROW_TITLE,t.textPrimary);LinearLayout.LayoutParams lp=fill();lp.topMargin=d(14);cell.addView(name,lp);
        if(subtitle!=null){LinearLayout.LayoutParams sp=fill();sp.topMargin=d(2);cell.addView(text(subtitle,Type.BODY_SMALL,t.textSecondary),sp);}
        if(onClick!=null){cell.setBackground(pressable(c,t.surface,R_CARD));cell.setOnClickListener(v->onClick.run());pressScale(cell);forward(name,cell);}
        cell.setContentDescription(subtitle==null?title:title+", "+subtitle);
        return cell;
    }

    // ---- buttons & fields ----------------------------------------------------------------------

    private TextView pill(CharSequence s,int fill,int ink,Runnable onClick){
        TextView v=text(s,Type.ROW_TITLE,ink);v.setGravity(Gravity.CENTER);v.setMinHeight(d(BUTTON_H));v.setPadding(d(BUTTON_PAD_H),d(BUTTON_PAD_V),d(BUTTON_PAD_H),d(BUTTON_PAD_V));
        // A text button (fill 0) stays see-through, so it sits on a card as well as on the page; the press still shows.
        v.setBackground(pressable(c,fill,R_FULL));v.setOnClickListener(x->onClick.run());
        return v;
    }
    private TextView button(ViewGroup parent,CharSequence s,int fill,int ink,Runnable onClick){return add(parent,pill(s,fill,ink,onClick),GRID_GAP);}
    /** Primary (6.14): accent fill, black text, fully round, 48dp. */
    TextView primaryButton(ViewGroup parent,CharSequence s,Runnable onClick){return button(parent,s,t.accent,t.textOnAccent,onClick);}
    /** Tonal: accentContainer fill, accent text. */
    TextView tonalButton(ViewGroup parent,CharSequence s,Runnable onClick){return button(parent,s,t.accentContainer,t.accent,onClick);}
    /** Destructive: tonal surface with negative text; always confirm with a dialog. */
    TextView destructiveButton(ViewGroup parent,CharSequence s,Runnable onClick){return button(parent,s,t.surfaceHigh,t.negative,onClick);}
    /** Switches a button between tonal and primary: an action that becomes the next step once its input is complete. */
    void arm(TextView button,boolean primary){button.setBackground(pressable(c,primary?t.accent:t.accentContainer,R_FULL));button.setTextColor(primary?t.textOnAccent:t.accent);}
    /** Text button: accent text only. */
    TextView textButton(ViewGroup parent,CharSequence s,Runnable onClick){return button(parent,s,0,t.accent,onClick);}
    /** Text field on surfaceRaised, radius 14. */
    EditText field(CharSequence hint){
        EditText e=new EditText(c);e.setHint(hint);e.setTextColor(t.textPrimary);e.setHintTextColor(t.textTertiary);Style.type(e,Type.BODY);
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,16);e.setBackground(bg(t.surfaceRaised,R_INNER,c));e.setPadding(d(16),d(12),d(16),d(12));
        e.setMinHeight(d(BUTTON_H));caret(e);return e;
    }
    /**
     * Search field (6.25) above a long list: search icon, one line, a clear button once something is typed. What is
     * typed here is a private lookup: no suggestions, no personalised learning, no autofill, no saved state. onQuery
     * receives every change; the list under the field filters in place. Where the hint does not fit on its line
     * (large type), the short one stands in for it.
     */
    EditText searchField(ViewGroup parent,CharSequence hint,CharSequence shortHint,CharSequence clearDescription,String initial,java.util.function.Consumer<String> onQuery){
        LinearLayout box=line();box.setBackground(bg(t.surfaceRaised,R_INNER,c));box.setPadding(d(ROW_PAD_H),0,0,0);box.setMinimumHeight(d(BUTTON_H));
        box.setFocusableInTouchMode(true); // takes the focus the field gives up, so a cleared focus does not fall back into the field
        box.addView(icon(R.drawable.ic_lucide_search,ICON_INLINE,t.textTertiary));
        EditText e=new EditText(c);e.setHint(hint);e.setTextColor(t.textPrimary);e.setHintTextColor(t.textTertiary);Style.type(e,Type.BODY);
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,16);e.setBackground(null);e.setPadding(d(12),d(12),d(STACK_TIGHT),d(12));e.setSaveEnabled(false);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);e.setSingleLine();
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);caret(e);e.setText(initial);box.addView(e,new LinearLayout.LayoutParams(0,-2,1));
        e.addOnLayoutChangeListener((v,l,top,r,b,ol,ot,or,ob)->{
            CharSequence fits=e.getPaint().measureText(hint,0,hint.length())<=r-l-e.getPaddingLeft()-e.getPaddingRight()?hint:shortHint;
            if(!TextUtils.equals(fits,e.getHint()))e.post(()->e.setHint(fits));
        });
        FrameLayout clear=new FrameLayout(c);clear.setContentDescription(clearDescription);clear.setBackground(pressable(c,t.surfaceRaised,R_FULL));
        clear.addView(icon(R.drawable.ic_lucide_x,ICON_INLINE,t.textSecondary),new FrameLayout.LayoutParams(d(ICON_INLINE),d(ICON_INLINE),Gravity.CENTER));
        clear.setOnClickListener(v->e.setText(""));clear.setVisibility(e.length()==0?View.INVISIBLE:View.VISIBLE);
        box.addView(clear,new LinearLayout.LayoutParams(d(TOUCH_MIN),d(TOUCH_MIN)));
        e.addTextChangedListener(new android.text.TextWatcher(){
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count){}
            @Override public void afterTextChanged(android.text.Editable s){clear.setVisibility(s.length()==0?View.INVISIBLE:View.VISIBLE);onQuery.accept(s.toString());}
        });
        // The search action only puts the keyboard away; the list has followed every letter already.
        e.setOnEditorActionListener((v,action,event)->{
            ((android.view.inputmethod.InputMethodManager)c.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(),0);v.clearFocus();return true;});
        add(parent,box,firstGap(parent));return e;
    }
    /** Caret and selection of a text field in the accent instead of the platform colour (the caret from Android 10 on). */
    private void caret(EditText e){
        e.setHighlightColor(Charts.alpha(t.accent,.35f));
        if(android.os.Build.VERSION.SDK_INT>=29){GradientDrawable bar=new GradientDrawable();bar.setColor(t.accent);bar.setSize(d(2),0);e.setTextCursorDrawable(bar);}
    }

    // ---- dialogs -------------------------------------------------------------------------------

    /** Kinds of a dialog card's buttons: text only, tonal, the one step forward, and the one that deletes. */
    static final int QUIET=0,TONAL=1,PRIMARY=2,DESTRUCTIVE=3;
    /**
     * Dialog card (6.26): what a page asks in between stands on a card of its own that rises at the bottom edge, within
     * reach of the thumb, while the page dims. It is built from the parts of the pages (title, rows, buttons) and has
     * the width and the corners of their cards; Android's dialog chrome is not used. Title and buttons stay in place,
     * what lies between them scrolls when the card would not fit. Back and a tap beside the card close it.
     */
    /** The cards on screen. A card is a window of its own and must not outlive the page that opened it: closeCards() takes them down with it. */
    private static final java.util.ArrayList<Ask> OPEN=new java.util.ArrayList<>();
    static void closeCards(Context owner){for(Ask ask:new java.util.ArrayList<>(OPEN))if(ask.owner()==owner)ask.close();}
    final class Ask{
        final android.app.Dialog dialog;
        /** Between title and buttons. Rows go in edge to edge (option, or a row re-padded with pad()); other content through inset(). */
        final LinearLayout body;
        private final Actions actions;
        Ask(CharSequence title,CharSequence message){
            dialog=new android.app.Dialog(c,android.R.style.Theme_Material_Dialog);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            ScrollView scroll=new ScrollView(c);LinearLayout head=column();actions=new Actions(c,d(INLINE_GAP));int[] room={Integer.MAX_VALUE};
            // Title and buttons stand still and the middle scrolls between them, as long as two rows of it show. With less
            // room than that (turned sideways above the keyboard, very large type) nothing is squeezed: the card keeps its
            // height and scrolls as a whole.
            LinearLayout card=new LinearLayout(c){
                @Override protected void onMeasure(int w,int h){
                    super.onMeasure(w,MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));if(getMeasuredHeight()<=room[0])return;
                    int fixed=head.getMeasuredHeight()+actions.getMeasuredHeight(),least=Math.min(scroll.getMeasuredHeight(),Math.round(2*DIALOG_ROW*getResources().getDisplayMetrics().scaledDensity));
                    if(room[0]-fixed>=least)super.onMeasure(w,MeasureSpec.makeMeasureSpec(room[0],MeasureSpec.EXACTLY));
                }
            };
            card.setOrientation(LinearLayout.VERTICAL);
            ScrollView whole=new ScrollView(c){
                @Override protected void onMeasure(int w,int h){room[0]=MeasureSpec.getMode(h)==MeasureSpec.UNSPECIFIED?Integer.MAX_VALUE:MeasureSpec.getSize(h);super.onMeasure(w,h);}
            };
            whole.setBackground(bg(t.surface,R_CARD,c));whole.setClipToOutline(true);whole.addView(card,new FrameLayout.LayoutParams(-1,-2));
            head.setPadding(d(CARD_PAD),d(CARD_PAD),d(CARD_PAD),d(GRID_GAP));
            if(title!=null){TextView name=text(title,Type.SECTION_TITLE,t.textPrimary);name.setAccessibilityHeading(true);head.addView(name,fill());}
            if(message!=null)add(head,text(message,Type.BODY,t.textSecondary),title==null?0:STACK_TIGHT);
            card.addView(head,fill());
            body=column();scroll.addView(body,new FrameLayout.LayoutParams(-1,-2));
            card.addView(scroll,new LinearLayout.LayoutParams(-1,-2,1));
            actions.setPadding(d(CARD_PAD),d(ROW_PAD_V),d(CARD_PAD),d(CARD_PAD));card.addView(actions,fill());
            // The card keeps the side margin of the page's cards; on a wide screen it stops at DIALOG_W and stands in the middle.
            FrameLayout root=new FrameLayout(c){
                @Override protected void onMeasure(int w,int h){
                    int room=MeasureSpec.getSize(w)-getPaddingLeft()-getPaddingRight();whole.getLayoutParams().width=room>d(DIALOG_W)?d(DIALOG_W):-1;
                    super.onMeasure(w,h);
                }
            };
            root.setPadding(d(SCREEN_H),d(SCREEN_H),d(SCREEN_H),d(SCREEN_H));root.addView(whole,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL));
            // The window is as wide as the screen, so a tap in the margin beside the card is a tap outside it.
            root.setOnTouchListener((v,e)->{
                if(e.getAction()==MotionEvent.ACTION_UP&&(e.getX()<whole.getLeft()||e.getX()>whole.getRight()||e.getY()<whole.getTop()||e.getY()>whole.getBottom()))dialog.cancel();
                return true;
            });
            dialog.setContentView(root,new ViewGroup.LayoutParams(-1,-2));dialog.setCanceledOnTouchOutside(true);dialog.setOnDismissListener(d->OPEN.remove(this));
            Window w=dialog.getWindow();
            if(w!=null){
                w.setBackgroundDrawable(new ColorDrawable(0));w.setElevation(0);w.setLayout(-1,-2);w.setGravity(Gravity.BOTTOM);
                w.setWindowAnimations(R.style.Rise);if(title!=null)w.setTitle(title);else if(message!=null)w.setTitle(message);
            }
        }
        /** A column inside the body with the card's side padding, for fields and text. */
        LinearLayout inset(){LinearLayout box=column();box.setPadding(d(CARD_PAD),0,d(CARD_PAD),0);add(body,box,body.getChildCount()>0?INLINE_GAP:0);return box;}
        /** Gives a row built for a list group the card's side padding, so it lines up with the title. */
        <V extends View> V pad(V row){row.setPadding(d(CARD_PAD),row.getPaddingTop(),d(CARD_PAD),row.getPaddingBottom());return row;}
        /** One option of a choice: label, a check when it is the current one, optionally something before the label. */
        LinearLayout option(CharSequence label,View lead,boolean current,Runnable onClick){
            LinearLayout row=line();row.setMinimumHeight(d(DIALOG_ROW));row.setPadding(d(CARD_PAD),d(INLINE_GAP),d(CARD_PAD),d(INLINE_GAP));row.setBackground(pressable(c,t.surface,0));
            if(lead!=null){row.addView(lead);row.addView(space(INLINE_GAP+STACK_TIGHT));}
            TextView name=text(label,Type.ROW_TITLE,current?t.accent:t.textPrimary);row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            if(current){row.addView(space(INLINE_GAP));row.addView(icon(R.drawable.ic_lucide_check,ICON_INLINE,t.accent));row.setSelected(true);}
            row.setOnClickListener(v->{tick(v);close();onClick.run();});forward(name,row);
            body.addView(row,fill());return row;
        }
        /** Adds a button; the first stands at the start, the last (the one that confirms) at the end. It closes the card, then runs. */
        TextView action(CharSequence label,int kind,Runnable onClick){return action(label,kind,onClick,true);}
        /** With closes false the button leaves the card open (a form that may have to refuse); the caller closes it. */
        TextView action(CharSequence label,int kind,Runnable onClick,boolean closes){
            int fill=kind==PRIMARY?t.accent:kind==TONAL?t.accentContainer:kind==DESTRUCTIVE?t.surfaceHigh:t.surface,ink=kind==PRIMARY?t.textOnAccent:kind==DESTRUCTIVE?t.negative:t.accent;
            TextView button=pill(label,fill,ink,()->{if(closes)close();if(onClick!=null)onClick.run();});button.setId(View.generateViewId());actions.addView(button);return button;
        }
        /** The card stands above the keyboard; with a field given, the field has the focus and the keyboard opens with the card. */
        Ask typing(EditText focus){
            Window w=dialog.getWindow();if(w==null)return this;
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|(focus==null?WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED:WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE));
            if(focus!=null){focus.requestFocus();focus.setSelection(focus.length());}
            // Opened together with the card, Satz' own keyboard covered it on Android 16: the window got the keyboard's insets but was
            // not laid out again (#537). Once per showing of the keyboard a relayout lets the window move above it; only once, so a
            // card too tall to clear the keyboard (landscape, large type) cannot keep relaying itself out.
            if(android.os.Build.VERSION.SDK_INT>=30){boolean[] nudged={false};w.getDecorView().setOnApplyWindowInsetsListener((v,in)->{
                if(in.getInsets(WindowInsets.Type.ime()).bottom<=0)nudged[0]=false;else if(!nudged[0]){nudged[0]=true;v.post(()->w.setAttributes(w.getAttributes()));}
                return v.onApplyWindowInsets(in);});}
            return this;
        }
        /** Keeps the card out of screenshots and the recents preview, for a card that shows a personal value on a protected page. */
        Ask secure(){Window w=dialog.getWindow();if(w!=null)w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);return this;}
        Ask show(){dialog.show();OPEN.add(this);return this;}
        private Context owner(){return c;}
        void close(){if(dialog.isShowing())dialog.dismiss();}
    }
    /** Buttons of a dialog card: side by side in equal parts while every label fits on one line, else stacked with the confirming one on top. */
    private static final class Actions extends ViewGroup{
        private final int gap;private boolean stacked;
        Actions(Context c,int gap){super(c);this.gap=gap;}
        @Override protected void onMeasure(int w,int h){
            int n=getChildCount(),width=MeasureSpec.getSize(w)-getPaddingLeft()-getPaddingRight(),free=MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED),height=0;
            if(n==0){setMeasuredDimension(MeasureSpec.getSize(w),getPaddingBottom());return;}
            int cell=(width-gap*(n-1))/n;stacked=false;
            for(int i=0;i<n;i++){View v=getChildAt(i);v.measure(free,free);if(v.getMeasuredWidth()>cell)stacked=true;}
            // Stacked, the last button stands on top: it is also read first.
            for(int i=0;i<n-1;i++)getChildAt(i).setAccessibilityTraversalAfter(stacked?getChildAt(i+1).getId():View.NO_ID);
            for(int i=0;i<n;i++){
                View v=getChildAt(i);v.measure(MeasureSpec.makeMeasureSpec(stacked?width:cell,MeasureSpec.EXACTLY),free);
                height=stacked?height+v.getMeasuredHeight()+(i>0?gap:0):Math.max(height,v.getMeasuredHeight());
            }
            setMeasuredDimension(MeasureSpec.getSize(w),height+getPaddingTop()+getPaddingBottom());
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
            int n=getChildCount(),x=getPaddingLeft(),y=getPaddingTop();
            for(int i=0;i<n;i++){
                View v=getChildAt(stacked?n-1-i:i);v.layout(x,y,x+v.getMeasuredWidth(),y+v.getMeasuredHeight());
                if(stacked)y+=v.getMeasuredHeight()+gap;else x+=v.getMeasuredWidth()+gap;
            }
        }
    }
    /** A dialog card to fill: add to its body, add its actions, then show(). */
    Ask ask(CharSequence title,CharSequence message){return new Ask(title,message);}
    /**
     * A question with one answer that acts (6.26): the question is the card's title, an optional line under it says what
     * exactly is meant. A destructive answer is tonal with negative text. Returns the open card.
     */
    Ask confirm(CharSequence question,CharSequence detail,CharSequence yes,boolean destructive,Runnable onYes,CharSequence cancel){
        Ask ask=new Ask(question,detail);ask.action(cancel,QUIET,null);ask.action(yes,destructive?DESTRUCTIVE:PRIMARY,onYes);return ask.show();
    }
    /**
     * Single choice (6.26): one row per option, the current one in the accent with a check. A tap chooses and closes the
     * card. lead may give each option something to stand before its label (a colour dot), or be null.
     */
    Ask choice(CharSequence title,String[] options,int selected,java.util.function.IntFunction<View> lead,java.util.function.IntConsumer onChoose,CharSequence cancel){
        Ask ask=new Ask(title,null);
        for(int i=0;i<options.length;i++){int index=i;ask.option(options[i],lead==null?null:lead.apply(i),i==selected,()->onChoose.accept(index));}
        ask.action(cancel,QUIET,null);return ask.show();
    }
}
