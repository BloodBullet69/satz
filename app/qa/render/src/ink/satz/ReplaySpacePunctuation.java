package ink.satz;

import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/**
 * Replay for app/everyday/space_punct_replay.py (desktop, R): types every line of -Dreplay.in key by key into a fresh
 * multi-line text field of the real keyboard service (letters as letter keys, everything else as the key that writes it)
 * (Shift switched off before a small letter, as a writer does who wants one) and writes what the field holds afterwards, one line each, to -Dreplay.out. No text is logged.
 *   SATZ_RENDER_CLASS=ink.satz.ReplaySpacePunctuation render.sh x x x -Dreplay.in=<file> -Dreplay.out=<file>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class ReplaySpacePunctuation {
    private static final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
    }
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    @Test public void replay() throws Exception{
        FakeKeyStore.install();SatzIME ime=Robolectric.buildService(SatzIME.class).create().get();ime.onCreateInputView();
        for(int i=0;i<200&&!ime.vault().ready;i++){Thread.sleep(10);idle();}
        java.lang.reflect.Field shift=SatzIME.class.getDeclaredField("shift");shift.setAccessible(true);
        java.lang.reflect.Field started=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");started.setAccessible(true);
        List<String> in=Files.readAllLines(Paths.get(System.getProperty("replay.in")),StandardCharsets.UTF_8),out=new ArrayList<>();
        int type=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE;
        for(String line:in){
            Field ic=new Field(new View(ime));Selection.setSelection(ic.text,0);started.set(ime,ic);
            EditorInfo e=new EditorInfo();e.inputType=type;e.packageName="org.example";e.fieldId=1;e.initialSelStart=e.initialSelEnd=0;
            ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();
            int sel=0;
            for(int i=0;i<line.length();){
                int cp=line.codePointAt(i);String key=new String(Character.toChars(cp));i+=key.length();
                // A writer who wants a small letter where Satz offers a capital switches Shift off first.
                if(Character.isLowerCase(cp))shift.setBoolean(ime,false);
                if(Character.isLetter(cp)||cp=='\'')ime.letter(key,null);else ime.separator(key);
                int s=Selection.getSelectionEnd(ic.text);
                ime.onUpdateSelection(sel,sel,s,s,BaseInputConnection.getComposingSpanStart(ic.text),BaseInputConnection.getComposingSpanEnd(ic.text));sel=s;idle();
            }
            ic.finishComposingText();out.add(ic.text.toString());
            ime.onFinishInputView(true);ime.onFinishInput();
        }
        Files.write(Paths.get(System.getProperty("replay.out")),out,StandardCharsets.UTF_8);
    }
}
