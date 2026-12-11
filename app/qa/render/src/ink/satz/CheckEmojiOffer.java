package ink.satz;

import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Emoji in the strip (EmojiWords), desktop check (R): which words bring which emoji, and in the real keyboard service that the
 * emoji stands third while the word is typed, a tap writes word and emoji in one change, and nothing shows where it may not.
 *   SATZ_RENDER_CLASS=ink.satz.CheckEmojiOffer render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckEmojiOffer {

    @Test public void words()throws Exception{
        java.util.Map<String,String> m;
        try(java.io.InputStream in=new java.io.FileInputStream(System.getProperty("emoji.tsv","../../assets/emoji.tsv"))){m=EmojiWords.read(in);}
        catch(java.io.FileNotFoundException e){try(java.io.InputStream in=org.robolectric.RuntimeEnvironment.getApplication().getAssets().open("emoji.tsv")){m=EmojiWords.read(in);}}
        String[][] yes={{"pizza","🍕"},{"hund","🐕"},{"dog","🐕"},{"rocket","🚀"},{"rakete","🚀"},{"katze","🐈"},{"herz","❤️"},{"love","❤️"},{"danke","🙏"},{"kaffee","☕"},{"banane","🍌"},{"geburtstag","🎂"}};
        for(String[] y:yes)assertEquals(y[0],y[1],m.get(y[0]));
        for(String no:new String[]{"man","mann","frau","kind","elf","hut","rat","fee","liebe","watch","train","schlange","krebs","person","ring","rock","flagge","mal","plus","minus","pause","damen","herren","wiederholen","aufnehmen","verboten","beleg","leiter","link","label","end","back","ice"})assertNull(no,m.get(no));
        System.out.println("emoji words: "+m.size());
    }
    // ---- In the keyboard service ----

    private SatzIME ime;private Field ic;private int sel=-1;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();int depth;String seen;final List<String> updates=new ArrayList<>();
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
    }
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private void open(){
        FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();ime.onCreateInputView();
        for(int i=0;i<200&&!ime.vault().ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){Thread.currentThread().interrupt();}idle();}
    }
    private void field(int variation){
        ic=new Field(new View(ime));ic.seen="";Selection.setSelection(ic.text,0);
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|variation;e.packageName="org.example";e.fieldId=variation+sel+2;
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();sel=0;
    }
    private void report(){
        int s=Selection.getSelectionEnd(ic.text),c0=BaseInputConnection.getComposingSpanStart(ic.text),c1=BaseInputConnection.getComposingSpanEnd(ic.text);
        ime.onUpdateSelection(sel,sel,s,s,c0,c1);sel=s;idle();
    }
    private void type(String keys){
        for(int i=0;i<keys.length();i++){char c=keys.charAt(i);if(Character.isLetter(c))ime.letter(String.valueOf(c),null);else ime.separator(String.valueOf(c));report();}
    }
    /** Types the text in a fresh field, taps the offer and returns the field's text and how many changes the app saw for the tap. */
    private String tap(String typed){
        field(InputType.TYPE_TEXT_FLAG_MULTI_LINE);type(typed);StripOffer o=ime.stripOffer();assertNotNull("offer after \""+typed+"\"",o);
        int before=ic.updates.size();ime.useStripOffer(o);report();
        assertEquals("one change for the app",1,ic.updates.size()-before);
        return ic.text.toString();
    }
    private java.lang.reflect.Field candidates;
    private List<String> strip()throws Exception{for(int i=0;i<60;i++){Thread.sleep(20);idle();}if(candidates==null){candidates=Board.class.getDeclaredField("candidates");candidates.setAccessible(true);}
        @SuppressWarnings("unchecked") List<String> l=(List<String>)candidates.get(ime.board);return l;}
    @Test public void tapWritesWordAndEmoji()throws Exception{
        open();
        field(InputType.TYPE_TEXT_FLAG_MULTI_LINE);type("lust auf Pizza");List<String> l=strip();
        assertTrue("emoji in the strip: "+l,l.contains("🍕"));assertTrue("third or last: "+l,l.indexOf("🍕")==Math.min(2,l.size()-1));
        int before=ic.updates.size();ime.choose("🍕");report();
        assertEquals("the emoji takes the word's place","Lust auf 🍕 ",ic.text.toString());
        assertEquals("one change for the app",1,ic.updates.size()-before);
        type("lecker");assertEquals("Lust auf 🍕 lecker",ic.text.toString());
    }
    @Test public void onlyWhereAllowed()throws Exception{
        open();
        field(InputType.TYPE_TEXT_FLAG_MULTI_LINE);type("Pizz");assertFalse("only the whole word",strip().contains("🍕"));
        field(InputType.TYPE_TEXT_VARIATION_PASSWORD);type("pizza");assertFalse("password field",strip().contains("🍕"));
        ime.prefs.edit().putBoolean("emojiSuggest",false).commit();
        field(InputType.TYPE_TEXT_FLAG_MULTI_LINE);type("pizza");assertFalse("switched off",strip().contains("🍕"));
        ime.prefs.edit().putBoolean("emojiSuggest",true).commit();
        ime.prefs.edit().putBoolean("private",true).commit();
        field(InputType.TYPE_TEXT_FLAG_MULTI_LINE);type("pizza");assertFalse("private mode",strip().contains("🍕"));
        ime.prefs.edit().putBoolean("private",false).commit();
        // An emoji word typed, then the word changed: the emoji of the old word is not written.
        field(InputType.TYPE_TEXT_FLAG_MULTI_LINE);type("pizza");strip();type("s");ime.choose("🍕");report();
        assertFalse(ic.text.toString(),ic.text.toString().contains("🍕"));
    }
}
