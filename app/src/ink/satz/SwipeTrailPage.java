package ink.satz;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.util.*;
import static ink.satz.Style.*;
import ink.satz.keyboard.R;

/**
 * Settings page "Swipe trail" (Wischspur, the maintainer's wish of 2026-12-10, DECISIONS.md): the five forms of
 * SwipeTrail and "Off", and for the chosen form its strength, how long it stays, its width and its colour. On top a
 * small keyboard in the chosen design: a finger swiping over it draws the trail as the keyboard would; after a change
 * the word "wischen" is swiped over it once. Nothing moves by itself, and nothing of a swipe here is kept.
 * Offered while swipe typing is on (the page "Design" and the page "Typing and swiping" under "Keys and appearance" lead here).
 */
final class SwipeTrailPage {
    static final String PAGE="Swipe trail";
    private final Settings a;private final SharedPreferences prefs;private final Runnable redraw;
    /** A change was made: the demonstration plays once after the page is drawn again. */
    private boolean demo;

    SwipeTrailPage(Settings a,SharedPreferences prefs,Runnable redraw){this.a=a;this.prefs=prefs;this.redraw=redraw;}

    /** Whether the page applies: the build carries the swipe model and swipe typing is on. */
    static boolean offered(Context c,SharedPreferences prefs){
        if(!prefs.getBoolean("swipe",false))return false;
        try(java.io.InputStream in=c.getAssets().open("swipe.onnx")){return true;}catch(java.io.IOException e){return false;}
    }
    /** Name of the chosen form, for the rows that lead here. */
    static String chosen(Context c,SharedPreferences prefs){return c.getResources().getStringArray(R.array.swipe_trail_forms)[SwipeTrail.Setup.of(prefs).kind.ordinal()];}

    void build(Kit ui,LinearLayout body){
        Theme t=ui.t;SwipeTrail.Setup setup=SwipeTrail.Setup.of(prefs);boolean still=reducedMotion(a);
        KeyboardTheme.Look look=KeyboardTheme.current(a,prefs);
        LinearLayout card=ui.card(body);
        Pad pad=new Pad(a,look,setup,still);card.addView(pad,Kit.fill());
        ui.caption(card,a.getString(setup.kind==SwipeTrail.Kind.OFF?R.string.swipe_trail_off_hint:R.string.swipe_trail_try));
        if(still&&setup.kind!=SwipeTrail.Kind.OFF)ui.caption(card,a.getString(R.string.swipe_trail_still));

        ui.sectionLabel(body,a.getString(R.string.swipe_trail_form));
        String[] forms=a.getResources().getStringArray(R.array.swipe_trail_forms),descs=a.getResources().getStringArray(R.array.swipe_trail_descriptions);
        chips(ui,body,forms,setup.kind.ordinal(),true,i->put(e->e.putString(SwipeTrail.PREF_STYLE,SwipeTrail.Kind.values()[i].id)));
        TextView desc=ui.text(descs[setup.kind.ordinal()],Type.BODY,t.textSecondary);desc.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);ui.add(body,desc,GRID_GAP);

        if(setup.kind!=SwipeTrail.Kind.OFF){
            LinearLayout tune=ui.card(body);
            stepper(ui,tune,R.string.swipe_trail_strength,R.array.swipe_trail_strengths,SwipeTrail.PREF_STRENGTH,true);
            stepper(ui,tune,R.string.swipe_trail_length,R.array.swipe_trail_lengths,SwipeTrail.PREF_LENGTH,false);
            stepper(ui,tune,R.string.swipe_trail_width,R.array.swipe_trail_widths,SwipeTrail.PREF_WIDTH,false);
            ui.add(tune,ui.text(a.getString(R.string.swipe_trail_color),Type.ROW_TITLE,t.textPrimary),SECTION_GAP);
            chips(ui,tune,a.getResources().getStringArray(R.array.swipe_trail_colors),setup.tint.ordinal(),false,i->put(e->e.putString(SwipeTrail.PREF_TINT,SwipeTrail.Tint.values()[i].id)));
            boolean changed=setup.strength!=1||setup.length!=1||setup.width!=1||setup.tint!=SwipeTrail.Tint.OWN;
            if(changed){LinearLayout reset=ui.settingsGroup(body);ui.actionRow(reset,R.drawable.ic_lucide_rotate_ccw,a.getString(R.string.swipe_trail_reset),
                ()->put(e->e.remove(SwipeTrail.PREF_STRENGTH).remove(SwipeTrail.PREF_LENGTH).remove(SwipeTrail.PREF_WIDTH).remove(SwipeTrail.PREF_TINT)));}
        }
        ui.privacyFooter(body,a.getString(R.string.swipe_trail_footer));
        if(demo){demo=false;if(!still&&setup.kind!=SwipeTrail.Kind.OFF)pad.post(pad::play);}
    }

    /** Saves a change and draws the page again, with the demonstration. */
    private void put(java.util.function.Consumer<SharedPreferences.Editor> change){
        SharedPreferences.Editor e=prefs.edit();change.accept(e);e.apply();demo=true;redraw.run();
    }
    private void stepper(Kit ui,LinearLayout card,int title,int names,String key,boolean first){
        ui.add(card,ui.text(a.getString(title),Type.ROW_TITLE,ui.t.textPrimary),first?0:SECTION_GAP);
        ui.stepper(card,a.getResources().getStringArray(names),SwipeTrail.Setup.stop(prefs,key),i->put(e->e.putInt(key,i)));
    }
    /** A row of choices as chips (as the filters of the page "Design"); a tap chooses at once. */
    /** bleed: on the page itself, not in a card. */
    private void chips(Kit ui,LinearLayout parent,String[] names,int chosen,boolean bleed,java.util.function.IntConsumer choose){
        Theme t=ui.t;HorizontalScrollView scroll=new HorizontalScrollView(a);scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row=ui.line();scroll.addView(row);ui.add(parent,scroll,GRID_GAP);
        if(bleed){
            // On the page itself the row runs to the screen edges (as the filters of "Design"), so a chip that does not fit is cut by the screen.
            scroll.setClipToPadding(false);parent.setClipToPadding(false);
            LinearLayout.LayoutParams edge=(LinearLayout.LayoutParams)scroll.getLayoutParams();edge.leftMargin=edge.rightMargin=-ui.d(SCREEN_H);scroll.setPadding(ui.d(SCREEN_H),0,ui.d(SCREEN_H),0);
        }
        for(int i=0;i<names.length;i++){
            boolean on=i==chosen;int index=i;
            TextView v=ui.text(names[i],Type.LABEL,on?t.textOnAccent:t.textSecondary);v.setGravity(Gravity.CENTER);v.setPadding(ui.d(CHIP_PAD_H),0,ui.d(CHIP_PAD_H),0);
            v.setMinHeight(ui.d(CHIP_H));v.setBackground(pressable(a,on?t.accent:t.surface,R_FULL));v.setSelected(on);
            if(Build.VERSION.SDK_INT>=30&&on)v.setStateDescription(a.getString(R.string.design_selected));
            v.setOnClickListener(x->{if(index==chosen)return;tick(x);choose.accept(index);});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,ui.d(CHIP_H));if(i>0)lp.setMarginStart(ui.d(INLINE_GAP));row.addView(v,lp);
        }
    }

    /**
     * The small keyboard with the trail over it. A finger on it draws the trail with the page's settings (the touch
     * goes nowhere else, and the page does not scroll under it); play() swipes "wischen" once.
     */
    static final class Pad extends FrameLayout {
        private final KeyboardPreview picture;private final SwipeTrail trail=new SwipeTrail();private final SwipeTrail.Setup setup;
        private final KeyboardTheme.Look look;private final boolean still;private SwipeKeys keys;
        Pad(Context c,KeyboardTheme.Look look,SwipeTrail.Setup setup,boolean still){
            super(c);this.look=look;this.setup=setup;this.still=still;
            picture=new KeyboardPreview(c,look);picture.corners(R_INNER);addView(picture,new LayoutParams(-1,-2));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){super.onLayout(changed,l,t,r,b);if(changed)keys=null;}
        /** The letter keys of the picture in this view's pixels (rows 2 to 4 of the stage; the letters as KeyboardPreview lays them out). */
        private SwipeKeys keys(){
            if(keys!=null)return keys;
            KeyboardPreview.Stage stage=picture.stage();float scale=stage.getScaleX();
            SharedPreferences prefs=getContext().getSharedPreferences("preferences",Context.MODE_PRIVATE);
            boolean german=!Lang.englishOnly(prefs)&&prefs.getString("layout","QWERTZ").equals("QWERTZ");
            LetterGeometry g=LetterGeometry.of(german,false);String[] rows={g.top.letters,g.middle.letters,g.bottom.letters};
            char[] letter=new char[40];float[] cx=new float[40],cy=new float[40];int n=0;
            for(int r=0;r<3&&2+r<stage.getChildCount();r++){
                if(!(stage.getChildAt(2+r) instanceof ViewGroup))continue;ViewGroup row=(ViewGroup)stage.getChildAt(2+r);int k=0;
                for(int i=0;i<row.getChildCount()&&n<letter.length;i++){
                    View v=row.getChildAt(i);if(!(v instanceof AlternateKeys.KeyFace)||k>=rows[r].length())continue;
                    letter[n]=rows[r].charAt(k++);cx[n]=picture.getLeft()+(row.getLeft()+v.getLeft()+v.getWidth()/2f)*scale;cy[n]=picture.getTop()+(row.getTop()+v.getTop()+v.getHeight()/2f)*scale;n++;
                }
            }
            return keys=SwipeKeys.of(letter,cx,cy,n);
        }
        private void begin(){
            float unit=getResources().getDisplayMetrics().density*picture.stage().getScaleX();
            trail.start(setup,look.accentColor,look.text(KeyboardTheme.Part.LETTER),look.hint,unit,still,keys());
        }
        @Override protected void dispatchDraw(android.graphics.Canvas canvas){
            super.dispatchDraw(canvas);long now=SystemClock.uptimeMillis();
            if(trail.alive(now)){trail.draw(canvas,now);postInvalidateOnAnimation();}
        }
        @Override public boolean onInterceptTouchEvent(MotionEvent e){return setup.kind!=SwipeTrail.Kind.OFF;}
        @Override public boolean onTouchEvent(MotionEvent e){
            if(setup.kind==SwipeTrail.Kind.OFF)return false;
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){getParent().requestDisallowInterceptTouchEvent(true);removeCallbacks(step);begin();}
            for(int i=0;i<e.getHistorySize();i++)trail.add(e.getHistoricalX(i),e.getHistoricalY(i),e.getHistoricalEventTime(i));
            trail.add(e.getX(),e.getY(),e.getEventTime());
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)trail.end();
            postInvalidateOnAnimation();return true;
        }

        /** The demonstration: "wischen" at a calm pace, through the key centres, rounded. */
        private float[][] way;private long started;private int fed;
        private final Runnable step=new Runnable(){@Override public void run(){
            long now=SystemClock.uptimeMillis(),at=now-started;
            while(fed<way.length&&way[fed][2]<=at){trail.add(way[fed][0],way[fed][1],started+(long)way[fed][2]);fed++;}
            if(fed<way.length)postOnAnimation(this);else trail.end();
            postInvalidateOnAnimation();
        }};
        void play(){
            SwipeKeys k=keys();if(k==null||!isAttachedToWindow())return;
            List<float[]> corners=new ArrayList<>();
            for(char ch:"wischen".toCharArray()){int i=k.layout.indexOf(ch);if(i>=0)corners.add(new float[]{k.x(k.cu[i]),k.y(k.cv[i])});}
            if(corners.size()<2)return;
            List<float[]> out=new ArrayList<>();float t=0,per=125f/12;
            for(int i=0;i+1<corners.size();i++){
                float[] p0=corners.get(Math.max(0,i-1)),p1=corners.get(i),p2=corners.get(i+1),p3=corners.get(Math.min(corners.size()-1,i+2));
                for(int s=0;s<12;s++){float u=s/12f;out.add(new float[]{spline(p0[0],p1[0],p2[0],p3[0],u),spline(p0[1],p1[1],p2[1],p3[1],u),t});t+=per;}
            }
            float[] last=corners.get(corners.size()-1);out.add(new float[]{last[0],last[1],t});
            way=out.toArray(new float[0][]);fed=0;started=SystemClock.uptimeMillis();begin();removeCallbacks(step);postOnAnimation(step);
        }
        private static float spline(float a,float b,float c,float d,float s){float s2=s*s,s3=s2*s;return .5f*(2*b+(-a+c)*s+(2*a-5*b+4*c-d)*s2+(-a+3*b-3*c+d)*s3);}
        @Override protected void onDetachedFromWindow(){removeCallbacks(step);super.onDetachedFromWindow();}
    }
}
