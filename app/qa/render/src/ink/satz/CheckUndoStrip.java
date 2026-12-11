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
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * The strip around Undo (the maintainer's feedback of 2026-12-11), in the real keyboard service (Robolectric, desktop check R): after Undo
 * the strip keeps Undo and Redo in fixed places, also when words come back, until the next edit; the tools never get Redo
 * added (nothing shifts); in an empty field the Tools sign stays and opens the strip editor. No lexicon. Synthetic text only.
 *   SATZ_RENDER_CLASS=ink.satz.CheckUndoStrip render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckUndoStrip {
    private SatzIME ime;private View root;private Field ic;private int s0,s1;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
    }
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private void open(){
        FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        android.widget.FrameLayout host=new android.widget.FrameLayout(a);host.addView(root,new android.widget.FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        for(int i=0;i<200&&!ime.vault().ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}idle();}
    }
    private void field(String initial){
        ic=new Field(new View(ime));ic.text.append(initial);Selection.setSelection(ic.text,initial.length());
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;e.packageName="org.example";e.fieldId=7;
        e.initialSelStart=initial.length();e.initialSelEnd=initial.length();
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();s0=s1=initial.length();report();
    }
    private void report(){
        int a=Selection.getSelectionStart(ic.text),b=Selection.getSelectionEnd(ic.text);
        ime.onUpdateSelection(s0,s1,a,b,BaseInputConnection.getComposingSpanStart(ic.text),BaseInputConnection.getComposingSpanEnd(ic.text));s0=a;s1=b;idle();
    }
    private void type(String keys){
        for(int i=0;i<keys.length();i++){char c=keys.charAt(i);if(Character.isLetter(c))ime.letter(String.valueOf(c),null);else ime.separator(String.valueOf(c));report();}
    }
    /** The ids of the touch targets the keyboard shows, in order. */
    private List<String> keys(){List<String> out=new ArrayList<>();collect(root,out);return out;}
    private static void collect(View v,List<String> out){
        Object id=v.getTag(R.id.key_id);if(id!=null&&v.isShown())out.add(id.toString());
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)collect(((ViewGroup)v).getChildAt(i),out);
    }
    private View key(String id){View v=find(root,id);assertNotNull("no "+id+" among "+keys(),v);return v;}
    private static View find(View v,String id){
        if(id.equals(v.getTag(R.id.key_id))&&v.isShown())return v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View f=find(((ViewGroup)v).getChildAt(i),id);if(f!=null)return f;}
        return null;
    }
    private void tap(String id){View v=key(id);assertTrue(id+" is dimmed",v.isEnabled());v.performClick();report();}
    private void layout(){for(int i=0;i<3;i++){idle();root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,1080,root.getMeasuredHeight());}}

    @Test public void undoRowStaysUntilTheNextEdit(){
        open();field("");type("Bin gleich da ");layout();
        List<String> before=keys();assertTrue(before.contains("Undo"));assertFalse(before.contains("Redo"));
        tap("Undo");layout();assertEquals("Bin gleich ",ic.text.toString());
        List<String> row=keys();assertTrue(row.contains("Undo"));assertTrue(row.contains("Redo"));assertFalse("tools in the Undo row",row.contains("Clipboard"));
        // Words for the cursor come back: the row stays where it is.
        ime.board.suggestions(Arrays.asList("gleich","gleichen","gleiche"));layout();
        assertTrue(keys().contains("Redo"));assertFalse(keys().contains("Suggest gleich"));
        tap("Undo");tap("Redo");layout();assertEquals("Bin gleich ",ic.text.toString());assertTrue(keys().contains("Redo"));
        tap("Redo");layout();assertEquals("Bin gleich da ",ic.text.toString());
        assertTrue(keys().contains("Redo"));assertFalse("Redo after the newest step",key("Redo").isEnabled());
        // The next key ends the row: the tools are back as before, without Redo.
        type("x");ime.board.suggestions(Collections.emptyList());layout();
        assertFalse(keys().contains("Redo"));assertTrue(keys().contains("Clipboard"));
    }
    @Test public void toolsLeaveTheRow(){
        open();field("");type("Bin da ");layout();tap("Undo");layout();assertTrue(keys().contains("Redo"));
        tap("Tools");layout();assertFalse(keys().contains("Redo"));assertTrue(keys().contains("Clipboard"));
        // Undo from the tools again: the row comes back with Redo in its place.
        tap("Undo");layout();assertEquals("",ic.text.toString());assertTrue(keys().contains("Redo"));
        // Only Redo left, row left by Tools: Undo in the tools opens the row again, where Redo brings the word back (review).
        tap("Tools");layout();assertTrue(keys().contains("Clipboard"));tap("Undo");layout();assertEquals("",ic.text.toString());
        tap("Redo");layout();assertEquals("Bin ",ic.text.toString());
    }
    @Test public void toolsSignStaysWithMarkedText(){
        // Review: marked words without suggestions show the actions; Tools leads to the tools and must stay to lead back.
        open();field("ein langer Satz");Selection.setSelection(ic.text,4,15);report();layout();
        assertTrue(keys().contains("Text upper"));tap("Tools");layout();
        assertTrue(keys().contains("Clipboard"));assertTrue("Tools gone with marked text: "+keys(),keys().contains("Tools"));
        tap("Tools");layout();assertTrue(keys().contains("Text upper"));
    }
    @Test public void toolsSignStaysInAnEmptyField(){
        // Maintainer, 2026-12-11: the Tools sign stays in an empty ordinary field and opens the strip editor there (CheckStripEdit).
        open();field("");layout();
        List<String> row=keys();assertTrue(row.contains("Clipboard"));assertTrue("Tools sign missing in an empty field: "+row,row.contains("Tools"));
        tap("Tools");layout();List<String> more=keys();
        assertTrue(more.toString(),more.contains("Edit Clipboard"));assertTrue(more.contains("Edit done"));assertFalse(more.contains("Clipboard"));
        tap("Tools");layout();assertTrue(keys().contains("Clipboard"));
        // Words: Tools leads to the tools.
        type("Bin");layout();ime.board.suggestions(Arrays.asList("Bin","Bind","Bins"));
        assertTrue(keys().contains("Tools"));key("Tools").performClick();assertTrue(keys().contains("Clipboard"));
    }
}
