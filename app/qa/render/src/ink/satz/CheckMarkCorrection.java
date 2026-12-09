package ink.satz;

import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Correction before punctuation (#179) in the real keyboard service with the lexicon (Robolectric, desktop check R): a full
 * stop, comma, question mark, exclamation mark, colon or semicolon typed right behind a word does what Space does to that
 * word, and the mark takes the place of the space; word and mark reach the app as one change; Delete right after gives
 * the typed word back and the mark typed again leaves it; words Space leaves alone stay, as do a lone "i" before a full
 * stop (i.e.), letters after a digit, a word edited or taken up again with Delete and the parts of "z.B." and
 * "www.example.org"; a replacement before a full stop is taken back when a letter or digit follows at once (idealo.de).
 * Typed without tap positions, so the decision goes by letters alone.
 *   SATZ_RENDER_LEX=1 SATZ_RENDER_CLASS=ink.satz.CheckMarkCorrection render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
@Config(sdk=35)
public class CheckMarkCorrection {
    private SatzIME ime;private Field ic;
    /** An editor over an Editable that counts the text changes its app sees: one per edit outside a batch, one per closed outer batch. */
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        int depth;String seen="";final List<String> updates=new ArrayList<>();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
        private boolean after(boolean r){if(depth==0)publish();return r;}
        private void publish(){String now=text.toString();if(!now.equals(seen)){updates.add(now);seen=now;}}
        @Override public boolean beginBatchEdit(){depth++;return true;}
        @Override public boolean endBatchEdit(){if(depth>0&&--depth==0)publish();return depth>0;}
        @Override public boolean commitText(CharSequence t,int p){return after(super.commitText(t,p));}
        @Override public boolean setComposingText(CharSequence t,int p){return after(super.setComposingText(t,p));}
        @Override public boolean deleteSurroundingText(int b,int a){return after(super.deleteSurroundingText(b,a));}
        @Override public boolean finishComposingText(){return after(super.finishComposingText());}
        @Override public boolean setComposingRegion(int s,int e){return after(super.setComposingRegion(s,e));}
    }
    private void open(){
        FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();ime.onCreateInputView();
        for(int i=0;i<3000&&(!ime.vault().ready||spelling()==null);i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}idle();}
        assertNotNull("spelling model did not load",spelling());
    }
    private Object spelling(){try{java.lang.reflect.Field f=SatzIME.class.getDeclaredField("spelling");f.setAccessible(true);return f.get(ime);}catch(ReflectiveOperationException e){throw new AssertionError(e);}}
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private int sel=-1;
    private void field(){
        ic=new Field(new View(ime));Selection.setSelection(ic.text,0);
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        e.packageName="org.example";e.fieldId=1;e.initialSelStart=e.initialSelEnd=0;
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();sel=0;
    }
    private void report(){int s=Selection.getSelectionEnd(ic.text);ime.onUpdateSelection(sel,sel,s,s,BaseInputConnection.getComposingSpanStart(ic.text),BaseInputConnection.getComposingSpanEnd(ic.text));sel=s;idle();}
    /** Types the keys ('<' is Delete) into a new field; returns the most app-visible changes one key caused. */
    private int type(String keys){
        field();int most=0;
        for(int i=0;i<keys.length();i++){
            char c=keys.charAt(i);int before=ic.updates.size();
            if(c=='<')ime.delete();else if(Character.isLetter(c))ime.letter(String.valueOf(c),null);else ime.separator(String.valueOf(c));
            most=Math.max(most,ic.updates.size()-before);report();
        }
        return most;
    }
    private String typed(String keys){type(keys);return ic.text.toString();}
    private void check(String keys,String want){
        int most=type(keys);
        assertEquals(keys,want,ic.text.toString());
        assertEquals(keys+": app changes per key "+ic.updates,1,most);
    }
    private static final String MARKS=".,!?:;";
    /** Every mark does to the word what Space does, and writes itself in place of the space. */
    @Test public void aMarkDoesWhatSpaceDoes(){
        open();
        for(String sentence:new String[]{"Ich habe eine fraeg","Das ist ein prblem","Ich habe heute nciht","Wir sehen uns mprgen","I think this is diffrent","Das ist gut","Wir fahren nach Ocracoke","Sie mag den Somer"}){
            String spaced=typed(sentence+" ");
            assertTrue(sentence,spaced.endsWith(" "));
            for(char mark:MARKS.toCharArray())check(sentence+mark,spaced.substring(0,spaced.length()-1)+mark);
        }
    }
    /** Not an empty promise: these words are replaced, and those stay. */
    @Test public void corrected(){
        open();
        check("Ich habe heute nciht.","Ich habe heute nicht.");
        check("Wir sehen uns mprgen!","Wir sehen uns morgen!");
        check("Ich habe eine fraeg?","Ich habe eine Frage?");
        check("Ich habe heute nciht, aber mprgen.","Ich habe heute nicht, aber morgen.");
        check("Das ist gut.","Das ist gut.");
        check("Wir fahren nach Ocracoke.","Wir fahren nach Ocracoke.");
    }
    /** Space after the corrected word and its mark starts the next sentence as usual. */
    @Test public void sentenceGoesOn(){
        open();
        check("Ich habe heute nciht. das ist gut.","Ich habe heute nicht. Das ist gut.");
        check("Ich habe heute nciht, das ist gut.","Ich habe heute nicht, das ist gut.");
        // Space first, then the mark: the swap of 0.8.8 as before.
        check("Ich habe heute nciht .","Ich habe heute nicht. ");
    }
    /** A full stop inside a token: the replacement is taken back, in the same app change, when a letter or a digit follows at once. */
    @Test public void innerStop(){
        open();
        // The full stop alone replaces these, so the cases below exercise the taking back.
        assertEquals("Siehe ideal.",typed("Siehe idealo."));
        assertEquals("Siehe youth.",typed("Siehe youtu."));
        check("Siehe idealo.de","Siehe idealo.de");
        check("Siehe youtu.be","Siehe youtu.be");
        check("Siehe idealo.2","Siehe idealo.2");
        check("Ich habe heute nciht.das","Ich habe heute nciht.das");
        // Nothing rests: the same word is still replaced before a full stop, and with a space in between the replacement stays.
        assertEquals("Siehe ideal.",typed("Siehe idealo."));
        check("Siehe idealo. de","Siehe ideal. De");
        // Delete after the letter that took the replacement back is an ordinary Delete.
        check("Siehe idealo.d<","Siehe idealo.");
        // Other marks are not inside tokens: a letter right behind them changes nothing.
        check("Ich habe heute nciht,das","Ich habe heute nicht,das");
    }
    /** What Space leaves alone, a mark leaves alone too; and a lone "i" stays before a full stop only. */
    @Test public void stays(){
        open();
        check("Yes and i.","Yes and i.");
        check("Das ist z.B.","Das ist z.B.");
        check("Siehe www.example.org","Siehe www.example.org");
        // The texts of the emulator study sentence-capital, which typed them before this change.
        check("Seite www.google.de","Seite www.google.de");
        check("Das ist gut.und","Das ist gut.und");
        check("Das ist gut. und","Das ist gut. Und");
        // Letters right after a digit are a suffix; without the digit the same letters are replaced.
        assertEquals("Am morgen.",typed("Am mprgen."));
        check("Am 3mprgen.","Am 3mprgen.");
        // Letters deleted and typed again inside the word: the writer's own, as at Space.
        check("Ich habe heute nciht<<ht.",typed("Ich habe heute nciht<<ht ").trim()+".");
        assertEquals("Yes and I,",typed("Yes and i,"));
    }
    /** Delete right after gives the typed word back without the mark; the mark typed again leaves it, and the taken-back
     *  correction rests as after Space: the same word stays before a mark and before Space in a new field. Last on purpose:
     *  the keyboard's store outlives a test. */
    @Test public void zzUndo(){
        open();
        check("Wir bleiben zusamemn.","Wir bleiben zusammen.");
        check("Wir bleiben zusamemn.<","Wir bleiben zusamemn");
        check("Wir bleiben zusamemn.","Wir bleiben zusamemn.");
        check("Wir bleiben zusamemn ","Wir bleiben zusamemn ");
        check("Wir kommen danahc,","Wir kommen danach,");
        check("Wir kommen danahc,<,","Wir kommen danahc,");
        check("Wir kommen danahc!","Wir kommen danahc!");
        // A word taken up again with Delete after Space had replaced it stays before a mark.
        check("Das ist veilleicht <.","Das ist veilleicht.");
    }
}
