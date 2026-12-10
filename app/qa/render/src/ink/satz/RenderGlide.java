package ink.satz;

import android.content.SharedPreferences;
import android.graphics.*;
import android.view.*;
import android.widget.FrameLayout;
import java.io.*;
import java.time.Duration;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The movement between joined and split keys (#338), drawn frame by frame every 16 ms after a pinch apart and one together
 * (frame-<n>.png, app grey where the free room is). Shows the drawing with the animation's own clock, not a device (R).
 *   SATZ_RENDER_CLASS=ink.satz.RenderGlide render.sh x x <out> [-Drender.themes=satz-hell]
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderGlide {
    private SatzIME ime;private View root;private long t=1000;private int frame;private File out;
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private void lay(){int w=ime.getResources().getDisplayMetrics().widthPixels;root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,w,root.getMeasuredHeight());}
    private void shot()throws IOException{
        lay();root.getViewTreeObserver().dispatchOnPreDraw();
        Bitmap b=Bitmap.createBitmap(root.getWidth(),root.getHeight(),Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(0xff2a2a30);root.draw(c);
        try(OutputStream o=new FileOutputStream(new File(out,String.format("frame-%03d.png",frame++)))){b.compress(Bitmap.CompressFormat.PNG,100,o);}
    }
    private float[] at(String id){View k=ime.board.key(id);View row=(View)k.getParent();return new float[]{row.getLeft()+k.getLeft()+k.getWidth()/2f,row.getTop()+k.getTop()+k.getHeight()/2f};}
    private MotionEvent event(int action,float[]... points){
        MotionEvent.PointerProperties[] p=new MotionEvent.PointerProperties[points.length];MotionEvent.PointerCoords[] c=new MotionEvent.PointerCoords[points.length];
        for(int i=0;i<points.length;i++){p[i]=new MotionEvent.PointerProperties();p[i].id=i;p[i].toolType=MotionEvent.TOOL_TYPE_FINGER;c[i]=new MotionEvent.PointerCoords();c[i].x=points[i][0];c[i].y=points[i][1];c[i].pressure=1;c[i].size=1;}
        return MotionEvent.obtain(1000,t+=16,action,points.length,p,c,0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
    }
    private void send(MotionEvent e){root.dispatchTouchEvent(e);e.recycle();}
    private void pinch(int dir)throws IOException{
        float[] g=at("g"),h=at("h");float each=dir*60*ime.getResources().getDisplayMetrics().density;
        send(event(MotionEvent.ACTION_DOWN,g));send(event(MotionEvent.ACTION_POINTER_DOWN|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),g,h));
        for(int i=1;i<=6;i++)send(event(MotionEvent.ACTION_MOVE,new float[]{g[0]-each*i/6,g[1]},new float[]{h[0]+each*i/6,h[1]}));
        send(event(MotionEvent.ACTION_POINTER_UP|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),new float[]{g[0]-each,g[1]},new float[]{h[0]+each,h[1]}));
        send(event(MotionEvent.ACTION_UP,new float[]{g[0]-each,g[1]}));
        for(int i=0;i<34;i++){shot();Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(16));}
    }
    @Test public void glide()throws Exception{
        RuntimeEnvironment.setQualifiers("sw800dp-w1280dp-h800dp-land-xhdpi");FakeKeyStore.install();
        android.provider.Settings.Global.putFloat(RuntimeEnvironment.getApplication().getContentResolver(),android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,1f);
        android.animation.ValueAnimator.class.getMethod("setDurationScale",float.class).invoke(null,1f);
        System.out.println("scale "+android.animation.ValueAnimator.getDurationScale()+" enabled "+android.animation.ValueAnimator.areAnimatorsEnabled());
        out=new File(System.getProperty("render.out","out"));out.mkdirs();
        ime=Robolectric.buildService(SatzIME.class).create().get();SharedPreferences prefs=ime.getSharedPreferences("preferences",0);
        prefs.edit().putBoolean(Board.SPLIT,false).putString("theme",System.getProperty("render.themes","satz-schwarz")).commit();
        root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        FrameLayout host=new FrameLayout(a);host.addView(root,new FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        ime.board.render();idle();ime.board.suggestions(java.util.Arrays.asList("unterwegs","unter","unterwegs."));idle();lay();
        pinch(1);pinch(-1);
        System.out.println("frames "+frame);
    }
}
