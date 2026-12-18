package ink.satz;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Fixes of the external QA round for 0.11.5 in the real keyboard service (R), each with a counter-check; synthetic text only:
 * #566 a password known by its hint learns and suggests nothing, #563 Undo after private input went off in the same field,
 * #562 a decomposed accent at the cursor, #561 a held strip word after the cursor moved, #565 the copy pill keeps its touch
 * while words arrive, #560 the own design keeps the type size of its form, #559 the dictation model's recovery keeps an intact
 * copy while it cannot be moved in place.
 *   SATZ_RENDER_CLASS=ink.satz.CheckFixes0115 render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckFixes0115 {
    private SatzIME ime;private View root;private Field ic;private int s0,s1,id;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
    }
    private static final int TEXT=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private static void wait(int ms){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms));}
    private void open(){
        Vault.instance=null;FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        android.widget.FrameLayout host=new android.widget.FrameLayout(a);host.addView(root,new android.widget.FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        for(int i=0;i<200&&!ime.vault().ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}idle();}
    }
    private void field(String initial){field(initial,initial.length(),TEXT,null);}
    private void field(String initial,int cursor,int type,String hint){
        ime.board.reset();
        ic=new Field(new View(ime));ic.text.append(initial);Selection.setSelection(ic.text,cursor);
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=type;e.packageName="org.example";e.fieldId=++id;e.hintText=hint;
        e.initialSelStart=cursor;e.initialSelEnd=cursor;e.setInitialSurroundingText(initial);
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mInputEditorInfo");f.setAccessible(true);f.set(ime,e);}
        catch(ReflectiveOperationException x){throw new AssertionError(x);}
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();s0=s1=cursor;report();layout();
    }
    private void report(){
        int a=Selection.getSelectionStart(ic.text),b=Selection.getSelectionEnd(ic.text);
        ime.onUpdateSelection(s0,s1,a,b,BaseInputConnection.getComposingSpanStart(ic.text),BaseInputConnection.getComposingSpanEnd(ic.text));s0=a;s1=b;idle();
    }
    private void layout(){for(int i=0;i<3;i++){idle();root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,1080,root.getMeasuredHeight());}}
    private void type(String keys){
        for(int i=0;i<keys.length();i++){char c=keys.charAt(i);if(Character.isLetter(c))ime.letter(String.valueOf(c),null);else ime.separator(String.valueOf(c));report();}
    }
    private String text(){return ic.text.toString();}
    private ViewGroup strip(){return (ViewGroup)((ViewGroup)root).getChildAt(0);}
    private static View named(ViewGroup g,String name){for(int i=0;i<g.getChildCount();i++){View v=g.getChildAt(i);if(KeyNames.id(v).equals(name))return v;if(v instanceof ViewGroup){View f=named((ViewGroup)v,name);if(f!=null)return f;}}return null;}
    private static void touch(View v,int action,long down,long at){MotionEvent e=MotionEvent.obtain(down,at,action,v.getWidth()/2f,v.getHeight()/2f,0);v.dispatchTouchEvent(e);e.recycle();}
    /** A touch as the window delivers it: through the keyboard's root to whatever view is there now (a rebuilt strip gets the
     *  release in its new view, and the old one a cancel, as on a device). */
    private void press(int[] at,int action,long down,long time){MotionEvent e=MotionEvent.obtain(down,time,action,at[0],at[1],0);root.dispatchTouchEvent(e);e.recycle();}
    private int[] centre(View v){int[] r=new int[2],p=new int[2];v.getLocationInWindow(p);root.getLocationInWindow(r);return new int[]{p[0]-r[0]+v.getWidth()/2,p[1]-r[1]+v.getHeight()/2};}
    private void copy(String t){
        ClipboardManager b=(ClipboardManager)RuntimeEnvironment.getApplication().getSystemService(Context.CLIPBOARD_SERVICE);
        b.setPrimaryClip(ClipData.newPlainText("synthetic",t));
        try{android.content.ClipDescription.class.getMethod("setTimestamp",long.class).invoke(b.getPrimaryClip().getDescription(),System.currentTimeMillis());}catch(ReflectiveOperationException e){throw new AssertionError(e);}
        idle();
    }
    private boolean learned(String word){return ime.vault().list("learn").toString().toLowerCase(java.util.Locale.ROOT).contains("\""+word+"\"");}

    // ---- #566 ----
    @Test public void hintPasswordLearnsAndSuggestsNothing(){
        open();
        for(String hint:new String[]{"Passwort","Password","Kennwort","PIN"}){
            field("",0,InputType.TYPE_CLASS_TEXT,hint);
            assertTrue(hint+": restricted",ime.secret());assertFalse(hint+": no optional suggestions",ime.optionalFieldSuggestions);
            type("hallo welt ");
            assertFalse(hint+": nothing learned",learned("hallo"));
            assertNull(hint+": no word in the strip",named(strip(),"Suggest hallo"));
        }
        // An e-mail field with a password hint learns no entry either (QA of #566); a plain e-mail field still does.
        field("",0,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,"Passwort");assertFalse("no entry learning",ime.learnsEntries());
        field("",0,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,"E-Mail");assertTrue("e-mail field learns entries",ime.learnsEntries());
        // Counter-check: an ordinary field afterwards learns as before.
        field("");assertFalse(ime.secret());type("hallo welt ");
        assertTrue("ordinary field learns",learned("hallo"));
    }

    // ---- #563 ----
    @Test public void undoComesBackAfterPrivateGoesOff(){
        open();field("");
        ime.privacy();idle();assertTrue(ime.privateMode);
        ime.privacy();idle();assertFalse(ime.privateMode);
        type("a ");assertEquals("a ",text().toLowerCase());
        assertTrue("new writing can be undone in the same field",ime.canUndo());
        ime.undoEdit(false);report();assertEquals("",text());
    }
    @Test public void privateWritingStaysOutOfTheHistory(){
        open();field("");type("eins ");
        ime.privacy();idle();type("zwei ");assertFalse("nothing while private",ime.canUndo());
        ime.privacy();idle();assertFalse("what came before stays gone",ime.canUndo());
        type("drei ");assertTrue(ime.canUndo());ime.undoEdit(false);report();
        assertEquals("only the new step goes","eins zwei ",text().toLowerCase());
    }

    // ---- #562 ----
    @Test public void decomposedAccentAtTheCursorIsPartOfTheWord(){
        open();
        String decomposed="Wir waren im Café.",composed="Wir waren im Café.";
        field(composed,composed.length()-1,TEXT,null);assertTrue("composed: inside the word",ime.midword);
        field(decomposed,decomposed.length()-1,TEXT,null);assertTrue("decomposed: inside the word as well",ime.midword);
        assertEquals("a next word keeps its space"," ",SatzIME.gapBefore("Café"));
        // Counter-check: after the full stop the cursor is outside any word.
        field(decomposed,decomposed.length(),TEXT,null);assertFalse(ime.midword);
        // Counter-check (review): the presentation sign of an emoji is no word (❤️, 1️⃣); the strip stays as after any emoji.
        for(String emoji:new String[]{"Super \u2764\uFE0F","Platz 1\uFE0F\u20E3"}){field(emoji);assertFalse(emoji+": not inside a word",ime.midword);}
        assertEquals("no space forced after an emoji sign","",SatzIME.gapBefore("\uFE0F"));
    }

    // ---- #561 ----
    @Test public void heldWordIsDroppedWhenTheCursorMoved(){
        open();String t="Wir fahren morgen nach Hause. ";
        field(t);ime.board.suggestions(Arrays.asList("Ich","Wir","Das"));layout();
        View ich=named(strip(),"Suggest Ich");assertNotNull(ich);
        long d=android.os.SystemClock.uptimeMillis();touch(ich,MotionEvent.ACTION_DOWN,d,d);
        Selection.setSelection(ic.text,4,10);report(); // "fahren" selected before the finger lifts
        touch(ich,MotionEvent.ACTION_UP,d,d+5);wait(5);
        assertEquals("nothing written at the new selection",t,text());
        field(t);ime.board.suggestions(Arrays.asList("Ich","Wir","Das"));layout();ich=named(strip(),"Suggest Ich");
        d=android.os.SystemClock.uptimeMillis();touch(ich,MotionEvent.ACTION_DOWN,d,d);
        Selection.setSelection(ic.text,8);report(); // the cursor inside "fahren"
        touch(ich,MotionEvent.ACTION_UP,d,d+5);wait(5);
        assertEquals("nothing written inside the word",t,text());
        // Counter-check: an ordinary tap writes the word.
        field(t);ime.board.suggestions(Arrays.asList("Ich","Wir","Das"));layout();ich=named(strip(),"Suggest Ich");
        d=android.os.SystemClock.uptimeMillis();touch(ich,MotionEvent.ACTION_DOWN,d,d);touch(ich,MotionEvent.ACTION_UP,d,d+60);wait(5);
        assertTrue("an ordinary tap writes it: "+text(),text().startsWith(t+"Ich"));
    }

    // ---- #565 ----
    @Test public void pillKeepsItsTouchWhileWordsArrive()throws Exception{
        open();
        copy("Synthetisch kurz");field("Hier ");View pill=named(strip(),"Paste copied text");assertNotNull(pill);int[] at=centre(pill);
        long d=android.os.SystemClock.uptimeMillis();press(at,MotionEvent.ACTION_DOWN,d,d);
        ime.board.suggestions(Arrays.asList("ist","war","kommt"));layout();
        press(at,MotionEvent.ACTION_UP,d,d+60);for(int i=0;i<3;i++){wait(400);layout();}
        assertEquals("a short tap pastes once","Hier Synthetisch kurz",text());
        Thread.sleep(5);copy("Synthetisch lang");field("Hier ");pill=named(strip(),"Paste copied text");at=centre(pill);
        d=android.os.SystemClock.uptimeMillis();press(at,MotionEvent.ACTION_DOWN,d,d);
        ime.board.suggestions(Arrays.asList("ist","war","kommt"));layout();
        press(at,MotionEvent.ACTION_UP,d,d+android.view.ViewConfiguration.getLongPressTimeout()+200);for(int i=0;i<3;i++){wait(400);layout();}
        assertEquals("a long press writes nothing","Hier ",text());assertNull("and puts it away",named(strip(),"Paste copied text"));
        assertNotNull("the words that came meanwhile show",named(strip(),"Suggest ist"));
        // The cursor moves while the finger is down (QA of #565): the words wait, but nothing is pasted at the new place.
        Thread.sleep(5);copy("Synthetisch verschoben");field("Hier und dort ");pill=named(strip(),"Paste copied text");at=centre(pill);
        d=android.os.SystemClock.uptimeMillis();press(at,MotionEvent.ACTION_DOWN,d,d);
        Selection.setSelection(ic.text,2);report();ime.board.suggestions(Arrays.asList("ist","war","kommt"));layout();
        press(at,MotionEvent.ACTION_UP,d,d+60);for(int i=0;i<3;i++){wait(400);layout();}
        assertEquals("nothing pasted at the moved cursor","Hier und dort ",text());
        // Counter-check: another field while the finger is down drops the old touch.
        Thread.sleep(5);copy("Synthetisch Wechsel");field("Hier ");pill=named(strip(),"Paste copied text");at=centre(pill);
        d=android.os.SystemClock.uptimeMillis();press(at,MotionEvent.ACTION_DOWN,d,d);
        field("Dort ");press(at,MotionEvent.ACTION_UP,d,d+60);for(int i=0;i<3;i++){wait(400);layout();}
        assertEquals("nothing pasted after the field changed","Dort ",text());
    }

    // ---- phone finding 16.12.: a pill put away or used came back after leaving the field ----
    @Test public void pillPutAwayOrUsedStaysAway()throws Exception{
        open();
        copy("Synthetisch A");field("Hier ");named(strip(),"Paste copied text").performClick();layout();
        ime.onFinishInputView(true);ime.onFinishInput();idle();
        field("Hier ");assertNull("used: same field reopened",named(strip(),"Paste copied text"));
        field("");assertNull("used: other field",named(strip(),"Paste copied text"));
        Thread.sleep(5);copy("Synthetisch B");field("Hier ");named(strip(),"Paste copied text").performLongClick();layout();
        assertNull("put away",named(strip(),"Paste copied text"));
        ime.onFinishInputView(true);ime.onFinishInput();idle();
        field("Hier ");assertNull("put away: same field reopened",named(strip(),"Paste copied text"));
        field("");assertNull("put away: other field",named(strip(),"Paste copied text"));
        // Counter-check: passed over by typing two words it still comes back in the next field, as before.
        Thread.sleep(5);copy("Synthetisch C");field("");assertNotNull(named(strip(),"Paste copied text"));
        type("eins zwei ");layout();assertNull("passed over by typing",named(strip(),"Paste copied text"));
        field("");assertNotNull("back in the next field",named(strip(),"Paste copied text"));
    }

    /** Samsung reports each copy twice, the second time with a new time stamp; it can arrive after the pill was used or put
     *  away. The same text set again moments later is the same copy and is not offered as new (phone finding of 16.12.). */
    @Test public void sameCopySetAgainIsNotNew()throws Exception{
        open();
        copy("Synthetisch S");field("Hier ");named(strip(),"Paste copied text").performClick();layout();
        Thread.sleep(30);copy("Synthetisch S"); // the second report, after the paste
        field("");assertNull("used: not offered again after the second report",named(strip(),"Paste copied text"));
        Thread.sleep(5);copy("Synthetisch T");field("Hier ");named(strip(),"Paste copied text").performLongClick();layout();
        Thread.sleep(30);copy("Synthetisch T");
        field("");assertNull("put away: not offered again after the second report",named(strip(),"Paste copied text"));
        // Counter-checks: other text right after is a new copy; the same text copied again a while later is offered again.
        Thread.sleep(5);copy("Synthetisch U");field("");assertNotNull("other text is new",named(strip(),"Paste copied text"));
        // A minute later (moved back in the keyboard's memory instead of waiting): the same text again is a new copy.
        useAgo(61000L);
        Thread.sleep(5);copy("Synthetisch T");field("");
        assertNotNull("the same text copied again later is new",named(strip(),"Paste copied text"));
    }

    /** #570: two different texts with the same Java hash are two copies; the minute counts from the use and does not start
     *  again with each report of the same copy. */
    @Test public void sameCopyWindowAndHash()throws Exception{
        assertEquals("Aa".hashCode(),"BB".hashCode());
        open();
        copy("Synthetisch Aa");field("Hier ");named(strip(),"Paste copied text").performClick();layout();
        Thread.sleep(5);copy("Synthetisch BB");field("");assertNotNull("same hash, other text: a new copy",named(strip(),"Paste copied text"));
        named(strip(),"Paste copied text").performClick();layout();
        useAgo(50000L);Thread.sleep(5);copy("Synthetisch BB");field("");assertNull("50 s after the use: the same copy",named(strip(),"Paste copied text"));
        useAgo(20000L);Thread.sleep(5);copy("Synthetisch BB");field("");assertNotNull("70 s after the use: a new copy, the suppressed report did not start the minute again",named(strip(),"Paste copied text"));
    }
    /** #571: the same copy reported again while the finger holds the pill (the strip not yet drawn again): putting it away
     *  still covers it; the check values go a minute after the use. */
    @Test public void putAwayWhileReportedAgain()throws Exception{
        open();
        copy("Synthetisch V");field("Hier ");View pill=named(strip(),"Paste copied text");assertNotNull(pill);
        Thread.sleep(30);
        ClipboardManager b=(ClipboardManager)RuntimeEnvironment.getApplication().getSystemService(Context.CLIPBOARD_SERVICE);
        b.setPrimaryClip(ClipData.newPlainText("synthetic","Synthetisch V"));
        android.content.ClipDescription.class.getMethod("setTimestamp",long.class).invoke(b.getPrimaryClip().getDescription(),System.currentTimeMillis());
        ime.dismissClipOffer(); // what holding the old pill does, before the listener draws the strip again
        idle();field("");assertNull("put away, reported again during the press: stays away",named(strip(),"Paste copied text"));
        java.lang.reflect.Field f=SatzIME.class.getDeclaredField("clipUsedDigest");f.setAccessible(true);
        assertNotNull("check value kept for the minute",f.get(ime));
        wait(61000);assertNull("check value cleared after the minute",f.get(ime));
    }
    /** #571 re-test: another text with the same Java hash, set while the finger holds the pill, is a new copy; the check values
     *  of the offered text go with the use and with the field. */
    @Test public void putAwayOtherTextSameHash()throws Exception{
        open();
        copy("Synthetisch Aa");field("Hier ");assertNotNull(named(strip(),"Paste copied text"));
        Thread.sleep(30);
        ClipboardManager b=(ClipboardManager)RuntimeEnvironment.getApplication().getSystemService(Context.CLIPBOARD_SERVICE);
        b.setPrimaryClip(ClipData.newPlainText("synthetic","Synthetisch BB"));
        android.content.ClipDescription.class.getMethod("setTimestamp",long.class).invoke(b.getPrimaryClip().getDescription(),System.currentTimeMillis());
        ime.dismissClipOffer();
        idle();field("");assertNotNull("other text, same hash: offered as a new copy",named(strip(),"Paste copied text"));
        java.lang.reflect.Field h=SatzIME.class.getDeclaredField("clipOfferedHash"),d=SatzIME.class.getDeclaredField("clipOfferedDigest");h.setAccessible(true);d.setAccessible(true);
        named(strip(),"Paste copied text").performClick();layout();
        assertEquals("offered hash gone with the use",0,h.getInt(ime));assertNull("offered digest gone with the use",d.get(ime));
        Thread.sleep(5);copy("Synthetisch W");field("");assertNotNull(named(strip(),"Paste copied text"));assertNotNull(d.get(ime));
        ime.onFinishInput();assertEquals("offered hash gone with the field",0,h.getInt(ime));assertNull(d.get(ime));
        Thread.sleep(5);copy("Synthetisch X");field("");assertNotNull(named(strip(),"Paste copied text"));assertNotNull(d.get(ime));
        ime.onFinishInputView(false);assertEquals("offered hash gone when the keyboard hides",0,h.getInt(ime));assertNull(d.get(ime));
    }
    /** Moves the time the last offer was used back by ms (instead of waiting). */
    private void useAgo(long ms){
        try{java.lang.reflect.Field f=SatzIME.class.getDeclaredField("clipUsedAt");f.setAccessible(true);f.setLong(ime,f.getLong(ime)-ms);}catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }

    // ---- #560 ----
    @Test public void ownDesignKeepsTheTypeSizeOfItsForm(){
        Context c=RuntimeEnvironment.getApplication();SharedPreferences p=c.getSharedPreferences("preferences",0);int checked=0;
        for(KeyboardTheme.Design d:KeyboardTheme.all(c)){
            // As MixPage.start writes the blocks on the first change.
            p.edit().clear().putString(KeyboardTheme.PREF_THEME,d.id).putString(KeyboardTheme.PREF_MIX_BACK,d.id).putString(KeyboardTheme.PREF_MIX_KEYS,d.id)
                .putString(KeyboardTheme.PREF_MIX_FORM,d.id).putString(KeyboardTheme.PREF_MIX_FONT,d.font.family).commit();
            assertEquals(d.id+": type size",d.font.scale,KeyboardTheme.mix(c,p).font.scale,1e-6f);checked++;
        }
        assertTrue(checked>=20);
        // Counter-check: a type chosen on purpose still brings its own size.
        assertEquals(.92f,KeyboardTheme.font("serif",new KeyboardTheme.Font("system",1.08f)).scale,1e-6f);
    }

    // ---- #559 ----
    @Test public void recoveryKeepsAnIntactCopyUntilTheModelIsInPlace()throws Exception{
        Context c=RuntimeEnvironment.getApplication();File base=c.getNoBackupFilesDir(),target=VoiceModel.dir(c),part=new File(base,"voice-model.part"),old=new File(base,"voice-model.old");
        for(File source:new File[]{part,old}){
            fill(source);
            // Something the move cannot pass for now: the model's place holds a folder that cannot be removed.
            File stuck=new File(target,"stuck");stuck.mkdirs();new File(stuck,"x").createNewFile();
            VoiceModel.recover(c);
            assertFalse(source.getName()+": not in place",VoiceModel.installed(c));
            assertTrue(source.getName()+": the intact copy stays",new File(source,"ready").isFile()&&new File(source,"tokens.txt").isFile());
            new File(stuck,"x").delete();stuck.delete();
            VoiceModel.recover(c);
            assertTrue(source.getName()+": put in place at the next start",VoiceModel.installed(c));
            assertFalse(source.getName()+": copy gone once the model is in place",source.exists());
            VoiceModel.remove(c);
        }
        // A new import while an intact copy still waits (QA of #559): it fails without touching that copy.
        fill(part);File stuck=new File(target,"stuck");stuck.mkdirs();new File(stuck,"x").createNewFile();
        VoiceModel.begin(c,android.net.Uri.parse("content://org.example.none/model.zip"));
        for(int i=0;i<300&&VoiceModel.running!=null;i++){Thread.sleep(10);idle();}
        assertNull("import over",VoiceModel.running);
        assertTrue("the intact copy stays after a failed import",new File(part,"ready").isFile()&&new File(part,"encoder.int8.onnx").isFile());
        new File(stuck,"x").delete();stuck.delete();VoiceModel.recover(c);assertTrue("and goes in place later",VoiceModel.installed(c));VoiceModel.remove(c);
        // Counter-check: an unfinished copy is still cleared.
        part.mkdirs();new File(part,"encoder.int8.onnx").createNewFile();VoiceModel.recover(c);assertFalse(part.exists());
    }
    private static void fill(File d)throws Exception{d.mkdirs();for(String f:VoiceModel.FILES)try(FileOutputStream o=new FileOutputStream(new File(d,f))){o.write(1);}new File(d,"ready").createNewFile();}
}
