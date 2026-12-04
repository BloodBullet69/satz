package ink.satz;

import android.content.SharedPreferences;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.time.Duration;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowSystemClock;

/**
 * The Charakter effects (EffectLayer) over the real keyboard, frame by frame: each moment at three points in time, one
 * image per moment and a sheet per design. Time is Robolectric's clock, the random source is seeded, so the images
 * repeat exactly. Also reports how long drawing the layer takes with a full pixel budget (desktop Skia, only a
 * relative figure; the phone decides). Desktop check (R).
 *   SATZ_RENDER_CLASS=ink.satz.RenderEffects render.sh x x <out> [-Drender.themes=satz-schwarz,satz-hell]
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderEffects {
    private static final int W=1080;
    private static final int[] AT={90,250,480};
    private View root;private EffectLayer fx;private Charakter.Rhythm rhythm;
    private static void idle(){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private void lay(){for(int i=0;i<4;i++){root.measure(View.MeasureSpec.makeMeasureSpec(W,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,W,root.getMeasuredHeight());}}
    private Bitmap shot(){Bitmap b=Bitmap.createBitmap(W,root.getHeight(),Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);root.draw(c);fx.draw(c);return b;}
    private static void advance(long ms){ShadowSystemClock.advanceBy(Duration.ofMillis(ms));}
    private View key(String id){return find((ViewGroup)root,id);}
    private static View find(ViewGroup g,String id){
        for(int i=0;i<g.getChildCount();i++){View v=g.getChildAt(i);if(id.equals(KeyNames.id(v)))return v;if(v instanceof ViewGroup){View f=find((ViewGroup)v,id);if(f!=null)return f;}}
        return null;
    }

    @Test public void effects()throws Exception{
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-420dpi");FakeKeyStore.install();
        SatzIME ime=Robolectric.buildService(SatzIME.class).create().get();SharedPreferences prefs=ime.getSharedPreferences("preferences",0);
        root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        FrameLayout host=new FrameLayout(a);host.addView(root,new FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        File out=new File(System.getProperty("render.out","out"));out.mkdirs();
        String wanted=System.getProperty("render.themes","satz-schwarz,satz-hell");
        Paint label=new Paint();label.setColor(0xffeeeeee);label.setTextSize(34);label.setAntiAlias(true);
        StringBuilder timing=new StringBuilder();
        for(String id:wanted.split(",")){
            prefs.edit().putString("theme",id).commit();ime.board.reset();ime.board.suggestions(Arrays.asList("unterwegs","unter","unterwegs."));idle();lay();
            KeyboardTheme.Look look=KeyboardTheme.current(ime,prefs);
            fx=new EffectLayer((ViewGroup)root,new Random(7));fx.colors(look.text(KeyboardTheme.Part.LETTER),look.accentColor,look.dark());
            Map<String,Runnable> moments=new LinkedHashMap<>();
            moments.put("Taste",()->fx.key(key("g"),true,true));
            moments.put("Schnell tippen",()->{rhythm=new Charakter.Rhythm();fx.heat=rhythm;String s="hieristwaslos";
                for(int i=0;i<s.length();i++){rhythm.key(EffectLayer.now());fx.key(key(String.valueOf(s.charAt(i))),true,true);advance(60);}});
            moments.put("Punkt",()->fx.punctuation('.',key("Period")));
            moments.put("Ausrufezeichen",()->fx.punctuation('!',key("Period")));
            moments.put("Fragezeichen",()->fx.punctuation('?',key("Period")));
            moments.put("Korrektur-Funke",()->fx.spark(key("Space")));
            moments.put("Senden (Lebendig)",()->fx.send(key("Enter"),false));
            moments.put("Senden (Verspielt)",()->fx.send(key("Enter"),true));
            moments.put("Löschen-Sog",()->fx.sog(key("Delete")));
            moments.put("Cursor-Spur",()->{View sp=key("Space");int[] at=new int[2];root.getLocationOnScreen(at);
                for(int i=0;i<8;i++){fx.trail(sp,at[0]+sp.getLeft()+sp.getWidth()*.7f-i*30);advance(40);}});
            for(Charakter.Trigger t:Charakter.Trigger.values())moments.put("Auslöser "+t.name().toLowerCase(Locale.ROOT),()->fx.trigger(t));
            moments.put("Meilenstein",()->fx.milestone(key("Space")));
            fx.clear();Bitmap base=shot();int[] basePx=new int[base.getWidth()*base.getHeight()];base.getPixels(basePx,0,base.getWidth(),0,0,base.getWidth(),base.getHeight());
            List<Bitmap> rows=new ArrayList<>();StringBuilder area=new StringBuilder();
            for(Map.Entry<String,Runnable> m:moments.entrySet()){
                fx.clear();fx.heat=null;m.getValue().run();long start=EffectLayer.now();List<Bitmap> frames=new ArrayList<>();
                area.append(id).append(" ").append(m.getKey()).append(":");
                for(int at:AT){long wait=start+at-EffectLayer.now();if(wait>0)advance(wait);Bitmap f=shot();frames.add(f);
                    int[] px=new int[basePx.length];f.getPixels(px,0,f.getWidth(),0,0,f.getWidth(),f.getHeight());int changed=0;for(int i=0;i<px.length;i++)if(px[i]!=basePx[i])changed++;
                    area.append(String.format(Locale.ROOT," %.2f%%",100.0*changed/px.length));}
                area.append("\n");
                int fw=W/2,fh=frames.get(0).getHeight()/2;Bitmap row=Bitmap.createBitmap(fw*AT.length+40,fh+56,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(row);c.drawColor(0xff101010);
                c.drawText(m.getKey()+"   ("+AT[0]+", "+AT[1]+", "+AT[2]+" ms)",8,40,label);
                for(int i=0;i<frames.size();i++)c.drawBitmap(Bitmap.createScaledBitmap(frames.get(i),fw,fh,true),i*(fw+20),56,null);
                rows.add(row);
                String name=id+"-"+m.getKey().replaceAll("[^A-Za-zäöüÄÖÜ]+","-").toLowerCase(Locale.ROOT);
                try(OutputStream o=new FileOutputStream(new File(out,name+".png"))){row.compress(Bitmap.CompressFormat.PNG,100,o);}
            }
            int h=0;for(Bitmap b:rows)h+=b.getHeight();Bitmap sheet=Bitmap.createBitmap(rows.get(0).getWidth(),h,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(sheet);int y=0;
            for(Bitmap b:rows){c.drawBitmap(b,0,y,null);y+=b.getHeight();}
            try(OutputStream o=new FileOutputStream(new File(out,id+"-effekte.png"))){sheet.compress(Bitmap.CompressFormat.PNG,100,o);}
            // Cost of a frame with the budget full: fast typing plus confetti and a period ring, drawn 200 times.
            fx.clear();rhythm=new Charakter.Rhythm();fx.heat=rhythm;
            for(int i=0;i<40;i++){rhythm.key(EffectLayer.now());fx.key(key("e"),true,true);}
            fx.trigger(Charakter.Trigger.CONFETTI);fx.punctuation('.',key("Period"));advance(100);
            Bitmap b=Bitmap.createBitmap(W,root.getHeight(),Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(b);
            for(int i=0;i<50;i++)fx.draw(canvas);
            long[] ns=new long[200];for(int i=0;i<ns.length;i++){long s=System.nanoTime();fx.draw(canvas);ns[i]=System.nanoTime()-s;}
            Arrays.sort(ns);timing.append(id).append(": layer draw median ").append(ns[100]/1000).append(" µs, p95 ").append(ns[190]/1000).append(" µs (full budget, desktop Skia)\n");
            timing.append(area);System.out.println("drawn "+id);
        }
        System.out.print(timing);
        try(Writer w=new FileWriter(new File(out,"timing.txt"))){w.write(timing.toString());}
    }
}
