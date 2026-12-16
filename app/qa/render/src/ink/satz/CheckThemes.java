package ink.satz;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import org.json.*;
import java.util.*;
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
    /** Strip designs (StripStyle): black only where its text reads on the background, the capsule and the light key always show. */
    @Test public void stripStyles(){
        Context c=RuntimeEnvironment.getApplication();List<String> black=new ArrayList<>(),faint=new ArrayList<>();
        SharedPreferences p=c.getSharedPreferences("preferences",0);p.edit().clear().putString(StripStyle.TOOLS,"black").putString(StripStyle.WORDS,"black").commit();StripStyle s=StripStyle.of(p);
        for(KeyboardTheme.Design d:KeyboardTheme.all(c))for(KeyboardTheme.Accent a:d.palette.options.isEmpty()?Collections.singletonList(d.palette.accent):d.palette.options){
            KeyboardTheme.Look l=new KeyboardTheme.Look(d,a);
            if(s.back(true,l).equals("black")){
                for(int base:d.palette.background.colours())for(int fg:new int[]{l.stripText,l.stripMuted,l.stripPrimary})
                    assertTrue(d.id+"/"+a.id+" black strip reads",KeyboardTheme.contrast(fg,base)>=KeyboardTheme.TEXT);
                if(!black.contains(d.id))black.add(d.id);
            }else assertEquals(d.id+" falls back to the band","band",s.back(true,l));
            int base=d.palette.background.base();
            int capsule=KeyboardTheme.over(StripStyle.capsuleFill(l),base);
            for(int fg:new int[]{l.stripText,l.stripMuted,l.stripPrimary})assertTrue(d.id+"/"+a.id+" text reads in the capsule",KeyboardTheme.contrast(fg,capsule)>=KeyboardTheme.TEXT);
            if(KeyboardTheme.contrast(capsule,base)<StripStyle.CAPSULE_SHOWS){faint.add(d.id+"/"+a.id);assertNotEquals(d.id+" faint capsule gets an edge",0,StripStyle.capsuleEdge(l));}
            assertTrue(d.id+" light key stands out",KeyboardTheme.contrast(StripStyle.pill(l),base)>=KeyboardTheme.SIGN);
            assertTrue(d.id+" light key reads",KeyboardTheme.contrast(StripStyle.pillInk(l),StripStyle.pill(l))>=KeyboardTheme.TEXT);
        }
        assertTrue("satz-schwarz offers black",black.contains("satz-schwarz"));
        System.out.println("black strip in "+black.size()+" designs: "+black+"; capsule with an edge in "+faint);
        p.edit().clear().commit();
    }
    /** A design of one's own (KeyboardTheme.mix): every mix of background, key colours and form reads, with the wishes kept. */
    @Test public void everyMixReads(){
        Context c=RuntimeEnvironment.getApplication();List<KeyboardTheme.Design> all=KeyboardTheme.all(c);int mixes=0,plated=0;
        for(KeyboardTheme.Design back:all)for(KeyboardTheme.Design keys:all)for(KeyboardTheme.Design form:all){
            KeyboardTheme.Mix m=KeyboardTheme.mix(back,keys,form,keys.font,null);mixes++;if(m.anyPlated())plated++;
            String name=back.id+"+"+keys.id+"+"+form.id;
            assertNull(name,new KeyboardTheme.Look(m.design,m.accent).broken());
            assertNotSame("the wished form and colours are kept, not given up for the background's design: "+name,back.form,m.design.form);
            if(back==keys&&keys==form)assertFalse("a design mixed with itself needs no help: "+name,m.anyPlated());
        }
        // Every accent a mix is offered stands out; one that does not gives way to the background's own.
        for(KeyboardTheme.Design back:all)for(KeyboardTheme.Design other:all){
            KeyboardTheme.Mix m=KeyboardTheme.mix(back,back,back,back.font,other.palette.accent);
            assertNull(new KeyboardTheme.Look(m.design,m.accent).broken());
        }
        System.out.println("mixes "+mixes+", with plates "+plated);
    }
    /** The mixed design is what the keyboard shows once it is chosen; before the first change it is the chosen design itself. */
    @Test public void mixSetting(){
        Context c=RuntimeEnvironment.getApplication();SharedPreferences p=c.getSharedPreferences("preferences",0);p.edit().clear().putString("theme","tanne").commit();
        assertEquals("tanne",KeyboardTheme.mix(c,p).back.id);assertEquals("tanne",KeyboardTheme.shown(c,p).id);
        // With "follow the system" the mix starts from the design the keyboard shows, not from its stored partner.
        p.edit().putString("theme","satz-schwarz").putBoolean(KeyboardTheme.PREF_SYSTEM,true).commit();
        assertEquals(KeyboardTheme.shown(c,p).id,KeyboardTheme.mix(c,p).back.id);assertEquals("satz-hell",KeyboardTheme.mix(c,p).back.id);
        p.edit().remove(KeyboardTheme.PREF_SYSTEM).commit();
        p.edit().putString("theme",KeyboardTheme.CUSTOM).putString(KeyboardTheme.PREF_MIX_BACK,"duene").putString(KeyboardTheme.PREF_MIX_KEYS,"heimcomputer").putString(KeyboardTheme.PREF_MIX_FORM,"heimcomputer")
            .putString(KeyboardTheme.PREF_MIX_FONT,"mono").putString(KeyboardTheme.PREF_MIX_ACCENT,"duene").commit();
        KeyboardTheme.Look look=KeyboardTheme.current(c,p);
        assertEquals(KeyboardTheme.CUSTOM,look.design.id);assertEquals("mono",look.font.family);
        assertEquals(KeyboardTheme.design(c,"heimcomputer").palette.text[0],look.text(KeyboardTheme.Part.LETTER));
        assertEquals(KeyboardTheme.design(c,"duene").palette.stripText,look.stripText);
        // A design that is gone (an id no longer in the catalogue) falls back to the default instead of failing.
        p.edit().putString(KeyboardTheme.PREF_MIX_KEYS,"gibt-es-nicht").commit();assertNull(KeyboardTheme.current(c,p).broken());
    }
    /** Kept mixes (mixSaved): written and read back, a broken list or entry never fails, using one makes it the keyboard's design. */
    @Test public void keptMixes(){
        Context c=RuntimeEnvironment.getApplication();SharedPreferences p=c.getSharedPreferences("preferences",0);p.edit().clear().commit();
        assertTrue(KeyboardTheme.saved(p).isEmpty());
        p.edit().putString(KeyboardTheme.PREF_MIX_SAVED,"kein json").commit();assertTrue(KeyboardTheme.saved(p).isEmpty());
        p.edit().putString(KeyboardTheme.PREF_MIX_SAVED,"[7,{\"name\":\"\"},{\"name\":\"Rest\",\"back\":\"weg\"}]").commit();
        assertEquals(1,KeyboardTheme.saved(p).size());assertNull("a kept mix of designs that are gone still reads",new KeyboardTheme.Look(KeyboardTheme.mix(c,KeyboardTheme.saved(p).get(0)).design,KeyboardTheme.mix(c,KeyboardTheme.saved(p).get(0)).accent).broken());
        List<KeyboardTheme.Saved> list=new ArrayList<>();list.add(new KeyboardTheme.Saved("Sand","duene","heimcomputer","heimcomputer","mono","duene"));
        KeyboardTheme.keep(p,list);org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals("Sand",KeyboardTheme.saved(p).get(0).name);assertTrue(KeyboardTheme.saved(p).get(0).same(list.get(0)));
        KeyboardTheme.use(p,list.get(0));org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals(KeyboardTheme.CUSTOM,KeyboardTheme.shown(c,p).id);assertEquals("duene",KeyboardTheme.mix(c,p).back.id);
        assertTrue(KeyboardTheme.working(c,p,"").same(list.get(0)));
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
