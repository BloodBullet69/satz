package ink.satz;

import android.content.SharedPreferences;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The swipe trail (SwipeTrail) over the real keyboard: a finger runs through the keys of a word at an even pace, and
 * the trail is drawn at four moments (half way, at the last key, 100 ms and 220 ms after lifting), plus the still
 * form for removed animations. One sheet per design and form (render.forms, the ids of SwipeTrail.Kind; "schweif" alone
 * is the sheet of 08.12.2026). render.setup gives strength, length and width stops and the colour ("4,3,2,akzent").
 * The times are given to the trail directly, so the images repeat exactly. Shows only the drawing; the trail inside
 * the keyboard is checked by CheckSwipe. Desktop check (R).
 *   SATZ_RENDER_CLASS=ink.satz.RenderTrail render.sh x x <out> [-Drender.themes=satz-schwarz,satz-hell] [-Drender.word=hallo]
 *     [-Drender.forms=schweif,faden,pixel,tinte,tasten] [-Drender.setup=2,2,2,eigen]
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderTrail {
    private static final int W=1080;
    private static final double PACE=1.6;     // pixels per millisecond, a brisk swipe on this width
    private static final int EVERY=8;         // milliseconds between touch points
    private View root;
    private static void idle(){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private void lay(){for(int i=0;i<4;i++){root.measure(View.MeasureSpec.makeMeasureSpec(W,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,W,root.getMeasuredHeight());}}
    private static View find(ViewGroup g,String id){
        for(int i=0;i<g.getChildCount();i++){View v=g.getChildAt(i);if(id.equals(KeyNames.id(v)))return v;if(v instanceof ViewGroup){View f=find((ViewGroup)v,id);if(f!=null)return f;}}
        return null;
    }
    private float[] centre(String id){
        View v=find((ViewGroup)root,id);if(v==null)throw new IllegalStateException("no key "+id);
        float x=v.getWidth()/2f,y=v.getHeight()/2f;
        for(View at=v;at!=root;at=(View)at.getParent()){x+=at.getLeft();y+=at.getTop();}
        return new float[]{x,y};
    }
    /** The letter keys of the real keyboard as SwipeTrail sees them (for the form "tasten"). */
    private SwipeKeys keys(){
        String letters="qwertzuiopasdfghjklyxcvbnm";char[] l=new char[letters.length()];float[] x=new float[l.length],y=new float[l.length];int n=0;
        for(char ch:letters.toCharArray()){View v=find((ViewGroup)root,String.valueOf(ch));if(v==null)continue;float[] c=centre(String.valueOf(ch));l[n]=ch;x[n]=c[0];y[n]=c[1];n++;}
        return SwipeKeys.of(l,x,y,n);
    }
    /** The finger's way through the word's keys: straight between the centres, a little rounded by smoothing. */
    private List<float[]> way(String word){
        List<float[]> corners=new ArrayList<>();
        for(int i=0;i<word.length();i++){float[] c=centre(String.valueOf(word.charAt(i)));if(corners.isEmpty()||corners.get(corners.size()-1)[0]!=c[0]||corners.get(corners.size()-1)[1]!=c[1])corners.add(c);}
        List<float[]> out=new ArrayList<>();double t=0;
        for(int i=1;i<corners.size();i++){float[] a=corners.get(i-1),b=corners.get(i);double d=Math.hypot(b[0]-a[0],b[1]-a[1]);int n=Math.max(1,(int)Math.round(d/PACE/EVERY));
            for(int k=i==1?0:1;k<=n;k++){out.add(new float[]{(float)(a[0]+(b[0]-a[0])*k/(double)n),(float)(a[1]+(b[1]-a[1])*k/(double)n),(float)t});t+=EVERY;}}
        for(int pass=0;pass<3;pass++){List<float[]> s=new ArrayList<>();for(int i=0;i<out.size();i++){float[] p=out.get(i),a=out.get(Math.max(0,i-1)),b=out.get(Math.min(out.size()-1,i+1));s.add(new float[]{(a[0]+2*p[0]+b[0])/4,(a[1]+2*p[1]+b[1])/4,p[2]});}out=s;}
        return out;
    }

    @Test public void trail()throws Exception{
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-420dpi");FakeKeyStore.install();
        SatzIME ime=Robolectric.buildService(SatzIME.class).create().get();SharedPreferences prefs=ime.getSharedPreferences("preferences",0);
        root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        FrameLayout host=new FrameLayout(a);host.addView(root,new FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        File out=new File(System.getProperty("render.out","out"));out.mkdirs();
        String word=System.getProperty("render.word","hallo");
        float unit=a.getResources().getDisplayMetrics().density;
        String[] setupArg=System.getProperty("render.setup","2,2,2,eigen").split(",");
        String[] forms=System.getProperty("render.forms","schweif,faden,pixel,tinte,tasten").split(",");
        Paint label=new Paint();label.setColor(0xffeeeeee);label.setTextSize(34);label.setAntiAlias(true);
        StringBuilder timing=new StringBuilder();
        for(String id:System.getProperty("render.themes","satz-schwarz,satz-hell").split(","))for(String form:forms){
            prefs.edit().putString("theme",id).commit();ime.board.reset();ime.board.suggestions(Arrays.asList("hallo","halle","hallo!"));idle();lay();
            KeyboardTheme.Look look=KeyboardTheme.current(ime,prefs);
            List<float[]> way=way(word);long last=(long)way.get(way.size()-1)[2];
            String[] names={"halber Weg","letzte Taste","100 ms nach dem Loslassen","220 ms nach dem Loslassen","ohne Animationen, Finger unten"};
            long[] at={last/2,last,last+100,last+220,last};
            List<Bitmap> frames=new ArrayList<>();
            for(int f=0;f<at.length;f++){
                boolean still=f==4;SwipeTrail trail=new SwipeTrail();
                SwipeTrail.Setup setup=new SwipeTrail.Setup(SwipeTrail.Kind.of(form),SwipeTrail.STRENGTH[Integer.parseInt(setupArg[0])]/100f,SwipeTrail.LENGTH[Integer.parseInt(setupArg[1])]/100f,
                    SwipeTrail.WIDTH[Integer.parseInt(setupArg[2])]/100f,SwipeTrail.Tint.of(setupArg[3]));
                trail.start(setup,look.accentColor,look.text(KeyboardTheme.Part.LETTER),look.hint,unit,still,keys());
                for(float[] p:way)if(p[2]<=at[f])trail.add(p[0],p[1],(long)p[2]);
                if(at[f]>last)trail.end();
                Bitmap b=Bitmap.createBitmap(W,root.getHeight(),Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);root.draw(c);trail.draw(c,at[f]);frames.add(b);
                if(f==1){long[] ns=new long[200];Bitmap scratch=Bitmap.createBitmap(W,root.getHeight(),Bitmap.Config.ARGB_8888);Canvas sc=new Canvas(scratch);
                    for(int i=0;i<50;i++)trail.draw(sc,at[f]);for(int i=0;i<ns.length;i++){long s=System.nanoTime();trail.draw(sc,at[f]);ns[i]=System.nanoTime()-s;}
                    Arrays.sort(ns);timing.append(id).append(" ").append(form).append(": trail draw median ").append(ns[100]/1000).append(" µs, p95 ").append(ns[190]/1000).append(" µs (desktop Skia, software canvas)\n");}
            }
            int fh=frames.get(0).getHeight();Bitmap sheet=Bitmap.createBitmap(W*2+20,(fh+56)*3,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(sheet);c.drawColor(0xff101010);
            for(int f=0;f<frames.size();f++){int x=(f%2)*(W+20),y=(f/2)*(fh+56);c.drawText(names[f]+"  ·  "+form+"  ·  "+id+"  ·  „"+word+"“",x+8,y+40,label);c.drawBitmap(frames.get(f),x,y+56,null);}
            try(OutputStream o=new FileOutputStream(new File(out,id+"-"+form+"-wischspur.png"))){sheet.compress(Bitmap.CompressFormat.PNG,100,o);}
            System.out.println("drawn "+id+" "+form);
        }
        System.out.print(timing);
        try(Writer w=new FileWriter(new File(out,"timing.txt"))){w.write(timing.toString());}
    }
}
