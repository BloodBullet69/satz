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
 * A lone English "i" becomes "I" at the space in the real keyboard service with the lexicon (Robolectric, desktop check R):
 * in English context also after an "I" earlier in the field, Delete right after gives the "i" back, German context and a
 * bracket or period after the "i" stay as typed.
 *   SATZ_RENDER_LEX=1 SATZ_RENDER_CLASS=ink.satz.CheckEnglishI render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
@Config(sdk=35)
public class CheckEnglishI {
    private SatzIME ime;private Field ic;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
    }
    private void open(){
        FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();ime.onCreateInputView();
        for(int i=0;i<300&&(!ime.vault().ready||!ready());i++){try{Thread.sleep(20);}catch(InterruptedException e){break;}idle();}
    }
    private boolean ready(){try{java.lang.reflect.Field f=SatzIME.class.getDeclaredField("spelling");f.setAccessible(true);return f.get(ime)!=null;}catch(ReflectiveOperationException e){throw new AssertionError(e);}}
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private int sel=-1;
    private void field(){field(false);}
    /** practice: the app's own practice field (its own package, no personalized learning, ink.satz.practice). */
    private void field(boolean practice){
        ic=new Field(new View(ime));Selection.setSelection(ic.text,0);
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        e.packageName=practice?ime.getPackageName():"org.example";e.fieldId=1;e.initialSelStart=e.initialSelEnd=0;
        if(practice){e.privateImeOptions="ink.satz.practice";e.imeOptions=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;}
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mInputEditorInfo");f.setAccessible(true);f.set(ime,e);}  // getCurrentInputEditorInfo (practiceEditor)
        catch(ReflectiveOperationException x){throw new AssertionError(x);}
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();sel=0;
    }
    private void report(){int s=Selection.getSelectionEnd(ic.text);ime.onUpdateSelection(sel,sel,s,s,BaseInputConnection.getComposingSpanStart(ic.text),BaseInputConnection.getComposingSpanEnd(ic.text));sel=s;idle();}
    private void type(String keys){
        for(int i=0;i<keys.length();i++){
            char c=keys.charAt(i);
            if(c=='<')ime.delete();else if(Character.isLetter(c))ime.letter(String.valueOf(c),null);else ime.separator(String.valueOf(c));
            report();
        }
    }
    private void check(String keys,String want){field();type(keys);assertEquals(keys,want,ic.text.toString());}
    private void practice(String keys,String want){field(true);type(keys);assertEquals("practice: "+keys,want,ic.text.toString());}
    /** "^" in keys: the automatic capital is switched off there, as after the writer turned shift off at a sentence start. */
    private void unshift(){try{java.lang.reflect.Field f=SatzIME.class.getDeclaredField("shift");f.setAccessible(true);f.setBoolean(ime,false);}catch(ReflectiveOperationException e){throw new AssertionError(e);}}
    private void checkStart(String before,String want){field();type(before);unshift();type("i ");assertEquals("start: "+before,want,ic.text.toString());}
    /** A lone "i" that begins a sentence after an English one becomes "I"; after a German one, or with no sentence before, it stays (09.12.2026). */
    @Test public void sentenceStart(){
        open();
        checkStart("I like it. ","I like it. I ");
        checkStart("Thanks for the help! ","Thanks for the help! I ");
        checkStart("I like it... ","I like it... I ");          // a run of marks
        checkStart("Really?! ","Really?! I ");
        checkStart("I like it.\n","I like it.\nI ");
        checkStart("Das war gut. ","Das war gut. i ");
        checkStart("","i ");
    }
    /** At the start of a field the English layout decides (#304): QWERTY gives "I", QWERTZ keeps "i" (for "ich" in dialect). */
    @Test public void fieldStartLayout(){
        open();
        layout("QWERTY");
        checkStart("","I ");
        checkStart("Das war gut. ","Das war gut. i ");           // a German sentence before still keeps it
        check("Das war so i ","Das war so i ");                  // and so does German context in the sentence
        checkStart("Ich bin müde.\n- ","Ich bin müde.\n- i ");     // a sentence without words after German text: no field start
        checkStart("1. ","1. I ");
        layout("QWERTZ");
        checkStart("","i ");
    }
    private void layout(String l){ime.prefs.edit().putString("layout",l).commit();}
    /** The practice field corrects nothing but the lone English "i" (09.12.2026). */
    @Test public void practiceField(){
        open();
        practice("Yes and i ","Yes and I ");
        practice("Das war so i ","Das war so i ");
        practice("Yes and teh ","Yes and teh ");
    }
    @Test public void english(){
        open();
        check("Yes and i ","Yes and I ");
        check("I think so i ","I think so I ");          // an "I" earlier in the field does not protect the later "i"
        check("Yes and i) ","Yes and i) ");
        check("Yes and i. ","Yes and i. ");
    }
    /** German context right after accepted English ones: nothing learned from those carries over. */
    @Test public void germanAfterEnglish(){
        open();
        check("Yes and i ","Yes and I ");check("I think so i ","I think so I ");
        check("Das war so i ","Das war so i ");
        check("Ich habe i ","Ich habe i ");
    }
    /** Delete right after gives the typed letter back. Last on purpose: the keyboard's store outlives a test, and a taken-back
     *  correction rests 7 days. */
    @Test public void zzUndo(){
        open();check("Yes and i <","Yes and i");
    }
    @Test public void german(){
        open();
        check("Das war so i ","Das war so i ");
        check("Ich habe i ","Ich habe i ");
    }
}
