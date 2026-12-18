package ink.satz;

import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import static ink.satz.Style.*;
import ink.satz.keyboard.R;

final class Board implements CharakterPlay.Stage {
    /**
     * The strip's tools until the writer chooses their own. Cursor is off by default since 11.12.2026 (maintainer), for room;
     * Snippets and Layout too since the same day (maintainer), for whoever does not use them: Vault.keepTools keeps Snippets for
     * those who have a snippet and Layout for those who have switched the layout.
     */
    static final String TOOLS="Clipboard,Emoji,Undo";
    /** The default before Snippets and Layout went off: shown until the vault has told what the writer keeps. */
    static final String TOOLS_BEFORE="Clipboard,Emoji,Snippets,Layout,Undo";
    /** Set once the vault was asked which of the former tools the writer keeps (Vault.keepTools). */
    static final String TOOLS_CHECKED="toolsSnippetsChecked";
    /** The tools in the strip: the writer's own, or the default. */
    static String tools(android.content.SharedPreferences p){return p.getString("tools",p.getBoolean(TOOLS_CHECKED,false)?TOOLS:TOOLS_BEFORE);}
    /** What holding the period offers, the first chosen when the finger does not move. */
    /** Every tool the strip can hold, in the order of the toolbar page and of the strip editor. */
    static final String[] ALL_TOOLS={"Clipboard","Emoji","Snippets","Layout","Cursor","Calculator","Undo"};
    /**
     * What a key or a panel cell is painted as. Typing rows take the cap of their key class from the design
     * (KeyboardTheme); rows outside the typing area (panels, strip) take the panel colours of the design.
     */
    private static final int NONE=0,PANEL=1,CONTROL=2,SPACE=3,ACTION=4;
    final SatzIME s;final LinearLayout root;private LinearLayout strip;
    String panel="";boolean searching;private String query="";
    private final AlternateKeys alternates=new AlternateKeys(this);
    private boolean offerShown,tools,moreSymbols,undoing;
    /** The strip editor is open (a tap on Tools in an empty ordinary field, the maintainer's choice of 2026-12-11); only in memory. */
    boolean editing;
    /** What the strip was last drawn on (StripStyle.back) and its colour where it is the band, else 0. */
    private String stripBack=StripStyle.BAND;private int stripBand;private long undoMark;private List<String> candidates=Collections.emptyList();
    private String category=EmojiCatalog.GROUPS[0],family="";private int tabOffset;private final Handler timer=new Handler(Looper.getMainLooper());
    private long lastShift;
    /** The design the keyboard paints with (Settings, page "Design"); read again on every full render. */
    KeyboardTheme.Look look;private KeyboardTheme.Look painted;
    Board(SatzIME service){s=service;root=new Surface(s);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(edge(),0,edge(),dp(s,3));root.setClipToPadding(false);
        root.getViewTreeObserver().addOnGlobalLayoutListener(this::fitNavigation);render();}
    private View microphone;
    /** Fingers on the keyboard window, and keys to rebuild once the last one lifts (#171). */
    private int fingers;private boolean renderLater;
    /**
     * The keyboard window counts the fingers on it. Keys are not rebuilt under a finger that is still down: taking them away
     * cancelled its touch, and with overlapping taps the next letter was lost ("Hy" for "Hey" after the automatic capital,
     * "gut. N" after a sentence end). Only the keys' faces wait; what a key writes follows the state at once.
     */
    private final class Surface extends LinearLayout{
        /** Paint layer of "Charakter" over strip and keys; null in Classic, where nothing more is drawn. */
        EffectLayer fx;
        Surface(android.content.Context c){super(c);setWillNotDraw(false);} // draw runs also without a background of its own (split keys)
        /**
         * Split keys leave the room between the halves free: the design's background is painted around it, the app shows
         * through, and touches there go to the app (free, SatzIME.onComputeInsets). Joined keys paint it as always.
         */
        @Override public void draw(android.graphics.Canvas canvas){
            if(backdrop!=null&&getBackground()==null){
                android.graphics.Path cut=band!=null?band:splitting?free():null;backdrop.setBounds(0,0,getWidth(),getHeight());
                canvas.save();if(cut!=null)canvas.clipOutPath(cut);backdrop.draw(canvas);canvas.restore();
                // While the free room opens or closes, the background fades over it.
                if(band!=null&&bandAlpha>0){canvas.save();canvas.clipPath(band);backdrop.setAlpha(Math.round(255*bandAlpha));backdrop.draw(canvas);backdrop.setAlpha(255);canvas.restore();}
                // The strip's own fill likewise: whole outside the room, fading inside it (its halves carry it when settled split).
                if(band!=null&&strip!=null&&strip.getBackground()==null&&look!=null&&stripBand!=0){
                    android.graphics.Paint fill=new android.graphics.Paint();fill.setColor(stripBand);
                    canvas.save();canvas.clipRect(0,strip.getTop(),getWidth(),strip.getBottom());canvas.clipOutPath(band);canvas.drawRect(0,strip.getTop(),getWidth(),strip.getBottom(),fill);canvas.restore();
                    if(bandAlpha>0){fill.setAlpha(Math.round(fill.getAlpha()*bandAlpha));canvas.save();canvas.clipPath(band);canvas.drawRect(0,strip.getTop(),getWidth(),strip.getBottom(),fill);canvas.restore();}
                }
            }
            super.draw(canvas);
        }
        @Override protected void dispatchDraw(android.graphics.Canvas canvas){super.dispatchDraw(canvas);if(fx!=null)fx.draw(canvas);
            long now=SystemClock.uptimeMillis();if(trail.alive(now)){trail.draw(canvas,now);postInvalidateOnAnimation();}}
        @Override public boolean dispatchTouchEvent(MotionEvent e){
            int a=e.getActionMasked();
            fingers=a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL?0:a==MotionEvent.ACTION_POINTER_UP?e.getPointerCount()-1:e.getPointerCount();
            try{
                if(a==MotionEvent.ACTION_DOWN)pinched=false; // a new touch, even if the last one never ended
                if(pinched){if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL)pinched=false;return true;} // the rest of the gesture
                if(pinch(e)){
                    // The keys under both fingers let go without writing; the keys change once both fingers have lifted (render).
                    MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();
                    pinched=true;toggleSplit();return true;
                }
                return super.dispatchTouchEvent(e);
            }
            finally{if(fingers==0&&renderLater){renderLater=false;render();}}
        }
        /** Two fingers that landed on the keys and now draw apart (or together), each by PINCH_EACH dp at least. */
        private int pinchFirst=-1,pinchSecond=-1;private float firstX,secondX;private boolean pinched;
        private boolean pinch(MotionEvent e){
            int a=e.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN||e.getPointerCount()!=2||a==MotionEvent.ACTION_POINTER_UP||a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){pinchFirst=pinchSecond=-1;return false;}
            if(!wide(s)||s.getResources().getConfiguration().orientation!=2||!panel.isEmpty()||searching||s.dictation.showing())return false;
            if(a==MotionEvent.ACTION_POINTER_DOWN){
                boolean leftFirst=e.getX(0)<=e.getX(1);
                pinchFirst=e.getPointerId(leftFirst?0:1);pinchSecond=e.getPointerId(leftFirst?1:0);
                firstX=Math.min(e.getX(0),e.getX(1));secondX=Math.max(e.getX(0),e.getX(1));return false;
            }
            if(a!=MotionEvent.ACTION_MOVE||pinchFirst<0)return false;
            int i=e.findPointerIndex(pinchFirst),j=e.findPointerIndex(pinchSecond);if(i<0||j<0)return false;
            float left=e.getX(i)-firstX,right=e.getX(j)-secondX,each=dp(s,PINCH_EACH);
            boolean split=split(s,s.prefs);
            return split?left>=each&&right<=-each:left<=-each&&right>=each;
        }
        
    }
    /**
     * The toolbar reaches both edges of the screen: it takes back the side padding that keeps the keys off the edge, so no
     * thin black seam remains left and right of it (maintainer's wish of 2026-12-03). The root draws into its padding for it.
     */
    private void addStrip(){
        strip=row(s);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(s,42));
        lp.leftMargin=-root.getPaddingLeft();lp.rightMargin=-root.getPaddingRight();
        strip.setPadding(root.getPaddingLeft(),0,root.getPaddingRight(),0);root.addView(strip,lp); // contents stay where they were
    }
    private void fitNavigation(){
        WindowInsets insets=root.getRootWindowInsets();if(insets==null||root.getDisplay()==null)return;
        android.util.DisplayMetrics display=new android.util.DisplayMetrics();root.getDisplay().getRealMetrics(display);
        int[] xy=new int[2];root.getLocationOnScreen(xy);
        int nav=android.os.Build.VERSION.SDK_INT>=30?insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom:insets.getStableInsetBottom();
        if(nav==0){
            int height=s.getResources().getIdentifier("navigation_bar_height","dimen","android");
            if(height!=0)nav=s.getResources().getDimensionPixelSize(height);
        }
        int overlap=Math.max(0,Math.min(nav,xy[1]+root.getHeight()-display.heightPixels+nav));
        int bottom=dp(s,3)+Math.max(dp(s,s.prefs.getInt("lift",0)),overlap);
        if(root.getPaddingBottom()!=bottom||root.getPaddingLeft()!=edge())root.setPadding(edge(),0,edge(),bottom);
    }
    void reset(){fingers=0;renderLater=false;panel="";searching=false;query="";family="";tools=false;undoing=false;editing=false;moreSymbols=false;candidates=Collections.emptyList();render();root.post(alternates::warm);} // the key preview window stands before the first tap
    /**
     * A start of input in the field the calculator was open in, as an app restarts it when the field is tapped (0.11.0: the
     * calculator closed and the letters came back), keeps the calculator and its sum; any other field gets the letters.
     */
    void start(String field){
        boolean keep=field.equals(calcField)&&(panel.equals(CALC)||SystemClock.uptimeMillis()<calcUntil);calcUntil=0;calcField=field;
        if(!keep){reset();return;}
        fingers=0;renderLater=false;panel=CALC;searching=false;query="";family="";tools=false;undoing=false;editing=false;moreSymbols=false;candidates=Collections.emptyList();render();
    }
    private String calcField="";private long calcUntil;
    /** How long after the keyboard left the field a start there still finds the calculator open (a hide and show by the app). */
    private static final long CALC_KEEP_MS=2000;
    void end(){calcUntil=panel.equals(CALC)?SystemClock.uptimeMillis()+CALC_KEEP_MS:0;tipHide();swipeEnd();flowWords=0;note=null;fingers=0;renderLater=false;autofill=Collections.emptyList();autofillSource=Collections.emptyList();autofillRow=null;autofillEntries=null;autofillRound++;alternates.close();timer.removeCallbacksAndMessages(null);candidates=Collections.emptyList();query="";panel="";if(strip!=null)strip.removeAllViews();}
    /** Key height: in landscape its own setting (35 dp before it existed, when landscape took at most 35 dp). A large screen
     *  (tablet, inner screen of a fold) has room for the keys in both directions: it keeps the portrait setting when turned. */
    int height(){return s.getResources().getConfiguration().orientation==2&&!large(s)?s.prefs.getInt("heightLand",35):s.prefs.getInt("height",46);}
    /** A large screen: 600 dp or more in its shorter direction, as Android counts tablets. Phones, also turned, never are. */
    static boolean large(android.content.Context c){return c.getResources().getConfiguration().smallestScreenWidthDp>=600;}
    /**
     * Keys on a wide large screen (a tablet turned sideways, 900 dp and more): they stay at most WIDE_KEYS dp wide in the
     * middle, the keyboard's own colour on both sides, so keys keep near the proportions of a tablet held upright instead of
     * growing to 128 dp by 35 dp (docs/research/tablet-fold-0.9.3.md). 960 dp, since 720 dp left too much
     * room beside them (10.12.2026, #338). Upright tablets and fold screens keep the full width.
     */
    static final int WIDE_KEYS=960,WIDE_FROM=900;
    /** A wide large screen: keys kept to WIDE_KEYS, split keys possible. */
    static boolean wide(android.content.Context c){return large(c)&&c.getResources().getConfiguration().screenWidthDp>=WIDE_FROM;}
    /** Room on each side of the keys (px), 0 except on a wide large screen wider than WIDE_KEYS. */
    static int side(android.content.Context c){
        return wide(c)?dp(c,Math.max(0,(c.getResources().getConfiguration().screenWidthDp-WIDE_KEYS)/2)):0;
    }
    /** Width the keyboard's keys and strip use (px): the screen, or WIDE_KEYS on a wide large screen. */
    static int keysWidth(android.content.Context c){return c.getResources().getDisplayMetrics().widthPixels-2*side(c);}
    private int edge(){return dp(s,2)+side(s);}
    /**
     * Split keys on a wide large screen (#338): the letters in two halves at the edges, under the thumbs of hands holding
     * a tablet turned sideways, together SPLIT_KEYS dp wide, the room between them empty. Switched by drawing two fingers
     * apart on the keys and back by pushing them together (Surface), or in the settings; off by default. Each half keeps the
     * keys of its side of the usual layout, so the touch decoder counts the rows as if the gap were not there (tapKey).
     */
    static final int SPLIT_KEYS=600,PINCH_EACH=48;static final String SPLIT="splitKeys";
    static boolean split(android.content.Context c,android.content.SharedPreferences p){return wide(c)&&c.getResources().getConfiguration().orientation==2&&p.getBoolean(SPLIT,false);} // turned sideways only, as the setting says
    /** Letters (and digits) of the left half in split keys; everything else goes right. */
    private String leftHand(){return s.de()?"12345qwertasdfgyxcv":"12345qwertasdfgzxcv";}
    /** The typing rows of this render stand split: they reach the screen edges and carry a gap (split, render). */
    private boolean splitting;
    private static final Object GAP="gap";
    /** The empty room between the halves: as wide as the row less the keys, a touch there writes nothing. */
    private View gap(){return gap(0);}
    private View gap(int less){
        View g=new View(s);g.setTag(GAP);
        g.setLayoutParams(new LinearLayout.LayoutParams(Math.max(0,s.getResources().getDisplayMetrics().widthPixels-2*dp(s,2)-dp(s,SPLIT_KEYS)-less),-1,0));return g;
    }
    /** Split keys on or off, after a pinch on the keys; told by a short pulse and to TalkBack. */
    private void toggleSplit(){
        boolean on=!split(s,s.prefs);s.prefs.edit().putBoolean(SPLIT,on).apply();
        if(s.prefs.getBoolean("haptic",true))root.performHapticFeedback(Build.VERSION.SDK_INT>=30?HapticFeedbackConstants.CONFIRM:HapticFeedbackConstants.KEYBOARD_TAP);
        root.announceForAccessibility(str(on?R.string.kb_split_on:R.string.kb_split_off));
        morph=true;render();
    }
    /** The next render follows a switch between split and joined keys: its keys glide from where they stood (glide). */
    private boolean morph;
    /** The free room while it opens or closes, and how much of the background still covers it (1 painted, 0 free); null when settled. */
    private android.graphics.Path band;private float bandAlpha;private android.animation.ValueAnimator fade;
    /** Where each named key and strip item stands now: left edge in the window and width (px), the first of a name. */
    private Map<String,int[]> places(){Map<String,int[]> m=new HashMap<>();places(root,m);return m;}
    private static void places(ViewGroup g,Map<String,int[]> m){
        for(int k=0;k<g.getChildCount();k++){
            View v=g.getChildAt(k);String id=KeyNames.id(v);
            if(id.isEmpty()){if(v instanceof ViewGroup)places((ViewGroup)v,m);continue;}
            if(v.getWidth()>0&&!m.containsKey(id)){int[] xy=new int[2];v.getLocationInWindow(xy);m.put(id,new int[]{xy[0],v.getWidth()});}
        }
    }
    /**
     * Split or joined (toggleSplit): every key that was there before glides from its old place and width to its new one,
     * one calm movement of GLIDE ms, easing out; keys new to the layout (the second Space) fade in. Joining first covers the
     * free room with the background as the halves move in; splitting opens it once they have arrived. Nothing moves when the
     * system's animations are off. Touches on the free room reach the app only once it is open (insets).
     */
    private static final int GLIDE=260,FADE=160;
    private void glide(Map<String,int[]> was,android.graphics.Path closing){
        if(fade!=null)fade.cancel();
        if(!android.animation.ValueAnimator.areAnimatorsEnabled()||was.isEmpty()){band=null;root.setBackground(splitting?null:backdrop);root.invalidate();return;}
        band=closing;bandAlpha=closing!=null?0:1;if(closing!=null){root.setBackground(null);strip.setBackground(null);}
        root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
            @Override public boolean onPreDraw(){
                root.getViewTreeObserver().removeOnPreDrawListener(this);
                android.view.animation.Interpolator ease=new android.view.animation.PathInterpolator(.2f,0,0,1);
                Map<String,int[]> now=places();List<View> views=new ArrayList<>();collect(root,views);java.util.Set<String> seen=new HashSet<>();
                // Keys start where they stood, often outside their new, narrower row: nothing clips them while they glide (E, 10.12.2026).
                List<ViewGroup> open=new ArrayList<>();for(View v:views)for(View p=(View)v.getParent();p instanceof ViewGroup;p=p==root?null:(View)p.getParent())if(!open.contains(p))open.add((ViewGroup)p);
                // Afterwards each takes its usual flags again (the keyboard draws into its padding, Board()), also when two glides overlap.
                for(ViewGroup g:open){g.setClipChildren(false);g.setClipToPadding(false);}
                root.postDelayed(()->{for(ViewGroup g:open){g.setClipChildren(true);g.setClipToPadding(g!=root);}},GLIDE+20);
                for(View v:views){
                    String id=KeyNames.id(v);int[] from=seen.add(id)?was.get(id):null,to=now.get(id);
                    if(from==null||to==null||to[1]==0){v.setAlpha(0);v.animate().alpha(1).setDuration(GLIDE).setInterpolator(ease).start();continue;}
                    // A key with a cap (Space, ?123, Enter, the strip's items) takes its old width along; its words keep their shape
                    // (textScaleX against the stretch). Letters and signs without a cap only move their middle, never stretched.
                    boolean words=v instanceof TextView,cap=v.getBackground()!=null&&!(v instanceof AlternateKeys.KeyFace);
                    if(!words&&!cap){
                        v.setTranslationX(from[0]+from[1]/2f-to[0]-to[1]/2f);v.animate().translationX(0).setDuration(GLIDE).setInterpolator(ease).start();continue;
                    }
                    v.setPivotX(0);v.setScaleX(from[1]/(float)to[1]);v.setTranslationX(from[0]-to[0]);
                    ViewPropertyAnimator go=v.animate().translationX(0).scaleX(1).setDuration(GLIDE).setInterpolator(ease);
                    if(words){TextView t=(TextView)v;t.setTextScaleX(1/t.getScaleX());go.setUpdateListener(a->t.setTextScaleX(1/Math.max(.05f,t.getScaleX()))).withEndAction(()->t.setTextScaleX(1));}
                    go.start();
                }
                if(band==null)band=free(); // splitting: the room to open
                if(band==null)return true;
                boolean opening=closing==null;
                fade=android.animation.ValueAnimator.ofFloat(opening?1:0,opening?0:1);fade.setDuration(FADE);fade.setStartDelay(opening?GLIDE:0);
                fade.addUpdateListener(a->{bandAlpha=(float)a.getAnimatedValue();root.invalidate();});
                fade.addListener(new android.animation.AnimatorListenerAdapter(){
                    boolean cancelled;
                    @Override public void onAnimationCancel(android.animation.Animator a){cancelled=true;}
                    @Override public void onAnimationEnd(android.animation.Animator a){
                        if(cancelled)return;band=null;fade=null;
                        if(!splitting){root.setBackground(backdrop);strip.setBackground(StripStyle.of(s.prefs).surface(s,stripBack,look,strip));}root.invalidate();root.requestLayout(); // the insets follow the next layout
                    }
                });
                fade.start();return true;
            }
        });
    }
    private static void collect(ViewGroup g,List<View> out){
        for(int k=0;k<g.getChildCount();k++){View v=g.getChildAt(k);if(!KeyNames.id(v).isEmpty())out.add(v);else if(v instanceof ViewGroup)collect((ViewGroup)v,out);}
    }
    /** Puts the gap into a typing row: after the last key of the left hand, else where the row's weight is halved. */
    private void splitRow(LinearLayout r){
        String left=leftHand();int at=-1;
        for(int k=0;k<r.getChildCount();k++){String id=KeyNames.id(r.getChildAt(k));if(id.length()==1&&left.indexOf(id.charAt(0))>=0)at=k+1;}
        if(at<0){
            float total=0,sum=0,best=Float.MAX_VALUE;
            for(int k=0;k<r.getChildCount();k++)total+=((LinearLayout.LayoutParams)r.getChildAt(k).getLayoutParams()).weight;
            for(int k=0;k<r.getChildCount();k++){sum+=((LinearLayout.LayoutParams)r.getChildAt(k).getLayoutParams()).weight;float d=Math.abs(sum-total/2);if(d<=best){best=d;at=k+1;}}
        }
        if(at>0)r.addView(gap(),at);
    }
    /** The free room of split keys in the keyboard's coordinates: one straight band, as wide as the narrowest gap of strip and rows, down to the edge; null without one. */
    private android.graphics.Path free(){
        int left=Integer.MIN_VALUE,right=Integer.MAX_VALUE,top=-1;
        for(int i=0;i<root.getChildCount();i++){
            View row=root.getChildAt(i);if(!(row instanceof LinearLayout))continue;View g=row.findViewWithTag(GAP);if(g==null||g.getWidth()<=0)continue;
            left=Math.max(left,row.getLeft()+g.getLeft());right=Math.min(right,row.getLeft()+g.getRight());if(top<0)top=row.getTop();
        }
        if(top<0||right<=left)return null;
        android.graphics.Path path=new android.graphics.Path();path.addRect(left,top,right,root.getHeight(),android.graphics.Path.Direction.CW);return path;
    }
    /** Touches on the free room of split keys pass to the app below; everything else stays with the keyboard. */
    void insets(android.inputmethodservice.InputMethodService.Insets out){
        android.graphics.Path free=splitting&&band==null&&root.isAttachedToWindow()?free():null;if(free==null)return;
        int[] at=new int[2];root.getLocationInWindow(at);
        android.graphics.Region keys=new android.graphics.Region(at[0],at[1],at[0]+root.getWidth(),at[1]+root.getHeight()),hole=new android.graphics.Region();
        free.offset(at[0],at[1]);hole.setPath(free,keys);keys.op(hole,android.graphics.Region.Op.DIFFERENCE);
        out.touchableInsets=android.inputmethodservice.InputMethodService.Insets.TOUCHABLE_INSETS_REGION;out.touchableRegion.set(keys);
    }
    /** Width of the gap in a typing row (px), 0 without one. */
    private static int gapIn(LinearLayout row){View g=row.findViewWithTag(GAP);return g==null?0:g.getWidth();}
    /** The person's key assignment, read again on every render so a change in the settings shows on the next keyboard. */
    private KeyCustom custom=KeyCustom.of(null);
    void render(){
        if(fingers>0&&panel.isEmpty()&&!s.dictation.showing()){renderLater=true;return;}
        if(fade==null)band=null; // a glide whose first frame never came leaves no hole behind
        Map<String,int[]> was=morph?places():null;android.graphics.Path closing=morph&&splitting?free():null;morph=false;
        renderLater=false;custom=KeyCustom.of(s.prefs);alternates.cancel();swipeEnd();swipeKeys=null;timer.removeCallbacksAndMessages(null);paintRoot();
        if(root.getPaddingLeft()!=edge())root.setPadding(edge(),0,edge(),root.getPaddingBottom()); // turned: the strip below takes its edges from it
        if(s.dictation.showing()){panel="";searching=false;microphone=null;}
        splitting=split(s,s.prefs)&&panel.isEmpty()&&!searching&&!(s.numeric&&!s.symbols);
        android.graphics.drawable.Drawable back=splitting||band!=null?null:backdrop;if(root.getBackground()!=back)root.setBackground(back); // split: Surface.draw paints around the free room
        if(panel.equals("Cursor")){cursorPanel();return;}
        voiceReady=VoiceModel.available(s)||VoiceDraft.file(s).exists();
        root.removeAllViews();addStrip();
        if(s.dictation.showing())s.dictation.draw(strip);else paintStrip();
        if(panel.equals("Clipboard")||panel.equals("Snippets")){listPanel();return;}
        if(panel.equals(CALC)){calcKeys();return;}
        if(panel.equals("Emoji")&&!searching){emojiGrid();return;}
        if(searching&&!form()){emojiResults();}
        if(s.numeric&&!s.symbols&&!searching){numberPad();return;}
        // The new snippet's form types on the keys with their number row and symbols; the emoji search keeps letters alone.
        if(s.prefs.getBoolean("numbers",true)&&!s.symbols&&(!searching||form()))letters("1234567890",Math.max(28,height()-11),true);
        if(s.symbols&&(!searching||form())){
            // The order of the signs may be the person's own (KeyCustom, page "Advanced keys"); the keys and their sizes stay.
            int layer=moreSymbols?1:0;
            letters(custom.symbolRow(layer,0),height(),true);
            letters(custom.symbolRow(layer,1),height(),false);
            letters(custom.symbolRow(layer,2),height(),false);
            // "?" stands where the letter layer has m, whose long press gives "?" too; "/" took its old place (maintainer's wish of 2026-12-03).
            // The switch key takes Shift's width plus one letter, so the six keys after it line up with x to m.
            LinearLayout r=keyRow(height());key(r,moreSymbols?"123":"=\\<","More symbols",LetterGeometry.CONTROL_WEIGHT+LetterGeometry.LETTER_WEIGHT,CONTROL,()->{moreSymbols=!moreSymbols;render();});
            for(char ch:custom.symbolRow(layer,3).toCharArray())character(r,String.valueOf(ch),LetterGeometry.LETTER_WEIGHT,false);
            deleteKey(r);
        }else{
            LetterGeometry layout=LetterGeometry.of(s.de(),s.prefs.getBoolean("umlautKeys",false));
            letters(layout.top.letters,height(),false);
            LinearLayout r=keyRow(height());if(layout.middle.sideWeight>0)spacer(r,layout.middle.sideWeight);
            for(char ch:layout.middle.letters.toCharArray())character(r,String.valueOf(ch),LetterGeometry.LETTER_WEIGHT,false);
            if(layout.middle.sideWeight>0){spacer(r,layout.middle.sideWeight);swipeBeside(r);}
            r=keyRow(height());View sh=icon(r,"Shift",layout.bottom.sideWeight,NONE,s.shift||s.locked?look.active:look.text(KeyboardTheme.Part.MODIFIER),()->{
                s.changeShift();long now=SystemClock.uptimeMillis();if(now-lastShift<360){s.locked=true;s.shift=true;}else{s.locked=false;s.shift=!s.shift;}lastShift=now;render();});
            sh.setSelected(s.locked);
            if(Build.VERSION.SDK_INT>=30)sh.setStateDescription(str(s.locked?R.string.kb_a11y_shift_caps_lock:s.shift?R.string.kb_a11y_shift_upper:R.string.kb_a11y_shift_lower));
            hold(sh,v->{s.locked=!s.locked;s.shift=s.locked;render();return true;});
            for(char ch:layout.bottom.letters.toCharArray())character(r,String.valueOf(ch),LetterGeometry.LETTER_WEIGHT,false);deleteKey(r);
        }
        LinearLayout bottom=keyRow(height());
        key(bottom,s.symbols?"ABC":"?123","Symbols",1.4f,CONTROL,()->{s.symbols=!s.symbols;render();});
        // In a web address field the key beside Emoji writes "/" and holding it gives ",", as other keyboards do there
        // (maintainer's choice of 2026-12-18, #552). Every other field keeps the comma.
        boolean slash=s.addressField&&!searching;
        View comma=key(bottom,slash?"/":",",slash?"Slash":"Comma",.8f,CONTROL,()->s.separator(slash?"/":","));
        if(slash){alternates.bind(comma,",",()->s.separator("/"));corner(comma,",");}
        // Not in the snippet's form: a tap there would leave the half-typed form (review of #371).
        boolean emojiKey=!s.secret()&&!form();
        if(emojiKey){
            View emoji=icon(bottom,"Emoji",.9f,CONTROL,look.text(KeyboardTheme.Part.PUNCT),()->open("Emoji"));
            // Holding it opens the calculator and number keys (maintainer's choice of 2026-12-11); a tap opens the emoji as before.
            // Off with the switch "Calculator on the emoji key" (calcHold): then the key is the emoji key alone (maintainer, 2026-12-11).
            if(!searching&&s.prefs.getBoolean("calcHold",true)){holdOnce(emoji,v->{v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);openCalc();return true;});corner(emoji,AlternateKeys.Corner.CALCULATOR);}
        }
        // Split keys: Space under each thumb, the gap between; the left one names the languages.
        float leftSpace=1.9f+(emojiKey?0:.9f);
        View space=key(bottom,searching?str(R.string.kb_space):spaceLabel(),"Space",splitting?leftSpace:4.2f,SPACE,()->s.separator(" "));
        if(!searching)cursorGesture(space);
        if(splitting){bottom.addView(gap());cursorGesture(key(bottom,"","Space",4.2f-1.9f,SPACE,()->s.separator(" ")));}
        View period=key(bottom,".","Period",.8f,CONTROL,()->s.separator("."));
        // Holding the period gives what the person chose on "Advanced keys" (KeyCustom.period): by default nothing, since
        // "?" and "!" already sit on letters (maintainer, 2026-12-15); else the sentence signs to slide over, or one sign.
        // A tap writes the period as before.
        if(!searching&&!custom.period.isEmpty()){alternates.bind(period,custom.period,()->s.separator("."));corner(period,custom.periodCorner());}
        String action=actionLabel();View enter;
        if(action.isEmpty())enter=icon(bottom,"Enter",1.4f,ACTION,look.text(KeyboardTheme.Part.ACTION),s::enter);
        else fitText((TextView)(enter=key(bottom,actionText(action),action,1.4f,ACTION,s::enter)),14*look.scale(),8);
        // Where Enter sends or searches in a field of several lines (a chat), holding it starts a new line instead
        // (maintainer's choice of 2026-12-11). A tap does what it did.
        if(!action.isEmpty()&&s.multiLine())holdOnce(enter,v->{v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);s.newline();return true;});
        if(splitting)for(int i=0;i<root.getChildCount();i++){View row=root.getChildAt(i);if(row!=strip&&row!=bottom&&row instanceof LinearLayout)splitRow((LinearLayout)row);}
        placeNow();
        if(was!=null)glide(was,closing);
    }
    /**
     * Keys rebuilt while typing (Shift let go after a capital, a sentence end) take their places at once, not with the next
     * frame: a touch already waiting is handled before that frame and met keys without a size, so its letter was lost (#171).
     * Only when the keyboard keeps its height; otherwise the window lays it out as before.
     */
    private void placeNow(){
        int w=root.getWidth(),h=root.getHeight();if(w<=0||h<=0||!root.isAttachedToWindow())return;
        root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        if(root.getMeasuredHeight()==h)root.layout(root.getLeft(),root.getTop(),root.getRight(),root.getBottom());
    }
    private void cursorGesture(View space){
        class Scrub implements View.OnTouchListener,View.OnLongClickListener{
            float origin;int position;boolean held;long lastTick;
            public boolean onLongClick(View v){held=true;s.feedback(v);return true;}
            public boolean onTouch(View v,MotionEvent event){
                switch(event.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:origin=event.getRawX();position=0;held=false;lastTick=0;break;
                    case MotionEvent.ACTION_MOVE:
                        if(held){
                            int stride=dp(s,Math.max(4,s.prefs.getInt("cursorStride",14)));
                            int next=(int)((event.getRawX()-origin)/stride);
                            int steps=next-position;
                            for(int i=0;i<Math.min(50,Math.abs(steps));i++)s.cursor(steps<0?KeyEvent.KEYCODE_DPAD_LEFT:KeyEvent.KEYCODE_DPAD_RIGHT);
                            boolean tick=steps!=0&&event.getEventTime()-lastTick>=32;
                            CharakterPlay play=s.play;if(steps!=0&&play!=null)play.cursorStep(v,event.getRawX(),tick);
                            if(tick&&s.prefs.getBoolean("haptic",true)&&(play==null||!play.cursorHaptics())){
                                v.performHapticFeedback(android.os.Build.VERSION.SDK_INT>=34?
                                    HapticFeedbackConstants.SEGMENT_FREQUENT_TICK:HapticFeedbackConstants.CLOCK_TICK);
                                lastTick=event.getEventTime();
                            }else if(tick&&play!=null)lastTick=event.getEventTime();   // Charakter's own tick keeps the same pace
                            position=next;
                        }
                        break;
                    case MotionEvent.ACTION_CANCEL:case MotionEvent.ACTION_UP:held=false;break;
                }
                return false;
            }
        }
        Scrub scrub=new Scrub();space.setOnTouchListener(new Release(scrub));hold(space,scrub);
    }
    private String actionLabel(){
        android.view.inputmethod.EditorInfo e=s.getCurrentInputEditorInfo();if(e==null||(e.imeOptions&0x40000000)!=0)return "";
        switch(e.imeOptions&255){case 2:return "Go";case 3:return "Search";case 4:return "Send";case 5:return "Next";case 6:return "Done";default:return "";}
    }
    /** Visible text of the action key in the system language; its id stays the English name (KeyNames). */
    private String actionText(String action){
        switch(action){case "Go":return str(R.string.kb_action_go);case "Search":return str(R.string.kb_action_search);case "Send":return str(R.string.kb_action_send);
        case "Next":return str(R.string.kb_action_next);case "Done":return str(R.string.kb_action_done);default:return action;}
    }
    private LinearLayout keyRow(int h){
        LinearLayout r=row(s);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(s,h));
        if(splitting){lp.leftMargin=-side(s);lp.rightMargin=-side(s);} // the halves reach the edges, past the room kept beside the keys
        root.addView(r,lp);return r;
    }
    private void spacer(LinearLayout r,float w){r.addView(new View(s),new LinearLayout.LayoutParams(0,1,w));}
    /** The design's background behind strip and keys. */
    private android.graphics.drawable.Drawable backdrop;
    /** Paints the design's background behind strip and keys, and the system's navigation signs to match it. */
    private void paintRoot(){
        look=KeyboardTheme.current(s,s.prefs);if(look==painted)return;
        boolean first=painted==null;painted=look;backdrop=look.backdrop();root.setBackground(backdrop);
        if(!first||!look.dark())navigationSigns(!look.dark());
    }
    /** Dark navigation signs over a light design, light ones over a dark design (the system's default). */
    private void navigationSigns(boolean light){
        try{
            Window w=s.getWindow()==null?null:s.getWindow().getWindow();if(w==null)return;
            if(Build.VERSION.SDK_INT>=30){WindowInsetsController c=w.getInsetsController();if(c!=null)c.setSystemBarsAppearance(light?WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS:0,WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);}
            else{View d=w.getDecorView();int f=d.getSystemUiVisibility();d.setSystemUiVisibility(light?f|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:f&~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);}
        }catch(RuntimeException notYet){} // the window is not there yet: the next render sets it
    }
    /** A row of the typing area (letters, symbols, number pad), painted with the caps of the design. */
    private boolean typing(LinearLayout r){return r.getParent()==root&&r!=strip&&(panel.isEmpty()||searching||panel.equals(CALC));}
    /** Key class (FORMAT.md, "Tastenklassen") of a key in a typing row, by its id. */
    private static KeyboardTheme.Part part(View v,int role){
        if(v instanceof AlternateKeys.KeyFace)return KeyboardTheme.Part.LETTER;
        if(role==ACTION)return KeyboardTheme.Part.ACTION;
        switch(KeyNames.id(v)){
        case "Space":return KeyboardTheme.Part.SPACE;case "Symbols":return KeyboardTheme.Part.SWITCH;
        case "Shift":case "Delete":case "More symbols":return KeyboardTheme.Part.MODIFIER;
        case "Comma":case "Slash":case "Period":case "Emoji":case "Minus":case "Decimal":return KeyboardTheme.Part.PUNCT;
        case "÷":case "×":case "−":case "+":case "%":case "(":case ")":case ",":case ".":return KeyboardTheme.Part.PUNCT; // the calculator's signs
        case "Insert result":return KeyboardTheme.Part.SPACE;
        default:return KeyboardTheme.Part.LETTER;
        }
    }
    /** Fill of a cell outside the typing rows; NONE lets strip or background show through. */
    private int panelFill(int role){return role==PANEL?look.panelKey:role==CONTROL?look.panelControl:role==ACTION?look.accentColor:0;}
    /** Pressable surface of a panel cell or strip button: the press ripple keeps to its shape, also where it has no fill. */
    private void surface(View v,int color,int radius){
        android.graphics.drawable.Drawable mask=color==0?bg(0xffffffff,radius,s):null;
        v.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(look.pressed),bg(color,radius,s),mask));v.setClickable(true);v.setFocusable(true);
    }
    private void fit(LinearLayout r,View v,float w,int role,int radius,Runnable run){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,w);
        if(typing(r)){
            v.setBackground(look.cap(part(v,role),s.getResources().getDisplayMetrics().density));v.setClickable(true);v.setFocusable(true);
        }else{
            surface(v,panelFill(role),radius);
            lp.setMargins(dp(s,2),dp(s,2),dp(s,2),dp(s,2));
        }
        r.addView(v,lp);hover(v);
        // Keys and the strip answer the finger as it lands, like the system keyboards; a release, or a key the finger
        // slid off, gives no second pulse. Rows in a scrolling list keep it on the click, so a scroll does not buzz.
        if(r.getParent()==root){v.setOnTouchListener(new Release(null));v.setOnClickListener(clicked->run.run());}
        else v.setOnClickListener(clicked->{s.feedback(clicked);run.run();});
    }
    /**
     * A key of the keyboard window acts as the finger lifts (#171). Android's own click is posted behind the touches already
     * waiting, so in fast typing a letter typed after Space, Shift, a period or Delete arrived before it ("schnellemt ippen").
     * As with Android's click, a key the finger slid off, or held until its long press acted, does nothing on release.
     * Accessibility services still click through the click listener.
     */
    private final class Release implements View.OnTouchListener{
        private final View.OnTouchListener also;private boolean inside;private long since;
        Release(View.OnTouchListener also){this.also=also;}
        @Override public boolean onTouch(View v,MotionEvent e){
            if(also!=null)also.onTouch(v,e);
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:pressed(v,e);inside=true;since=e.getEventTime();if(held(v))held=null;return false;
                case MotionEvent.ACTION_MOVE:
                    float slop=ViewConfiguration.get(s).getScaledTouchSlop();
                    if(e.getX()<-slop||e.getY()<-slop||e.getX()>=v.getWidth()+slop||e.getY()>=v.getHeight()+slop)inside=false;
                    return false;
                case MotionEvent.ACTION_UP:
                    // Timed from this key's own landing: with two fingers the event's down time is when the first finger landed.
                    boolean longPress=held(v)||v.isLongClickable()&&e.getEventTime()-since>=ViewConfiguration.getLongPressTimeout();
                    // Held long enough, but Android's own long press has not acted yet (it is timed from when the touch was handled,
                    // and later still for a finger that rolls): its click would follow on release, and Enter would send instead of
                    // starting a line (0.11.0). A key whose hold acts once acts now, and nothing else does.
                    if(inside&&longPress&&!held(v)&&v.isEnabled()&&holdAtRelease.contains(v)){
                        inside=false;MotionEvent end=MotionEvent.obtain(e);end.setAction(MotionEvent.ACTION_CANCEL);v.onTouchEvent(end);end.recycle();
                        v.performLongClick();return true;
                    }
                    if(!inside||longPress||!v.isEnabled()){inside=false;return false;} // Android's own handling: no click
                    inside=false;
                    // Ends the view's own press (state, pending long press) without the click it would post.
                    MotionEvent end=MotionEvent.obtain(e);end.setAction(MotionEvent.ACTION_CANCEL);v.onTouchEvent(end);end.recycle();
                    v.performClick();return true;
                default:inside=false;return false;
            }
        }
    }
    /**
     * Stylus (or mouse) hovering over a sign without touching (maintainer, 2026-12-11): the cell shows its hover highlight, which
     * the pressable surfaces draw for the hovered state, and after a short rest its name in a small label above it
     * ("Undo", "Settings"). Only hover events do this: a finger never hovers, so typing and long presses stay as they were.
     * Letters and words show their text already and get no label. View.setTooltipText is not used: it would also answer a
     * finger's long press.
     */
    private void hover(View v){
        v.setOnHoverListener((x,e)->{
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_HOVER_ENTER:tipFor=x;timer.removeCallbacks(tipShow);timer.postDelayed(tipShow,HOVER_TIP_MS);hoverMark(x,true);break;
                case MotionEvent.ACTION_HOVER_EXIT:if(tipFor==x)tipHide();hoverMark(x,false);break;
                default:break;
            }
            return false; // the view's own hover handling (the highlight) still runs
        });
    }
    /**
     * The hovered sign's highlight, drawn as a foreground of its own (#367): the ripple's hovered background alone was too faint
     * to see over the keyboard's dark strip on the phone. Gone again when the stylus leaves, or with the next rebuild of the keys.
     */
    private void hoverMark(View v,boolean on){
        // A corner sign (Corner) stays under the highlight and comes back without it; nothing keeps the key past its rebuild (review of #389).
        android.graphics.drawable.Drawable now=v.getForeground(),sign=now instanceof AlternateKeys.Corner?now:
            now instanceof android.graphics.drawable.LayerDrawable&&((android.graphics.drawable.LayerDrawable)now).getNumberOfLayers()==2&&((android.graphics.drawable.LayerDrawable)now).getDrawable(0) instanceof AlternateKeys.Corner?((android.graphics.drawable.LayerDrawable)now).getDrawable(0):null;
        if(!on){v.setForeground(sign);return;}
        if(!(v instanceof Icon||v instanceof ViewGroup))return; // letters and words show their text already
        android.graphics.drawable.Drawable mark=bg(look.pressed,HOVER_TIP_RADIUS,s);
        v.setForeground(sign==null?mark:new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{sign,mark}));
    }
    /**
     * What holding a key gives, as a small grey sign in its corner like the letters' second signs (maintainer's choice of
     * 2026-12-11): a faint calculator on the emoji key, "?!" on the period (the sentence signs). Off with the
     * letters' signs (setting "hints").
     */
    private void corner(View v,String sign){
        if(!s.prefs.getBoolean("hints",true))return;v.setForeground(new AlternateKeys.Corner(s,look,v,sign));
    }
    private View tipFor;private PopupWindow tip;
    private final Runnable tipShow=this::showTip;
    private void showTip(){
        View v=tipFor;if(v==null||!v.isAttachedToWindow()||!v.isShown())return;
        CharSequence name=v.getContentDescription();if(name==null||name.length()==0||!(v instanceof Icon||v instanceof ViewGroup))return;
        TextView label=label(s,name.toString(),HOVER_TIP_SP,look.popupText);label.setSingleLine(true);label.setPadding(dp(s,HOVER_TIP_PAD_H),dp(s,HOVER_TIP_PAD_V),dp(s,HOVER_TIP_PAD_H),dp(s,HOVER_TIP_PAD_V));
        label.setBackground(bg(look.popupFill,HOVER_TIP_RADIUS,s));label.setElevation(dp(s,HOVER_TIP_ELEVATION));label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        label.measure(View.MeasureSpec.UNSPECIFIED,View.MeasureSpec.UNSPECIFIED);int w=label.getMeasuredWidth(),h=label.getMeasuredHeight();
        if(tip!=null)tip.dismiss();
        tip=new PopupWindow(label,w,h,false);tip.setTouchable(false);tip.setFocusable(false);tip.setAnimationStyle(0);
        // In the keyboard's window, not on the screen (#367): the popup is placed in its parent window, which starts at the top of
        // the keyboard, not of the screen; screen coordinates put the label far below, out of sight. It stands above the sign where
        // the window has room, otherwise just under it, over the keys.
        int[] at=new int[2];v.getLocationInWindow(at);
        int x=Math.max(0,Math.min(at[0]+(v.getWidth()-w)/2,root.getRootView().getWidth()-w)),y=at[1]-h-dp(s,HOVER_TIP_GAP);
        if(y<0)y=at[1]+v.getHeight()+dp(s,HOVER_TIP_GAP);
        try{tip.showAtLocation(root,Gravity.NO_GRAVITY,x,y);}catch(RuntimeException gone){tip=null;} // the window went away meanwhile
    }
    /** The label showing under the stylus, or null (for the desktop check CheckHover). */
    String tipText(){return tip!=null&&tip.isShowing()?((TextView)tip.getContentView()).getText().toString():null;}
    private void tipHide(){timer.removeCallbacks(tipShow);tipFor=null;if(tip!=null){tip.dismiss();tip=null;}}
    /** The key whose long press acted in the current touch: its release clicks nothing. */
    // Weak: a strip rebuilt by the hold (the copy pill put away) leaves its old view and what its listeners hold (the whole clip)
    // to the collector instead of keeping them until the next hold (#547).
    private java.lang.ref.WeakReference<View> held;
    private boolean held(View v){return held!=null&&held.get()==v;}
    private void hold(View v,View.OnLongClickListener action){v.setOnLongClickListener(x->{boolean done=action.onLongClick(x);if(done)held=new java.lang.ref.WeakReference<>(x);return done;});}
    /** Keys whose hold acts once (Enter, Emoji, Insert result): released after the long-press time, the hold acts even when
     *  Android's long press is late (Release). Not Delete or Space, whose hold lasts while the finger stays. */
    private final Set<View> holdAtRelease=Collections.newSetFromMap(new WeakHashMap<>());
    private void holdOnce(View v,View.OnLongClickListener action){hold(v,action);holdAtRelease.add(v);}
    /** Haptic pulse on touch down; a key with its own touch handling calls this from its ACTION_DOWN. */
    boolean pressed(View v,MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN&&editing&&v.getParent()!=strip&&!(v.getParent() instanceof View&&((View)v.getParent()).getParent()==strip)){editing=false;paintStrip();}
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN&&tipFor!=null)tipHide();
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN){s.feedback(v);if(s.play!=null&&v.getParent() instanceof LinearLayout&&typing((LinearLayout)v.getParent()))s.play.key(v);}
        return false;
    }

    // ---- Charakter (levels above Classic; in Classic SatzIME.play is null and none of this runs) -----------------

    /** Words of the current streak while "In the flow" shows on the space bar; 0 shows the languages as always. */
    private int flowWords;
    /** A milestone named on the space bar until noteUntil. */
    private CharSequence note;private long noteUntil;
    /** Hands the field's play its stage, or takes the paint layer away when there is none (Classic, protected fields). */
    void stage(CharakterPlay play){
        flowWords=0;note=null;
        if(play!=null)play.stage=this;else{Surface surface=(Surface)root;if(surface.fx!=null){surface.fx.clear();surface.fx=null;root.invalidate();}}
    }
    @Override public EffectLayer effects(){
        Surface surface=(Surface)root;if(surface.fx==null)surface.fx=new EffectLayer(root);
        if(look!=null)surface.fx.colors(look.text(KeyboardTheme.Part.LETTER),look.accentColor,look.dark());
        return surface.fx;
    }
    @Override public View key(String id){
        for(int i=0;i<root.getChildCount();i++){
            View row=root.getChildAt(i);if(row==strip||!(row instanceof ViewGroup))continue;ViewGroup g=(ViewGroup)row;
            for(int k=0;k<g.getChildCount();k++)if(id.equals(KeyNames.id(g.getChildAt(k))))return g.getChildAt(k);
        }
        return null;
    }
    @Override public void flow(int words){if(flowWords==words)return;flowWords=words;spaceText();}
    @Override public void announce(CharSequence text){
        note=text;noteUntil=SystemClock.uptimeMillis()+2000;spaceText();root.announceForAccessibility(text);
        root.postDelayed(()->{if(note!=null&&SystemClock.uptimeMillis()>=noteUntil){note=null;spaceText();}},2000);
    }
    private String spaceLabel(){
        if(note!=null&&SystemClock.uptimeMillis()<noteUntil)return note.toString();
        if(flowWords>0)return s.getString(R.string.kb_flow,flowWords);
        return s.englishOnly()?"EN":s.de()?"DE · EN":"EN · DE";
    }
    private void spaceText(){View v=key("Space");if(v instanceof TextView&&!searching)((TextView)v).setText(spaceLabel());}
    private View key(LinearLayout r,String text,String desc,float w,int role,Runnable run){
        int size=desc.equals("Space")?12:text.length()>2?14:22;TextView v=label(s,text,size,INK);v.setSingleLine(true);KeyNames.name(v,desc);
        if(typing(r)){
            v.setTextColor(look.text(part(v,role)));if(look.scale()!=1)v.setTextSize(size*look.scale());
            android.graphics.Typeface face=look.typeface(s);if(face!=null)v.setTypeface(face);
        }else v.setTextColor(role==ACTION?look.onAccent:r==strip?look.stripText:look.panelText);
        fit(r,v,w,role,7,run);return v;
    }
    private View icon(LinearLayout r,String desc,float w,int role,int tint,Runnable run){
        Icon v=KeyNames.name(new Icon(s,desc,tint),desc);fit(r,v,w,role,9,run);return v;
    }
    private void letters(String letters,int h,boolean small){LinearLayout r=keyRow(h);for(char c:letters.toCharArray())character(r,String.valueOf(c),LetterGeometry.LETTER_WEIGHT,small);}
    private void character(LinearLayout r,String c,float w,boolean small){
        boolean word=Character.isLetter(c.charAt(0));
        String text=word&&s.shift?c.toUpperCase(Locale.ROOT):c;
        String hint=word?custom.hint(c,s.de()):"";
        String options=AlternateKeys.options(c,hint,s.shift,s.prefs.getBoolean("aUmlaut",false),word&&custom.chosen(c));
        if(s.englishOnly())options=AlternateKeys.withoutUmlauts(options);
        String preview=!options.isEmpty()&&s.prefs.getBoolean("hints",true)?options.substring(0,1):"";
        AlternateKeys.KeyFace v=new AlternateKeys.KeyFace(s,look,text,preview,small?17:22);
        KeyNames.name(v,c,c);fit(r,v,w,PANEL,7,()->alternate(c));


        if(word||!options.isEmpty())alternates.bind(v,options);
    }
    // ---- Swipe typing (switch "Swipe typing", Beta, off by default; SatzIME.swipeOn) -------------------------------
    // A finger that lands on a letter and runs over the keys writes the word it passed (SwipeGesture tells it from a tap).
    // The touch stays with the key it landed on (AlternateKeys.bind), which hands every point on to here. Of the swipe
    // only its fading trail shows (SwipeTrail, the maintainer's choice of 08.12.2026); keys and strip stay as they are.
    // The trace lives in memory until the word is read and is never stored or logged.
    private final SwipeGesture swipe=new SwipeGesture();private final SwipeTrail trail=new SwipeTrail();
    /** The letter keys as the swipe model sees them, measured from the keys on screen; null until asked after a render. */
    private SwipeKeys swipeKeys;private int swipeKeysWidth;
    /** The key the swiping finger landed on, its place in the keyboard, and the keys as they stood then. */
    private View swipeKey;private float swipeX,swipeY;private SwipeKeys swipeLayout;
    /** When the last letter was tapped: right after it a slip is likelier than a swipe (SwipeGesture). */
    private long typedAt=-1;
    private SwipeKeys swipeKeys(){
        if(swipeKeys!=null&&swipeKeysWidth==root.getWidth())return swipeKeys;
        char[] letter=new char[48];float[] cx=new float[48],cy=new float[48];int n=0;
        for(int i=0;i<root.getChildCount();i++){
            View row=root.getChildAt(i);if(row==strip||!(row instanceof ViewGroup))continue;ViewGroup g=(ViewGroup)row;
            for(int k=0;k<g.getChildCount()&&n<letter.length;k++){
                View v=g.getChildAt(k);String id=KeyNames.id(v);
                if(!(v instanceof AlternateKeys.KeyFace)||id.length()!=1||!Character.isLetter(id.charAt(0))||v.getWidth()<=0||v.getHeight()<=0)continue;
                letter[n]=id.charAt(0);cx[n]=g.getLeft()+v.getLeft()+v.getWidth()/2f;cy[n++]=g.getTop()+v.getTop()+v.getHeight()/2f;
            }
        }
        swipeKeys=SwipeKeys.of(letter,cx,cy,n);swipeKeysWidth=root.getWidth();return swipeKeys;
    }
    /**
     * The gaps beside the middle row belong to no key: a tap there writes nothing, with swipe typing or without. A swipe
     * may begin there though (fingers aiming at a or l land in the gap): with swipe typing on, the touch goes to the key
     * next to the gap, which takes it as one that can only become a swipe (AlternateKeys.bind).
     */
    private void swipeBeside(LinearLayout r){
        View[] to=new View[1];
        r.setOnTouchListener((v,e)->{
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN)to[0]=!s.swipeOn()||r.getChildCount()<3?null:r.getChildAt(e.getX()<r.getWidth()/2f?1:r.getChildCount()-2);
            View key=to[0];if(key==null)return false;
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)to[0]=null;
            MotionEvent moved=MotionEvent.obtain(e);moved.offsetLocation(-key.getLeft(),-key.getTop());
            try{return key.dispatchTouchEvent(moved);}finally{moved.recycle();}
        });
    }
    /** A swipe is running: another finger writes nothing meanwhile. */
    boolean swiping(){return swipeKey!=null&&swipe.swiping();}
    /** A finger landed on a key. True when a swipe may begin there (a letter, swiping on, the keys measured). */
    boolean swipeDown(View v,MotionEvent e){
        swipeEnd();
        String id=KeyNames.id(v);
        if(!panel.isEmpty()||searching||id.length()!=1||!Character.isLetter(id.charAt(0))||!(v.getParent() instanceof View)||!s.swipeOn())return false;
        SwipeKeys keys=swipeKeys();if(keys==null)return false;
        View row=(View)v.getParent();swipeX=row.getLeft()+v.getLeft();swipeY=row.getTop()+v.getTop();swipeKey=v;swipeLayout=keys;
        swipe.down(keys.u(swipeX+e.getX()),keys.v(swipeY+e.getY()),keys.aspect,e.getEventTime(),typedAt);
        return true;
    }
    /** The finger moved (v: the key it landed on). True once this is a swipe; the key then writes no letter. */
    boolean swipeMove(View v,MotionEvent e){
        if(v!=swipeKey)return false;
        SwipeKeys keys=swipeLayout;boolean was=swipe.swiping();
        for(int i=0,n=e.getHistorySize();i<=n;i++){
            float x=swipeX+(i<n?e.getHistoricalX(i):e.getX()),y=swipeY+(i<n?e.getHistoricalY(i):e.getY());
            long at=i<n?e.getHistoricalEventTime(i):e.getEventTime();
            swipe.move(keys.u(x),keys.v(y),at);
            if(was)trail.add(x,y,at);
        }
        if(!swipe.swiping())return false;
        if(!was)s.swipeBegan(keys);
        SwipeTrail.Setup trailSetup;
        if(!was&&(trailSetup=SwipeTrail.Setup.of(s.prefs)).kind!=SwipeTrail.Kind.OFF){
            // The way up to here belongs to the swipe too. The form and its settings come from the page "Swipe trail" (10.12.2026).
            trail.start(trailSetup,look.accentColor,look.text(KeyboardTheme.Part.LETTER),look.hint,dp(s,8)/8f,reducedMotion(s),keys);
            SwipeTrace t=swipe.trace;for(int i=0;i<t.size();i++)trail.add(keys.x(t.u(i)),keys.y(t.v(i)),(long)t.millis(i));
        }
        root.postInvalidateOnAnimation();return true;
    }
    /** The swiping finger lifted: the word it passed is read and written (SatzIME.swiped). */
    void swipeUp(View v,MotionEvent e){
        if(v!=swipeKey)return;
        if(!swipeMove(v,e)){swipeEnd();return;}
        SwipeKeys keys=swipeLayout;float[] features=swipe.trace.features(keys.aspect,keys.width);
        swipeEnd();s.swiped(features,keys);
    }
    /** The touch of this key is over without a swipe, or was taken away. */
    void swipeCancel(View v){if(v==swipeKey)swipeEnd();}
    private void swipeEnd(){
        if(swipeKey==null)return;
        swipeKey=null;swipeLayout=null;swipe.clear();trail.end();root.postInvalidateOnAnimation();
    }
    private TouchTap letterTouch;
    void tapKey(View key,float x,float y){
        if(!searching&&!s.symbols&&key.getWidth()>0){
            LinearLayout row=(LinearLayout)key.getParent();
            double dx=x/key.getWidth()-.5;
            int step=dx<0?-1:1;
            View adjacent=row.getChildAt(row.indexOfChild(key)+step);
            String letter=KeyNames.id(key);
            String neighbor=adjacent instanceof AlternateKeys.KeyFace?KeyNames.id(adjacent):"";
            if(Character.isLetter(letter.charAt(0))){
                typedAt=SystemClock.uptimeMillis();
                String chosen=s.resolveTap(letter,neighbor,step,dx,key.getWidth());
                if(s.canCaptureTouch()){
                    letterTouch=new TouchTap(s.touchProfile(key.getWidth()),letter,neighbor,
                        touchBin(key,key,x,y),neighbor.isEmpty()?-1:touchBin(key,adjacent,x,y));
                    if(s.practiceEditor()){
                        PracticeActivity.recordTap(letterTouch,dx,step);
                        letterTouch=null;
                    }
                }
                // Tap position for the touch decoder, in row-width and key-height shares. Nothing visible changes.
                // Split keys: the gap is left out, so the shares are those of the keys without it (the decoder knows no gap).
                int gap=gapIn(row);float along=key.getLeft()+x-(gap>0&&key.getLeft()>=row.findViewWithTag(GAP).getRight()?gap:0);
                s.tapPoint=row.getWidth()-gap>0&&key.getHeight()>0?new float[]{along/(row.getWidth()-gap),y/key.getHeight()}:null;
                s.tapRowWidth=row.getWidth()-gap;
                try{(chosen.equals(letter)?key:adjacent).performClick();}
                finally{letterTouch=null;s.tapPoint=null;}
                return;
            }
        }
        key.performClick();
    }
    private static int touchBin(View source,View target,float x,float y){
        if(target.getWidth()<=0||target.getHeight()<=0)return -1;
        double dx=(x+source.getLeft()-target.getLeft())/target.getWidth()-.5;
        double dy=(y+source.getTop()-target.getTop())/target.getHeight()-.5;
        return Insights.KeyStats.bin(dx,dy);
    }
    void typing(){tools=false;undoing=false;editing=false;}
    void alternate(String c){
        if(Character.isLetter(c.codePointAt(0))||c.equals("'")||searching)s.letter(c,letterTouch);else s.separator(c);
    }
    private void deleteKey(LinearLayout r){
        View del=icon(r,"Delete",LetterGeometry.CONTROL_WEIGHT,CONTROL,look.text(KeyboardTheme.Part.MODIFIER),s::delete);repeatDelete(del,s::delete);
    }
    /**
     * The keys of number fields: four even columns, the digits in the order chosen (KeyCustom.numberRows), Minus, Space and
     * Delete at the right, then Symbols, 0, the decimal point and Enter (maintainer's choice of 2026-12-11; before, the last two
     * rows stood offset under the three columns). The same keys as before; the point stays a point, as number fields take it.
     */
    private void numberPad(){
        String[] rows=custom.numberRows();int h=height();
        for(int y=0;y<3;y++){
            LinearLayout r=keyRow(h);for(char c:rows[y].toCharArray())character(r,String.valueOf(c),1,false);
            if(y==0)key(r,"−","Minus",1,CONTROL,()->s.separator("-"));
            else if(y==1)key(r,"␣","Space",1,SPACE,()->s.separator(" "));
            else{View del=icon(r,"Delete",1,CONTROL,look.text(KeyboardTheme.Part.MODIFIER),s::delete);repeatDelete(del,s::delete);}
        }
        LinearLayout r=keyRow(h);key(r,"#+=","Symbols",1,CONTROL,()->{s.symbols=true;render();});character(r,"0",1,false);
        key(r,".","Decimal",1,CONTROL,()->s.separator("."));icon(r,"Enter",1,ACTION,look.text(KeyboardTheme.Part.ACTION),s::enter);
    }
    /** Holding a Delete key repeats it while pressed. */
    private void repeatDelete(View del,Runnable delete){
        Runnable repeat=new Runnable(){public void run(){if(del.isPressed()&&s.active){delete.run();timer.postDelayed(this,68);}}};
        hold(del,v->{repeat.run();return true;});
        del.setOnTouchListener(new Release((v,e)->{if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)timer.removeCallbacks(repeat);return false;}));
    }

    // ---- Calculator and numbers, by holding the emoji key (maintainer's choice of 2026-12-11, draft A) ----
    // Two modes, switched by the calculator sign at the left of the strip, which shows the mode in its colour: the calculator
    // keeps the sum in the strip until "Insert result" writes it (holding writes the sum with it); numbers write every key
    // into the field at once. The keys are the same in both. The last mode is kept (pref "calcDirect"); nothing else is stored.
    static final String CALC="Calculator";
    private String calcSum="";
    private boolean calcDirect(){return s.prefs.getBoolean("calcDirect",false);}
    void openCalc(){panel=CALC;searching=false;query="";calcSum="";render();}
    private static final String[][] CALC_SIDE={{"÷","⌫"},{"×","("},{"−",")"}};
    private void calcKeys(){
        String[] rows=custom.numberRows();int h=height();
        for(int y=0;y<3;y++){
            LinearLayout r=keyRow(h);for(char c:rows[y].toCharArray())calcKey(r,String.valueOf(c));
            calcKey(r,CALC_SIDE[y][0]);
            if(y==0){View del=icon(r,"Delete",1,CONTROL,look.text(KeyboardTheme.Part.MODIFIER),this::calcDelete);repeatDelete(del,this::calcDelete);}
            else calcKey(r,CALC_SIDE[y][1]);
        }
        LinearLayout r=keyRow(h);calcKey(r,s.de()?",":".");calcKey(r,"0");calcKey(r,"%");calcKey(r,"+");
        View eq=key(r,"=","=",1,ACTION,()->calcPut("="));((TextView)eq).setTextSize(26*look.scale());
        r=keyRow(h);key(r,"ABC","Symbols",1.4f,CONTROL,()->{reset();s.predict();});
        if(calcDirect())key(r,str(R.string.kb_space),"Space",4.2f,SPACE,()->s.separator(" "));
        else{View put=key(r,str(R.string.kb_calc_insert),"Insert result",4.2f,SPACE,()->calcInsert(false));holdOnce(put,v->{v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);calcInsert(true);return true;});}
        icon(r,"Enter",1.4f,ACTION,look.text(KeyboardTheme.Part.ACTION),s::enter);
    }
    private void calcKey(LinearLayout r,String c){
        boolean sign="÷×−+%".contains(c);View v=key(r,c,c,1,sign?CONTROL:PANEL,()->calcPut(c));
        if(sign)((TextView)v).setTextColor(look.stripPrimary);
    }
    /** A key of the calculator: into the sum, or with numbers straight into the field ("−" as the hyphen a field reads). */
    private void calcPut(String c){
        if(calcDirect()){s.separator(c.equals("−")?"-":c);return;}
        if(c.equals("=")){StripOffer o=calcResult();if(o!=null)calcSum=o.insert.trim();paintStrip();return;}
        if(calcSum.length()<64)calcSum+=c;paintStrip();
    }
    private void calcDelete(){
        if(calcDirect()){s.delete();return;}
        if(!calcSum.isEmpty()){calcSum=calcSum.substring(0,SatzIME.previous(calcSum));paintStrip();}
    }
    /** The result of the sum (StripOffer.calc, as the strip offers it after "="), or null while it is no sum. */
    private StripOffer calcResult(){return calcSum.isEmpty()?null:StripOffer.calc(calcSum+"=",s.de());}
    /** Writes the result, or the whole "sum = result"; a bare number is written as it stands. Then the letters come back. */
    private void calcInsert(boolean whole){
        if(calcSum.isEmpty())return;StripOffer o=calcResult();
        // An unfinished sum ("5×") writes nothing; a bare number, also a negative result after "=", is written as it stands (review of #371).
        if(o==null&&!calcSum.matches("[-−]?[0-9.,]+"))return;
        String out=o==null?calcSum.replace('−','-'):whole?spaced(calcSum)+" = "+o.insert.trim():o.insert.trim();
        s.insert(out);
    }
    /** The sum as it reads: a space around each sign. */
    private static String spaced(String sum){return sum.replaceAll("\\s*([÷×+%()−])\\s*"," $1 ").replace("( ","(").replace(" )",")").replaceAll(" %","%").replaceAll("\\s+"," ").trim();}
    private void calcStrip(){
        boolean direct=calcDirect();
        // The sign names its mode in a word beside it (maintainer's choice of 2026-12-11, draft A): one tap switches.
        int tint=direct?look.stripMuted:look.stripPrimary;LinearLayout mode=row(s);mode.setGravity(Gravity.CENTER_VERTICAL);mode.setPadding(dp(s,12),0,dp(s,4),0);
        Icon sign=new Icon(s,"Calculator",tint);sign.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);mode.addView(sign,new LinearLayout.LayoutParams(dp(s,22),dp(s,22)));
        TextView word=label(s,str(direct?R.string.kb_calc_numbers:R.string.kb_calc_title),13,tint);word.setSingleLine(true);word.setPadding(dp(s,6),0,0,0);word.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);mode.addView(word);
        KeyNames.name(mode,direct?"Number mode":"Calculator mode");
        strip.addView(mode,new LinearLayout.LayoutParams(-2,-1));mode.setOnTouchListener(new Release(null));
        mode.setOnClickListener(v->{s.feedback(v);s.prefs.edit().putBoolean("calcDirect",!calcDirect()).apply();calcSum="";render();});
        if(direct){
            // A sum written into the field ("12+30", "12+30=") gets its result offered, as the letters' strip offers it after "=".
            StripOffer o=fieldSum();
            if(o==null){TextView hint=label(s,str(R.string.kb_calc_direct),13,look.stripMuted);hint.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);hint.setPadding(dp(s,8),0,0,0);strip.addView(hint,new LinearLayout.LayoutParams(0,-1,1));return;}
            strip.addView(new View(s),new LinearLayout.LayoutParams(0,-1,2.2f));
            String out=o.insert.trim();resultChip(o.label,()->{StripOffer now=fieldSum();if(now!=null&&now.label.equals(o.label))s.separator((fieldEnds("=")?"":"=")+out);});return;
        }
        StripOffer o=calcResult();
        TextView sum=label(s,calcSum.isEmpty()?"0":spaced(calcSum),18,calcSum.isEmpty()?look.stripMuted:look.stripText);sum.setSingleLine(true);sum.setEllipsize(android.text.TextUtils.TruncateAt.START);
        sum.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);sum.setPadding(0,0,dp(s,10),0);strip.addView(sum,new LinearLayout.LayoutParams(0,-1,2.2f));
        // The result is a chip: a tap writes it, as "Insert result" does.
        if(o!=null)resultChip(o.label,()->calcInsert(false));else strip.addView(new View(s),new LinearLayout.LayoutParams(0,-1,1.4f));
    }
    private void resultChip(String text,Runnable run){
        TextView res=label(s,text,17,look.stripPrimary);res.setTypeface(android.graphics.Typeface.create(res.getTypeface(),600,false));res.setSingleLine(true);
        res.setGravity(Gravity.CENTER);res.setPadding(dp(s,14),0,dp(s,14),0);surface(res,look.panelControl,16);
        KeyNames.name(res,"Result",s.getString(R.string.kb_a11y_suggest,text));
        FrameLayout place=new FrameLayout(s);place.addView(res,new FrameLayout.LayoutParams(-2,dp(s,34),Gravity.CENTER_VERTICAL|Gravity.START));
        strip.addView(place,new LinearLayout.LayoutParams(0,-1,1.4f));res.setOnTouchListener(new Release(null));res.setOnClickListener(v->{s.feedback(v);run.run();});
    }
    /** The sum at the end of the field in number mode, with "=" or without; null when it is none. */
    private StripOffer fieldSum(){
        android.view.inputmethod.InputConnection ic=s.getCurrentInputConnection();if(ic==null)return null;
        CharSequence before=ic.getTextBeforeCursor(65,0);if(before==null||before.length()==0)return null;String t=before.toString();
        // More than 64 signs: only a sum that starts after something that is no part of a sum, never the end of a longer one (review of #389).
        // The signs are those StripOffer.SUM takes into a sum, "x" and "^" among them (#391).
        if(t.length()>64){int at=-1;for(int i=t.length()-1;i>=0;i--)if("0123456789+-−×÷*/x^%().,= ".indexOf(t.charAt(i))<0){at=i;break;}if(at<0)return null;t=t.substring(at+1);}
        return StripOffer.calc(t.endsWith("=")?t:t+"=",s.de());
    }
    private boolean fieldEnds(String end){android.view.inputmethod.InputConnection ic=s.getCurrentInputConnection();CharSequence b=ic==null?null:ic.getTextBeforeCursor(1,0);return b!=null&&b.toString().equals(end);}
    private String candidatePrefix="",candidateHistory="";
    /** The copy pill under a finger, and words that came meanwhile and are painted once it lifts (#565). */
    private View pillDown;private boolean stripLater,pillPressed;private long pillAt;
    private boolean pillTouch(View v,MotionEvent e){
        int a=e.getActionMasked();
        if(a==MotionEvent.ACTION_DOWN){pillDown=v;pillPressed=true;pillAt=s.selectionNow();}
        else if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){pillDown=null;if(a==MotionEvent.ACTION_CANCEL)pillPressed=false;if(stripLater&&strip!=null)strip.post(()->{if(stripLater&&pillDown==null)paintStrip();});}
        return false;
    }
    private SatzIME.RevisitedWord candidateTarget;
    void suggestions(List<String> list){candidateTarget=s.revisited;candidates=new ArrayList<>(list);candidatePrefix=s.composing;candidateHistory=s.history;
        // A finger on the copy pill keeps it: new words wait for the release instead of rebuilding the pill under the touch (#565).
        if(pillDown!=null&&pillDown.getParent()!=null){stripLater=true;return;}
        // The chips stay put while words are predicted behind them; only the remembered entries beside them follow the typing (#77).
        if(autofillRow!=null&&autofillRow.getParent()==strip&&autofillShown()){autofillEntries();return;}
        paintStrip();}
    // Autofill chips (Android 11+, SatzIME.inlineAutofill): views rendered by the autofill service, which also handles their tap.
    private List<View> autofill=Collections.emptyList();private int autofillRound;private HorizontalScrollView autofillRow;private LinearLayout autofillEntries;
    // Held while the chips are drawn and shown: Android keeps its drawing callback only weakly, through the suggestion.
    private List<android.view.inputmethod.InlineSuggestion> autofillSource=Collections.emptyList();
    private boolean autofillShown(){return !autofill.isEmpty()&&!tools&&panel.isEmpty()&&s.autofillAllowed();}
    static android.view.inputmethod.InlineSuggestionsRequest autofillRequest(android.content.Context s){
        int width=keysWidth(s);
        android.widget.inline.InlinePresentationSpec spec=new android.widget.inline.InlinePresentationSpec.Builder(
            new android.util.Size(dp(s,48),dp(s,32)),new android.util.Size(width*3/4,dp(s,36))).setStyle(autofillStyle(s)).build();
        return new android.view.inputmethod.InlineSuggestionsRequest.Builder(Collections.singletonList(spec)).setMaxSuggestionCount(6).build();
    }
    // The style travels as the bundle androidx.autofill.inline reads (UI version 1; same keys as its Style builders, Apache-2.0),
    // written here because Satz has no AndroidX. Without a valid style the renderer draws nothing.
    private static Bundle autofillStyle(android.content.Context s){
        KeyboardTheme.Look look=KeyboardTheme.current(s);
        Bundle chip=new Bundle();chip.putBoolean("view_style",true);
        chip.putParcelable("background",android.graphics.drawable.Icon.createWithResource(s,R.drawable.autofill_chip).setTint(look.panelControl));
        chip.putIntArray("padding",new int[]{dp(s,12),0,dp(s,12),0});chip.putIntArray("layout_margin",new int[]{dp(s,3),0,dp(s,3),0});
        Bundle title=new Bundle();title.putBoolean("text_view_style",true);title.putInt("text_size_unit",android.util.TypedValue.COMPLEX_UNIT_SP);
        title.putFloat("text_size",14);title.putInt("text_color",look.panelText);
        Bundle subtitle=new Bundle();subtitle.putBoolean("text_view_style",true);subtitle.putInt("text_size_unit",android.util.TypedValue.COMPLEX_UNIT_SP);
        subtitle.putFloat("text_size",12);subtitle.putInt("text_color",look.panelMuted);
        Bundle icon=new Bundle();icon.putBoolean("image_view_style",true);icon.putInt("image_max_width",dp(s,20));icon.putInt("image_max_height",dp(s,20));
        icon.putIntArray("layout_margin",new int[]{0,0,dp(s,6),0});
        Bundle v1=new Bundle();v1.putBoolean("style_v1",true);v1.putBundle("chip_style",chip);v1.putBundle("title_style",title);
        v1.putBundle("subtitle_style",subtitle);v1.putBundle("start_icon_style",icon);v1.putBundle("single_icon_chip_style",chip);
        Bundle styles=new Bundle();String version="androidx.autofill.inline.ui.version:v1";
        styles.putStringArrayList("androidx.autofill.inline.ui.version:key",new ArrayList<>(Collections.singletonList(version)));styles.putBundle(version,v1);
        return styles;
    }
    void autofill(List<android.view.inputmethod.InlineSuggestion> list){
        int round=++autofillRound;
        // Pinned suggestions (a password manager's vault icon) are never filtered by Android while typing. Alone they would hold
        // the bar for the whole field, so the chips show only while the service still offers something to fill.
        boolean offers=false;if(list!=null&&Build.VERSION.SDK_INT>=30)for(android.view.inputmethod.InlineSuggestion o:list)offers|=!o.getInfo().isPinned();
        if(!offers){boolean had=!autofill.isEmpty();autofill=Collections.emptyList();autofillSource=Collections.emptyList();autofillRow=null;autofillEntries=null;if(had)paintStrip();return;}
        // A pinned suggestion (the service's own entry point) goes last, as Android advises.
        List<android.view.inputmethod.InlineSuggestion> order=new ArrayList<>(list);
        Collections.sort(order,(a,b)->Boolean.compare(a.getInfo().isPinned(),b.getInfo().isPinned()));autofillSource=order;
        View[] views=new View[order.size()];int[] left={views.length};
        android.util.Size size=new android.util.Size(ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT);
        for(int i=0;i<order.size();i++){int at=i;
            // Each chip shows as soon as it is drawn, in the service's order; one that never arrives holds back no other.
            java.util.function.Consumer<android.widget.inline.InlineContentView> done=view->{
                if(round!=autofillRound)return;views[at]=view;left[0]--;
                List<View> shown=new ArrayList<>();for(View v:views)if(v!=null)shown.add(v);
                if(left[0]==0&&SatzIME.autofillLog())android.util.Log.d("SatzAutofill","chips "+shown.size()+" of "+views.length); // counts only, never content
                if(shown.isEmpty()&&left[0]>0)return;
                autofill=shown;autofillRow=null;autofillEntries=null;paintStrip();
            };
            // A suggestion the service cannot draw at this size is left out; it never takes the keyboard down.
            try{order.get(i).inflate(s,size,s.getMainExecutor(),done);}catch(RuntimeException e){done.accept(null);}
        }
    }
    private void autofillChips(){
        if(autofillRow==null){
            autofillRow=new HorizontalScrollView(s);autofillRow.setHorizontalScrollBarEnabled(false);
            LinearLayout chips=new LinearLayout(s);chips.setGravity(Gravity.CENTER_VERTICAL);
            // The view arrives with the size the service drew it at; its own WRAP_CONTENT would measure to nothing in a scroll row.
            for(View chip:autofill){
                if(chip.getParent()!=null)((ViewGroup)chip.getParent()).removeView(chip);
                ViewGroup.LayoutParams given=chip.getLayoutParams();
                chips.addView(chip,new LinearLayout.LayoutParams(given!=null&&given.width>0?given.width:-2,given!=null&&given.height>0?given.height:-2));
            }
            autofillEntries=new LinearLayout(s);autofillEntries.setGravity(Gravity.CENTER_VERTICAL);chips.addView(autofillEntries,new LinearLayout.LayoutParams(-2,-1));
            autofillRow.addView(chips,new FrameLayout.LayoutParams(-2,-1));
        }
        autofillEntries();
        if(autofillRow.getParent()!=null)((ViewGroup)autofillRow.getParent()).removeView(autofillRow);
        strip.addView(autofillRow,new LinearLayout.LayoutParams(0,-1,3));
    }
    // Remembered entries (EntryMemory) after the service's chips, drawn like them, so a chip that fills the whole form no longer
    // hides an address the writer typed before (#77). One the own chip already shows is left out (SatzIME.entriesBesideChips).
    private void autofillEntries(){
        if(autofillEntries==null)return;autofillEntries.removeAllViews();
        String p=candidatePrefix,h=candidateHistory;SatzIME.RevisitedWord target=candidateTarget;
        for(String word:s.entriesBesideChips(candidates)){
            TextView v=label(s,word,14,look.panelText);v.setSingleLine(true);v.setEllipsize(android.text.TextUtils.TruncateAt.END);
            v.setMaxWidth(keysWidth(s)*3/4);v.setPadding(dp(s,12),0,dp(s,12),0);KeyNames.name(v,"Suggest "+word,s.getString(R.string.kb_a11y_suggest,word));
            surface(v,look.panelControl,12);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(s,32));lp.setMargins(dp(s,3),0,dp(s,3),0);autofillEntries.addView(v,lp);
            v.setOnClickListener(clicked->{s.feedback(clicked);if(p.equals(s.composing)&&h.equals(s.history)&&target==s.revisited)s.choose(word);});
        }
    }
    private void tool(LinearLayout r,String name,Runnable action){
        Icon v=KeyNames.name(new Icon(s,name,look.stripMuted),name);fit(r,v,1,NONE,10,action);
        // Undo shows dimmed while there is nothing to take back; it stays in its place so the strip does not shift.
        // With only Redo left it stays active and opens the Undo row, where Redo waits (review of #361).
        if(name.equals("Undo")&&!s.canUndo()&&!s.canRedo()){v.setAlpha(.38f);v.setEnabled(false);}
        // After an update whose news were not read yet, a small yellow dot on Settings (WhatsNew; maintainer's choice of 2026-12-08).
        if(name.equals("Settings")&&s.newsUnread){v.badge=Style.NEWS_DOT;v.badgeRing=look.stripFill;KeyNames.name(v,name,s.getString(R.string.kb_a11y_settings_news));}
        // Holding the clipboard tool inserts what was copied last, at the cursor (maintainer's wish of 2026-12-04).
        if(name.equals("Clipboard"))hold(v,x->{x.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);s.quickPaste();return true;});
        // Holding Private pauses learning for an hour (#323, maintainer's choice of 2026-12-10); a tap stays private until turned off.
        if(name.equals("Private")&&s.privateMode){
            v.tint=privateGold();
            v.fill=()->{long end=s.pauseUntil();return end==0?1:(end-System.currentTimeMillis())/(double)LearnPause.HOUR;};
            KeyNames.name(v,name,s.getString(s.pauseUntil()>0?R.string.kb_a11y_private_paused:R.string.kb_a11y_private_on));
        }
        if(name.equals("Private"))hold(v,x->{x.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);s.pausePrivacy();return true;});
    }
    /** Gold of the Private lock and its hint, darker on light designs where the bright gold does not read. */
    private int privateGold(){return look.dark()?Style.PRIVATE_GOLD:Style.PRIVATE_GOLD_ON_LIGHT;}
    /** The strip again after an action on marked text, so Undo shows at once. */
    void textActionDone(){paintStrip();}
    /** Actions for marked text in place of the tools (#320): Abc, ABC, abc, quotes, brackets, then Undo. */
    private void textActions(LinearLayout strip){
        String[][] actions={{"Abc","TITLE"},{"ABC","UPPER"},{"abc","LOWER"},{s.germanQuotes()?"„ “":"“ ”","QUOTES"},{"( )","PARENS"}};
        int[] names={R.string.kb_a11y_text_title,R.string.kb_a11y_text_upper,R.string.kb_a11y_text_lower,R.string.kb_a11y_text_quotes,R.string.kb_a11y_text_parens};
        for(int i=0;i<actions.length;i++){
            TextActions.Kind kind=TextActions.Kind.valueOf(actions[i][1]);
            TextView v=label(s,actions[i][0],15,look.stripText);v.setSingleLine(true);KeyNames.name(v,"Text "+actions[i][1].toLowerCase(Locale.ROOT),s.getString(names[i]));
            fit(strip,v,1,NONE,10,()->s.textAction(kind));
        }
        // Undo keeps its place at the end, dimmed until an action was made: the actions do not shift, and it stays after a tap
        // while there is more to take back (three actions, three taps; maintainer, 2026-12-11).
        Icon undo=KeyNames.name(new Icon(s,"Undo",look.stripPrimary),"Undo text action",s.getString(R.string.kb_a11y_text_undo));fit(strip,undo,1,NONE,10,s::undoTextAction);
        if(!s.textUndoOffered()){undo.setAlpha(.38f);undo.setEnabled(false);}
    }
    /** The strip again, for a clip copied while the keyboard shows. */
    void suggestionsAgain(){if(panel.isEmpty()&&!tools)paintStrip();}
    /** Words show in the strip (its last paint), for the strip design's back. */
    private boolean wordsShown;
    /** An empty ordinary field, where the tools are the strip's own view and Tools opens the strip editor. */
    private boolean editable(){return candidates.isEmpty()&&s.stripOffer()==null&&editBase();}
    /** What the strip editor needs besides an empty field: an ordinary field, no marked text, no Undo row, no autofill, no deleted text to bring back. */
    private boolean editBase(){return !s.secret()&&!s.textActionsOffered()&&!undoing&&!autofillShown()&&s.deletedOffer()==null;}
    /** Tools in the strip, as stored (Layout kept in its place where English only hides it). */
    private List<String> storedTools(){List<String> l=new ArrayList<>(Arrays.asList(tools(s.prefs).split(",")));l.removeIf(n->!Arrays.asList(ALL_TOOLS).contains(n));return l;}
    private void storeTools(List<String> shown){
        List<String> out=new ArrayList<>(shown);List<String> before=storedTools();
        // Hidden Layout goes back behind the nearest tool that stood before it and is still in the strip (review of #365).
        if(s.englishOnly()&&before.contains("Layout")&&!out.contains("Layout")){
            int at=0;for(int k=before.indexOf("Layout")-1;k>=0;k--){int i=out.indexOf(before.get(k));if(i>=0){at=i+1;break;}}
            out.add(at,"Layout");
        }
        s.prefs.edit().putString("tools",String.join(",",out)).apply();
    }
    /** The cell being dragged in the strip editor, where it started and where the finger landed. */
    private View dragged;private int dragFrom,dragAt;private float dragX;
    /**
     * The strip editor (the maintainer's choice of 2026-12-11, idea 1): Tools in the accent closes it; then every tool, those in the strip
     * first in their order with a dot under them, then those that are not, dimmed; one sign to the page "Strip design"; "Done"
     * in the place of the voice key. A tap puts a tool in or takes it out, holding and dragging sorts those in the strip.
     * Each change is stored at once in "tools", as the toolbar page stores it.
     */
    private void editStrip(LinearLayout strip){
        List<String> on=storedTools();if(s.englishOnly())on.remove("Layout");
        List<String> off=new ArrayList<>();for(String n:ALL_TOOLS)if(!storedTools().contains(n)&&!(n.equals("Layout")&&s.englishOnly()))off.add(n);
        for(int i=0;i<on.size();i++)editCell(strip,on,on.get(i),true,i);
        for(String n:off)editCell(strip,on,n,false,-1);
        Icon design=KeyNames.name(new Icon(s,"Design",look.stripPrimary),"Edit design",str(R.string.kb_edit_design));
        fit(strip,design,1,NONE,10,()->{editing=false;paintStrip();s.settings("Design");});
        TextView done=KeyNames.name(label(s,str(R.string.kb_edit_done),14,StripStyle.pillInk(look)),"Edit done",str(R.string.kb_edit_done));done.setSingleLine(true);
        fit(strip,done,1.5f,NONE,10,()->{editing=false;paintStrip();});done.setBackground(StripStyle.light(s,look,true,DONE_INSET_V));fitText(done,14,VOICE_LIGHT_INSET_H+DONE_PAD);
    }
    private void editCell(LinearLayout strip,List<String> on,String name,boolean in,int index){
        FrameLayout cell=new FrameLayout(s);Icon sign=new Icon(s,name,in?look.stripText:look.stripMuted);
        sign.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);cell.addView(sign,new FrameLayout.LayoutParams(-1,-1));
        if(in){
            View dot=new View(s);android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setShape(android.graphics.drawable.GradientDrawable.OVAL);d.setColor(look.stripPrimary);dot.setBackground(d);
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(s,STRIP_EDIT_DOT),dp(s,STRIP_EDIT_DOT),Gravity.CENTER_HORIZONTAL|Gravity.BOTTOM);lp.bottomMargin=dp(s,STRIP_EDIT_DOT_BOTTOM);cell.addView(dot,lp);
        }else sign.setAlpha(STRIP_EDIT_OFF_ALPHA);
        String spoken=KeyNames.spoken(s,name);
        KeyNames.name(cell,"Edit "+name,s.getString(in?R.string.kb_a11y_edit_in:R.string.kb_a11y_edit_out,spoken));
        fit(strip,cell,1,NONE,10,()->{List<String> l=new ArrayList<>(on);if(in)l.remove(name);else l.add(name);storeTools(l);paintStrip();});
        if(!in)return;
        // Moving by TalkBack: one place to the left or right.
        cell.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){
                super.onInitializeAccessibilityNodeInfo(host,info);info.getExtras().putString(KeyNames.EXTRA,KeyNames.id(host));
                if(index>0)info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.strip_move_left,str(R.string.kb_a11y_move_tool_left)));
                if(index<on.size()-1)info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(R.id.strip_move_right,str(R.string.kb_a11y_move_tool_right)));
            }
            @Override public boolean performAccessibilityAction(View host,int action,Bundle args){
                int to=action==R.id.strip_move_left?index-1:action==R.id.strip_move_right?index+1:-1;
                if(to<0||to>=on.size())return super.performAccessibilityAction(host,action,args);
                List<String> l=new ArrayList<>(on);l.add(to,l.remove(index));storeTools(l);paintStrip();return true;
            }
        });
        // Holding lifts the tool; it follows the finger and its neighbours make room.
        hold(cell,x->{x.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);dragged=x;dragFrom=dragAt=index;dragX=Float.NaN;x.animate().scaleX(1.12f).scaleY(1.12f).setDuration(80).start();x.setZ(dp(s,2));return true;});
        cell.setOnTouchListener(new Release((v,e)->{
            if(dragged!=v)return false;
            int a=e.getActionMasked();if(Float.isNaN(dragX))dragX=e.getRawX();
            float pitch=v.getWidth()+dp(s,4),dx=e.getRawX()-dragX; // cells of weight 1 with their 2 dp margins
            if(a==MotionEvent.ACTION_MOVE){
                int target=Math.max(0,Math.min(on.size()-1,dragFrom+Math.round(dx/pitch)));
                while(dragAt!=target){
                    int step=target>dragAt?1:-1;LinearLayout row=(LinearLayout)v.getParent();int at=row.indexOfChild(v);View next=row.getChildAt(at+step);
                    row.removeView(next);row.addView(next,at);next.setTranslationX(step*pitch);
                    if(android.animation.ValueAnimator.areAnimatorsEnabled())next.animate().translationX(0).setDuration(120).start();else next.setTranslationX(0);
                    dragAt+=step;
                }
                v.setTranslationX(dx-(dragAt-dragFrom)*pitch);
            }else if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){
                dragged=null;v.setTranslationX(0);v.setScaleX(1);v.setScaleY(1);v.setZ(0);
                if(dragAt!=dragFrom){List<String> l=new ArrayList<>(on);l.add(dragAt,l.remove(dragFrom));storeTools(l);}
                v.post(this::paintStrip);
            }
            return false;
        }));
    }
    /** Whether the microphone key is offered: the speech model is in place, or a saved recording waits. Read on each full render. */
    private boolean voiceReady;
    void paintStrip(){
        if(strip==null||s.dictation.showing())return;
        paintContents();
        // Without the speech model there is no dictation, so no key for it (maintainer's wish of 2026-12-03); a recording
        // saved before the model was removed keeps the key, so it can still be reached.
        // The key's look follows the strip design (StripStyle, "classic" as always); "Done" takes its place in the strip editor.
        StripStyle style=StripStyle.of(s.prefs);
        if(editing||!s.dictationAllowed()||!voiceReady)microphone=null;
        else if(style.voice.equals("classic"))microphone=icon(strip,"Microphone",.95f,CONTROL,look.voiceInk(),s.dictation::start);
        else{Icon sign=KeyNames.name(StripStyle.voiceSign(s,style.voice,look),"Microphone");fit(strip,sign,.95f,NONE,10,s.dictation::start);microphone=sign;}
        if(microphone!=null){
            android.graphics.drawable.Drawable surface=StripStyle.voiceSurface(s,style.voice,look,true);if(surface!=null)microphone.setBackground(surface);
            // A tap starts dictation; the key gives a little under the finger, as before. Holding or sliding does nothing more.
            View key=microphone;
            key.setOnTouchListener((v,e)->{
                int action=e.getActionMasked();pressed(v,e);
                if(action==MotionEvent.ACTION_DOWN&&android.animation.ValueAnimator.areAnimatorsEnabled())key.animate().scaleX(.91f).scaleY(.91f).setDuration(85).start();
                else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)key.animate().scaleX(1).scaleY(1).setDuration(120).start();
                return false;
            });
        }
        dress(style);
        splitStrip();
    }
    /**
     * The strip's background for what it shows (StripStyle): words take the words' back, everything else (tools, the Undo
     * row, offers, panels) the tools' back. The band is drawn as always; on black the menu sign steps back to muted.
     */
    private void dress(StripStyle style){
        stripBack=style.back(wordsShown,look);stripBand=stripBack.equals(StripStyle.BAND)?look.stripFill:0;
        if(!stripBack.equals(StripStyle.BAND))strip.setBackground(style.surface(s,stripBack,look,strip));
        if(!editing&&stripBack.equals(StripStyle.BLACK))for(int k=0;k<strip.getChildCount();k++){View v=strip.getChildAt(k);if(v instanceof Icon&&KeyNames.id(v).equals("Tools")){((Icon)v).tint=StripStyle.knobTint(stripBack,look);v.invalidate();}}
    }
    /**
     * Split keys split the strip too: what it holds goes into two halves above the keys,
     * divided where its weight is halved, and the room between stays free like the gap below. Dictation keeps the whole strip.
     */
    private void splitStrip(){
        int left0=root.getPaddingLeft()+(s.dictation.showing()?0:dp(s,StripStyle.capsulePad(stripBack)));
        if(!splitting||s.dictation.showing()){if(strip.getPaddingLeft()!=left0||strip.getPaddingRight()!=root.getPaddingRight())strip.setPadding(left0,0,root.getPaddingRight(),0);return;}
        List<View> items=new ArrayList<>();float total=0;
        for(int k=0;k<strip.getChildCount();k++){View v=strip.getChildAt(k);items.add(v);total+=((LinearLayout.LayoutParams)v.getLayoutParams()).weight;}
        int at=0;float sum=0,best=Float.MAX_VALUE;
        for(int k=0;k<items.size();k++){sum+=((LinearLayout.LayoutParams)items.get(k).getLayoutParams()).weight;float d=Math.abs(sum-total/2);if(d<best){best=d;at=k+1;}}
        strip.removeAllViews();strip.setBackground(null);strip.setPadding(dp(s,2),0,dp(s,2),0);
        LinearLayout left=row(s),right=row(s);left.setBackground(StripStyle.half(s,stripBack,look));right.setBackground(StripStyle.half(s,stripBack,look));
        if(stripBack.equals(StripStyle.CAPSULE)){int pad=dp(s,STRIP_CAPSULE_INSET);left.setPadding(pad,0,pad,0);right.setPadding(pad,0,pad,0);}
        for(int k=0;k<items.size();k++)(k<at?left:right).addView(items.get(k));
        // The left half of the keys reaches half a key further in (a s d f g, staggered), so the strip's left half does as well:
        // 5.5 keys left, 5 right, and the strip ends straight where the free room begins (free).
        strip.addView(left,new LinearLayout.LayoutParams(0,-1,11));strip.addView(gap(dp(s,SPLIT_KEYS/20f)));strip.addView(right,new LinearLayout.LayoutParams(0,-1,10));
    }
    private void paintContents(){
        if(strip==null)return;stripLater=false;if(tipFor!=null&&tipFor.getParent()==strip)tipHide();strip.removeAllViews();strip.setBackgroundColor(look.stripFill);offerShown=false;wordsShown=false;
        if(form()){formStrip();return;}
        if(panel.equals(CALC)){calcStrip();return;}
        if(!panel.isEmpty()){
            icon(strip,"Back",.75f,NONE,look.stripPrimary,()->{reset();s.predict();});
            TextView title=label(s,searching?(query.isEmpty()?str(R.string.kb_search_emoji):query):panelTitle(),16,look.stripText);strip.addView(title,new LinearLayout.LayoutParams(0,-1,3));
            if(panel.equals("Emoji")){Icon search=KeyNames.name(new Icon(s,"Search",look.stripMuted),searching?"Browse emoji":"Search emoji");fit(strip,search,1,NONE,10,()->{searching=!searching;query="";family="";render();});}
            else if(panel.equals("Snippets"))tool(strip,"Settings",s::settings);
            return;
        }
        // While the copy offer stands in place of the tools, Tools passes it over and shows the tools it hid (#202). In an ordinary
        // field without words to suggest (empty, nothing learned yet) the tools are the strip's own view: "tools" stays off there,
        // or the switch would lead past them to Layout and Settings (seen on a fresh install, 2026-12-08). E-mail and address
        // fields keep their switches as before.
        icon(strip,"Tools",.68f,NONE,look.stripPrimary,()->{if(undoing){undoing=false;tools=false;paintStrip();return;}if(offerShown){offerShown=false;tools=s.secret()||!candidates.isEmpty();s.passClipOffer();paintStrip();return;}
            // In an empty ordinary field the tools already show: Tools opens the strip editor there, and closes it again.
            // With sentence starters the empty field shows words: Tools leads to the tools first, and from there to the editor (E of #365).
            if(editing||!tools&&editable()||tools&&editBase()&&s.fieldEmpty()){editing=!editing;tools=false;paintStrip();return;}
            tools=!tools;paintStrip();});
        if(editing&&!editBase())editing=false;
        if(editing){editStrip(strip);return;}
        // After Undo the strip keeps Undo and Redo in fixed places until the next edit: words that come back at the cursor
        // do not push them away, and nothing shifts when Redo becomes possible (the maintainer's feedback of 2026-12-11).
        if(undoing&&(s.editMark()!=undoMark||s.secret()||!s.canUndo()&&!s.canRedo()))undoing=false;
        if(undoing){undoRow(strip);return;}
        if(autofillShown()){autofillChips();return;}
        // Satz-Check (plan A1): after a sentence end the checked sentence in place of the words, until the next key (choice B, 2026-12-16).
        SatzIME.SentenceOffer checked=tools?null:s.sentenceOffer();
        if(checked!=null){checkStrip(checked);return;}
        // Marked text just deleted: the offer to bring it back, in place of the words until the next edit (Undo, choice of 2026-12-10).
        String gone=tools?null:s.deletedOffer();
        if(gone!=null){
            LinearLayout cell=row(s);cell.setGravity(Gravity.CENTER_VERTICAL);cell.setPadding(dp(s,10),0,dp(s,10),0);
            Icon sign=new Icon(s,"Undo",look.stripPrimary);sign.setContentDescription(null);sign.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);cell.addView(sign,new LinearLayout.LayoutParams(dp(s,20),dp(s,20)));
            TextView text=label(s,str(R.string.kb_bring_back_deleted),15,look.stripText);text.setSingleLine(true);text.setEllipsize(android.text.TextUtils.TruncateAt.END);text.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);text.setPadding(dp(s,8),0,0,0);
            text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);cell.addView(text,new LinearLayout.LayoutParams(0,-1,1));
            Icon away=KeyNames.name(new Icon(s,"Dismiss",look.stripMuted),"Dismiss deleted text",s.getString(R.string.kb_a11y_dismiss_deleted));away.setOnClickListener(v->s.dismissDeletedOffer());
            cell.addView(away,new LinearLayout.LayoutParams(dp(s,34),-1));
            KeyNames.name(cell,"Bring back deleted text",str(R.string.kb_bring_back_deleted));
            fit(strip,cell,6,NONE,10,()->undo(false));return;
        }
        // Copied a moment ago: the copied text in place of the words, until the next edit (SatzIME.clipOffer).
        // Marked text keeps its actions: whoever marks wants to do something with it; the copied text waits (#358).
        String offer=tools||s.textActionsOffered()?null:s.clipOffer();offerShown=offer!=null;
        // In an ordinary field the offer is a tinted pill at the start and the words or tools stay beside it (the maintainer's
        // choice E of 2026-12-16): a tap pastes, a long press puts it away. Password, e-mail and address fields keep the row.
        boolean pill=offer!=null&&!s.secret()&&!s.secretClipField();
        if(pill){clipPill(offer);offerShown=false;}
        if(offer!=null&&!pill){
            LinearLayout cell=row(s);cell.setGravity(Gravity.CENTER_VERTICAL);cell.setPadding(dp(s,10),0,dp(s,10),0);
            Icon sign=new Icon(s,"Clipboard",look.stripPrimary);sign.setContentDescription(null);sign.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);cell.addView(sign,new LinearLayout.LayoutParams(dp(s,20),dp(s,20)));
            // A copied password shows as eight dots and is named without its text, also to TalkBack (SecretClip).
            boolean secret=s.secretClipField();
            // Only the start is shown and read out: a copied code block can be long.
            String shown=offer.length()>240?offer.substring(0,Character.isHighSurrogate(offer.charAt(239))?239:240):offer;
            TextView text=label(s,secret?SecretClip.MASK:shown.trim().replaceAll("\\s+"," "),15,look.stripText);text.setSingleLine(true);text.setEllipsize(android.text.TextUtils.TruncateAt.END);text.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);text.setPadding(dp(s,8),0,0,0);
            text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);cell.addView(text,new LinearLayout.LayoutParams(0,-1,1));
            // A very small cross puts the offer away; the strip keeps its size and look (maintainer's wish of 2026-12-08).
            Icon away=KeyNames.name(new Icon(s,"Dismiss",look.stripMuted),"Dismiss copied text",s.getString(R.string.kb_a11y_dismiss_copied));away.setOnClickListener(v->{offerShown=false;s.dismissClipOffer();});
            cell.addView(away,new LinearLayout.LayoutParams(dp(s,34),-1));
            if(secret)KeyNames.name(cell,"Paste copied password",s.getString(R.string.kb_a11y_paste_password));
            else KeyNames.name(cell,"Paste copied text",s.getString(R.string.kb_a11y_paste_copied,shown.trim()));
            // A field without suggestions (an address, an e-mail) keeps its switches beside the offer: Tools does not lead to
            // Private there (maintainer's decision of 2026-12-04). The field's hint gives way while the offer shows.
            // Also with "Suggest words" on (the default in e-mail and address fields): Tools there does not lead to Private either.
            if(s.secret()){
                fit(strip,cell,3.6f,NONE,10,()->s.useClipOffer(offer));
                if(s.optionalFieldSuggestions&&!s.privateMode)addressToggle();
                if(s.privacyOffered())tool(strip,"Private",s::privacy);return;
            }
            fit(strip,cell,6,NONE,10,()->s.useClipOffer(offer));return;
        }
        boolean noStrip=candidates.isEmpty()&&s.stripOffer()==null||s.secret()&&!s.addressSuggestions;
        // Marked text (#320, maintainer's choice A of 2026-12-10): without words for it the actions show at once and Tools leads to
        // the tools; a single marked word keeps its words and Tools leads to the actions.
        if(s.textActionsOffered()&&(candidates.isEmpty()&&s.stripOffer()==null?!tools:tools)){textActions(strip);return;}
        // A field without words: Tools stays in its place and leads to Layout and Settings, as in 0.9.4 (maintainer, 2026-12-11:
        // the sign that went away felt odd; the strip editor follows separately). With marked text Tools leads to the tools.
        if(noStrip&&tools&&(s.secret()||!s.textActionsOffered())){
            if(!s.englishOnly())tool(strip,"Layout",s::switchLayout);
            if(s.optionalFieldSuggestions&&!s.privateMode)addressToggle();
            tool(strip,"Settings",s::settings);return;
        }
        boolean showTools=tools||noStrip;
        if(showTools){
            if(!s.secret()){
                for(String name:tools(s.prefs).split(",")){
                    // Redo is no longer added beside Undo here (the tools shifted); it waits in the Undo row (maintainer, 2026-12-11).
                    if(name.isEmpty()||name.equals("Layout")&&s.englishOnly())continue;tool(strip,name,()->open(name));
                }
            }else{
                TextView hint=label(s,(s.privateMode&&s.pauseUntil()>0?s.getString(R.string.kb_hint_learn_pause,android.text.format.DateFormat.getTimeFormat(s).format(new java.util.Date(s.pauseUntil()))):str(s.privateMode?R.string.kb_hint_private_input:s.addressField?R.string.kb_hint_address:s.learnsEntries()?R.string.kb_hint_email:s.optionalFieldSuggestions?R.string.kb_hint_learning_off:R.string.kb_hint_private_field)),13,s.privateMode?privateGold():look.stripMuted);strip.addView(hint,new LinearLayout.LayoutParams(0,-1,3));
                if(s.optionalFieldSuggestions&&!s.privateMode)addressToggle();else if(!s.englishOnly())tool(strip,"Layout",s::switchLayout);
            }
            tool(strip,"Settings",s::settings);if(s.privacyOffered())tool(strip,"Private",s::privacy);return;
        }
        String p=candidatePrefix,h=candidateHistory;SatzIME.RevisitedWord target=candidateTarget;wordsShown=true;StripStyle style=StripStyle.of(s.prefs);
        // The three words share what the tools take when they show, so the Tools sign and the voice key keep the size they have
        // there instead of growing with the words; a long word gets smaller rather than cut off with "…".
        int toolCount=0;for(String name:tools(s.prefs).split(","))if(!name.isEmpty())toolCount++;
        float share=Math.max(2,(toolCount+1+(s.privacyOffered()?1:0))/3f);
        // A date or a result (StripOffer) takes one of the three places; the words keep the others, in their order.
        // Beside the copy pill two places stay, for the two best words or a word and the date or result.
        int places=pill?2:3;StripOffer extra=s.stripOffer();int extraAt=extra==null?-1:places-1,next=0;
        for(int i=0;i<places;i++){
            if(i==extraAt){offerCell(extra,share);continue;}
            String word=next<candidates.size()?candidates.get(next):"";boolean lead=next++==0;
            TextView v=label(s,word,word.length()>12?13:16,style.word(lead,look));v.setSingleLine(true);v.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if(lead&&style.bright)v.setTypeface(android.graphics.Typeface.create(v.getTypeface(),600,false));
            if(word.isEmpty())KeyNames.name(v,"Empty suggestion");else KeyNames.name(v,"Suggest "+word,s.getString(R.string.kb_a11y_suggest,word));
            // The cursor moved since the words came (a check of a new selection still waiting): the press is dropped, nothing is written (#561).
            fit(strip,v,share,NONE,6,()->{if(!word.isEmpty()&&p.equals(s.composing)&&h.equals(s.history)&&target==s.revisited&&s.selectionSettled())s.choose(word);});
            if(!word.isEmpty())fitText(v,word.length()>12?13:16,4);
            // An empty place gives no press, pulse or hover tip: it looked tappable and did nothing (maintainer, 15.12.2026).
            else{v.setOnTouchListener(null);v.setOnClickListener(null);v.setOnHoverListener(null);v.setClickable(false);v.setFocusable(false);}
        }
    }
    /** The copy offer as a tinted pill in the accent: the clipboard sign and the start of the copied text, at most a little
     *  third of the strip. Tap pastes (SatzIME.useClipOffer), a long press passes the offer over. */
    static final float CLIP_PILL_WEIGHT=2.6f; // beside words; beside the tools a little more (one tool and a bit)
    private void clipPill(String offer){
        LinearLayout cell=row(s);cell.setGravity(Gravity.CENTER_VERTICAL);cell.setPadding(dp(s,10),0,dp(s,12),0);
        Icon sign=new Icon(s,"Clipboard",look.stripPrimary);sign.setContentDescription(null);sign.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        cell.addView(sign,new LinearLayout.LayoutParams(dp(s,17),dp(s,17)));
        // Only the start is shown and read out: a copied code block can be long.
        String shown=(offer.length()>240?offer.substring(0,Character.isHighSurrogate(offer.charAt(239))?239:240):offer).trim().replaceAll("\\s+"," ");
        // A web address reads by its host: the scheme says nothing and takes the little room the pill has.
        String face=shown.matches("(?i)https?://\\S+")?shown.replaceFirst("(?i)^https?://(www\\.)?",""):shown;
        TextView text=label(s,face,14,look.stripPrimary);text.setSingleLine(true);text.setEllipsize(android.text.TextUtils.TruncateAt.END);text.setPadding(dp(s,6),0,0,0);
        text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        cell.addView(text,new LinearLayout.LayoutParams(-2,-2));
        KeyNames.name(cell,"Paste copied text",s.getString(R.string.kb_a11y_paste_copied,shown));
        surface(cell,android.graphics.Color.argb(0x2a,android.graphics.Color.red(look.stripPrimary),android.graphics.Color.green(look.stripPrimary),android.graphics.Color.blue(look.stripPrimary)),16);
        // A weighted place like the tools and words beside it, so it never takes their room (also not in a split strip, #544):
        // the pill keeps to it and a long text ends with "…".
        FrameLayout place=new FrameLayout(s);place.addView(cell,new FrameLayout.LayoutParams(-2,dp(s,32),Gravity.CENTER_VERTICAL|Gravity.START));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,candidates.isEmpty()&&s.stripOffer()==null?CLIP_PILL_WEIGHT+.8f:CLIP_PILL_WEIGHT);lp.setMargins(dp(s,4),0,dp(s,4),0);strip.addView(place,lp);
        cell.setOnTouchListener(new Release(this::pillTouch));
        // A press during which the cursor or selection moved pastes nothing: the words waited, the place did not (QA of #565).
        cell.setOnClickListener(v->{boolean pressed=pillPressed;pillPressed=false;if(pressed&&(pillAt!=s.selectionNow()||!s.selectionSettled()))return;s.useClipOffer(offer);});
        // The hold acts once and also when Android's long press comes late: released after the long-press time it puts the
        // offer away and pastes nothing (Release, as for Enter).
        holdOnce(cell,v->{s.dismissClipOffer();return true;});
        cell.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){
                super.onInitializeAccessibilityNodeInfo(host,info);info.getExtras().putString(KeyNames.EXTRA,KeyNames.id(host)); // the test id stays (#542)
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK,s.getString(R.string.kb_a11y_dismiss_copied)));
            }
        });
    }
    /**
     * The checked sentence (SatzIME.checkSentence): the spell-check sign, the sentence as it would read with the changed words in
     * the accent and bold, and a sign to put it away. A tap writes it (SatzIME.useSentenceOffer), nothing else does (maintainer's
     * choice B of 2026-12-16). Every change must be in sight before a tap can write it (QA of #591): the strip shows the part from
     * the word before the first change to the word after the last one ("…" where cut), the text gets smaller to fit, and where
     * even the smallest size cannot show all of it the offer is put away instead of writing changes nobody saw.
     */
    private void checkStrip(SatzIME.SentenceOffer o){
        LinearLayout cell=row(s);cell.setGravity(Gravity.CENTER_VERTICAL);cell.setPadding(dp(s,10),0,dp(s,6),0);
        Icon sign=new Icon(s,"Spellcheck",look.stripPrimary);sign.setContentDescription(null);sign.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);cell.addView(sign,new LinearLayout.LayoutParams(dp(s,20),dp(s,20)));
        int first=-1,last=-1;for(int i=0;i<o.words.length;i++)if(!o.words[i][0].equals(o.words[i][1])){if(first<0)first=i;last=i;}
        int from=first,to=last;
        for(int i=first-1;i>=0;i--)if(o.words[i][1].codePoints().anyMatch(Character::isLetter)){from=i;break;}
        for(int i=last+1;i<o.words.length;i++)if(o.words[i][1].codePoints().anyMatch(Character::isLetter)){to=i;break;}
        boolean cutEnd=false;for(int i=to+1;i<o.words.length;i++)if(o.words[i][1].codePoints().anyMatch(Character::isLetter))cutEnd=true;
        if(!cutEnd)to=o.words.length-1;   // up to the end the sentence's own marks stay
        android.text.SpannableStringBuilder t=new android.text.SpannableStringBuilder();
        if(from>0)t.append("…");
        for(int i=from;i<=to;i++){
            String[] w=o.words[i];int at=t.length();t.append(w[1]);
            if(!w[0].equals(w[1])){t.setSpan(new android.text.style.ForegroundColorSpan(look.stripPrimary),at,t.length(),0);t.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),at,t.length(),0);}
        }
        if(cutEnd)t.append(" …");
        // Where the part with its words around does not fit, only the changed words, in their order, between "…".
        android.text.SpannableStringBuilder c=new android.text.SpannableStringBuilder();int previous=-1;
        for(int i=first;i<=last;i++){
            String[] w=o.words[i];if(w[0].equals(w[1]))continue;
            boolean between=false;for(int k=(previous<0?0:previous+1);k<i;k++)if(o.words[k][1].codePoints().anyMatch(Character::isLetter))between=true;
            c.append(between?(c.length()==0?"… ":" … "):c.length()==0?"":" ");int at=c.length();c.append(w[1]);previous=i;
            c.setSpan(new android.text.style.ForegroundColorSpan(look.stripPrimary),at,c.length(),0);c.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),at,c.length(),0);
        }
        if(cutEnd||to>last&&o.words.length>last+1&&java.util.Arrays.stream(o.words,last+1,o.words.length).anyMatch(w->w[1].codePoints().anyMatch(Character::isLetter)))c.append(" …");
        else for(int i=last+1;i<o.words.length;i++)c.append(o.words[i][1]);   // the sentence's own marks
        TextView text=label(s,"",15,look.stripText);text.setText(t);text.setSingleLine(true);text.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);text.setPadding(dp(s,8),0,0,0);
        text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);cell.addView(text,new LinearLayout.LayoutParams(0,-1,1));
        Icon away=KeyNames.name(new Icon(s,"Dismiss",look.stripMuted),"Dismiss checked sentence",str(R.string.kb_a11y_dismiss_sentence_check));away.setOnClickListener(v->{if(s.sentenceOffer()==o)s.dismissSentenceOffer();});
        cell.addView(away,new LinearLayout.LayoutParams(dp(s,44),-1));   // 44 dp wide: a miss should not write the sentence (QA of #591)
        StringBuilder spoken=new StringBuilder();for(String[] w:o.words)spoken.append(w[1]);
        KeyNames.name(cell,"Use checked sentence",s.getString(R.string.kb_a11y_sentence_check,spoken.toString().trim()));
        // A tap writes only once the layout has shown every change and while no moved cursor waits to be read (QA of #591, #597).
        final boolean[] seen={false};
        fit(strip,cell,6,NONE,10,()->{if(seen[0]&&s.selectionSettled()&&s.sentenceOffer()==o)s.useSentenceOffer(o);});
        float most=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,15,s.getResources().getDisplayMetrics());
        float least=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,CHECK_LEAST_SP,s.getResources().getDisplayMetrics());
        text.addOnLayoutChangeListener((view,l,tp,r,b,ol,ot,or,ob)->{
            float room=(r-l)-view.getPaddingLeft()-view.getPaddingRight();if(room<=0){seen[0]=false;return;}
            android.text.TextPaint paint=new android.text.TextPaint(text.getPaint());paint.setTextSize(most);
            CharSequence shown=t;float width=android.text.Layout.getDesiredWidth(t,paint);
            if(width*least/most>room){shown=c;width=android.text.Layout.getDesiredWidth(c,paint);}
            if(width*least/most>room){seen[0]=false;view.post(()->{if(s.sentenceOffer()==o)s.dismissSentenceOffer();});return;}
            final CharSequence pick=shown;if(text.getText()!=pick)view.post(()->text.setText(pick));
            float target=width<=room?most:most*room/width*.97f;
            if(Math.abs(text.getTextSize()-target)>.5f)text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,target);
            seen[0]=true;
        });
    }
    /** The smallest size the checked sentence may take before it is put away rather than shown in part. */
    static final float CHECK_LEAST_SP=11;
    /** The offer as a chip in the third place, the two best words keep theirs (maintainer's choice of 2026-12-10, draft B). */
    private void offerCell(StripOffer o,float share){
        LinearLayout cell=row(s);cell.setGravity(Gravity.CENTER);
        Icon sign=new Icon(s,o.kind==StripOffer.Kind.DATE?"Calendar":"Calculator",look.panelMuted);sign.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        TextView text=label(s,o.label,15,look.panelText);text.setSingleLine(true);text.setPadding(dp(s,6),0,0,0);
        text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        cell.addView(sign,new LinearLayout.LayoutParams(dp(s,18),dp(s,18)));cell.addView(text,new LinearLayout.LayoutParams(-2,-1));
        KeyNames.name(cell,"Suggest "+o.label,s.getString(R.string.kb_a11y_suggest,o.label));
        String p=candidatePrefix,h=candidateHistory;Runnable run=()->{if(p.equals(s.composing)&&h.equals(s.history))s.useStripOffer(o);};
        // The chip: a pill in the strip's place, drawn like the remembered entries beside autofill chips.
        FrameLayout place=new FrameLayout(s);cell.setPadding(dp(s,10),0,dp(s,12),0);surface(cell,look.panelControl,16);
        place.addView(cell,new FrameLayout.LayoutParams(-2,dp(s,32),Gravity.CENTER));
        strip.addView(place,new LinearLayout.LayoutParams(0,-1,share));
        cell.setOnTouchListener(new Release(null));cell.setOnClickListener(clicked->run.run());
        // The whole date or result is shown: past its place the text gets smaller instead of being cut off ("Sa., 12.1" at
        // larger font, the maintainer's phone test of 2026-12-11). Measured as fitText does, against the room the pill leaves for the text.
        float most=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,15,s.getResources().getDisplayMetrics());
        float least=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,9,s.getResources().getDisplayMetrics());
        place.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)->{
            float room=(r-l)-dp(s,18+10+12+6+4);if(room<=0)return;
            android.graphics.Paint paint=new android.graphics.Paint(text.getPaint());paint.setTextSize(most);
            float width=paint.measureText(o.label),target=width<=room?most:Math.max(least,most*room/width*.96f);
            if(Math.abs(text.getTextSize()-target)>.5f)text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,target);
        });
    }
    private String str(int id){return s.getString(id);}
    /** A word on a key shrinks to stay on one line (large system font, longer German words); at normal size it stays as it is. */
    static void fitText(TextView v,float size,int sideDp){
        // Measured by hand against the key's drawn shape (inset and round ends, narrower than the view): autosize on a single
        // line either never shrinks (horizontal scrolling) or drops letters that wrap into a hidden second line.
        float most=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,size,v.getResources().getDisplayMetrics());
        float least=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,8,v.getResources().getDisplayMetrics());
        v.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)->{
            float room=(r-l)-2*dp(v.getContext(),sideDp);if(room<=0)return;
            android.graphics.Paint paint=new android.graphics.Paint(v.getPaint());paint.setTextSize(most);
            float width=paint.measureText(v.getText().toString()),target=width<=room?most:Math.max(least,most*room/width*.96f);
            // Set at once, not posted: the strip is rebuilt on every key, and a posted size drew one frame with "…" first.
            // The layout pass picks up the new size; the target depends only on width and text, so it settles after one step.
            if(Math.abs(v.getTextSize()-target)>.5f)v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,target);
        });
    }
    /** English names of the emoji groups: the ids of their tabs (KeyNames). Title and spoken name follow the system language. */
    private static final String[] ENGLISH_GROUPS={"Smileys","People","Nature","Food","Travel","Activities","Objects","Symbols","Flags"};
    /** Title of the open panel in the system language; the panel's name stays the English identifier. */
    private String panelTitle(){
        switch(panel){case "Clipboard":return str(R.string.kb_panel_clipboard);case "Snippets":case FORM:return str(R.string.kb_panel_snippets);case CALC:return str(R.string.kb_calc_title);case "Emoji":return str(R.string.kb_panel_emoji);default:return panel;}
    }
    /** Title of an emoji group in the system language (the group name stays the identifier). */
    private String groupTitle(String group){
        if(group.equals("Recent"))return str(R.string.kb_emoji_recent);if(group.equals("Frequent"))return str(R.string.kb_emoji_frequent);
        String[] titles=s.getResources().getStringArray(R.array.kb_emoji_groups);
        for(int i=0;i<EmojiCatalog.GROUPS.length&&i<titles.length;i++)if(EmojiCatalog.GROUPS[i].equals(group))return titles[i];
        return group;
    }
    private void addressToggle(){
        String title=str(s.addressSuggestions?R.string.kb_hide_suggestions:R.string.kb_suggest_words);
        TextView toggle=KeyNames.name(label(s,title,12,look.panelText),s.addressSuggestions?"Hide suggestions":"Suggest words");
        fit(strip,toggle,2.4f,CONTROL,12,s::toggleAddressSuggestions);
    }
    void open(String name){
        if(name.equals("Undo")||name.equals("Redo")){undo(name.equals("Redo"));return;}
        tools=false;
        if(name.equals("Layout")){s.switchLayout();return;}
        if(name.equals("Cursor")){panel=name;render();return;} // through render: it ends split keys first (review on #343)
        if(s.secret())return;
        if(name.equals("Calculator")){openCalc();return;} // the tool, off by default (maintainer, 2026-12-11)
        if(name.equals("Emoji")){category=s.prefs.getBoolean("learn",true)&&s.vault().list("emoji").length()>0?"Recent":EmojiCatalog.GROUPS[0];tabOffset=0;s.loadEmojis();}panel=name;searching=false;query="";family="";if(name.equals("Clipboard"))s.vault().expire();render();
    }
    /** Takes a step back (or forward again) and shows the Undo row, so the next tap finds both in the same place. */
    private void undo(boolean redo){undoing=true;undoMark=s.editMark();if(redo?s.canRedo():s.canUndo())s.undoEdit(redo);undoMark=s.editMark();paintStrip();}
    /** Undo and Redo as two wide cells with their names; one that has nothing to do is dimmed but keeps its place. */
    private void undoRow(LinearLayout strip){
        for(boolean redo:new boolean[]{false,true}){
            LinearLayout cell=row(s);cell.setGravity(Gravity.CENTER);
            Icon sign=new Icon(s,redo?"Redo":"Undo",look.stripPrimary);sign.setContentDescription(null);sign.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            TextView text=label(s,str(redo?R.string.kb_redo:R.string.kb_undo),15,look.stripText);text.setSingleLine(true);text.setPadding(dp(s,8),0,0,0);text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cell.addView(sign,new LinearLayout.LayoutParams(dp(s,20),dp(s,20)));cell.addView(text,new LinearLayout.LayoutParams(-2,-1));
            KeyNames.name(cell,redo?"Redo":"Undo",str(redo?R.string.kb_redo:R.string.kb_undo));
            fit(strip,cell,3,NONE,10,()->undo(redo));
            if(!(redo?s.canRedo():s.canUndo())){cell.setAlpha(.38f);cell.setEnabled(false);}
        }
    }
    private void cursorPanel(){
        root.removeAllViews();addStrip();paintStrip();
        LinearLayout r=keyRow(height()*2);String[] labels={"←","↑","↓","→"};int[] keys={21,19,20,22};
        for(int i=0;i<keys.length;i++){final int k=keys[i];key(r,labels[i],"Move "+new String[]{"left","up","down","right"}[i],1,PANEL,()->s.cursor(k));}
        // Undo and Redo beside the arrows (maintainer's choice of 2026-12-10); the panel keeps its height of four rows.
        r=keyRow(height());
        View undo=key(r,str(R.string.kb_undo),"Undo",1,PANEL,()->{s.undoEdit(false);render();}),redo=key(r,str(R.string.kb_redo),"Redo",1,PANEL,()->{s.undoEdit(true);render();});
        if(!s.canUndo()){undo.setAlpha(.38f);undo.setEnabled(false);}if(!s.canRedo()){redo.setAlpha(.38f);redo.setEnabled(false);}
        r=keyRow(height());key(r,str(R.string.kb_return_to_keys),"Return to keys",1,CONTROL,()->{reset();s.predict();});
    }
    private void listPanel(){
        ScrollView scroll=new ScrollView(s);root.addView(scroll,-1,dp(s,height()*4));LinearLayout items=col(s);scroll.addView(items);
        boolean clips=panel.equals("Clipboard");JSONArray a=s.vault().list(clips?"clips":"shortcuts");
        if(clips&&!s.prefs.getBoolean("clips",true)){
            LinearLayout r=row(s);items.addView(r,-1,dp(s,52));key(r,str(R.string.kb_enable_clips),"Enable clipboard history",1,CONTROL,()->{s.enableClips();render();});return;
        }
        if(a.length()==0){TextView empty=label(s,str(clips?R.string.kb_clips_empty:R.string.kb_snippets_empty),15,clips?look.panelMuted:look.panelText);items.addView(empty,-1,dp(s,clips?75:56));
            TextView hint=label(s,str(clips?R.string.kb_clips_empty_hint:R.string.kb_snippets_empty_hint),12,look.panelMuted);hint.setPadding(dp(s,24),0,dp(s,24),clips?0:dp(s,14));items.addView(hint,-1,-2);}
        // A new snippet right here (maintainer's choice of 2026-12-11): typed in the keyboard, or with the copied text in it.
        if(!clips){
            LinearLayout r=row(s);r.setGravity(Gravity.CENTER);items.addView(r,-1,dp(s,48));
            TextView add=label(s,"＋  "+str(R.string.kb_snippet_add),15,look.text(KeyboardTheme.Part.ACTION));KeyNames.name(add,"New snippet",str(R.string.kb_snippet_add));
            fit(r,add,1,ACTION,20,()->newSnippet(null));
            String copied=s.snippetClip();
            if(copied!=null){TextView clip=label(s,str(R.string.kb_snippet_from_clip),15,look.panelText);KeyNames.name(clip,"New snippet from clipboard",str(R.string.kb_snippet_from_clip));fit(r,clip,1,CONTROL,20,()->newSnippet(copied));}
            else r.addView(new View(s),new LinearLayout.LayoutParams(0,1,1));
            r.setPadding(dp(s,10),0,dp(s,10),0);
        }
        List<Integer> order=new ArrayList<>();for(int i=a.length()-1;i>=0;i--)order.add(i);
        if(clips)order.sort((x,y)->Integer.compare(clipRank(a.optJSONObject(y)),clipRank(a.optJSONObject(x))));
        for(int i:order){
            JSONObject o=a.optJSONObject(i);String text=o.optString("text");LinearLayout r=row(s);
            if(!clips){items.addView(r,-1,dp(s,46));TextView v=label(s,text,14,look.panelText);v.setSingleLine(true);v.setEllipsize(android.text.TextUtils.TruncateAt.END);KeyNames.name(v,"Insert "+text,s.getString(R.string.kb_a11y_insert,text));fit(r,v,4,PANEL,8,()->s.insert(text));continue;}
            // A clip shows up to two lines, read from the start, with line breaks and runs of spaces folded into one space,
            // and under it how long ago it was copied: a code block or a long answer is recognisable before it is inserted.
            items.addView(r,-1,-2);r.setMinimumHeight(dp(s,62));LinearLayout cell=col(s);cell.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);cell.setPadding(dp(s,12),dp(s,8),dp(s,10),dp(s,8));
            TextView preview=label(s,text.trim().replaceAll("\\s+"," "),14,look.panelText);preview.setGravity(Gravity.START);preview.setMaxLines(2);preview.setEllipsize(android.text.TextUtils.TruncateAt.END);preview.setLineSpacing(0,1.1f);
            long copied=o.optLong("time"),now=System.currentTimeMillis();
            TextView age=label(s,now-copied<60000L?str(R.string.kb_clip_just_now):android.text.format.DateUtils.getRelativeTimeSpanString(copied,now,android.text.format.DateUtils.MINUTE_IN_MILLIS,android.text.format.DateUtils.FORMAT_ABBREV_RELATIVE).toString(),11,look.panelMuted);age.setGravity(Gravity.START);age.setPadding(0,dp(s,3),0,0);
            preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);age.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cell.addView(preview,-1,-2);cell.addView(age,-1,-2);KeyNames.name(cell,"Insert "+text,s.getString(R.string.kb_a11y_insert,text));fit(r,cell,4,PANEL,8,()->s.insert(text));
            {
                // One way to keep a clip (maintainer's wish of 2026-12-05): the star. The pin did the same and is gone; a clip
                // pinned before counts as a favorite, and taking the star away undoes both.
                boolean favorite=o.optBoolean("favorite")||o.optBoolean("pin");
                key(r,favorite?"★":"☆",favorite?"Remove from favorites":"Add to favorites",1,CONTROL,()->{s.vault().keep(i,!favorite);render();});
                key(r,"×","Remove clip",.85f,CONTROL,()->{s.vault().remove("clips",i);render();});
            }
        }
    }
    private int clipRank(JSONObject o){return o.optBoolean("pin")||o.optBoolean("favorite")?1:0;}
    private void emojiGrid(){
        HorizontalScrollView nav=new HorizontalScrollView(s);nav.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs=row(s);nav.addView(tabs);root.addView(nav,-1,dp(s,38));
        if(!family.isEmpty()){
            tab(tabs,nav,s.getString(R.string.kb_emoji_back,groupTitle(category)),"Back to "+category,category,true);
        }else{
            if(s.prefs.getBoolean("learn",true)){tab(tabs,nav,groupTitle("Recent"),"Recent","Recent",false);tab(tabs,nav,groupTitle("Frequent"),"Frequent","Frequent",false);}
            for(int i=0;i<EmojiCatalog.GROUPS.length;i++)tab(tabs,nav,groupTitle(EmojiCatalog.GROUPS[i]),ENGLISH_GROUPS[i],EmojiCatalog.GROUPS[i],false);
        }
        int offset=tabOffset;nav.post(()->nav.scrollTo(offset,0));
        if(s.emojis==null){root.addView(label(s,str(s.emojiFailed?R.string.kb_emoji_unavailable:R.string.kb_emoji_loading),15,look.panelMuted),-1,dp(s,height()*4));return;}
        List<EmojiCatalog.Item> items;
        if(!family.isEmpty())items=s.emojis.families.get(family);
        else if(category.equals("Recent")||category.equals("Frequent"))items=s.emojis.history(s.vault().list("emoji"),category.equals("Frequent"));
        else items=s.emojis.categories.get(category);
        if(items==null||items.isEmpty()){
            root.addView(label(s,str(category.equals("Frequent")?R.string.kb_emoji_frequent_empty:R.string.kb_emoji_recent_empty),15,look.panelMuted),-1,dp(s,height()*4));return;
        }
        ScrollView scroll=new ScrollView(s);LinearLayout rows=col(s);scroll.addView(rows);
        root.addView(scroll,-1,dp(s,height()*4));
        int available=root.getWidth()-root.getPaddingLeft()-root.getPaddingRight();
        int columns=Math.max(1,available/dp(s,43));
        Runnable append=new Runnable(){
            int index;
            public void run(){
                int end=Math.min(items.size(),index+columns*5);
                while(index<end){
                    LinearLayout line=row(s);rows.addView(line,-1,dp(s,height()));
                    for(int col=0;col<columns;col++){
                        if(index>=end){spacer(line,1);continue;}
                        EmojiCatalog.Item item=items.get(index++);
                        TextView cell=label(s,item.glyph,25,look.panelText);KeyNames.name(cell,item.name,item.name);
                        surface(cell,0,8);line.addView(cell,new LinearLayout.LayoutParams(0,-1,1));
                        cell.setOnClickListener(v->{s.feedback(v);s.chooseEmoji(item);
                            if(family.isEmpty()&&(category.equals("Recent")||category.equals("Frequent")))render();});
                        if(family.isEmpty()&&s.emojis.families.get(item.base).size()>1)cell.setOnLongClickListener(v->{
                            family=item.base;tabOffset=nav.getScrollX();s.feedback(v);render();return true;
                        });
                    }
                }
            }
        };
        append.run();
        scroll.setOnScrollChangeListener((View v,int x,int y,int oldX,int oldY)->{
            if(y>oldY&&rows.getHeight()-y-scroll.getHeight()<dp(s,height()*2))append.run();
        });
    }
    private void tab(LinearLayout tabs,HorizontalScrollView nav,String title,String description,String group,boolean back){
        boolean selected=group.equals(category)&&!back;TextView v=label(s,title,14,selected?look.panelChosen:look.panelMuted);
        v.setPadding(dp(s,11),0,dp(s,11),0);surface(v,selected?look.panelControl:0,12);v.setSelected(selected);KeyNames.name(v,description,title);
        tabs.addView(v,-2,-1);v.setOnClickListener(clicked->{s.feedback(v);category=group;family="";tabOffset=nav.getScrollX();render();});
    }
    private void emojiResults(){
        HorizontalScrollView scroll=new HorizontalScrollView(s);scroll.setHorizontalScrollBarEnabled(false);
        root.addView(scroll,-1,dp(s,height()));LinearLayout r=row(s);scroll.addView(r);
        if(s.emojis==null){r.addView(label(s,str(R.string.kb_emoji_loading),14,look.panelMuted));return;}
        List<EmojiCatalog.Item> results=s.emojis.search(query);
        for(EmojiCatalog.Item item:results){
            View v=key(r,item.glyph,item.name,1,PANEL,()->s.chooseEmoji(item));
            LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)v.getLayoutParams();lp.weight=0;lp.width=dp(s,44);lp.height=dp(s,height()-4);v.setLayoutParams(lp);
        }
        if(results.isEmpty())r.addView(label(s,str(R.string.kb_emoji_none),14,look.panelMuted),dp(s,110),dp(s,height()));
    }
    void search(String text){
        if(form()){
            if(s.shift||s.locked)text=text.toUpperCase(Locale.ROOT); // the key arrives lower case; the field applies Shift (E finding on c8c82c9)
            if(formAtText){if(formText.length()+text.length()<=FORM_TEXT_MAX)formText+=text;}
            else if(!text.trim().isEmpty()&&formKey.length()+text.length()<=48)formKey+=text; // a shortcut is one word
            if(s.shift&&!s.locked){s.shift=false;render();}else paintStrip(); // Shift for one letter, as in the app's fields
            return;
        }
        if(query.length()<48)query+=text.toLowerCase(Locale.ROOT);render();
    }
    void searchBack(){
        if(form()){
            if(formAtText){if(!formText.isEmpty())formText=formText.substring(0,SatzIME.previous(formText));}
            else if(!formKey.isEmpty())formKey=formKey.substring(0,SatzIME.previous(formKey));
            paintStrip();return;
        }
        if(!query.isEmpty())query=query.substring(0,SatzIME.previous(query));render();
    }
    /** Enter: ends the emoji search; in the snippet's form it goes from the shortcut to the text, and from there saves. */
    void stopSearch(){
        if(form()){if(!formAtText){formAtText=true;formShift();render();}else saveSnippet();return;}
        searching=false;render();
    }

    // ---- A new snippet, typed in the keyboard (maintainer's choice of 2026-12-11) ----
    // The strip holds the two fields, the keys type into the one that is active (as in the emoji search, nothing reaches the
    // app's field). Saved as on the app's page "Text shortcuts": a shortcut of letters, a text that is not empty.
    static final String FORM="Snippet form";
    /** A shortcut as the app's page takes it (Settings.edit). */
    static final String SNIPPET_KEY="[\\p{L}][\\p{L}’'\\-]{0,47}";
    private static final int FORM_TEXT_MAX=2000;
    private String formKey="",formText="";private boolean formAtText;
    private boolean form(){return panel.equals(FORM);}
    /** Opens the form; text, when given (the clipboard), is already in the text field and the shortcut is asked first. */
    void newSnippet(String text){
        s.shift=false;s.locked=false;panel=FORM;searching=true;query="";formKey="";formText=text==null?"":text.length()>FORM_TEXT_MAX?text.substring(0,FORM_TEXT_MAX):text;formAtText=false;render();
    }
    private boolean formValid(){return formKey.matches(SNIPPET_KEY)&&!formTaken()&&!formText.trim().isEmpty();}
    /** A shortcut already in use: the form does not replace its text without a word (review of #371); the app's page can. */
    private boolean formTaken(){
        org.json.JSONArray a=s.vault().list("shortcuts");
        for(int i=0;i<a.length();i++)if(a.optJSONObject(i).optString("key").equalsIgnoreCase(formKey))return true;
        return false;
    }
    private void saveSnippet(){
        if(!s.vault().ready)return; // nothing could be stored yet: the form stays as it is
        if(!formValid()){formAtText=formKey.matches(SNIPPET_KEY)&&!formTaken();paintStrip();return;} // the field still missing something becomes the active one
        s.vault().saveItem("shortcuts",formKey,formText.trim());open("Snippets");
    }
    /** The form in the strip: back, shortcut, text, Save. The active field shows its cursor in the accent. */
    private void formStrip(){
        icon(strip,"Back",.75f,NONE,look.stripPrimary,()->open("Snippets"));
        formField(false,formKey,str(R.string.kb_snippet_key),1.3f);
        formField(true,formText,str(R.string.kb_snippet_text),2.6f);
        TextView save=label(s,str(R.string.kb_snippet_save),14,look.text(KeyboardTheme.Part.ACTION));KeyNames.name(save,"Save snippet",str(R.string.kb_snippet_save));
        fit(strip,save,1.3f,ACTION,16,this::saveSnippet);if(!formValid())save.setAlpha(.5f);
    }
    private void formField(boolean text,String value,String name,float w){
        boolean active=formAtText==text;
        boolean taken=!text&&!value.isEmpty()&&formTaken();
        String shown=value.isEmpty()&&!active?name:value.replace('\n',' ')+(active?"|":"")+(taken?" · "+str(R.string.kb_snippet_taken):text?"":"  →");
        TextView v=label(s,shown,15,value.isEmpty()&&!active||taken?look.stripMuted:active?look.stripPrimary:look.stripText);
        v.setSingleLine(true);v.setEllipsize(text?android.text.TextUtils.TruncateAt.START:android.text.TextUtils.TruncateAt.END);
        v.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);v.setPadding(dp(s,6),0,dp(s,4),0);
        KeyNames.name(v,text?"Snippet text":"Snippet shortcut",name+(value.isEmpty()?"":": "+value));
        fit(strip,v,w,NONE,8,()->{formAtText=text;formShift();render();});
    }
    /** An empty text starts with a capital, the shortcut in small letters. */
    private void formShift(){if(!s.locked)s.shift=formAtText&&formText.isEmpty();}
}

