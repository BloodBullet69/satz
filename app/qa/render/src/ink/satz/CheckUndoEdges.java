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
 * Undo and Redo at the edges, from the independent review of PR #351 (Robolectric, desktop check R): the app changed the field
 * and its report is late, an editor that ignores setSelection, a strip word after a finished word, Undo mid-word, private input
 * switched on in Settings while the field stays open. Synthetic text only.
 *   SATZ_RENDER_CLASS=ink.satz.CheckUndoEdges render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckUndoEdges {
    boolean ignoreSel;private SatzIME ime;private Field ic;private int s0,s1;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
        @Override public boolean setSelection(int a,int b){return ignoreSel||super.setSelection(a,b);}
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


    /** R1: the app put text before the cursor and its report has not arrived when Undo is tapped. */
    @Test public void lateReportBeforeCursor(){
        open();field("");type("Hallo ");
        ic.text.insert(0,"XY");   // no report yet
        ime.undoEdit(false);report();
        System.out.println("R1 lateReport: ["+text()+"]");
        assertTrue("text lost: "+text(),text().startsWith("XY"));
    }
    /** R2: the same with the field's start not in the context (longer text). */
    @Test public void lateReportLongText(){
        open();field("");type("Das ist ein etwas laengerer Satz mit vielen Woertern hier ");
        ic.text.insert(0,"AB");
        ime.undoEdit(false);report();
        System.out.println("R2 lateReportLong: ["+text()+"]");
        assertTrue("text changed: "+text(),text().startsWith("ABDas"));
    }
    /** R3: an editor that ignores setSelection but says yes. */
    @Test public void ignoredSetSelection(){
        open();field("");type("Hallo du ");ignoreSel=true;
        ime.undoEdit(false);report();String a=text();
        ime.undoEdit(true);report();String b=text();
        ime.undoEdit(false);report();String c=text();
        System.out.println("R3 ignoredSel: ["+a+"] ["+b+"] ["+c+"]");
        assertEquals("Hallo du ",c);
    }
    /** #583: an editor takes setSelection but keeps its old selection, and the same text with the same text around it stands
     *  marked in another paragraph: Undo writes nothing there. */
    @Test public void keptSelectionOtherParagraph(){
        open();
        String a="Wir treffen uns morgen am Bahnhof. ",b="Dann gehen wir zusammen essen.\n";
        String start=a+"Hallo "+b+a,end=b;field(start+end,start.length(),start.length(),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        type("Hallo ");assertEquals(a+"Hallo "+b+a+"Hallo "+b,text());
        // The writer marks the same word in the first paragraph; the editor then ignores the move Undo asks for.
        Selection.setSelection(ic.text,a.length(),a.length()+6);report();ignoreSel=true;
        undo();ignoreSel=false;
        assertEquals("nothing replaced in the first paragraph",a+"Hallo "+b+a+"Hallo "+b,text());
    }
    /** R4: a word from the strip after a finished word: its own step? */
    @Test public void pickAfterWord(){
        open();field("");type("Hallo ");ime.choose("Welt");report();String t=text();
        ime.undoEdit(false);report();
        System.out.println("R4 pick: ["+t+"] -> ["+text()+"]");
        assertEquals("Hallo ",text());
    }
    /** R5: Undo while a word is still being written, then typing on. */
    @Test public void undoMidWordThenType(){
        open();field("");type("Hallo du");ime.undoEdit(false);report();String a=text();type("ihr ");
        System.out.println("R5 midword: ["+a+"] -> ["+text()+"]");
        assertEquals("Hallo ihr ",text());
    }
    /** R6: Delete a word, move the cursor elsewhere by tapping (report only), Undo. */
    @Test public void deleteMoveUndo(){
        open();field("");type("eins zwei drei ");type("<<<<<");
        Selection.setSelection(ic.text,2);report();
        ime.undoEdit(false);report();
        System.out.println("R6 deleteMove: ["+text()+"] sel="+Selection.getSelectionStart(ic.text));
        assertEquals("Eins zwei drei ",text());   // the field capitalizes its first word
    }
    /** R7: settings switch private on while the field stays open (no keyboard toggle). */
    @Test public void privateFromPrefs(){
        open();field("");type("hallo ");
        ime.getSharedPreferences("preferences",0).edit().putBoolean("private",true).commit();idle();
        type("geheim ");
        System.out.println("R7 privatePref: canUndo="+ime.canUndo()+" text=["+text()+"]");
        ime.undoEdit(false);report();
        System.out.println("R7 after undo: ["+text()+"]");
        assertFalse("history kept in private input",ime.canUndo());
        assertEquals("Hallo geheim ",text());
        ime.getSharedPreferences("preferences",0).edit().putBoolean("private",false).commit();idle();
        assertFalse("old history came back",ime.canUndo());
    }
    /** R8: field switch and back: history comes back; other app's field same text untouched. */
    @Test public void switchFields(){
        open();field("");type("Hallo ");
        field("Hallo ",6,6,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        System.out.println("R8 other field canUndo="+ime.canUndo());
        assertFalse("history of another field",ime.canUndo());
    }
}
