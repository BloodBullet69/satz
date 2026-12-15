package ink.satz;

import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * After a finished sentence the strip shows three sentence starts in the language of the sentence before (15.12.2026), in
 * the real keyboard service with the lexicon (Robolectric, desktop check R); an empty field keeps its empty strip, and the
 * switch "Suggestions at sentence start" is off by default. Only once the sentence end has its space (#511).
 *   SATZ_RENDER_LEX=1 SATZ_RENDER_CLASS=ink.satz.CheckSentenceStarts render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckSentenceStarts {
    private SatzIME ime;private Field ic;private int sel=-1;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
    }
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private Object get(Class<?> c,Object o,String name){try{java.lang.reflect.Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(ReflectiveOperationException e){throw new AssertionError(e);}}
    private void open(){
        FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();ime.onCreateInputView();
        for(int i=0;i<500&&(!ime.vault().ready||get(SatzIME.class,ime,"spelling")==null||get(SatzIME.class,ime,"predictor")==null);i++){try{Thread.sleep(20);}catch(InterruptedException e){break;}idle();}
        assertNotNull("predictor loaded",get(SatzIME.class,ime,"predictor"));
    }
    private void field(){
        ic=new Field(new View(ime));Selection.setSelection(ic.text,0);
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        e.packageName="org.example";e.fieldId=1;e.initialSelStart=e.initialSelEnd=0;
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();sel=0;
    }
    private void report(){int s=Selection.getSelectionEnd(ic.text);ime.onUpdateSelection(sel,sel,s,s,BaseInputConnection.getComposingSpanStart(ic.text),BaseInputConnection.getComposingSpanEnd(ic.text));sel=s;idle();}
    private void type(String keys){
        for(int i=0;i<keys.length();i++){char c=keys.charAt(i);if(Character.isLetter(c))ime.letter(String.valueOf(c),null);else ime.separator(String.valueOf(c));report();}
    }
    /** The strip once the prediction thread has answered. */
    @SuppressWarnings("unchecked")
    private List<String> strip(){
        for(int i=0;i<100;i++){try{Thread.sleep(20);}catch(InterruptedException e){break;}idle();}
        return (List<String>)get(Board.class,ime.board,"candidates");
    }
    @Test public void afterSentence(){
        open();
        assertFalse("switch off by default",ime.prefs.getBoolean("sentenceStarts",false));
        field();assertTrue("empty field stays empty",strip().isEmpty());
        type("I truly love you. ");List<String> en=strip();
        System.out.println("english: "+en);
        assertEquals("three after an English sentence: "+en,3,en.size());assertEquals("English first: "+en,"I",en.get(0));
        field();type("Ich liebe dich. ");List<String> de=strip();
        System.out.println("german: "+de);
        assertEquals("three after a German sentence: "+de,3,de.size());assertEquals("German first: "+de,"Ich",de.get(0));
        // A tap on the first start gives it with its capital and one space (#511).
        ime.choose(de.get(0));report();assertEquals("tap on a start","Ich liebe dich. Ich ",ic.text.toString());
        // Right after the mark, before the space, no starts yet: the capital waits for the space (#177), "ich" would stay small (#511).
        field();type("Ich liebe dich.");List<String> glued=strip();
        System.out.println("right after the period: "+glued);
        assertFalse("no starts before the space: "+glued,glued.contains("ich")||glued.contains("Ich")||glued.contains("er")||glued.contains("Er"));
        // A dot in an address is no sentence end.
        field();type("Siehe www.google.");List<String> domain=strip();
        System.out.println("address: "+domain);
        assertFalse("no starts after a dot in an address: "+domain,domain.contains("ich")||domain.contains("Ich")||domain.contains("I"));
        field();type("Ich liebe dich");List<String> mid=strip();
        System.out.println("mid sentence: "+mid);
        assertFalse("no sentence starts in mid-word: "+mid,mid.contains("Er"));
    }
}
