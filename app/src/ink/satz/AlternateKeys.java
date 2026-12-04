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
    private boolean down,opened;
    private float startX,startY,localX,localY;
    private int preferredIndex;
    private final Runnable show=()->{if(down&&anchor!=null&&anchor.isAttachedToWindow()){open(false);opened=popup!=null;}};
    /** Key preview above the finger (setting "keyPreview", off by default): one window, moved from key to key, never touchable.
     *  A release only hides its content; the window itself stays until the keyboard closes or no key was touched for a while.
     *  Adding a window takes the system several frames, longer than a quick tap lasts, so a window added on each press and
     *  removed on each release was never seen (the setting looked like it did nothing). */
    private PopupWindow bubble;
    private TextView bubbleText;
    private static final long BUBBLE_IDLE_MS=2000;
    private final android.os.Handler bubbleTimer=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable retire=this::dismissPreview;

    AlternateKeys(Board board){this.board=board;}
    static String symbol(String key,boolean german){
        String keys=german?"qwertzuiopasdfghjklyxcvbnm":"qwertyuiopasdfghjklzxcvbnm";
        String symbols=german?"%\\|=[]<>{}@#€_&-+()*\"':;!?":"@#$%&-+()!~*\"':;/?=\\|<>_[]";
        int pos=keys.indexOf(key);return pos<0?"":symbols.substring(pos,pos+1);
    }
    static String options(String c,String hint,boolean uppercase,boolean aUmlaut){
        String accents;
        switch(c){
            case "a":accents="äáàâåæ";break;case "o":accents="öóòôœ";break;
            case "u":accents="üúùû";break;case "s":accents="ßśš";break;
            case "e":accents="éèêë";break;case "i":accents="íìîï";break;
            case "n":accents="ñń";break;case "c":accents="çč";break;
            case "y":accents="ýÿ";break;default:accents="";
        }
        if(uppercase)accents=accents.replace("ß","ẞ").toUpperCase(Locale.ROOT);
        if(c.equals("a")){
            String extra=hint.equals("@")?"":hint;
            return aUmlaut?accents.substring(0,1)+"@"+accents.substring(1)+extra:"@"+accents+extra;
        }
        if("ous".contains(c)&&!accents.isEmpty())return accents.substring(0,1)+hint+accents.substring(1);
        return hint+accents;
    }
    static final class KeyFace extends View {
        private final String letter,alternate;
        private final Paint label=new Paint(Paint.ANTI_ALIAS_FLAG),hint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float centerBaseline,hintBaseline,hintInset;
        KeyFace(SatzIME s,String text,String alternate,int labelSize){
            super(s);letter=text;this.alternate=alternate;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            android.util.DisplayMetrics metrics=s.getResources().getDisplayMetrics();
            label.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,labelSize,metrics));
            label.setColor(INK);label.setTextAlign(Paint.Align.CENTER);centerBaseline=-(label.ascent()+label.descent())/2;
            hint.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,10,metrics));
            hint.setColor(MUTED);hint.setTextAlign(Paint.Align.RIGHT);hintBaseline=dp(s,2)-hint.ascent();hintInset=dp(s,3);
        }
        @Override protected void onDraw(Canvas canvas){
            canvas.drawText(letter,getWidth()/2f,getHeight()/2f+centerBaseline,label);
            if(!alternate.isEmpty())canvas.drawText(alternate,getWidth()-hintInset,hintBaseline,hint);
        }
        @Override public CharSequence getAccessibilityClassName(){return android.widget.Button.class.getName();}
    }
    void bind(View key,String options){
        if(!options.isEmpty())key.setOnLongClickListener(v->{cancel();anchor=v;choices=options.split("(?!^)");open(true);return true;});
        key.setOnTouchListener((v,e)->{
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    cancel();anchor=v;choices=options.split("(?!^)");down=true;startX=e.getRawX();startY=e.getRawY();localX=e.getX();localY=e.getY();v.setPressed(true);board.pressed(v,e);preview(v);
                    if(!options.isEmpty())v.postDelayed(show,board.s.prefs.getInt("holdMs",ViewConfiguration.getLongPressTimeout()));return true;
                case MotionEvent.ACTION_MOVE:
                    if(!down)return true;
                    if(opened)highlight(index(e));
                    else if(Math.abs(e.getY()-v.getHeight()/2f)>v.getHeight()||e.getX() < -v.getWidth()/2f||e.getX()>1.5f*v.getWidth())cancel();
                    return true;
                case MotionEvent.ACTION_UP:
                    if(!down)return true;
                    boolean wasOpen=opened;String chosen=null;
                    if(wasOpen){int i=index(e);if(i>=0)chosen=choices[i];}
                    cancel();if(chosen!=null)board.alternate(chosen);else if(!wasOpen)board.tapKey(v,localX,localY);return true;
                case MotionEvent.ACTION_CANCEL:cancel();return true;
                default:return false;
            }
        });
    }
    private int index(MotionEvent e){
        if(e.getRawY()>startY+dp(board.s,32)||e.getRawY()<startY-dp(board.s,140))return -1;
        // A stationary hold anywhere on the key chooses its indicated primary alternate.
        if(Math.abs(e.getRawX()-startX)<=ViewConfiguration.get(board.s).getScaledTouchSlop())return preferredIndex;
        int x=(int)e.getRawX()-left;
        return x<0||x>=cellWidth*choices.length?-1:x/cellWidth;
    }
    /** Shows the pressed key's letter above it. Not in password fields or private mode, where the letter would be readable from aside. */
    private void preview(View key){
        if(!(key instanceof KeyFace)||!board.s.prefs.getBoolean("keyPreview",false)||board.s.secret()||key.getWindowToken()==null||key.getWidth()<=0)return;
        if(bubble==null){
            bubbleText=label(board.s,"",26,INK);
            bubble=new PopupWindow(bubbleText,1,1,false);bubble.setTouchable(false);bubble.setFocusable(false);
            bubble.setBackgroundDrawable(bg(CTRL,10,board.s));bubble.setElevation(dp(board.s,4));bubble.setAnimationStyle(0);
        }
        bubbleTimer.removeCallbacks(retire);
        bubbleText.setText(((KeyFace)key).letter);
        int w=Math.max(key.getWidth(),dp(board.s,40)),h=dp(board.s,52),x=(key.getWidth()-w)/2,y=-key.getHeight()-h+dp(board.s,4);
        // A showing window only moves and shows its content again: no window is added to or removed from the system while typing.
        if(bubble.isShowing()){bubble.update(key,x,y,w,h);bubbleText.getRootView().setAlpha(1);return;}
        bubble.setWidth(w);bubble.setHeight(h);
        try{bubble.showAsDropDown(key,x,y,Gravity.LEFT);bubbleText.getRootView().setAlpha(1);}catch(RuntimeException closed){bubble=null;bubbleText=null;}
    }
    /** Hides the letter at once (release, slide-off, accent picker); the empty, untouchable window goes after a pause in typing. */
    private void hidePreview(){
        if(bubble==null||!bubble.isShowing())return;
        bubbleText.getRootView().setAlpha(0);
        bubbleTimer.removeCallbacks(retire);bubbleTimer.postDelayed(retire,BUBBLE_IDLE_MS);
    }
    private void dismissPreview(){bubbleTimer.removeCallbacks(retire);if(bubble!=null&&bubble.isShowing())bubble.dismiss();}
    /** The keyboard closes: nothing of the preview stays on screen. */
    void close(){cancel();dismissPreview();}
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
        cells=row(board.s);cells.setBackground(bg(CTRL,10,board.s));int h=dp(board.s,46);
        for(String choice:choices){
            TextView item=label(board.s,choice,20,INK);KeyNames.name(item,choice,choice);cells.addView(item,cellWidth,h);
            if(accessible)item.setOnClickListener(v->{cancel();board.alternate(choice);});
        }
        popup=new PopupWindow(cells,total,h,accessible);popup.setTouchable(accessible);popup.setOutsideTouchable(accessible);
        popup.setBackgroundDrawable(bg(CTRL,10,board.s));popup.setElevation(dp(board.s,4));
        popup.showAsDropDown(anchor,left-pos[0],-anchor.getHeight()-h,Gravity.LEFT);
        highlight(preferred);
    }
    private void highlight(int next){
        if(cells==null)return;selected=next;
        for(int i=0;i<cells.getChildCount();i++){TextView v=(TextView)cells.getChildAt(i);
            v.setBackground(bg(i==selected?board.s.prefs.getInt("accent",ACCENT):CTRL,10,board.s));v.setTextColor(i==selected?DARK:INK);}
    }
    void cancel(){
        hidePreview();
        if(anchor!=null){anchor.removeCallbacks(show);anchor.setPressed(false);}
        if(popup!=null)popup.dismiss();popup=null;cells=null;anchor=null;down=false;opened=false;
    }
}
