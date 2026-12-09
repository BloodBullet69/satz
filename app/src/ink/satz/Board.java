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
     * What a key or a panel cell is painted as. Typing rows take the cap of their key class from the design
     * (KeyboardTheme); rows outside the typing area (panels, strip) take the panel colours of the design.
     */
    private static final int NONE=0,PANEL=1,CONTROL=2,SPACE=3,ACTION=4;
    final SatzIME s;final LinearLayout root;private LinearLayout strip;
    String panel="";boolean searching;private String query="";
    private final AlternateKeys alternates=new AlternateKeys(this);
    private boolean offerShown,tools,moreSymbols;private List<String> candidates=Collections.emptyList();
    private String category=EmojiCatalog.GROUPS[0],family="";private int tabOffset;private final Handler timer=new Handler(Looper.getMainLooper());
    private long lastShift;
    /** The design the keyboard paints with (Settings, page "Design"); read again on every full render. */
    KeyboardTheme.Look look;private KeyboardTheme.Look painted;
    Board(SatzIME service){s=service;root=new Surface(s);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(s,2),0,dp(s,2),dp(s,3));root.setClipToPadding(false);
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
        Surface(android.content.Context c){super(c);}
        @Override protected void dispatchDraw(android.graphics.Canvas canvas){super.dispatchDraw(canvas);if(fx!=null)fx.draw(canvas);
            long now=SystemClock.uptimeMillis();if(trail.alive(now)){trail.draw(canvas,now);postInvalidateOnAnimation();}}
        @Override public boolean dispatchTouchEvent(MotionEvent e){
            int a=e.getActionMasked();
            fingers=a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL?0:a==MotionEvent.ACTION_POINTER_UP?e.getPointerCount()-1:e.getPointerCount();
            try{return super.dispatchTouchEvent(e);}
            finally{if(fingers==0&&renderLater){renderLater=false;render();}}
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
        if(root.getPaddingBottom()!=bottom)root.setPadding(dp(s,2),0,dp(s,2),bottom);
    }
    void reset(){fingers=0;renderLater=false;panel="";searching=false;query="";family="";tools=false;moreSymbols=false;candidates=Collections.emptyList();render();root.post(alternates::warm);} // the key preview window stands before the first tap
    void end(){swipeEnd();flowWords=0;note=null;fingers=0;renderLater=false;autofill=Collections.emptyList();autofillSource=Collections.emptyList();autofillRow=null;autofillEntries=null;autofillRound++;alternates.close();timer.removeCallbacksAndMessages(null);candidates=Collections.emptyList();query="";panel="";if(strip!=null)strip.removeAllViews();}
    /** Key height: in landscape its own setting (35 dp before it existed, when landscape took at most 35 dp). */
    int height(){return s.getResources().getConfiguration().orientation==2?s.prefs.getInt("heightLand",35):s.prefs.getInt("height",46);}
    /** The person's key assignment, read again on every render so a change in the settings shows on the next keyboard. */
    private KeyCustom custom=KeyCustom.of(null);
    void render(){
        if(fingers>0&&panel.isEmpty()&&!s.dictation.showing()){renderLater=true;return;}
        renderLater=false;custom=KeyCustom.of(s.prefs);alternates.cancel();swipeEnd();swipeKeys=null;timer.removeCallbacksAndMessages(null);paintRoot();
        if(s.dictation.showing()){panel="";searching=false;microphone=null;}
        if(panel.equals("Cursor")){cursorPanel();return;}
        voiceReady=VoiceModel.available(s)||VoiceDraft.file(s).exists();
        root.removeAllViews();addStrip();
        if(s.dictation.showing())s.dictation.draw(strip);else paintStrip();
        if(panel.equals("Clipboard")||panel.equals("Snippets")){listPanel();return;}
        if(panel.equals("Emoji")&&!searching){emojiGrid();return;}
        if(searching){emojiResults();}
        if(s.numeric&&!s.symbols&&!searching){numberPad();return;}
        if(s.prefs.getBoolean("numbers",true)&&!s.symbols&&!searching)letters("1234567890",Math.max(28,height()-11),true);
        if(s.symbols&&!searching){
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
        key(bottom,",","Comma",.8f,CONTROL,()->s.separator(","));
        if(!s.secret())icon(bottom,"Emoji",.9f,CONTROL,look.text(KeyboardTheme.Part.PUNCT),()->open("Emoji"));
        View space=key(bottom,searching?str(R.string.kb_space):spaceLabel(),"Space",4.2f,SPACE,()->s.separator(" "));
        if(!searching)cursorGesture(space);
        key(bottom,".","Period",.8f,CONTROL,()->s.separator("."));
        String action=actionLabel();
        if(action.isEmpty())icon(bottom,"Enter",1.4f,ACTION,look.text(KeyboardTheme.Part.ACTION),s::enter);
        else fitText((TextView)key(bottom,actionText(action),action,1.4f,ACTION,s::enter),14*look.scale(),8);
        placeNow();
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
    private LinearLayout keyRow(int h){LinearLayout r=row(s);root.addView(r,-1,dp(s,h));return r;}
    private void spacer(LinearLayout r,float w){r.addView(new View(s),new LinearLayout.LayoutParams(0,1,w));}
    /** Paints the design's background behind strip and keys, and the system's navigation signs to match it. */
    private void paintRoot(){
        look=KeyboardTheme.current(s,s.prefs);if(look==painted)return;
        boolean first=painted==null;painted=look;root.setBackground(look.backdrop());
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
    private boolean typing(LinearLayout r){return r.getParent()==root&&r!=strip&&(panel.isEmpty()||searching);}
    /** Key class (FORMAT.md, "Tastenklassen") of a key in a typing row, by its id. */
    private static KeyboardTheme.Part part(View v,int role){
        if(v instanceof AlternateKeys.KeyFace)return KeyboardTheme.Part.LETTER;
        if(role==ACTION)return KeyboardTheme.Part.ACTION;
        switch(KeyNames.id(v)){
        case "Space":return KeyboardTheme.Part.SPACE;case "Symbols":return KeyboardTheme.Part.SWITCH;
        case "Shift":case "Delete":case "More symbols":return KeyboardTheme.Part.MODIFIER;
        case "Comma":case "Period":case "Emoji":case "Minus":case "Decimal":return KeyboardTheme.Part.PUNCT;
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
        r.addView(v,lp);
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
                case MotionEvent.ACTION_DOWN:pressed(v,e);inside=true;since=e.getEventTime();if(held==v)held=null;return false;
                case MotionEvent.ACTION_MOVE:
                    float slop=ViewConfiguration.get(s).getScaledTouchSlop();
                    if(e.getX()<-slop||e.getY()<-slop||e.getX()>=v.getWidth()+slop||e.getY()>=v.getHeight()+slop)inside=false;
                    return false;
                case MotionEvent.ACTION_UP:
                    // Timed from this key's own landing: with two fingers the event's down time is when the first finger landed.
                    boolean longPress=held==v||v.isLongClickable()&&e.getEventTime()-since>=ViewConfiguration.getLongPressTimeout();
                    if(!inside||longPress||!v.isEnabled()){inside=false;return false;} // Android's own handling: no click
                    inside=false;
                    // Ends the view's own press (state, pending long press) without the click it would post.
                    MotionEvent end=MotionEvent.obtain(e);end.setAction(MotionEvent.ACTION_CANCEL);v.onTouchEvent(end);end.recycle();
                    v.performClick();return true;
                default:inside=false;return false;
            }
        }
    }
    /** The key whose long press acted in the current touch: its release clicks nothing. */
    private View held;
    private void hold(View v,View.OnLongClickListener action){v.setOnLongClickListener(x->{boolean done=action.onLongClick(x);if(done)held=x;return done;});}
    /** Haptic pulse on touch down; a key with its own touch handling calls this from its ACTION_DOWN. */
    boolean pressed(View v,MotionEvent e){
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
        if(!was&&s.prefs.getBoolean("swipeTrail",true)){
            // The way up to here belongs to the swipe too.
            trail.start(look.accentColor,dp(s,8),reducedMotion(s));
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
                s.tapPoint=row.getWidth()>0&&key.getHeight()>0?new float[]{(key.getLeft()+x)/row.getWidth(),y/key.getHeight()}:null;
                s.tapRowWidth=row.getWidth();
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
    void typing(){tools=false;}
    void alternate(String c){
        if(Character.isLetter(c.codePointAt(0))||c.equals("'")||searching)s.letter(c,letterTouch);else s.separator(c);
    }
    private void deleteKey(LinearLayout r){
        View del=icon(r,"Delete",LetterGeometry.CONTROL_WEIGHT,CONTROL,look.text(KeyboardTheme.Part.MODIFIER),s::delete);
        Runnable repeat=new Runnable(){public void run(){if(del.isPressed()&&s.active){s.delete();timer.postDelayed(this,68);}}};
        hold(del,v->{repeat.run();return true;});
        del.setOnTouchListener(new Release((v,e)->{if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)timer.removeCallbacks(repeat);return false;}));
    }
    private void numberPad(){
        for(String row:custom.numberRows())letters(row,height(),false);
        LinearLayout r=keyRow(height());key(r,"−","Minus",1,CONTROL,()->s.separator("-"));key(r,"0","0",1,PANEL,()->s.separator("0"));key(r,".","Decimal",1,PANEL,()->s.separator("."));deleteKey(r);
        r=keyRow(height());key(r,"#+=","Symbols",1,CONTROL,()->{s.symbols=true;render();});key(r,str(R.string.kb_space),"Space",2,SPACE,()->s.separator(" "));icon(r,"Enter",1,ACTION,look.text(KeyboardTheme.Part.ACTION),s::enter);
    }
    private String candidatePrefix="",candidateHistory="";
    private SatzIME.RevisitedWord candidateTarget;
    void suggestions(List<String> list){candidateTarget=s.revisited;candidates=new ArrayList<>(list);candidatePrefix=s.composing;candidateHistory=s.history;
        // The chips stay put while words are predicted behind them; only the remembered entries beside them follow the typing (#77).
        if(autofillRow!=null&&autofillRow.getParent()==strip&&autofillShown()){autofillEntries();return;}
        paintStrip();}
    // Autofill chips (Android 11+, SatzIME.inlineAutofill): views rendered by the autofill service, which also handles their tap.
    private List<View> autofill=Collections.emptyList();private int autofillRound;private HorizontalScrollView autofillRow;private LinearLayout autofillEntries;
    // Held while the chips are drawn and shown: Android keeps its drawing callback only weakly, through the suggestion.
    private List<android.view.inputmethod.InlineSuggestion> autofillSource=Collections.emptyList();
    private boolean autofillShown(){return !autofill.isEmpty()&&!tools&&panel.isEmpty()&&s.autofillAllowed();}
    static android.view.inputmethod.InlineSuggestionsRequest autofillRequest(android.content.Context s){
        int width=s.getResources().getDisplayMetrics().widthPixels;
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
            v.setMaxWidth(s.getResources().getDisplayMetrics().widthPixels*3/4);v.setPadding(dp(s,12),0,dp(s,12),0);KeyNames.name(v,"Suggest "+word,s.getString(R.string.kb_a11y_suggest,word));
            surface(v,look.panelControl,12);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(s,32));lp.setMargins(dp(s,3),0,dp(s,3),0);autofillEntries.addView(v,lp);
            v.setOnClickListener(clicked->{s.feedback(clicked);if(p.equals(s.composing)&&h.equals(s.history)&&target==s.revisited)s.choose(word);});
        }
    }
    private void tool(LinearLayout r,String name,Runnable action){
        Icon v=KeyNames.name(new Icon(s,name,look.stripMuted),name);fit(r,v,1,NONE,10,action);
        // After an update whose news were not read yet, a small yellow dot on Settings (WhatsNew; maintainer's choice of 2026-12-08).
        if(name.equals("Settings")&&s.newsUnread){v.badge=Style.NEWS_DOT;v.badgeRing=look.stripFill;KeyNames.name(v,name,s.getString(R.string.kb_a11y_settings_news));}
        // Holding the clipboard tool inserts what was copied last, at the cursor (maintainer's wish of 2026-12-04).
        if(name.equals("Clipboard"))hold(v,x->{x.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);s.quickPaste();return true;});
    }
    /** The strip again, for a clip copied while the keyboard shows. */
    void suggestionsAgain(){if(panel.isEmpty()&&!tools)paintStrip();}
    /** Whether the microphone key is offered: the speech model is in place, or a saved recording waits. Read on each full render. */
    private boolean voiceReady;
    private void paintStrip(){
        if(strip==null||s.dictation.showing())return;
        paintContents();
        // Without the speech model there is no dictation, so no key for it (maintainer's wish of 2026-12-03); a recording
        // saved before the model was removed keeps the key, so it can still be reached.
        microphone=!s.dictationAllowed()||!voiceReady?null:icon(strip,"Microphone",.95f,CONTROL,look.voiceInk(),s.dictation::start);
        if(microphone!=null){
            microphone.setBackground(look.voiceKey(s,true));
            // A tap starts dictation; the key gives a little under the finger, as before. Holding or sliding does nothing more.
            View key=microphone;
            key.setOnTouchListener((v,e)->{
                int action=e.getActionMasked();pressed(v,e);
                if(action==MotionEvent.ACTION_DOWN&&android.animation.ValueAnimator.areAnimatorsEnabled())key.animate().scaleX(.91f).scaleY(.91f).setDuration(85).start();
                else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)key.animate().scaleX(1).scaleY(1).setDuration(120).start();
                return false;
            });
        }
    }
    private void paintContents(){
        if(strip==null)return;strip.removeAllViews();strip.setBackgroundColor(look.stripFill);offerShown=false;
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
        icon(strip,"Tools",.68f,NONE,look.stripPrimary,()->{if(offerShown){offerShown=false;tools=s.secret()||!candidates.isEmpty();s.passClipOffer();paintStrip();return;}tools=!tools;paintStrip();});
        if(autofillShown()){autofillChips();return;}
        // Copied a moment ago: the copied text in place of the words, until the next edit (SatzIME.clipOffer).
        String offer=tools?null:s.clipOffer();offerShown=offer!=null;
        if(offer!=null){
            LinearLayout cell=row(s);cell.setGravity(Gravity.CENTER_VERTICAL);cell.setPadding(dp(s,10),0,dp(s,10),0);
            Icon sign=new Icon(s,"Clipboard",look.stripPrimary);sign.setContentDescription(null);sign.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);cell.addView(sign,new LinearLayout.LayoutParams(dp(s,20),dp(s,20)));
            // A copied password shows as eight dots and is named without its text, also to TalkBack (SecretClip).
            boolean secret=s.secretClipField();
            // Only the start is shown and read out: a copied code block can be long.
            String shown=offer.length()>240?offer.substring(0,Character.isHighSurrogate(offer.charAt(239))?239:240):offer;
            TextView text=label(s,secret?SecretClip.MASK:shown.trim().replaceAll("\\s+"," "),15,look.stripText);text.setSingleLine(true);text.setEllipsize(android.text.TextUtils.TruncateAt.END);text.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);text.setPadding(dp(s,8),0,0,0);
            text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);cell.addView(text,new LinearLayout.LayoutParams(0,-1,1));
            // A very small cross puts the offer away; the strip keeps its size and look (maintainer's wish of 2026-12-08).
            Icon away=KeyNames.name(new Icon(s,"Dismiss",look.stripMuted),"Dismiss copied text",s.getString(R.string.kb_a11y_dismiss_copied));away.setOnClickListener(v->{offerShown=false;s.passClipOffer();});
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
        boolean noStrip=candidates.isEmpty()||s.secret()&&!s.addressSuggestions;
        if(noStrip&&tools){
            if(!s.englishOnly())tool(strip,"Layout",s::switchLayout);
            if(s.optionalFieldSuggestions&&!s.privateMode)addressToggle();
            tool(strip,"Settings",s::settings);return;
        }
        boolean showTools=tools||noStrip;
        if(showTools){
            if(!s.secret()){
                for(String name:s.prefs.getString("tools","Clipboard,Emoji,Snippets,Layout,Cursor").split(",")){
                    if(name.isEmpty()||name.equals("Layout")&&s.englishOnly())continue;tool(strip,name,()->open(name));
                }
            }else{
                TextView hint=label(s,str(s.privateMode?R.string.kb_hint_private_input:s.addressField?R.string.kb_hint_address:s.learnsEntries()?R.string.kb_hint_email:s.optionalFieldSuggestions?R.string.kb_hint_learning_off:R.string.kb_hint_private_field),13,look.stripMuted);strip.addView(hint,new LinearLayout.LayoutParams(0,-1,3));
                if(s.optionalFieldSuggestions&&!s.privateMode)addressToggle();else if(!s.englishOnly())tool(strip,"Layout",s::switchLayout);
            }
            tool(strip,"Settings",s::settings);if(s.privacyOffered())tool(strip,"Private",s::privacy);return;
        }
        String p=candidatePrefix,h=candidateHistory;SatzIME.RevisitedWord target=candidateTarget;
        // The three words share what the tools take when they show, so the Tools sign and the voice key keep the size they have
        // there instead of growing with the words; a long word gets smaller rather than cut off with "…".
        int toolCount=0;for(String name:s.prefs.getString("tools","Clipboard,Emoji,Snippets,Layout,Cursor").split(","))if(!name.isEmpty())toolCount++;
        float share=Math.max(2,(toolCount+1+(s.privacyOffered()?1:0))/3f);
        for(int i=0;i<3;i++){
            String word=i<candidates.size()?candidates.get(i):"";
            TextView v=label(s,word,word.length()>12?13:16,i==0?look.stripPrimary:look.stripText);v.setSingleLine(true);v.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if(word.isEmpty())KeyNames.name(v,"Empty suggestion");else KeyNames.name(v,"Suggest "+word,s.getString(R.string.kb_a11y_suggest,word));
            fit(strip,v,share,NONE,6,()->{if(!word.isEmpty()&&p.equals(s.composing)&&h.equals(s.history)&&target==s.revisited)s.choose(word);});
            if(!word.isEmpty())fitText(v,word.length()>12?13:16,4);
        }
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
        switch(panel){case "Clipboard":return str(R.string.kb_panel_clipboard);case "Snippets":return str(R.string.kb_panel_snippets);case "Emoji":return str(R.string.kb_panel_emoji);default:return panel;}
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
        tools=false;
        if(name.equals("Layout")){s.switchLayout();return;}
        if(name.equals("Cursor")){panel=name;cursorPanel();return;}
        if(s.secret())return;
        if(name.equals("Emoji")){category=s.prefs.getBoolean("learn",true)&&s.vault().list("emoji").length()>0?"Recent":EmojiCatalog.GROUPS[0];tabOffset=0;s.loadEmojis();}panel=name;searching=false;query="";family="";if(name.equals("Clipboard"))s.vault().expire();render();
    }
    private void cursorPanel(){
        root.removeAllViews();addStrip();paintStrip();
        LinearLayout r=keyRow(height()*2);String[] labels={"←","↑","↓","→"};int[] keys={21,19,20,22};
        for(int i=0;i<keys.length;i++){final int k=keys[i];key(r,labels[i],"Move "+new String[]{"left","up","down","right"}[i],1,PANEL,()->s.cursor(k));}
        r=keyRow(height()*2);key(r,str(R.string.kb_return_to_keys),"Return to keys",1,CONTROL,()->{reset();s.predict();});
    }
    private void listPanel(){
        ScrollView scroll=new ScrollView(s);root.addView(scroll,-1,dp(s,height()*4));LinearLayout items=col(s);scroll.addView(items);
        boolean clips=panel.equals("Clipboard");JSONArray a=s.vault().list(clips?"clips":"shortcuts");
        if(clips&&!s.prefs.getBoolean("clips",true)){
            LinearLayout r=row(s);items.addView(r,-1,dp(s,52));key(r,str(R.string.kb_enable_clips),"Enable clipboard history",1,CONTROL,()->{s.enableClips();render();});return;
        }
        if(a.length()==0){TextView empty=label(s,str(clips?R.string.kb_clips_empty:R.string.kb_snippets_empty),15,look.panelMuted);items.addView(empty,-1,dp(s,75));
            if(clips){TextView hint=label(s,str(R.string.kb_clips_empty_hint),12,look.panelMuted);hint.setPadding(dp(s,24),0,dp(s,24),0);items.addView(hint,-1,-2);}}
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
    void search(String text){if(query.length()<48)query+=text.toLowerCase(Locale.ROOT);render();}
    void searchBack(){if(!query.isEmpty())query=query.substring(0,SatzIME.previous(query));render();}
    void stopSearch(){searching=false;render();}
}

