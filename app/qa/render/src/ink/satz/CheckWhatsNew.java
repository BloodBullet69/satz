package ink.satz;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * "Neu in Satz" (WhatsNew, desktop check R): the file reads in both languages, a new installation shows nothing and
 * writes its version down, an update shows the news of the installed version once, an update that skipped versions
 * shows every one of them, a card not closed survives the next update, closing counts as read, and a downgrade shows nothing.
 *   SATZ_RENDER_CLASS=ink.satz.CheckWhatsNew render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class CheckWhatsNew {
    private Context c;private SharedPreferences prefs;private PackageInfo info;

    @Before public void setUp(){
        c=RuntimeEnvironment.getApplication();prefs=c.getSharedPreferences("preferences",0);prefs.edit().clear().commit();
        info=Shadows.shadowOf(c.getPackageManager()).getInternalMutablePackageInfo(c.getPackageName());
    }
    private void installed(long code,boolean updated){WhatsNew.installedCode=-1;info.setLongVersionCode(code);info.firstInstallTime=1000;info.lastUpdateTime=updated?2000:1000;}
    private static String names(List<WhatsNew.Version> list){StringBuilder s=new StringBuilder();for(WhatsNew.Version v:list)s.append(s.length()>0?",":"").append(v.name);return s.toString();}

    @Test public void fileReadsInBothLanguages(){
        List<WhatsNew.Version> all=WhatsNew.all(c);
        assertFalse("versions in the file",all.isEmpty());
        for(int i=1;i<all.size();i++)assertTrue("newest first",all.get(i-1).code>all.get(i).code);
        int majors=0;for(WhatsNew.Line l:all.get(0).lines)if(l.major){majors++;assertEquals("only something new is a main novelty",WhatsNew.NEW,l.kind);}
        assertTrue("main novelties are few (0..2) in the newest version: "+majors,majors<=2);
        for(WhatsNew.Version v:all){assertTrue(v.name+" 1..4 lines",v.lines.size()>=1&&v.lines.size()<=4);for(WhatsNew.Line l:v.lines)assertNotNull(v.name+" lead",l.lead);}
        String english=all.get(0).lines.get(0).lead;
        RuntimeEnvironment.setQualifiers("de");String german=WhatsNew.all(c).get(0).lines.get(0).lead;
        assertNotEquals("German and English differ",english,german);
    }
    @Test public void newInstallShowsNothingAndRemembers(){
        // Past the newest version in the file, so the next update has no block of its own (#347: 63 got one with 0.9.0).
        long fresh=WhatsNew.all(c).get(0).code+1;
        installed(fresh,false);
        assertTrue(WhatsNew.pending(c,prefs).isEmpty());
        assertEquals(fresh,prefs.getInt(WhatsNew.SEEN,0));
        installed(fresh+1,true);// a later update over it: nothing in the file for it, so nothing to show
        assertTrue(WhatsNew.pending(c,prefs).isEmpty());
    }
    @Test public void updateFromBeforeTheFeatureShowsOnlyTheInstalledVersion(){
        installed(62,true);
        assertEquals("0.8.12",names(WhatsNew.pending(c,prefs)));
        assertFalse("nothing written before the card is closed",prefs.contains(WhatsNew.SEEN));
        assertTrue(WhatsNew.unread(c,prefs));
        WhatsNew.markSeen(c,prefs);
        assertTrue(WhatsNew.pending(c,prefs).isEmpty());assertFalse(WhatsNew.unread(c,prefs));
    }
    /** #299: the first update's card was not closed (the window ended); the next update still shows it, beside the new one. */
    @Test public void unclosedFirstCardSurvivesTheNextUpdate(){
        installed(61,true);
        assertEquals("0.8.11",names(WhatsNew.pending(c,prefs)));
        assertFalse("not read before the card is closed",prefs.contains(WhatsNew.SEEN));
        installed(62,true);
        assertEquals("0.8.12,0.8.11",names(WhatsNew.pending(c,prefs)));
        WhatsNew.markSeen(c,prefs);
        assertTrue(WhatsNew.pending(c,prefs).isEmpty());assertFalse(WhatsNew.unread(c,prefs));
    }
    @Test public void skippedVersionsAllShow(){
        installed(62,true);prefs.edit().putInt(WhatsNew.SEEN,59).commit();
        assertEquals("0.8.12,0.8.11,0.8.10",names(WhatsNew.pending(c,prefs)));
    }
    @Test public void downgradeShowsNothing(){
        installed(60,true);prefs.edit().putInt(WhatsNew.SEEN,62).commit();
        assertTrue(WhatsNew.pending(c,prefs).isEmpty());assertFalse(WhatsNew.unread(c,prefs));
    }
    /** The keyboard's strip: the dot on Settings while the news are unread, gone once they were closed. Draws both strips to render.out. */
    @Test public void dotOnSettingsUntilRead()throws Exception{
        installed(62,true);prefs.edit().putInt(WhatsNew.SEEN,61).commit();
        FakeKeyStore.install();SatzIME ime=org.robolectric.Robolectric.buildService(SatzIME.class).create().get();android.view.View root=ime.onCreateInputView();
        android.app.Activity a=org.robolectric.Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        android.widget.FrameLayout host=new android.widget.FrameLayout(a);host.addView(root,new android.widget.FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        Style.Icon unread=settingsSign(ime,root,"unread");
        assertNotNull("Settings in the tools",unread);assertEquals(Style.NEWS_DOT,unread.badge);
        assertTrue(String.valueOf(unread.getContentDescription()).contains("Satz"));
        WhatsNew.markSeen(c,prefs);
        Style.Icon read=settingsSign(ime,root,"read");
        assertNotNull(read);assertEquals(0,read.badge);
    }
    private Style.Icon settingsSign(SatzIME ime,android.view.View root,String file)throws Exception{
        ime.onStartInputView(new android.view.inputmethod.EditorInfo(),false);ime.board.suggestions(new java.util.ArrayList<>());
        for(int i=0;i<6;i++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();root.measure(android.view.View.MeasureSpec.makeMeasureSpec(1079,android.view.View.MeasureSpec.EXACTLY),android.view.View.MeasureSpec.makeMeasureSpec(0,android.view.View.MeasureSpec.UNSPECIFIED));root.layout(0,0,1079,root.getMeasuredHeight());}
        android.view.ViewGroup strip=(android.view.ViewGroup)((android.view.ViewGroup)root).getChildAt(0);Style.Icon found=null;
        for(int i=0;i<strip.getChildCount();i++)if(KeyNames.id(strip.getChildAt(i)).equals("Settings"))found=(Style.Icon)strip.getChildAt(i);
        String out=System.getProperty("render.out","");
        if(!out.isEmpty()&&strip.getHeight()>0){
            android.graphics.Bitmap b=android.graphics.Bitmap.createBitmap(1079,strip.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);android.graphics.Canvas cv=new android.graphics.Canvas(b);cv.drawColor(android.graphics.Color.BLACK);strip.draw(cv);
            new java.io.File(out).mkdirs();try(java.io.OutputStream o=new java.io.FileOutputStream(new java.io.File(out,"strip-"+file+".png"))){b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,o);}
        }
        return found;
    }
}
