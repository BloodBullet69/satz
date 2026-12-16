package ink.satz;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import org.json.JSONArray;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * The maintainer's finding of 2026-12-15 in the real keyboard service (Robolectric, desktop check R): what the strip offers after a
 * copy also lands in the clipboard history. Before, a clip copied while the keyboard was open in a field that only asks for
 * no suggestions (an address bar, a search, an e-mail field, a terminal) was dropped from the history, yet offered in the
 * next field; and a clip that came before the store was open was never taken in. What protects the copied content still
 * keeps it out: a password field, a field that asks not to learn, private mode. Synthetic text only.
 *   SATZ_RENDER_CLASS=ink.satz.CheckClipCapture render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckClipCapture {
    private SatzIME ime;private int id=100;
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private void open(){
        Vault.instance=null;FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();ime.onCreateInputView();
        for(int i=0;i<200&&!ime.vault().ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}idle();}
        assertTrue("vault ready",ime.vault().ready);ime.vault().clear("clips");
        // clear() marks everything up to now as removed (#296); a copy one millisecond later counts as new again.
        try{Thread.sleep(5);}catch(InterruptedException e){}
    }
    /** Shows the keyboard in a field of the given type and imeOptions. */
    private void field(int type,int options){
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,new BaseInputConnection(new View(ime),true));}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=type;e.imeOptions=options;e.packageName="org.example";e.fieldId=++id;
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();
    }
    private void hide(){ime.onFinishInputView(true);ime.onFinishInput();idle();}
    private static final int MESSAGE=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE;
    /** Copies text as the system would, with the wall-clock time stamp a device sets, and tells the keyboard as its listener would. */
    private void copy(String text){
        ClipboardManager board=(ClipboardManager)RuntimeEnvironment.getApplication().getSystemService(Context.CLIPBOARD_SERVICE);
        board.setPrimaryClip(ClipData.newPlainText("synthetic",text));
        try{android.content.ClipDescription.class.getMethod("setTimestamp",long.class).invoke(board.getPrimaryClip().getDescription(),System.currentTimeMillis());}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        ime.captureClip();idle();
    }
    private boolean kept(String text){JSONArray a=ime.vault().list("clips");for(int i=0;i<a.length();i++)if(a.optJSONObject(i).optString("text").equals(text))return true;return false;}
    /** Copies in a field of this type, then opens a message field: the strip's offer and the history must agree. */
    private void copiedIn(String what,int type,int options,String text,boolean expectKept){
        field(type,options);copy(text);hide();field(MESSAGE,0);
        String offer=ime.clipOffer();
        assertEquals(what+": in the history",expectKept,kept(text));
        // The offer is for pasting right away and keeps nothing; only the history is bound by the protection.
        if(expectKept)assertEquals(what+": offered in the next field",text,offer);
        hide();
    }

    @Test public void copiedInUnprotectedFieldsLandsInHistory(){
        open();
        copiedIn("address bar",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI,0,"https://example.org/seite/eins",true);
        copiedIn("search",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,EditorInfo.IME_ACTION_SEARCH,"Suchbegriff aus der Seite",true);
        copiedIn("e-mail field",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,0,"jemand@example.org",true);
        copiedIn("terminal",InputType.TYPE_NULL,0,"ls -la /tmp",true);
        copiedIn("number field",InputType.TYPE_CLASS_NUMBER,0,"Rechnung 12 Euro",true);
        copiedIn("message",MESSAGE,0,"Ganz normaler Satz.",true);
    }
    @Test public void protectedContentStaysOut(){
        open();
        copiedIn("password",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0,"geheimesWort1",false);
        copiedIn("asks not to learn",MESSAGE,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,"Text aus dem Inkognito-Tab",false);
        ime.getSharedPreferences("preferences",Context.MODE_PRIVATE).edit().putBoolean("private",true).commit();
        field(MESSAGE,0);copy("Text im Privatmodus");
        assertFalse("private mode",kept("Text im Privatmodus"));
        ime.getSharedPreferences("preferences",Context.MODE_PRIVATE).edit().putBoolean("private",false).commit();hide();
    }
    /** Review of #504: a field opened in private mode, private mode then turned off in it: later copies land in the history again. */
    @Test public void privateTurnedOffInTheFieldTakesCopiesAgain(){
        open();ime.getSharedPreferences("preferences",Context.MODE_PRIVATE).edit().putBoolean("private",true).commit();
        field(MESSAGE,0);copy("Noch privat");assertFalse("private mode",kept("Noch privat"));
        ime.privacy();idle();assertFalse(ime.privateMode);
        copy("Wieder normal");assertTrue("private mode off in the same field",kept("Wieder normal"));
        ime.privacy();idle();copy("Wieder privat");assertFalse("on again by a tap",kept("Wieder privat"));
        ime.privacy();idle();hide();
    }
    /** #564: a field known as a password only by its hint protects copies also while the keyboard is hidden in it; the next ordinary field takes them again. */
    @Test public void hintPasswordFieldWithKeyboardHiddenStaysOut(){
        open();
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,new BaseInputConnection(new View(ime),true));}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT;e.hintText="Passwort";e.packageName="org.example";e.fieldId=++id;
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();
        copy("Synthetisch sichtbar");assertFalse("keyboard shown",kept("Synthetisch sichtbar"));
        ime.onFinishInputView(false);idle();copy("Synthetisch versteckt");
        assertFalse("keyboard hidden in the same field",kept("Synthetisch versteckt"));
        ime.onFinishInput();idle();copy("Synthetisch auf dem Startbildschirm");
        assertTrue("field left, no new field yet (review)",kept("Synthetisch auf dem Startbildschirm"));
        field(MESSAGE,0);copy("Wieder ein normales Feld");
        assertTrue("next ordinary field",kept("Wieder ein normales Feld"));hide();
    }
    @Test public void hiddenKeyboardStillTakesCopies(){
        open();field(MESSAGE,0);hide();copy("Kopiert ohne Tastatur");
        assertTrue("copied with the keyboard hidden",kept("Kopiert ohne Tastatur"));
    }
    @Test public void clipBeforeStoreIsOpenIsTakenInLater()throws Exception{
        open();hide();
        // The store opens in the background after the keyboard's process starts; a copy can come first.
        java.lang.reflect.Field ready=Vault.class.getDeclaredField("ready");ready.setAccessible(true);ready.setBoolean(ime.vault(),false);
        copy("Frisch nach dem Start");
        ready.setBoolean(ime.vault(),true);
        java.lang.reflect.Method signal=Vault.class.getDeclaredMethod("signal");signal.setAccessible(true);signal.invoke(ime.vault());idle();
        assertTrue("taken in once the store is open",kept("Frisch nach dem Start"));
    }
    /** A clip from a protected field, copied before the store is open, stays out after a change of field and once the store opens. */
    @Test public void protectedOriginStaysOutWhenStoreOpensLate()throws Exception{
        open();
        java.lang.reflect.Field ready=Vault.class.getDeclaredField("ready");ready.setAccessible(true);ready.setBoolean(ime.vault(),false);
        field(MESSAGE,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);copy("Synthetisch geschützt");hide();
        field(MESSAGE,0);ime.captureClip();
        ready.setBoolean(ime.vault(),true);
        java.lang.reflect.Method signal=Vault.class.getDeclaredMethod("signal");signal.setAccessible(true);signal.invoke(ime.vault());idle();
        ime.captureClip();idle();
        assertFalse("protected origin stays out after a field change and a late store",kept("Synthetisch geschützt"));
        hide();
    }
    /** A clip the system marks as sensitive stays out of the history, also when copied in an ordinary field. */
    @Test public void sensitiveClipStaysOut()throws Exception{
        open();field(MESSAGE,0);
        ClipboardManager board=(ClipboardManager)RuntimeEnvironment.getApplication().getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip=ClipData.newPlainText("synthetic","SynthetischSensibel");
        android.os.PersistableBundle extras=new android.os.PersistableBundle();extras.putBoolean("android.content.extra.IS_SENSITIVE",true);clip.getDescription().setExtras(extras);
        board.setPrimaryClip(clip);
        android.content.ClipDescription.class.getMethod("setTimestamp",long.class).invoke(board.getPrimaryClip().getDescription(),System.currentTimeMillis());
        assertTrue("extra arrives",board.getPrimaryClip().getDescription().getExtras()!=null&&board.getPrimaryClip().getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE"));
        ime.captureClip();idle();
        assertFalse("sensitive clip not in the history",kept("SynthetischSensibel"));
        assertNull("not offered as text in an ordinary field",ime.clipOffer());
        hide();
    }
}
