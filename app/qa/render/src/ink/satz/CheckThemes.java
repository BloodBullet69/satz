package ink.satz;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Keyboard designs as the app reads them (evidence level R): every design of catalog.json loads in Java and passes the
 * contrast rules for each of its accents (the same rules as tools/themes.py), satz-schwarz is the built-in keyboard of
 * 0.8.5 value for value, the old accent setting maps to its option, and a pair follows the system's dark mode.
 * Run: SATZ_RENDER_CLASS=ink.satz.CheckThemes render.sh empty x /tmp/x
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckThemes {
    @Test public void catalogue()throws Exception{
        Context c=RuntimeEnvironment.getApplication();
        JSONArray order=new JSONObject(read(c,"themes/catalog.json")).getJSONArray("order");
        assertEquals("every design of the catalogue loads",order.length(),KeyboardTheme.all(c).size());
        for(int i=0;i<order.length();i++){
            KeyboardTheme.Design d=KeyboardTheme.all(c).get(i);
            assertEquals(order.getString(i),d.id);assertNull(d.id+" readable",KeyboardTheme.readable(d));
            KeyboardTheme.Design again=KeyboardTheme.parse(new JSONObject(read(c,"themes/"+d.id+".json")));assertEquals(d.id,again.id);
        }
        System.out.println("designs "+KeyboardTheme.all(c).size()+", all readable");
    }
    @Test public void originalIsBuiltIn()throws Exception{
        Context c=RuntimeEnvironment.getApplication();
        KeyboardTheme.Look file=new KeyboardTheme.Look(KeyboardTheme.design(c,"satz-schwarz"),KeyboardTheme.design(c,"satz-schwarz").palette.options.get(0));
        KeyboardTheme.Design b=KeyboardTheme.builtIn();KeyboardTheme.Look code=new KeyboardTheme.Look(b,b.palette.options.get(0));
        for(KeyboardTheme.Part p:KeyboardTheme.Part.values()){
            assertEquals(p+" text",code.text(p),file.text(p));assertEquals(p+" fill",code.fill(p),file.fill(p));assertEquals(p+" paints",code.paintsFill(p),file.paintsFill(p));
            assertEquals(p+" border",code.border(p),file.border(p));assertEquals(p+" edge",code.edge(p),file.edge(p));
            assertEquals(p+" inset x",code.insetX(p),file.insetX(p),0);assertEquals(p+" inset y",code.insetY(p),file.insetY(p),0);assertEquals(p+" radius",code.radius(p),file.radius(p),0);
        }
        int[] a={code.hint,code.active,code.stripFill,code.stripText,code.stripMuted,code.stripPrimary,code.popupFill,code.popupText,code.panelKey,code.panelControl,code.panelText,code.panelMuted,code.pressed,code.onAccent,code.accentColor};
        int[] f={file.hint,file.active,file.stripFill,file.stripText,file.stripMuted,file.stripPrimary,file.popupFill,file.popupText,file.panelKey,file.panelControl,file.panelText,file.panelMuted,file.pressed,file.onAccent,file.accentColor};
        assertArrayEquals(a,f);assertEquals(Style.BLACK,file.p.background.base());assertNull(file.typeface(c));assertEquals(1f,file.scale(),0);
        assertArrayEquals(Style.VOICE_FILL,file.voiceFill());assertEquals(Style.VOICE_EDGE,file.voiceEdge());assertEquals(Style.VOICE_INK,file.voiceInk());
    }
    @Test public void settings(){
        Context c=RuntimeEnvironment.getApplication();SharedPreferences p=c.getSharedPreferences("preferences",0);p.edit().clear().commit();
        assertEquals("satz-schwarz",KeyboardTheme.shown(c,p).id);
        p.edit().putInt("accent",0xffd0bfee).commit();assertEquals("old accent setting keeps its colour","lavender",KeyboardTheme.current(c,p).accent.id);
        p.edit().putString("theme","no-such-design").commit();assertEquals("unknown design falls back","satz-schwarz",KeyboardTheme.shown(c,p).id);
        p.edit().putString("theme","satz-schwarz").putBoolean("themeSystem",true).commit();
        RuntimeEnvironment.setQualifiers("+notnight");assertEquals("light system shows the light side","satz-hell",KeyboardTheme.shown(c,p).id);
        RuntimeEnvironment.setQualifiers("+night");assertEquals("dark system shows the dark side","satz-schwarz",KeyboardTheme.shown(c,p).id);
        p.edit().putString("theme","glut").commit();assertEquals("a design without pair stays","glut",KeyboardTheme.shown(c,p).id);
    }
    @Test public void accentPicker(){
        Context c=RuntimeEnvironment.getApplication();
        for(KeyboardTheme.Design d:KeyboardTheme.all(c))for(KeyboardTheme.Accent a:d.palette.options){
            KeyboardTheme.Look l=new KeyboardTheme.Look(d,a);int popup=KeyboardTheme.over(l.popupFill,d.palette.background.base());
            assertTrue(d.id+"/"+a.id+" chosen sign stands out",KeyboardTheme.contrast(l.chosenFill,popup)>=KeyboardTheme.SIGN);
            assertTrue(d.id+"/"+a.id+" chosen sign reads",KeyboardTheme.contrast(l.chosenText,l.chosenFill)>=KeyboardTheme.TEXT);
        }
        KeyboardTheme.Design b=KeyboardTheme.builtIn();KeyboardTheme.Look o=new KeyboardTheme.Look(b,b.palette.options.get(0));
        assertEquals("0.8.5 keeps the accent",o.accentColor,o.chosenFill);assertEquals(o.onAccent,o.chosenText);
    }
    @Test public void partnerFollows(){
        Context c=RuntimeEnvironment.getApplication();
        RuntimeEnvironment.setQualifiers("+notnight");
        assertTrue(KeyboardTheme.follows(c,KeyboardTheme.design(c,"satz-hell")));assertFalse(KeyboardTheme.follows(c,KeyboardTheme.design(c,"satz-schwarz")));
    }
    private static String read(Context c,String path)throws IOException{
        try(InputStream in=c.getAssets().open(path)){ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))>0)o.write(b,0,n);return o.toString("UTF-8");}
    }
}
