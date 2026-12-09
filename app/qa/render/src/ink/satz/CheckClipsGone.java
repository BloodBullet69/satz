package ink.satz;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import org.json.JSONArray;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * #296 in the real keyboard service (Robolectric, desktop check R): a clip removed from the history, by clearing it or by
 * deleting its entry, does not come back when the keyboard restarts while the system clipboard still holds it; a new copy
 * is taken in as before. The restart is a new Vault read from its file and a new service. Synthetic text only.
 *   SATZ_RENDER_CLASS=ink.satz.CheckClipsGone render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckClipsGone {
    private SatzIME ime;
    private SatzIME start(){
        FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();ime.onCreateInputView();
        for(int i=0;i<200&&!ime.vault().ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
        assertTrue("vault ready",ime.vault().ready);return ime;
    }
    /** A restart of the keyboard: the store is written, then read again from its file by a new service. */
    private void restart()throws Exception{
        Vault old=ime.vault();ime.onDestroy();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        java.lang.reflect.Field f=Vault.class.getDeclaredField("io");f.setAccessible(true);
        java.util.concurrent.ExecutorService io=(java.util.concurrent.ExecutorService)f.get(old);io.shutdown();assertTrue("written",io.awaitTermination(5,java.util.concurrent.TimeUnit.SECONDS));
        Vault.instance=null;start();
    }
    /** Copies text as the system would, with the time stamp the system sets (hidden API, set by reflection). */
    private static void copy(String text,long time)throws Exception{
        ClipboardManager board=(ClipboardManager)RuntimeEnvironment.getApplication().getSystemService(Context.CLIPBOARD_SERVICE);
        board.setPrimaryClip(ClipData.newPlainText("synthetic",text));
        // Robolectric stamps the clip with its own clock; the wall-clock time a device would set goes on afterwards.
        android.content.ClipDescription.class.getMethod("setTimestamp",long.class).invoke(board.getPrimaryClip().getDescription(),time);
        assertEquals(time,board.getPrimaryClip().getDescription().getTimestamp());
    }
    private boolean kept(String text){JSONArray a=ime.vault().list("clips");for(int i=0;i<a.length();i++)if(a.optJSONObject(i).optString("text").equals(text))return true;return false;}
    private int index(String text){JSONArray a=ime.vault().list("clips");for(int i=0;i<a.length();i++)if(a.optJSONObject(i).optString("text").equals(text))return i;return -1;}

    @Test public void clearedClipStaysGoneAfterRestart()throws Exception{
        Vault.instance=null;start();copy("Test-Notiz",System.currentTimeMillis()-1000);ime.captureClip();
        assertTrue("taken in",kept("Test-Notiz"));
        ime.vault().clear("clips");ime.captureClip();
        assertFalse("gone in the same service",kept("Test-Notiz"));
        restart();ime.captureClip();
        assertFalse("gone after a restart with the same system clip",kept("Test-Notiz"));
        Thread.sleep(5);copy("Neue Notiz",System.currentTimeMillis());ime.captureClip();
        assertTrue("a new copy is taken in",kept("Neue Notiz"));
    }
    @Test public void deletedEntryStaysGoneAfterRestart()throws Exception{
        Vault.instance=null;start();assertEquals("fresh store",0,ime.vault().list("clips").length());
        copy("Erste Notiz",System.currentTimeMillis()-2000);ime.captureClip();
        copy("Zweite Notiz",System.currentTimeMillis()-1000);ime.captureClip();
        assertTrue(kept("Erste Notiz")&&kept("Zweite Notiz"));
        ime.vault().remove("clips",index("Zweite Notiz"));
        restart();ime.captureClip();
        assertFalse("deleted entry gone after a restart",kept("Zweite Notiz"));
        assertTrue("the other entry stays",kept("Erste Notiz"));
        Thread.sleep(5);copy("Zweite Notiz",System.currentTimeMillis());ime.captureClip();
        assertTrue("copied again, it is taken in again",kept("Zweite Notiz"));
    }
}
