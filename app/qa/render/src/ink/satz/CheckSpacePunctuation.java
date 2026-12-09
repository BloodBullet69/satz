package ink.satz;

import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Punctuation after a space in the real keyboard service (Robolectric, desktop check R): ".,!?…" right after a space typed by
 * hand behind a word swaps with it ("gut ." becomes "gut. "), Delete right after gives back the typed order, and digits,
 * colon, semicolon, a word taken up again, text already in the field and protected fields stay as typed.
 *   SATZ_RENDER_CLASS=ink.satz.CheckSpacePunctuation render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckSpacePunctuation {
    private SatzIME ime;private Field ic;
    /** A plain editor over an Editable that reports every cursor change back to the keyboard, as an app does. */
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        boolean rejectCommit;
        @Override public boolean commitText(CharSequence text,int cursor){return !rejectCommit&&super.commitText(text,cursor);}
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
    }
    private void open(){
        FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();ime.onCreateInputView();
        for(int i=0;i<200&&!ime.vault().ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}idle();}
    }
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private void field(String initial,int type){
        ic=new Field(new View(ime));ic.text.append(initial);Selection.setSelection(ic.text,initial.length());
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=type;e.packageName="org.example";e.fieldId=type;e.initialSelStart=e.initialSelEnd=initial.length();
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();
    }
    private void field(String initial){field(initial,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);}
    private int sel=-1,comp0=-1,comp1=-1;
    /** The app's report of the cursor after each key. */
    private void report(){
        int s=Selection.getSelectionEnd(ic.text),c0=BaseInputConnection.getComposingSpanStart(ic.text),c1=BaseInputConnection.getComposingSpanEnd(ic.text);
        ime.onUpdateSelection(sel,sel,s,s,c0,c1);sel=s;comp0=c0;comp1=c1;idle();
    }
    private void type(String keys){
        for(int i=0;i<keys.length();i++){
            char c=keys.charAt(i);
            if(c=='<')ime.delete();
            else if(c=='^')setShift(false);
            else if(Character.isLetter(c))ime.letter(String.valueOf(c),null);
            else ime.separator(String.valueOf(c));
            report();
        }
    }
    private String value(){return ic.text.toString();}
    private void check(String initial,String keys,String want){
        field(initial);sel=initial.length();type(keys);
        assertEquals("\""+initial+"\" + "+keys,want,value());
    }
    @Test public void swapsWithTypedSpace(){
        open();
        check("","Ja gut .",   "Ja gut. ");
        check("","Ja gut .Auf","Ja gut. Auf");      // the finding: a letter right after the period no longer sticks to it
        check("","Ja gut ,und","Ja gut, und");
        check("","Wirklich ?", "Wirklich? ");
        check("","Wirklich !", "Wirklich! ");
        check("","Ja gut . Auf","Ja gut. Auf");     // Space out of habit after the swap writes nothing
        check("","Ja gut ?!",  "Ja gut?! ");
        check("","Ja gut ...", "Ja gut... ");
        check("","Ja gut …","Ja gut… ");
    }
    @Test public void sentenceStartAfterSwap(){
        open();field("");sel=0;type("Ja gut .");
        assertTrue("capital after the swapped period",shift());
        field("");sel=0;type("Ja gut ,");
        assertFalse("no capital after a comma",shift());
    }
    @Test public void deleteGivesBackTypedOrder(){
        open();
        check("","Ja gut .<",  "Ja gut .");
        check("","Ja gut .<<", "Ja gut ");
        check("","Ja gut .<x", "Ja gut .x");
        check("","Ja gut ,<",  "Ja gut ,");
        check("","Ja gut ...<","Ja gut ...");      // a run of marks comes back as one
        check("","Ja gut ?!<", "Ja gut ?!");
        check("","Ja gut .<<,","Ja gut, ");        // the wrong mark corrected: the comma swaps again
    }
    /** An editor that takes the deletion but refuses the mark (#255): this key deletes nothing more, the next one deletes normally. */
    @Test public void refusedMarkDeletesNoMore(){
        open();check("","Ja gut .","Ja gut. ");
        ic.rejectCommit=true;type("<");
        assertEquals("Ja gut",value());
        ic.rejectCommit=false;type("<");
        assertEquals("Ja gu",value());
    }
    @Test public void staysAsTyped(){
        open();
        check("","Um 3 .5",      "Um 3 .5");        // digit before the space
        check("","Ja gut :)",    "Ja gut :)");      // colon and semicolon begin emoticons
        check("","Ja gut ;)",    "Ja gut ;)");
        check("","Ja gut < .",   "Ja gut .");       // word taken up again with Delete, then Space: the space is wanted
        check("Ja gut ",".",     "Ja gut .");       // text already in the field, nothing typed since
        check("","Ja gut x<.",   "Ja gut .");       // a letter typed and deleted since the space
        check("","Ja gut  .",    "Ja gut  .");      // two spaces: the second stands after a space
    }
    @Test public void middleOfText(){
        open();
        field("\nWelt");sel=5;ic.setSelection(0,0);report();type("Ja gut .");
        assertEquals("a line break after the cursor serves as the space","Ja gut.\nWelt",value());
        type("<");assertEquals("Delete gives back the typed order","Ja gut .\nWelt",value());
        field("\nWelt");sel=5;ic.setSelection(0,0);report();type("Ja gut ,und");
        assertEquals("a word typed on after the swap before a line break","Ja gut, und\nWelt",value());
        field("\nWelt");sel=5;ic.setSelection(0,0);report();type("Ja gut ...und");
        assertEquals("a run of marks before a line break","Ja gut... und\nWelt",value());
        field("\nWelt");sel=5;ic.setSelection(0,0);report();type("Ja gut ...<");
        assertEquals("Delete gives back the run before a line break","Ja gut ...\nWelt",value());
        field("Alt .");sel=5;type("<,");
        assertEquals("a Delete in another field after a swap given back","Alt ,",value());
        field("Welt");sel=4;ic.setSelection(0,0);report();type("Ja ");type(".");
        assertEquals("text after the cursor","Ja .Welt",value());
        field(" Welt");sel=5;ic.setSelection(0,0);report();type("Ja");type(" ");type(".");
        assertEquals("Space steps over the space already there; nothing swaps","Ja .Welt",value());
    }
    @Test public void protectedFields(){
        open();
        field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);sel=0;type("seite .de");
        assertEquals("web address","seite .de",value());
        field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);sel=0;type("ab .");
        assertEquals("password","ab .",value());
        ime.getSharedPreferences("preferences",0).edit().putBoolean("autocorrect",false).commit();
        check("","Ja gut .","Ja gut .");             // correction at the space switched off
        ime.getSharedPreferences("preferences",0).edit().putBoolean("autocorrect",true).commit();
    }
    private void setShift(boolean on){try{java.lang.reflect.Field f=SatzIME.class.getDeclaredField("shift");f.setAccessible(true);f.setBoolean(ime,on);}catch(ReflectiveOperationException e){throw new AssertionError(e);}}
    @Test public void nextKeyAfterSwap(){
        open();
        check("","Ja gut ?)",   "Ja gut?)");        // a closing bracket takes the space's place
        check("","Ja gut !\"", "Ja gut!\"");
        check("","Ja gut .^de", "Ja gut .de");      // capital switched off: a domain or file ending, typed order back
        check("","Ja gut .54",  "Ja gut .54");      // a digit after a period: typed order back
        check("","Ja gut ,2",   "Ja gut, 2");
        check("","Ja gut ...^und","Ja gut... und"); // after an ellipsis the word just follows
        check("","Ja gut ?.^und","Ja gut?. und");
        check("","Ja gut . -",  "Ja gut. -");       // Space confirmed the space: a dash after it stays apart
        check("","Ja gut . .",  "Ja gut. .");
        check("","Ja gut . <",  "Ja gut.");         // and Delete then removes just that space
        check("","Danke !:)",   "Danke! :)");       // an emoticon is no closing mark
        check("","gut .(",      "Gut. (");
    }
    private boolean shift(){try{java.lang.reflect.Field f=SatzIME.class.getDeclaredField("shift");f.setAccessible(true);return f.getBoolean(ime);}catch(ReflectiveOperationException e){throw new AssertionError(e);}}
}
