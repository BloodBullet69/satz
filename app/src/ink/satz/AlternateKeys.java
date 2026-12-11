package ink.satz;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import static ink.satz.Style.*;

/** Anchored picker. The original key owns the gesture until release or cancellation. */
final class AlternateKeys {
    private final Board board;
    private PopupWindow popup;
    private LinearLayout cells;
    private View anchor;
    private String[] choices;
    private int selected,cellWidth,left;
    private boolean opened;
    private float startX,startY;
    /**
     * One touch on one key. Each key keeps its own, so a finger landing on the next key before the last one lifted
     * (fast typing, two thumbs) no longer ends the first touch: before, the first key wrote with the second key's spot
     * and the second key wrote nothing (#171). The picker belongs to the touch of {@link #anchor}.
     */
    /** swipe: a swipe may begin with this touch (Board.swipeDown); swiping: it is one; left: the finger left the key before that. */
    private static final class Touch{boolean down,swipe,swiping,left;float localX,localY;}
    private Touch current;
    private int preferredIndex;
    private final Runnable show=()->{if(current!=null&&current.down&&anchor!=null&&anchor.isAttachedToWindow()){open(false);opened=popup!=null;}};
    /** Key preview above the finger (setting "keyPreview", off by default): one transparent, untouchable window over the keys
     *  that stays where it is while typing; only the letter inside moves from key to key.
     *  A release only hides the letter; the window itself stays until the keyboard closes. It is already there when the keyboard
     *  opens ({@link #warm}), so the first tap in a field and the first tap after a pause show their letter too.
     *  Adding a window takes the system several frames, longer than a quick tap lasts, so a window added on each press and
     *  removed on each release was never seen (the setting looked like it did nothing); a window that went after 2 s without a
     *  key had the same gap for the first tap after each pause (07.12.2026).
     *  A window moved on each press flickered on some phones (seen on a Galaxy S26 Ultra, 06.12.2026): the system places a
     *  moved window in a step of its own, apart from the frame with the new letter, so for one frame the new letter stood
     *  above the previous key, or the previous letter above the new one. Letter and place now change in the same frame. */
    private PopupWindow bubble;
    private FrameLayout bubbleLayer;private TextView bubbleText;private KeyboardTheme.Look bubbleLook;
    /** Where the window stands: board size and position when it was shown, the room it reaches above the board and how far
     *  down into the board it reaches (only to above the lowest keys, never into the navigation area below them). */
    private int bubbleLeft,bubbleTop,bubbleWidth,bubbleHeight,bubbleRoom,bubbleReach;
    /** The key whose letter shows, so the letter can be placed again once the system has laid out the new window. */
    private View bubbleKey;

    AlternateKeys(Board board){this.board=board;}
    static String symbol(String key,boolean german){
        String keys=german?"qwertzuiopasdfghjklyxcvbnm":"qwertyuiopasdfghjklzxcvbnm";
        String symbols=german?"%\\|=[]<>{}@#€_&-+()*\"':;!?":"@#$%&-+()!~*\"':;/?=\\|<>_[]";
        int pos=keys.indexOf(key);return pos<0?"":symbols.substring(pos,pos+1);
    }
    /** The choices without ä, ö, ü and ß: the typing language English only has no umlauts (maintainer, 05.12.2026). */
    static String withoutUmlauts(String options){return options.replaceAll("[äöüßÄÖÜẞ]","");}
    static String options(String c,String hint,boolean uppercase,boolean aUmlaut){return options(c,hint,uppercase,aUmlaut,false);}
    /**
     * chosen: the person picked this key's sign on the page "Advanced keys" (KeyCustom). Then that sign is what holding
     * gives and what the corner shows, on every key, also on a, o, u and s, whose built-in first choice is @, ä, ö, ü or
     * ß; those follow right after it. Without a chosen sign the order is the built-in one.
     */
    static String options(String c,String hint,boolean uppercase,boolean aUmlaut,boolean chosen){
        String accents;
        switch(c){
            case "a":accents="äáàâåæ";break;case "o":accents="öóòôœ";break;
            case "u":accents="üúùû";break;case "s":accents="ßśš";break;
            case "e":accents="éèêë";break;case "i":accents="íìîï";break;
            case "n":accents="ñń";break;case "c":accents="çč";break;
            case "y":accents="ýÿ";break;default:accents="";
        }
        if(uppercase)accents=accents.replace("ß","ẞ").toUpperCase(Locale.ROOT);
        if(chosen&&!hint.isEmpty()){
            if(!c.equals("a"))return hint+accents;
            String rest=hint.equals("@")?accents:aUmlaut?accents.substring(0,1)+"@"+accents.substring(1):"@"+accents;
            return hint+rest;
        }
        if(c.equals("a")){
            String extra=hint.equals("@")?"":hint;
            return aUmlaut?accents.substring(0,1)+"@"+accents.substring(1)+extra:"@"+accents+extra;
        }
        if("ous".contains(c)&&!accents.isEmpty())return accents.substring(0,1)+hint+accents.substring(1);
        return hint+accents;
    }
    /**
     * A letter key as the design paints it: the letter in the middle of its cap, the second sign in the cap's corner
     * (moving inwards on strongly rounded caps) or, with the hint placement "top", centred above the letter, which then
     * sits 4 dp lower (FORMAT.md, "Zweitzeichen"). The cap itself is the view's background (KeyboardTheme.Cap).
     */
    static final class KeyFace extends View {
        private final String letter,alternate;
        private final Paint label=new Paint(Paint.ANTI_ALIAS_FLAG),hint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float centerBaseline,hintAscent,capHeight,below,rim,density;private final boolean top;
        private final KeyboardTheme.Cap cap;private final RectF capRect=new RectF();private final Rect bounds=new Rect();
        KeyFace(android.content.Context s,KeyboardTheme.Look look,String text,String alternate,int labelSize){
            super(s);letter=text;this.alternate=alternate;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            android.util.DisplayMetrics metrics=s.getResources().getDisplayMetrics();density=metrics.density;
            top=look.f.hintTop&&!alternate.isEmpty();cap=new KeyboardTheme.Cap(look,KeyboardTheme.Part.LETTER,density,true);
            Typeface face=look.typeface(s);if(face!=null){label.setTypeface(face);hint.setTypeface(face);}
            label.setTextSize(capped(labelSize*look.scale(),metrics));
            label.setColor(look.text(KeyboardTheme.Part.LETTER));label.setTextAlign(Paint.Align.CENTER);centerBaseline=-(label.ascent()+label.descent())/2;
            hint.setTextSize(capped(look.f.hintTop?9:10,metrics));
            hint.setColor(look.hint);hint.setTextAlign(look.f.hintTop?Paint.Align.CENTER:Paint.Align.RIGHT);hintAscent=hint.ascent();
            Rect h=new Rect();label.getTextBounds("H",0,1,h);capHeight=-h.top;label.getTextBounds("gjpqy",0,5,h);below=h.bottom;
            // A rim lies inside the cap, so a sign in the corner keeps its distance from the rim, not from the cap's edge.
            rim=look.border(KeyboardTheme.Part.LETTER)==0?0:KeyboardTheme.px(density,look.f.borderWidth)+Math.round(1*density);
        }
        /** A size in sp that grows with the system's font size only up to 130 %: beyond that letter and sign no longer
         * fit beside each other on a key. Up to 130 % it is exactly the size in sp. */
        static float capped(float sp,android.util.DisplayMetrics metrics){
            float v=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,sp,metrics),cap=sp*metrics.density*MAX_FONT;return v>cap+.01f?cap:v;
        }
        static final float MAX_FONT=1.3f;
        @Override protected void onDraw(Canvas canvas){
            bounds.set(0,0,getWidth(),getHeight());cap.cap(bounds,capRect);
            // The sign above the letter needs a tall cap. In a flat one (landscape) the letter would leave the cap at the
            // bottom and touch the sign, so there the sign moves to the corner and the letter back to the middle.
            float baseline=getHeight()/2f+centerBaseline,hintBaseline=capRect.top+Math.round(3*density)-hintAscent;
            boolean above=top&&baseline+Math.round(4*density)+below<=capRect.bottom
                    &&hintBaseline+hint.descent()<=baseline+Math.round(4*density)-capHeight+Math.round(1*density);
            canvas.drawText(letter,getWidth()/2f,baseline+(above?Math.round(4*density):0),label);
            if(alternate.isEmpty())return;
            hint.setTextAlign(above?Paint.Align.CENTER:Paint.Align.RIGHT);
            if(above){canvas.drawText(alternate,capRect.centerX(),hintBaseline,hint);return;}
            // Up to a rounding of 8 dp the sign stands 3 dp from the right and 2 dp from the top of the cap, as before designs.
            float e=Math.max(0,cap.corner(capRect)-8*density);
            canvas.drawText(alternate,capRect.right-(Math.round(3*density)+.4f*e+rim),capRect.top+Math.round(2*density)+.2f*e+rim-hintAscent,hint);
        }
        @Override public CharSequence getAccessibilityClassName(){return android.widget.Button.class.getName();}
    }
    /**
     * A small sign in the corner of a key that is not a letter (the emoji key, the period), placed and coloured as KeyFace
     * places a letter's second sign: what holding the key gives. Drawn as the key's foreground; host gives the cell (a
     * TextView of one line scrolls its content, the foreground's own bounds would follow).
     */
    static final class Corner extends android.graphics.drawable.Drawable {
        private final String sign;private final View host;private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final KeyboardTheme.Cap cap;private final float density;private final Rect cell=new Rect();private final RectF at=new RectF();
        Corner(android.content.Context s,KeyboardTheme.Look look,View host,String sign){
            this.sign=sign;this.host=host;android.util.DisplayMetrics metrics=s.getResources().getDisplayMetrics();density=metrics.density;
            cap=new KeyboardTheme.Cap(look,KeyboardTheme.Part.LETTER,density,true);
            Typeface face=look.typeface(s);if(face!=null)paint.setTypeface(face);
            paint.setTextSize(KeyFace.capped(10,metrics));paint.setColor(look.hint);paint.setTextAlign(Paint.Align.RIGHT);
        }
        @Override public void draw(Canvas canvas){
            cell.set(host.getScrollX(),host.getScrollY(),host.getScrollX()+host.getWidth(),host.getScrollY()+host.getHeight());cap.cap(cell,at);
            float e=Math.max(0,cap.corner(at)-8*density);
            if(sign.equals(CALCULATOR)){calculator(canvas,e);return;}
            canvas.drawText(sign,at.right-(Math.round(3*density)+.4f*e),at.top+Math.round(2*density)+.2f*e-paint.ascent(),paint);
        }
        /** The calculator sign (Lucide, as Style.Icon draws it), small in the corner and fainter than a letter's sign. */
        static final String CALCULATOR="calculator";
        static final float CALCULATOR_ALPHA=.35f;
        private void calculator(Canvas c,float e){
            float size=Math.round(11*density),x=at.right-(Math.round(3*density)+.4f*e)-size,y=at.top+Math.round(3*density)+.2f*e;
            int color=paint.getColor();Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            // Fainter than a letter's sign (maintainer, 2026-12-11): the sign is a hint, the emoji stays what the eye finds first.
            p.setColor(Color.argb(Math.round(Color.alpha(color)*CALCULATOR_ALPHA),Color.red(color),Color.green(color),Color.blue(color)));
            c.save();c.translate(x,y);c.scale(size/24,size/24);p.setStrokeWidth(2.2f);
            c.drawRoundRect(4,2,20,22,2,2,p);c.drawLine(8,6,16,6,p);for(int yy:new int[]{11,15,19})for(int xx:new int[]{8,12,16})c.drawPoint(xx,yy,p);
            c.restore();
        }
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);}
        @Override public void setColorFilter(android.graphics.ColorFilter filter){paint.setColorFilter(filter);}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }
    void bind(View key,String options){bind(key,options,null);}
    /**
     * plain: what a tap without the picker does, in place of a letter (the period key, maintainer's choice of 2026-12-11);
     * null for letter keys, whose tap goes to the touch decoder.
     */
    void bind(View key,String options,Runnable plain){
        if(!options.isEmpty())key.setOnLongClickListener(v->{cancel();anchor=v;choices=options.split("(?!^)");open(true);return true;});
        Touch t=new Touch();
        key.setOnTouchListener((v,e)->{
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    // An open picker ends when another finger lands; a key only pressed keeps its touch and writes on release.
                    if(current!=null&&current!=t&&opened)current.down=false;
                    // While a swipe runs, another finger writes nothing.
                    if(board.swiping()){t.down=false;return true;}
                    // A touch handed on from the gap beside the row (Board.swipeBeside) is off the key from the start: it can become a swipe, never a letter or a picker.
                    if(e.getX()<0||e.getX()>=v.getWidth()){t.swiping=false;t.swipe=board.swipeDown(v,e);t.down=t.left=t.swipe;return t.swipe;}
                    cancel();anchor=v;current=t;choices=options.split("(?!^)");t.down=true;startX=e.getRawX();startY=e.getRawY();t.localX=e.getX();t.localY=e.getY();v.setPressed(true);board.pressed(v,e);preview(v);
                    t.swiping=t.left=false;t.swipe=board.swipeDown(v,e);
                    if(!options.isEmpty())v.postDelayed(show,board.s.prefs.getInt("holdMs",ViewConfiguration.getLongPressTimeout()));return true;
                case MotionEvent.ACTION_MOVE:
                    if(!t.down)return true;
                    if(t.swiping){board.swipeMove(v,e);return true;}
                    if(opened&&current==t){if(t.swipe){t.swipe=false;board.swipeCancel(v);}highlight(index(e));}
                    // A swipe: the key lets go and writes no letter; its picker no longer opens.
                    else if(t.swipe&&board.swipeMove(v,e)){t.swiping=true;if(current==t)cancel();else{v.removeCallbacks(show);v.setPressed(false);}}
                    else if(!t.left&&(Math.abs(e.getY()-v.getHeight()/2f)>v.getHeight()||e.getX() < -v.getWidth()/2f||e.getX()>1.5f*v.getWidth())){
                        // Off the key: no letter, as always. Where a swipe may still begin the touch stays to see whether it becomes one.
                        if(!t.swipe)end(t,v);else{t.left=true;if(current==t)cancel();else{v.removeCallbacks(show);v.setPressed(false);}}
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if(!t.down)return true;
                    if(t.swiping){t.swiping=false;t.down=false;board.swipeUp(v,e);return true;}
                    if(t.swipe)board.swipeCancel(v);
                    if(t.left){t.left=false;t.down=false;return true;}
                    boolean wasOpen=opened&&current==t;String chosen=null;
                    if(wasOpen){int i=index(e);if(i>=0)chosen=choices[i];}
                    end(t,v);if(chosen!=null)board.alternate(chosen);else if(!wasOpen){if(plain!=null)plain.run();else board.tapKey(v,t.localX,t.localY);}return true;
                case MotionEvent.ACTION_CANCEL:if(t.swipe)board.swipeCancel(v);t.swiping=t.left=false;end(t,v);return true;
                default:return false;
            }
        });
    }
    /** Ends one key's touch: with the picker and preview when it is the latest touch, otherwise only its pressed look. */
    private void end(Touch t,View v){t.down=false;if(current==t)cancel();else v.setPressed(false);}
    private int index(MotionEvent e){
        if(e.getRawY()>startY+dp(board.s,32)||e.getRawY()<startY-dp(board.s,140))return -1;
        // A stationary hold anywhere on the key chooses its indicated primary alternate.
        if(Math.abs(e.getRawX()-startX)<=ViewConfiguration.get(board.s).getScaledTouchSlop())return preferredIndex;
        int x=(int)e.getRawX()-left;
        return x<0||x>=cellWidth*choices.length?-1:x/cellWidth;
    }
    private boolean previewOn(){return board.s.prefs.getBoolean("keyPreview",false)&&!board.s.previewHidden();}
    /** Shows the pressed key's letter above it. Not in password fields or private mode, where the letter would be readable from aside. */
    private void preview(View key){
        if(!(key instanceof KeyFace)||!previewOn())return;
        if(!place(key))return;
        bubbleKey=key;bubbleText.setText(((KeyFace)key).letter);bubbleText.setAlpha(1);
    }
    /** The keyboard opened (a new field): the empty window goes up now, over the topmost letter key, so it stands before the first tap.
     *  Where the preview is off (a password field after a search field, private mode) a window still standing goes.
     *  Only over a keyboard window that shows and has settled: a window added while the keyboard window itself was still
     *  coming up showed no letter for several hundred milliseconds (emulator, first tap after a new install: 1 of 10 against
     *  10 of 10 for a window added on the press, 08.12.2026). Until then a press adds the window itself, as before. */
    void warm(){
        View root=board.root;stopWaiting();
        if(!previewOn()){dismissPreview();return;}
        if(root.getWindowToken()==null||root.getWindowVisibility()!=View.VISIBLE||!root.isLaidOut()){await(root);return;}
        View top=topKey(root);if(top==null||!place(top))await(root);
    }
    /** Waits for the keyboard window to be drawn as shown and laid out, then gives it WARM_SETTLE_MS before the window goes up.
     *  (A pre-draw listener, not a window-visibility listener: that one exists only from Android 12, minSdk is 28.) */
    private void await(View root){waitingOn=root.getViewTreeObserver();waitingOn.addOnPreDrawListener(drawn);}
    private void stopWaiting(){
        board.root.removeCallbacks(warmNow);
        if(waitingOn!=null&&waitingOn.isAlive())waitingOn.removeOnPreDrawListener(drawn);waitingOn=null;
    }
    private static final long WARM_SETTLE_MS=400;
    private android.view.ViewTreeObserver waitingOn;
    private final Runnable warmNow=this::warm;
    private final android.view.ViewTreeObserver.OnPreDrawListener drawn=this::shown;
    private boolean shown(){
        View root=board.root;
        if(root.getWindowToken()!=null&&root.getWindowVisibility()==View.VISIBLE&&root.isLaidOut()&&root.getWidth()>0){
            if(waitingOn!=null&&waitingOn.isAlive())waitingOn.removeOnPreDrawListener(drawn);waitingOn=null;
            root.removeCallbacks(warmNow);root.postDelayed(warmNow,WARM_SETTLE_MS);
        }
        return true;
    }
    private static View topKey(View v){
        if(v instanceof KeyFace)return v.isShown()&&v.getWidth()>0?v:null;
        if(!(v instanceof android.view.ViewGroup))return null;
        android.view.ViewGroup g=(android.view.ViewGroup)v;View best=null;int bestY=Integer.MAX_VALUE;int[] at=new int[2];
        for(int i=0;i<g.getChildCount();i++){View k=topKey(g.getChildAt(i));if(k==null)continue;k.getLocationInWindow(at);if(at[1]<bestY){bestY=at[1];best=k;}}
        return best;
    }
    /** Puts the window up if needed and the (hidden) letter box over key; false when the board is not on screen yet. */
    private boolean place(View key){
        if(key.getWindowToken()==null||key.getWidth()<=0)return false;
        View root=board.root;if(root.getWindowToken()==null||root.getWidth()<=0)return false;
        if(bubble!=null&&bubbleLook!=board.look){dismissPreview();bubble=null;bubbleLayer=null;bubbleText=null;}
        if(bubble==null){
            bubbleLook=board.look;bubbleText=label(board.s,"",26,board.look.popupText);
            Typeface face=board.look.typeface(board.s);if(face!=null)bubbleText.setTypeface(face);
            bubbleText.setBackground(bg(board.look.popupFill,10,board.s));bubbleText.setElevation(dp(board.s,4));bubbleText.setAlpha(0);
            bubbleLayer=new FrameLayout(board.s);bubbleLayer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);bubbleLayer.addView(bubbleText,new FrameLayout.LayoutParams(1,1));
            // Once the system has placed the window, the letter is set again from where the window really stands.
            bubbleLayer.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(bubbleKey!=null&&bubbleText!=null&&bubbleText.getAlpha()>0)align(bubbleKey);});
            bubble=new PopupWindow(bubbleLayer,1,1,false);bubble.setTouchable(false);bubble.setFocusable(false);
            bubble.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));bubble.setAnimationStyle(0);
        }
        int w=Math.max(key.getWidth(),dp(board.s,40)),h=dp(board.s,52),x=(key.getWidth()-w)/2,y=-key.getHeight()-h+dp(board.s,4);
        int[] at=new int[2],base=new int[2];key.getLocationInWindow(at);root.getLocationInWindow(base);
        int left=at[0]-base[0]+x,top=at[1]-base[1]+key.getHeight()+y; // y counts from the key's bottom edge, like the former drop-down offset
        // The window is only shown again (never moved) when the board itself changed or a letter would not fit in it.
        boolean fits=bubble.isShowing()&&base[0]==bubbleLeft&&base[1]==bubbleTop&&root.getWidth()==bubbleWidth&&root.getHeight()==bubbleHeight&&top+bubbleRoom>=0&&top+h<=bubbleReach;
        if(!fits){
            if(bubble.isShowing())bubble.dismiss();
            bubbleLeft=base[0];bubbleTop=base[1];bubbleWidth=root.getWidth();bubbleHeight=root.getHeight();bubbleRoom=Math.max(0,-top);
            bubbleReach=Math.max(top+h,bubbleHeight-root.getPaddingBottom()-key.getHeight()+dp(board.s,4)); // the root's bottom padding is the navigation area
            bubble.setWidth(bubbleWidth);bubble.setHeight(bubbleRoom+bubbleReach);
        }
        // Letter, size and place in one frame of the window's own content.
        FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)bubbleText.getLayoutParams();
        if(p.width!=w||p.height!=h){p.width=w;p.height=h;bubbleText.setLayoutParams(p);}
        bubbleText.setTranslationX(left);bubbleText.setTranslationY(top+bubbleRoom);
        if(fits){align(key);return true;}
        try{bubble.showAsDropDown(root,0,-bubbleHeight-bubbleRoom,Gravity.LEFT);}catch(RuntimeException closed){bubble=null;bubbleLayer=null;bubbleText=null;bubbleKey=null;return false;}
        return true;
    }
    /** Sets the letter box from where the window really stands on screen. The system may place a window a little off from where
     *  it was asked to go (kept inside the visible area, or placed before the keyboard settled); the letter then still stands
     *  over its key. Nothing changes while the window is not laid out yet. */
    private void align(View key){
        if(bubbleLayer==null||!bubbleLayer.isAttachedToWindow()||bubbleLayer.getHeight()<=0||key.getWindowToken()==null)return;
        int w=Math.max(key.getWidth(),dp(board.s,40)),h=dp(board.s,52);
        int[] k=new int[2],l=new int[2];key.getLocationOnScreen(k);bubbleLayer.getLocationOnScreen(l);
        float tx=k[0]+(key.getWidth()-w)/2f-l[0],ty=k[1]-h+dp(board.s,4)-l[1];
        if(ty<0||ty+h>bubbleLayer.getHeight())return; // would be cut: the estimate from the board stays
        if(bubbleText.getTranslationX()!=tx)bubbleText.setTranslationX(tx);if(bubbleText.getTranslationY()!=ty)bubbleText.setTranslationY(ty);
    }
    /** Hides the letter at once (release, slide-off, accent picker); the empty, untouchable window stays until the keyboard closes. */
    private void hidePreview(){
        if(bubble==null||!bubble.isShowing())return;
        bubbleText.setAlpha(0);bubbleKey=null;
    }
    private void dismissPreview(){bubbleKey=null;if(bubble!=null&&bubble.isShowing())bubble.dismiss();}
    /** The keyboard closes: nothing of the preview stays on screen. */
    void close(){cancel();stopWaiting();dismissPreview();}
    private void open(boolean accessible){
        hidePreview();
        if(anchor==null||anchor.getWindowToken()==null)return;
        board.s.feedback(anchor);int[] pos=new int[2];anchor.getLocationOnScreen(pos);
        int[] root=new int[2];board.root.getLocationOnScreen(root);
        int width=board.root.getWidth(),center=pos[0]+anchor.getWidth()/2;
        cellWidth=Math.min(dp(board.s,39),Math.max(1,width/choices.length));
        int total=cellWidth*choices.length;
        left=Math.max(root[0],Math.min(center-cellWidth/2,root[0]+width-total));
        int preferred=Math.max(0,Math.min(choices.length-1,(center-left)/cellWidth));
        preferredIndex=preferred;
        String first=choices[0];System.arraycopy(choices,1,choices,0,preferred);choices[preferred]=first;
        cells=row(board.s);cells.setBackground(bg(board.look.popupFill,10,board.s));int h=dp(board.s,46);
        for(String choice:choices){
            TextView item=label(board.s,choice,20,board.look.popupText);KeyNames.name(item,choice,choice);cells.addView(item,cellWidth,h);
            if(accessible)item.setOnClickListener(v->{cancel();board.alternate(choice);});
        }
        popup=new PopupWindow(cells,total,h,accessible);popup.setTouchable(accessible);popup.setOutsideTouchable(accessible);
        popup.setBackgroundDrawable(bg(board.look.popupFill,10,board.s));popup.setElevation(dp(board.s,4));
        popup.showAsDropDown(anchor,left-pos[0],-anchor.getHeight()-h,Gravity.LEFT);
        highlight(preferred);
    }
    private void highlight(int next){
        if(cells==null)return;selected=next;
        for(int i=0;i<cells.getChildCount();i++){TextView v=(TextView)cells.getChildAt(i);
            v.setBackground(bg(i==selected?board.look.chosenFill:board.look.popupFill,10,board.s));v.setTextColor(i==selected?board.look.chosenText:board.look.popupText);}
    }
    void cancel(){
        hidePreview();
        if(anchor!=null){anchor.removeCallbacks(show);anchor.setPressed(false);}
        if(popup!=null)popup.dismiss();popup=null;cells=null;anchor=null;current=null;opened=false;
    }
}
