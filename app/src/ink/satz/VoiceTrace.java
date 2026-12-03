package ink.satz;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.util.Arrays;

/**
 * The dictation strip's display: one soft line of small square pixels, white on near black, with two faint lines
 * running offset behind it. How far the line swings is the measured loudness, now and over the last seconds; the
 * shape of the swing is drawn, not measured. In silence the line lies flat. While the recording is transcribed the
 * line stays flat and a light passes along it. With animations switched off nothing moves except the level itself.
 */
final class VoiceTrace extends View {
    /** Loudness of the last seconds, kept by Dictation while the strip is rebuilt. Levels only, in memory only. */
    static final class Tape {
        private final float[] recent=new float[128];private int head; // One cell per audio block (40 ms), a ring.
        void clear(){Arrays.fill(recent,0);head=0;}
        void push(float level){head=(head+1)%recent.length;recent[head]=level;}
        /** Level a number of blocks before the newest one, between cells. */
        float at(float age){
            int n=recent.length,k=(int)age;if(age<0||k>=n-2)return 0;
            float a=recent[(head-k+n)%n],b=recent[(head-k-1+n)%n];return a+(b-a)*(age-k);
        }
    }
    static final int FIELD=0xff151518,LIGHT=0xfff4f4f7,QUIET=0xff96969e;
    /** Audio blocks the width of the line looks back: what was loud a moment ago is still swinging further left. */
    private static final float BACK=56;
    private static final int SHADES=8;
    /** How strongly the level is bent before it sets the swing: quiet speech still moves the line, loud speech stays inside. */
    private static final float LOUD=2.6f;
    /** A frame whose crests happen to be low is not blown up beyond this: the line may then stay smaller for a moment. */
    private static final float PEAK_FLOOR=.45f;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG),pixel=new Paint();
    private final float density,pitch;
    private final Tape tape;
    private final boolean recording,animate;
    private final String transcribing;
    private final long started;
    private float first,textRight;
    private int cols;
    // Pixels of one frame, sorted by brightness, so each brightness is one draw call.
    private float[][] points=new float[SHADES][0];
    private float[] shape=new float[0];
    private final int[] used=new int[SHADES];
    private String clock="0:00";private long lastSecond=-1;
    VoiceTrace(Context c,Tape tape,boolean recording,long started){
        super(c);transcribing=c.getString(ink.satz.keyboard.R.string.kb_voice_transcribing);this.tape=tape;this.recording=recording;this.started=started;
        density=getResources().getDisplayMetrics().density;pitch=2.4f*density;animate=ValueAnimator.areAnimatorsEnabled();
        setBackground(Style.bg(FIELD,18,c));KeyNames.name(this,recording?"Recording audio":"Transcribing offline");setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        if(animate&&recording){setAlpha(.55f);setScaleY(.88f);animate().alpha(1).scaleY(1).setDuration(180).start();}
        pixel.setStrokeWidth(1.7f*density);pixel.setStrokeCap(Paint.Cap.SQUARE);pixel.setColor(LIGHT);
        paint.setColor(QUIET);paint.setTextSize(11*density);paint.setTextAlign(Paint.Align.RIGHT);paint.setFontFeatureSettings("tnum");
    }
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        float left=16*density,right=w-(w>150*density?(recording?46:88):16)*density;
        textRight=w-13*density;cols=Math.min(160,(int)((right-left)/pitch)+1);
        if(cols<8){cols=0;return;}
        first=left+((right-left)-(cols-1)*pitch)*.5f;
        shape=new float[cols];for(int s=0;s<SHADES;s++)points[s]=new float[cols*2*12]; // Three lines of four pixels per column at most.
    }
    private void light(float x,float y,float strength){
        int s=Math.min(SHADES-1,(int)(strength*SHADES));if(strength<.06f||used[s]+2>points[s].length)return;
        points[s][used[s]++]=x;points[s][used[s]++]=y;
    }
    /** One line: every column lights the pixels nearest to where the line passes, the nearer the brighter. */
    private void line(float mid,float seconds,float current,float shift,float stretch,float reach,float strength,float glintAt){
        int rows=(int)((getHeight()*.5f-4*density)/pitch);
        float phase=seconds*2.6f+shift,peak=PEAK_FLOOR;
        for(int j=0;j<cols;j++){
            float t=j/(float)(cols-1),bow=(float)Math.sin(Math.PI*t);
            shape[j]=bow*(float)Math.sqrt(bow)*(float)(.66*Math.sin(t*8.2*stretch-phase)+.26*Math.sin(t*17*stretch+phase*1.7)+.08*Math.sin(t*29*stretch-phase*2.3));
            peak=Math.max(peak,Math.abs(shape[j]));
        }
        // The swing is measured in the room the strip has, never more (Issue #146, maintainer's report of 2026-12-03): the
        // highest crest of this frame meets the edge only at full level, every other crest keeps its height relative to it,
        // and a gentle curve on the level lets loud speech fill the room without lying flat along the top.
        float room=Math.max(1,rows-1f)*reach/peak,full=1-(float)Math.exp(-LOUD);
        for(int j=0;j<cols;j++){
            float t=j/(float)(cols-1),ends=Math.min(1,Math.min(t,1-t)/.08f);
            // The swing follows the level of this moment and, further left, of the moments before.
            float level=animate&&recording?.55f*current+.45f*tape.at((1-t)*BACK):current;
            float y=room*(1-(float)Math.exp(-LOUD*Math.min(1,level)))/full*shape[j];
            float bright=strength*ends;
            if(glintAt>-2){float near=(t-glintAt)/.12f;bright*=.42f+.58f*(float)Math.exp(-near*near);}
            int row=(int)Math.floor(y);
            for(int r=row-1;r<=row+2;r++){
                float d=(r-y)/.62f;light(first+j*pitch,mid+r*pitch,bright*(float)Math.exp(-d*d));
            }
        }
    }
    @Override protected void onDraw(Canvas canvas){
        float w=getWidth(),h=getHeight(),mid=h*.5f;
        if(cols==0)return;
        long now=SystemClock.elapsedRealtime();float seconds=animate?(now-started)*.001f:0,current=recording?tape.at(0):0;
        Arrays.fill(used,0);
        if(recording){
            line(mid,seconds,current,3.4f,1.25f,.68f,.13f,-9);line(mid,seconds,current,1.6f,.8f,.84f,.22f,-9);
            line(mid,seconds,current,0,1,1,1,-9);
        }else line(mid,0,0,0,1,0,1,animate?(now-started)%1900/1900f*1.4f-.2f:-9);
        for(int s=0;s<SHADES;s++)if(used[s]>0){pixel.setAlpha((int)(255*(s+.75f)/SHADES));canvas.drawPoints(points[s],0,used[s],pixel);}
        if(w>150*density){
            long second=Math.max(0,(now-started)/1000);
            if(second!=lastSecond){lastSecond=second;clock=second/60+":"+(second%60<10?"0":"")+second%60;}
            canvas.drawText(recording?clock:transcribing,textRight,mid-(paint.ascent()+paint.descent())*.5f,paint);
        }
        if(isShown()&&animate)postInvalidateDelayed(recording&&current>.04f?32:65);
    }
}
