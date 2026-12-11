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
 * Undo and Redo in the real keyboard service (Robolectric, desktop check R): typed words, a correction at Space, marked text
 * deleted and brought back, Redo, a field the app changed (nothing taken back, nothing written twice), and no history in password
 * fields or private input. Synthetic text only.
 *   SATZ_RENDER_CLASS=ink.satz.CheckUndo render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckUndo {
    private SatzIME ime;private Field ic;private int s0,s1;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
    }
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private void open(){
        FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();ime.onCreateInputView();
        for(int i=0;i<200&&!ime.vault().ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}idle();}
        // The spelling model loads on the prediction thread from lex.pack; the correction case needs it.
        for(int i=0;i<3000&&spelling()==null;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}idle();}
        assertNotNull("spelling model did not load",spelling());
    }
    private Object spelling(){
        try{java.lang.reflect.Field f=SatzIME.class.getDeclaredField("spelling");f.setAccessible(true);return f.get(ime);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private void field(String initial,int a,int b,int type){
        ic=new Field(new View(ime));ic.text.append(initial);Selection.setSelection(ic.text,a,b);
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=type;e.packageName="org.example";e.fieldId=initial.length()+type;e.initialSelStart=a;e.initialSelEnd=b;
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();s0=a;s1=a;report();
    }
    private void field(String initial){field(initial,initial.length(),initial.length(),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);}
    /** The app's report after an edit, with the composing span as the editor holds it. */
    private void report(){
        int a=Selection.getSelectionStart(ic.text),b=Selection.getSelectionEnd(ic.text);
        ime.onUpdateSelection(s0,s1,a,b,BaseInputConnection.getComposingSpanStart(ic.text),BaseInputConnection.getComposingSpanEnd(ic.text));s0=a;s1=b;idle();
    }
    private void type(String keys){
        for(int i=0;i<keys.length();i++){
            char c=keys.charAt(i);
            if(c=='<')ime.delete();else if(Character.isLetter(c))ime.letter(String.valueOf(c),null);else ime.separator(String.valueOf(c));
            report();
        }
    }
    private void undo(){ime.undoEdit(false);report();}
    private void redo(){ime.undoEdit(true);report();}
    private String text(){return ic.text.toString();}

    @Test public void wordsComeBackOneByOne(){
        open();field("");type("Bin gleich da ");
        assertEquals("Bin gleich da ",text());assertTrue(ime.canUndo());
        undo();assertEquals("Bin gleich ",text());
        undo();assertEquals("Bin ",text());assertTrue(ime.canRedo());
        redo();redo();assertEquals("Bin gleich da ",text());assertFalse(ime.canRedo());
        undo();type("du ");assertEquals("Bin gleich du ",text());assertFalse(ime.canRedo());
    }
    @Test public void correctionComesBackBeforeItsWord(){
        open();field("");type("Ich habe heute nciht ");
        assertEquals("Ich habe heute nicht ",text());
        undo();assertEquals("Ich habe heute nicht",text());
        undo();assertEquals("Ich habe heute nciht",text());
        undo();assertEquals("Ich habe heute ",text());
    }
    @Test public void deletedSelectionComesBack(){
        open();String all="Lieber Paul, danke für gestern. Bis bald!";
        field(all,0,all.length(),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        ime.delete();report();
        assertEquals("",text());assertNotNull(ime.deletedOffer());
        undo();assertEquals(all,text());assertNull(ime.deletedOffer());
        redo();assertEquals("",text());
        undo();assertEquals(all,text());
        // The offer ends with the next edit.
        field("eins zwei",0,9,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);ime.delete();report();assertNotNull(ime.deletedOffer());
        type("x");assertNull(ime.deletedOffer());
    }
    @Test public void deleteRunComesBackWhole(){
        open();field("");type("Eins zwei drei <<<<<<<<<<");
        assertEquals("Eins ",text());
        undo();assertEquals("Eins zwei drei ",text());
    }
    @Test public void appChangedTheFieldNothingHappens(){
        open();field("");type("Hallo du ");
        ic.text.insert(0,">> ");Selection.setSelection(ic.text,ic.text.length());report();
        ime.undoEdit(false);report();assertEquals(">> Hallo du ",text());
        field("");type("Bis gleich ");
        ic.text.clear();Selection.setSelection(ic.text,0);report();   // a chat app empties the field after Send
        ime.undoEdit(false);report();assertEquals("",text());assertFalse(ime.canUndo());
    }
    @Test public void noneInPasswordFieldsOrPrivateInput(){
        open();field("",0,0,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);type("geheim ");
        assertFalse(ime.canUndo());
        field("");type("hallo ");assertTrue(ime.canUndo());
        ime.privacy();assertFalse(ime.canUndo());type("noch ");assertFalse(ime.canUndo());ime.privacy();
    }
}
