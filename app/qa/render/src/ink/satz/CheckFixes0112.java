package ink.satz;

import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import ink.satz.keyboard.R;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Small fixes for 0.11.2 in the real keyboard service (R), each first seen failing on main:
 * #357 Redo left over from an earlier run of the app, #354 private input switched in Settings while the keyboard is open,
 * #352 a capital after a number at the start ("5 km" became "5 Km").
 *   SATZ_RENDER_CLASS=ink.satz.CheckFixes0112 render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckFixes0112 {
    private SatzIME ime;private View root;private Field ic;private int s0,s1;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
    }
    private static final int TEXT=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private void open(){
        FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        android.widget.FrameLayout host=new android.widget.FrameLayout(a);host.addView(root,new android.widget.FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        for(int i=0;i<200&&!ime.vault().ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}idle();}
    }
    /** A field as a TextView starts it: with its text around the cursor in the EditorInfo (Android 11+). */
    private void field(String initial,int id){
        ic=new Field(new View(ime));ic.text.append(initial);Selection.setSelection(ic.text,initial.length());
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=TEXT;e.packageName="org.example";e.fieldId=id;
        e.initialSelStart=initial.length();e.initialSelEnd=initial.length();e.setInitialSurroundingText(initial);
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mInputEditorInfo");f.setAccessible(true);f.set(ime,e);}
        catch(ReflectiveOperationException x){throw new AssertionError(x);}
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();s0=s1=initial.length();report();layout();
    }
    private void report(){
        int a=Selection.getSelectionStart(ic.text),b=Selection.getSelectionEnd(ic.text);
        ime.onUpdateSelection(s0,s1,a,b,BaseInputConnection.getComposingSpanStart(ic.text),BaseInputConnection.getComposingSpanEnd(ic.text));s0=a;s1=b;idle();
    }
    private void layout(){for(int i=0;i<3;i++){idle();root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,1080,root.getMeasuredHeight());}}
    private void type(String keys){
        for(int i=0;i<keys.length();i++){char c=keys.charAt(i);if(Character.isLetter(c))ime.letter(String.valueOf(c),null);else ime.separator(String.valueOf(c));report();}
    }
    private View key(String id){View v=find(root,id);assertNotNull("no key "+id,v);return v;}
    private static View find(View v,String id){
        if(id.equals(v.getTag(R.id.key_id))&&v.isShown())return v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View f=find(((ViewGroup)v).getChildAt(i),id);if(f!=null)return f;}
        return null;
    }
    /** A key of the board as the writer taps it, so a capital comes from the keyboard's own shift. */
    private void tap(String id){key(id).performClick();report();layout();}
    private String text(){return ic.text.toString();}

    // ---- #357 ----
    @Test public void redoFromAnEarlierRunOfTheAppIsGone(){
        open();field("",41);type("Eins zwei drei ");undo();undo();
        assertEquals("Eins ",text());assertTrue(ime.canRedo());
        // The app is started again: the same field (same app, id, name, type), empty.
        field("",41);
        assertFalse("no Redo of a text the field does not show",ime.canRedo());assertFalse(ime.canUndo());
    }
    @Test public void historyStaysWhenTheFieldStillShowsItsText(){
        open();field("",42);type("Eins zwei drei ");undo();
        assertEquals("Eins zwei ",text());
        // A short trip to another app: the field comes back with its text.
        String kept=text();field(kept,42);
        assertTrue("Undo stays",ime.canUndo());assertTrue("Redo stays",ime.canRedo());
        redo();assertEquals("Eins zwei drei ",text());
    }
    private void undo(){ime.undoEdit(false);report();}
    private void redo(){ime.undoEdit(true);report();}

    // ---- #354 ----
    @Test public void privateSwitchedInSettingsWhileOpenIsTakenAtOnce(){
        open();field("",43);assertFalse(ime.privateMode);
        ime.prefs.edit().putBoolean("private",true).commit();idle();
        assertTrue("the open keyboard follows",ime.privateMode);assertTrue(ime.secret());
        ime.prefs.edit().putBoolean("private",false).commit();idle();
        assertFalse("and back",ime.privateMode);
    }
    @Test public void pauseStartedInSettingsThenTapEndsIt(){
        open();field("",44);
        LearnPause.start(ime.prefs,System.currentTimeMillis());idle();
        assertTrue("the pause shows at once",ime.privateMode);assertTrue(ime.pauseUntil()>0);
        // The issue's example: Private tapped in the keyboard after the pause began in Settings turns it off, not on.
        ime.privacy();idle();
        assertFalse(ime.privateMode);assertFalse(ime.prefs.getBoolean("private",false));assertEquals(0,LearnPause.until(ime.prefs));
    }
    @Test public void tapAndHoldInTheKeyboardStillWork(){
        open();field("",45);
        ime.privacy();idle();assertTrue(ime.privateMode);assertTrue(ime.prefs.getBoolean("private",false));
        ime.privacy();idle();assertFalse(ime.privateMode);assertFalse(ime.prefs.getBoolean("private",false));
        ime.pausePrivacy();idle();assertTrue(ime.privateMode);assertTrue(LearnPause.until(ime.prefs)>0);
        ime.privacy();idle();assertFalse(ime.privateMode);assertEquals(0,LearnPause.until(ime.prefs));
    }

    // ---- #352 ----
    @Test public void noCapitalAfterANumberAtTheStart(){
        open();field("",46);assertTrue("a capital at the start",ime.shift);
        type("5 ");tap("k");tap("m");
        assertEquals("5 km",text());
    }
    @Test public void capitalStaysAtTheStartAndAfterASentence(){
        open();field("",47);tap("h");assertEquals("H",text());
        field("Gut. ",48);tap("d");assertEquals("Gut. D",text());
        // Brackets and quotes before the first word keep it: only a digit ends it.
        field("",49);type("(");tap("j");assertEquals("(J",text());
        // A numbered line: the full stop and space after the number bring the capital back, as on main (review of #504).
        field("",50);type("1. ");tap("t");assertEquals("1. T",text());
    }
}
