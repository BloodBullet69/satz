package ink.satz;

import android.content.Context;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.Duration;
import java.util.Locale;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Frames of the dictation strip's display (the real VoiceTrace, drawn by Skia) for a SYNTHETIC loudness curve:
 * six seconds of recording, then the transcribing state. Evidence level R. The strip around the display is put
 * together here the way Dictation.draw does it (same colour, height, padding, and Dictation's own controls), because
 * Dictation.draw itself needs the running keyboard service.
 * Run: SATZ_RENDER_CLASS=ink.satz.RenderVoice render.sh empty x <out-dir> [-Drender.motion=0] [-Drender.fps=50] [-Drender.loud=1.4]
 * render.loud scales the made-up speech (1.4: loud speech that stays near the top of the level range).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderVoice {
    /** A made-up loudness target in 0..1 at a time in seconds: quiet start, two phrases of syllables, a pause between them. */
    static float spoken(float s){
        if(s<.7f||(s>3.1f&&s<3.9f)||s>5.7f)return .02f;
        // Within a phrase speech stays well above the room: syllables are dips of the level, not separate bursts.
        double syllable=.5+.5*Math.sin(s*27+Math.sin(s*3.1)*2),phrase=.62+.2*Math.sin(s*2.3+1);
        return (float)Math.max(.03,Math.min(1,phrase*(.45+.55*syllable)+.12*Math.sin(s*61)));
    }
    @Test public void render()throws Exception{
        RuntimeEnvironment.setQualifiers("en-w411dp-h891dp-420dpi");
        Context app=RuntimeEnvironment.getApplication();
        boolean motion=!"0".equals(System.getProperty("render.motion","1"));
        android.animation.ValueAnimator.setDurationScale(motion?1:0);
        int fps=Integer.getInteger("render.fps",50),step=1000/fps;float loud=Float.parseFloat(System.getProperty("render.loud","1"));
        File out=new File(System.getProperty("render.out","out/voice"));out.mkdirs();
        VoiceTrace.Tape tape=new VoiceTrace.Tape();
        long started=android.os.SystemClock.elapsedRealtime();
        LinearLayout strip=strip(app,tape,true,started);
        float envelope=0;int frame=0,fed=0;
        for(int ms=0;ms<8600;ms+=step){
            if(ms==6000)strip=strip(app,tape,false,started);
            // One audio block every 40 ms, smoothed the way Dictation.capture smooths it.
            while(ms<6000&&fed*40<=ms){
                float desired=Math.min(1,loud*spoken(fed*.04f));envelope+=(desired-envelope)*(desired>envelope?.63f:.20f);tape.push(envelope);fed++;
            }
            Bitmap b=Bitmap.createBitmap(strip.getWidth(),strip.getHeight(),Bitmap.Config.ARGB_8888);
            Canvas c=new Canvas(b);c.drawColor(Color.BLACK);strip.draw(c);
            try(OutputStream o=new FileOutputStream(new File(out,String.format(Locale.ROOT,"f%04d.png",frame++)))){b.compress(Bitmap.CompressFormat.PNG,100,o);}
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step));
        }
        System.out.println("rendered "+frame+" frames to "+out);
    }
    static LinearLayout strip(Context c,VoiceTrace.Tape tape,boolean recording,long started){
        LinearLayout strip=Style.row(c);strip.setBackgroundColor(Style.BLACK);strip.setPadding(Style.dp(c,5),0,Style.dp(c,4),0);
        strip.addView(new VoiceTrace(c,tape,recording,started),new LinearLayout.LayoutParams(0,Style.dp(c,36),1));
        Dictation.control(strip,"Cancel dictation","×",false);if(recording)Dictation.control(strip,"Finish recording","■",true);
        int w=Style.dp(c,411),h=Style.dp(c,42);
        strip.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));strip.layout(0,0,w,h);
        return strip;
    }
}
