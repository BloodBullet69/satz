package ink.satz;

import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;
import android.text.SpannableStringBuilder;
import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
/**
 * Undo and Redo in editors that apply a batch edit only when it ends and answer reads inside it from the old text (Jetpack
 * Compose's RecordingInputConnection, Chrome), from the maintainer's finding of 2026-12-11: mark all, Delete, bring it back, Undo, Redo
 * only marked the whole text. Robolectric, desktop check R. Synthetic text only.
 *   SATZ_RENDER_CLASS=ink.satz.CheckUndoBringBack render.sh x x <out>
 */
public class CheckUndoBringBack {
    private SatzIME ime;private EditText view;private InputConnection ic;private int s0,s1;
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));}
    private void open(){
        FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();ime.onCreateInputView();
        for(int i=0;i<200&&!ime.vault().ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}idle();}
    }
    /** An editor that applies edits only when the batch ends and answers reads from the text as it was (Jetpack Compose's
     *  RecordingInputConnection, Chrome). */
    private final class Lazy extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();int depth;boolean flushing,insertOnSelect;final java.util.ArrayList<Runnable> queue=new java.util.ArrayList<>();
        Lazy(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
        private boolean q(Runnable r){if(depth>0)queue.add(r);else r.run();return true;}
        @Override public boolean beginBatchEdit(){if(!flushing)depth++;return true;}
        @Override public boolean endBatchEdit(){if(flushing)return false;if(depth>0&&--depth==0){java.util.ArrayList<Runnable> run=new java.util.ArrayList<>(queue);queue.clear();flushing=true;try{for(Runnable r:run)r.run();}finally{flushing=false;}}return depth>0;}
        @Override public boolean setSelection(int a,int b){if(insertOnSelect){insertOnSelect=false;text.insert(0,"X");}return q(()->super.setSelection(a,b));}
        @Override public boolean commitText(CharSequence t,int p){return q(()->super.commitText(t,p));}
        @Override public boolean setComposingText(CharSequence t,int p){return q(()->super.setComposingText(t,p));}
        @Override public boolean setComposingRegion(int a,int b){return q(()->super.setComposingRegion(a,b));}
        @Override public boolean finishComposingText(){return q(()->super.finishComposingText());}
        @Override public boolean deleteSurroundingText(int a,int b){return q(()->super.deleteSurroundingText(a,b));}
    }
    private Lazy lazy;
    private Editable ed(){return lazy!=null?lazy.text:view.getText();}
    private void lazyField(String initial){
        lazy=new Lazy(new View(ime));lazy.text.append(initial);Selection.setSelection(lazy.text,initial.length());ic=lazy;
        EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;e.packageName="org.example";e.fieldId=8;e.initialSelStart=e.initialSelEnd=initial.length();
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException x){throw new AssertionError(x);}
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();s0=s1=initial.length();report();
    }
    private void field(String initial){
        view=new EditText(ime);view.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);view.setText(initial);view.setSelection(initial.length());
        EditorInfo e=new EditorInfo();ic=view.onCreateInputConnection(e);e.packageName="org.example";e.fieldId=7;e.initialSelStart=e.initialSelEnd=initial.length();
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException x){throw new AssertionError(x);}
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();s0=s1=initial.length();report();
    }
    private void report(){
        int a=Selection.getSelectionStart(ed()),b=Selection.getSelectionEnd(ed());
        ime.onUpdateSelection(s0,s1,a,b,BaseInputConnection.getComposingSpanStart(ed()),BaseInputConnection.getComposingSpanEnd(ed()));s0=a;s1=b;idle();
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
    private String text(){return ed().toString();}
    private String state(){return "["+text()+"] sel="+Selection.getSelectionStart(ed())+".."+Selection.getSelectionEnd(ed())+" comp="+BaseInputConnection.getComposingSpanStart(ed())+".."+BaseInputConnection.getComposingSpanEnd(ed())+" undo="+ime.canUndo()+" offer="+ime.deletedOffer();}
    private void mark(int a,int b){Selection.setSelection(ed(),a,b);report();}

    /** Control: a real EditText (applies each edit at once). Mark all, Delete, bring it back, Undo, Redo. */
    @Test public void editText(){
        open();field("Vorhandener Text hier");
        mark(0,text().length());type("<");assertEquals("",text());
        undo();assertEquals("Vorhandener Text hier",text());
        redo();System.out.println("E redo: "+state());assertEquals("",text());
        undo();System.out.println("E undo: "+state());assertEquals("Vorhandener Text hier",text());
    }
    /** Finding of 11.12.: in an editor that applies a batch only at its end, Redo after bringing deleted text back only marked it. */
    @Test public void lazyBringBackRedo(){
        open();lazyField("Vorhandener Text hier");
        mark(0,text().length());type("<");assertEquals("deleted",ime.deletedOffer(),"Vorhandener Text hier");
        undo();System.out.println("L bring back: "+state());assertEquals("Vorhandener Text hier",text());
        redo();System.out.println("L redo: "+state());
        assertEquals("Redo marked instead of deleting","",text());
        undo();System.out.println("L undo: "+state());
        assertEquals("Vorhandener Text hier",text());
        assertEquals("cursor after the text",21,Selection.getSelectionStart(ed()));assertEquals(21,Selection.getSelectionEnd(ed()));
    }
    /** The same editor: Undo and Redo of typed words. */
    @Test public void lazyTypedUndoRedo(){
        open();lazyField("");type("Hallo du da ");
        undo();System.out.println("M undo: "+state());assertEquals("Hallo du ",text());
        assertEquals("nothing left marked",Selection.getSelectionStart(ed()),Selection.getSelectionEnd(ed()));
        redo();System.out.println("M redo: "+state());assertEquals("Hallo du da ",text());
        undo();undo();System.out.println("M undo2: "+state());assertEquals("Hallo ",text());
    }
    /** The app changes the text just as the selection is set: nothing is replaced and the marking is put back. */
    @Test public void changedUnderSelectionKeepsCursor(){
        open();lazyField("");type("Hallo du da ");lazy.insertOnSelect=true;
        undo();System.out.println("N undo: "+state());
        assertEquals("XHallo du da ",text());
        assertEquals("selection put back",Selection.getSelectionStart(ed()),Selection.getSelectionEnd(ed()));
    }
}
