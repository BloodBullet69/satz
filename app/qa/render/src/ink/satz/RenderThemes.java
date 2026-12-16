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
 * The keyboard in each design (Design Stufe 2), drawn by Board itself: letters with sample suggestions, Shift on,
 * symbols, number pad, emoji, clipboard with two invented clips, cursor panel. One sheet per design, <id>.png, plus
 * one image per state (<id>-<state>.png) for pixel comparisons against a baseline commit. Desktop check (R).
 *   SATZ_RENDER_CLASS=ink.satz.RenderThemes render.sh x x <out> [-Drender.themes=satz-schwarz,glut] [-Drender.font=1.3]
 *     [-Drender.screen=w891dp-h411dp-land-420dpi -Drender.width=2340] for landscape
 * Without render.themes it draws every design of the catalogue. On a commit before designs the setting is ignored
 * and every sheet shows the keyboard of that commit.
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderThemes {
    private static final int W=Integer.parseInt(System.getProperty("render.width","1080"));
    private static void lay(View root){
        for(int i=0;i<8;i++){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();root.measure(View.MeasureSpec.makeMeasureSpec(W,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,W,root.getMeasuredHeight());}
    }
    private static Bitmap shot(View root){
        lay(root);Bitmap b=Bitmap.createBitmap(W,Math.max(1,root.getHeight()),Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(Color.MAGENTA);root.draw(c);return b;
    }
    @Test public void themes()throws Exception{
        RuntimeEnvironment.setQualifiers(System.getProperty("render.screen","w411dp-h891dp-420dpi"));
        RuntimeEnvironment.setFontScale(Float.parseFloat(System.getProperty("render.font","1.0")));
        FakeKeyStore.install();
        SatzIME ime=Robolectric.buildService(SatzIME.class).create().get();
        SharedPreferences prefs=ime.getSharedPreferences("preferences",0);prefs.edit().putBoolean("clips",true).commit();
        // -Drender.strip=classic: the strip as up to 0.10.2 (preset Classic), for the pixel comparison with older commits.
        if(System.getProperty("render.strip","").equals("classic"))prefs.edit().putString("stripToolsBack","band").putString("stripWordsBack","band").putString("stripLine","off").putString("stripLead","accent").putString("voiceKey","classic").putString("stripStyle","classic").commit();
        // -Drender.accent=<id>: the accent option to draw, for designs that offer a choice.
        if(!System.getProperty("render.accent","").isEmpty())prefs.edit().putString("themeAccent",System.getProperty("render.accent")).commit();
        long now=System.currentTimeMillis();
        ime.vault().clip("Treffen wir uns um halb acht am Bahnhof?",now-3600_000L);ime.vault().clip("satz.example/rezept",now-60_000L);
        View root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        FrameLayout host=new FrameLayout(a);host.addView(root,new FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        List<String> ids=new ArrayList<>();String wanted=System.getProperty("render.themes","");
        if(!wanted.isEmpty())ids.addAll(Arrays.asList(wanted.split(",")));
        else{org.json.JSONArray order=new org.json.JSONObject(read(ime,"themes/catalog.json")).getJSONArray("order");for(int i=0;i<order.length();i++)ids.add(order.getString(i));}
        File out=new File(System.getProperty("render.out","out"));out.mkdirs();
        String[] states={"letters","shift","symbols","numbers","emoji","clipboard","cursor"};
        for(String id:ids){
            // A mix is written "name=Hintergrund+Tasten+Form+Schrift+Akzent" (ids of designs): the design of one's own.
            if(id.contains("=")){String[] m=id.substring(id.indexOf('=')+1).split("\\+");id=id.substring(0,id.indexOf('='));
                prefs.edit().putString("theme","eigenes").putString("mixBackground",m[0]).putString("mixKeys",m[1]).putString("mixForm",m[2]).putString("mixFont",m[3]).putString("mixAccent",m[4]).commit();
            }else
            prefs.edit().putString("theme",id).commit();
            List<Bitmap> shots=new ArrayList<>();
            for(String state:states){
                ime.board.reset();ime.symbols=false;ime.numeric=false;ime.shift=false;ime.locked=false;
                switch(state){
                case "shift":ime.shift=true;break;
                case "symbols":ime.symbols=true;break;
                case "numbers":ime.numeric=true;break;
                case "emoji":ime.board.open("Emoji");for(int i=0;i<200&&ime.emojis==null&&!ime.emojiFailed;i++){Thread.sleep(20);org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}break;
                case "clipboard":ime.board.open("Clipboard");break;
                case "cursor":ime.board.open("Cursor");break;
                default:
                }
                if(state.equals("letters")||state.equals("shift")||state.equals("symbols")||state.equals("numbers"))ime.board.render();
                if(state.equals("letters")||state.equals("shift"))ime.board.suggestions(Arrays.asList("unterwegs","unter","unterwegs."));
                Bitmap b=shot(root);shots.add(b);
                try(OutputStream o=new FileOutputStream(new File(out,id+"-"+state+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,o);}
            }
            int h=0;for(Bitmap b:shots)h+=b.getHeight()+16;
            Bitmap sheet=Bitmap.createBitmap(W,h,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(sheet);c.drawColor(0xff101010);int y=0;
            for(Bitmap b:shots){c.drawBitmap(b,0,y,null);y+=b.getHeight()+16;}
            try(OutputStream o=new FileOutputStream(new File(out,id+".png"))){sheet.compress(Bitmap.CompressFormat.PNG,100,o);}
            System.out.println("drawn "+id);
        }
    }
    private static String read(android.content.Context c,String path)throws IOException{
        try(InputStream in=c.getAssets().open(path)){ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))>0)o.write(b,0,n);return o.toString("UTF-8");}
    }
}
