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
 * Issue #241 in the real keyboard service (Robolectric, desktop check R): an apostrophe from the symbol layer joins the word
 * being typed, as the one from the letter layer does. Before the fix it replaced that word ("es geht" + ' gave "Es '").
 *   SATZ_RENDER_CLASS=ink.satz.CheckSymbolApostrophe render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckSymbolApostrophe {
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
    /** Types the words on the letter layer, then the apostrophe on the given layer. */
    private String apostrophe(String words,boolean symbolLayer){
        field("");type(words);
        ime.symbols=symbolLayer;ime.letter("'",null);report();ime.symbols=false;
        return ic.text.toString();
    }
    @Test public void symbolApostropheKeepsTheWord(){
        open();
        assertEquals("Es geht'",apostrophe("es geht",true));
        assertEquals("Hallo'",apostrophe("hallo",true));
        assertEquals("We think it'",apostrophe("we think it",true));
    }
    @Test public void sameAsLetterLayer(){
        open();
        for(String w:new String[]{"es geht","hallo","we think it"})assertEquals(w,apostrophe(w,false),apostrophe(w,true));
        // After a space nothing is being typed: the apostrophe stands alone, on both layers.
        assertEquals("Es geht '",apostrophe("es geht ",true));
        assertEquals("Es geht '",apostrophe("es geht ",false));
        // The word goes on after the apostrophe ("geht's") and a space still ends it.
        field("");type("es geht");ime.symbols=true;ime.letter("'",null);report();ime.symbols=false;type("s ");
        assertEquals("Es geht's ",ic.text.toString());
    }
}
