package ink.satz;

import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Actions for marked text (#320) and the learning pause (#323) in the real keyboard service (Robolectric, desktop check R):
 * an action changes exactly the marking and keeps it marked, Undo brings back the text before the first action, a marking the
 * editor cuts short is never rewritten, protected fields get no actions (private input keeps them); holding Private pauses for an hour,
 * after which private input is off again. Synthetic text only.
 *   SATZ_RENDER_CLASS=ink.satz.CheckMarkedText render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckMarkedText {
    private SatzIME ime;private Field ic;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();int cut=-1;
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
        @Override public CharSequence getSelectedText(int flags){CharSequence v=super.getSelectedText(flags);return v!=null&&cut>=0&&v.length()>cut?v.subSequence(0,cut):v;}
    }
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private void open(){
        FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();ime.onCreateInputView();
        for(int i=0;i<200&&!ime.vault().ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}idle();}
        ime.prefs.edit().putString("layout","QWERTY").commit(); // German quotes with QWERTY too (E finding of #353)
    }
    private void field(String initial,int a,int b,int type){
        ic=new Field(new View(ime));ic.text.append(initial);Selection.setSelection(ic.text,a,b);
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=type;e.packageName="org.example";e.fieldId=type;e.initialSelStart=a;e.initialSelEnd=b;
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();
        ime.onUpdateSelection(a,a,a,b,-1,-1);idle();
    }
    private void field(String initial,int a,int b){field(initial,a,b,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);}
    /** The app's report after an edit. */
    private void report(int os,int oe){ime.onUpdateSelection(os,oe,Selection.getSelectionStart(ic.text),Selection.getSelectionEnd(ic.text),-1,-1);idle();}
    private void act(TextActions.Kind k){int a=Selection.getSelectionStart(ic.text),b=Selection.getSelectionEnd(ic.text);ime.textAction(k);report(a,b);}
    private String marked(){return ic.text.subSequence(Selection.getSelectionStart(ic.text),Selection.getSelectionEnd(ic.text)).toString();}

    @Test public void actionsChangeOnlyTheMarking(){
        open();
        field("Treffen wir uns morgen beim bahnhof?",16,35);
        assertTrue(ime.textActionsOffered());assertFalse(ime.textUndoOffered());
        act(TextActions.Kind.UPPER);
        assertEquals("Treffen wir uns MORGEN BEIM BAHNHOF?",ic.text.toString());assertEquals("MORGEN BEIM BAHNHOF",marked());
        assertTrue(ime.textUndoOffered());
        act(TextActions.Kind.QUOTES);
        assertEquals("Treffen wir uns „MORGEN BEIM BAHNHOF“?",ic.text.toString());
        // Undo takes back one action per tap and stays offered while there is more (maintainer, 2026-12-11).
        int a=Selection.getSelectionStart(ic.text),b=Selection.getSelectionEnd(ic.text);ime.undoTextAction();report(a,b);
        assertEquals("Treffen wir uns MORGEN BEIM BAHNHOF?",ic.text.toString());assertEquals("MORGEN BEIM BAHNHOF",marked());
        assertTrue(ime.textUndoOffered());
        a=Selection.getSelectionStart(ic.text);b=Selection.getSelectionEnd(ic.text);ime.undoTextAction();report(a,b);
        assertEquals("Treffen wir uns morgen beim bahnhof?",ic.text.toString());assertEquals("morgen beim bahnhof",marked());
        assertFalse(ime.textUndoOffered());
        act(TextActions.Kind.PARENS);act(TextActions.Kind.PARENS);
        assertEquals("Treffen wir uns morgen beim bahnhof?",ic.text.toString());
    }
    @Test public void threeActionsThreeTaps(){
        // Maintainer, 2026-12-11: ABC, brackets and quotes, then Undo three times; Undo stays between the taps.
        open();field("Wir sehen uns morgen",14,20);
        act(TextActions.Kind.UPPER);act(TextActions.Kind.PARENS);act(TextActions.Kind.QUOTES);
        assertEquals("Wir sehen uns „(MORGEN)“",ic.text.toString());
        String[] back={"Wir sehen uns (MORGEN)","Wir sehen uns MORGEN","Wir sehen uns morgen"};
        for(int i=0;i<3;i++){
            assertTrue("Undo gone before tap "+(i+1),ime.textUndoOffered());
            int a=Selection.getSelectionStart(ic.text),b=Selection.getSelectionEnd(ic.text);ime.undoTextAction();report(a,b);
            assertEquals(back[i],ic.text.toString());
        }
        assertFalse(ime.textUndoOffered());assertEquals("morgen",marked());
        // A fresh action after taking some back starts from there.
        act(TextActions.Kind.TITLE);assertEquals("Wir sehen uns Morgen",ic.text.toString());
        int a=Selection.getSelectionStart(ic.text),b=Selection.getSelectionEnd(ic.text);ime.undoTextAction();report(a,b);
        assertEquals("Wir sehen uns morgen",ic.text.toString());
    }
    @Test public void newRowAfterOtherEdits(){
        // Review: ABC on "cat", "CAT" replaced by "dog", marked again, ABC: Undo gives "dog", not "cat".
        open();field("x cat y",2,5);act(TextActions.Kind.UPPER);assertEquals("x CAT y",ic.text.toString());
        ic.text.replace(2,5,"dog");Selection.setSelection(ic.text,2,5);report(2,5);
        act(TextActions.Kind.UPPER);assertEquals("x DOG y",ic.text.toString());
        int a=Selection.getSelectionStart(ic.text),b=Selection.getSelectionEnd(ic.text);ime.undoTextAction();report(a,b);
        assertEquals("x dog y",ic.text.toString());
    }
    @Test public void resultPastTheLimitIsNotWritten(){
        // Review: quotes around a marking of 2,000 characters would give a result no action or Undo could take up.
        open();StringBuilder big=new StringBuilder();for(int i=0;i<TextActions.MAX;i++)big.append(i%6==5?' ':'a');
        field(big.toString(),0,big.length());assertTrue(ime.textActionsOffered());
        act(TextActions.Kind.PARENS);assertEquals(big.toString(),ic.text.toString());
        act(TextActions.Kind.UPPER);assertEquals(big.toString().toUpperCase(),ic.text.toString());assertTrue(ime.textUndoOffered());
    }
    @Test public void cutShortIsLeft(){
        open();field("Ein langer markierter Satz",0,26);ic.cut=10;
        act(TextActions.Kind.UPPER);
        assertEquals("Ein langer markierter Satz",ic.text.toString());
    }
    @Test public void notInProtectedOrPrivate(){
        open();
        field("geheim123",0,9,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        assertFalse(ime.textActionsOffered());ime.textAction(TextActions.Kind.UPPER);assertEquals("geheim123",ic.text.toString());
        // Private input and a learning pause keep them: they store and learn nothing (review of #353).
        field("ein Satz",0,8);ime.privacy();
        assertTrue(ime.textActionsOffered());ime.privacy();assertTrue(ime.textActionsOffered());
        // No marking, no actions.
        field("ein Satz",3,3);assertFalse(ime.textActionsOffered());
    }
    @Test public void holdingPrivatePausesForAnHour(){
        open();field("",0,0);
        long before=System.currentTimeMillis();ime.pausePrivacy();
        assertTrue(ime.privateMode);assertTrue(ime.prefs.getBoolean("private",false));
        long until=ime.pauseUntil();assertTrue(until>=before+LearnPause.HOUR&&until<=System.currentTimeMillis()+LearnPause.HOUR);
        // A tap ends it, as it ends private input.
        ime.privacy();assertFalse(ime.privateMode);assertEquals(0,ime.pauseUntil());assertFalse(ime.prefs.contains(LearnPause.PREF));
        // A tap on during a pause (review B1, both ways): on for good, the old hour does not end it.
        ime.pausePrivacy();ime.privacy();ime.privacy();assertTrue(ime.privateMode);assertFalse(ime.prefs.contains(LearnPause.PREF));ime.privacy();
        // Private for good: holding does not turn it into an hour.
        ime.privacy();ime.pausePrivacy();assertTrue(ime.privateMode);assertEquals(0,ime.pauseUntil());ime.privacy();
        // The hour ran out while the keyboard was away: the next field starts without private input.
        ime.pausePrivacy();ime.prefs.edit().putLong(LearnPause.PREF,System.currentTimeMillis()-1).commit();
        field("",0,0);assertFalse(ime.privateMode);assertFalse(ime.prefs.getBoolean("private",false));
        // Ran out with the keyboard open: it turns itself off.
        ime.pausePrivacy();ime.prefs.edit().putLong(LearnPause.PREF,System.currentTimeMillis()+200).commit();
        try{java.lang.reflect.Method m=SatzIME.class.getDeclaredMethod("schedulePauseEnd");m.setAccessible(true);m.invoke(ime);}catch(ReflectiveOperationException e){throw new AssertionError(e);}
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
        try{Thread.sleep(300);}catch(InterruptedException e){}
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
        assertFalse(ime.privateMode);assertEquals(0,ime.pauseUntil());
    }
}
