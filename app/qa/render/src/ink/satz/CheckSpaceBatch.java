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
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

/**
 * SPACE_IN_BATCH in the real keyboard service (Robolectric, desktop check R): a word Satz replaces at Space, a chosen
 * suggestion and punctuation swapped with its space reach the app together with their space as one change, as one key
 * press of Gboard (AOSP LatinIME wraps each key in one batch edit) does. Editors that hand every change to app state and
 * write that state back (a text field with asynchronous state, e.g. in Compose) can drop the second of two quick changes:
 * the maintainer's report of 2026-12-05, no space after a correction while editing a sent message in a chat app.
 * The editor here counts the changes an app would see: one per edit outside a batch, one per closed outer batch.
 *   SATZ_RENDER_CLASS=ink.satz.CheckSpaceBatch render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckSpaceBatch {
    private SatzIME ime;private Field ic;
    /** An editor over an Editable that reports the cursor back, as an app does, and counts the text changes its app sees. */
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        int depth;String seen;final List<String> updates=new ArrayList<>();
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
        for(int i=0;i<200&&!ime.vault().ready;i++){sleep();idle();}
        // The spelling model loads on the prediction thread from lex.pack; corrections need it.
        for(int i=0;i<3000&&spelling()==null;i++){sleep();idle();}
        assertNotNull("spelling model did not load",spelling());
    }
    private Object spelling(){
        try{java.lang.reflect.Field f=SatzIME.class.getDeclaredField("spelling");f.setAccessible(true);return f.get(ime);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static void sleep(){try{Thread.sleep(10);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private int sel=-1;
    private void field(String initial){
        ic=new Field(new View(ime));ic.text.append(initial);Selection.setSelection(ic.text,initial.length());ic.seen=initial;
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;e.packageName="org.example";
        e.fieldId=initial.length();e.initialSelStart=e.initialSelEnd=initial.length();
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();sel=initial.length();
    }
    private void report(){
        int s=Selection.getSelectionEnd(ic.text),c0=BaseInputConnection.getComposingSpanStart(ic.text),c1=BaseInputConnection.getComposingSpanEnd(ic.text);
        ime.onUpdateSelection(sel,sel,s,s,c0,c1);sel=s;idle();
    }
    /** Types the keys; returns the most app-visible changes one key caused. */
    private int type(String keys){
        int most=0;
        for(int i=0;i<keys.length();i++){
            char c=keys.charAt(i);int before=ic.updates.size();
            if(c=='<')ime.delete();
            else if(Character.isLetter(c))ime.letter(String.valueOf(c),null);
            else ime.separator(String.valueOf(c));
            most=Math.max(most,ic.updates.size()-before);report();
        }
        return most;
    }
    private void typing(String initial,String keys,String want){
        field(initial);int most=type(keys);
        assertEquals("\""+initial+"\" + "+keys,want,ic.text.toString());
        assertEquals("\""+initial+"\" + "+keys+": app changes per key "+ic.updates,1,most);
    }
    @Test public void correctionAndSpaceAreOneChange(){
        open();
        // A new field and a prefilled one (editing a sent message) with the cursor at its end.
        typing("","Ich habe heute nciht ","Ich habe heute nicht ");
        typing("Hallo, das ist ein Test."," Wir sehen uns mprgen ","Hallo, das ist ein Test. Wir sehen uns morgen ");
        typing("Hallo, das ist ein Test. ","Ich komme mprgen ","Hallo, das ist ein Test. Ich komme morgen ");
    }
    @Test public void sameTextAsBefore(){
        open();
        // The text stays as on main 9a36364 (same script there). Punctuation right after a correction takes the place of its space.
        field("");type("Ich habe heute nciht .");assertEquals("Ich habe heute nicht. ",ic.text.toString());
        field("");type("Ich habe heute nciht ,und");assertEquals("Ich habe heute nicht, und",ic.text.toString());
        field("");type("Ja gut .<");assertEquals("Ja gut .",ic.text.toString());
        field("Hallo. ");type("Morg");ime.choose("Morgen");report();type(".");assertEquals("Hallo. Morgen. ",ic.text.toString());
        // Delete right after a correction gives back the typed word (last: the word then rests as declined).
        field("");type("Ich habe heute nciht <");assertEquals("Ich habe heute nciht",ic.text.toString());
    }
    @Test public void typedSpaceIsOneChange(){
        open();
        typing("","Das ist gut ","Das ist gut ");
        typing("Hallo. ","Das ist gut ","Hallo. Das ist gut ");
    }
    @Test public void swappedPunctuationIsOneChange(){
        open();
        typing("","Ja gut .","Ja gut. ");
        typing("Hallo. ","Ja gut ,und","Hallo. Ja gut, und");
    }
    @Test public void chosenSuggestionIsOneChange(){
        open();
        field("Hallo. ");type("Morg");int before=ic.updates.size();
        ime.choose("Morgen");report();
        assertEquals("Hallo. Morgen ",ic.text.toString());
        assertEquals("app changes for the chosen word "+ic.updates.subList(before,ic.updates.size()),1,ic.updates.size()-before);
        // A word already in the field, replaced from the strip at the field's end, gets its space in the same change.
        field("Das ist gut");before=ic.updates.size();
        ime.choose("guter");report();
        assertEquals("Das ist guter ",ic.text.toString());
        assertEquals("app changes for the replaced word "+ic.updates.subList(before,ic.updates.size()),1,ic.updates.size()-before);
    }
}
