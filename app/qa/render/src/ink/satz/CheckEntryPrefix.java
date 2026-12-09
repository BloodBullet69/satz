package ink.satz;

import android.text.Editable;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** A remembered entry chosen in a typed field replaces the text before the cursor once (#255; cases from PR #257, reworked). */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckEntryPrefix {
    private static class Field extends BaseInputConnection {
        final SpannableStringBuilder text=new SpannableStringBuilder("Al suffix");
        boolean acceptDelete=true,acceptWrite=true;
        Field(){super(new View(RuntimeEnvironment.getApplication()),true);Selection.setSelection(text,2);}
        @Override public Editable getEditable(){return text;}
        @Override public boolean deleteSurroundingText(int before,int after){return acceptDelete&&super.deleteSurroundingText(before,after);}
        @Override public boolean commitText(CharSequence value,int cursor){return acceptWrite&&super.commitText(value,cursor);}
    }
    @Test public void replacesPrefixAndKeepsSuffix(){
        Field field=new Field();
        assertTrue(SatzIME.replaceBeforeCursor(field,"Alex"));
        assertEquals("Alex suffix",field.text.toString());
    }
    @Test public void refusedDeletionWritesNothing(){
        Field field=new Field();field.acceptDelete=false;
        assertFalse(SatzIME.replaceBeforeCursor(field,"Alex"));
        assertEquals("Al suffix",field.text.toString());
    }
    @Test public void refusedWriteIsNotCounted(){
        Field field=new Field();field.acceptWrite=false;
        assertFalse(SatzIME.replaceBeforeCursor(field,"Alex"));
        assertEquals(" suffix",field.text.toString());
    }
    @Test public void emptyPrefixOnlyWrites(){
        Field field=new Field();Selection.setSelection(field.text,0);field.acceptDelete=false;
        assertTrue(SatzIME.replaceBeforeCursor(field,"Alex"));
        assertEquals("AlexAl suffix",field.text.toString());
    }
}
