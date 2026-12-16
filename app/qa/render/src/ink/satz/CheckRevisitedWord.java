package ink.satz;

import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Cursor tapped into a word of a finished text (15.12.2026): the strip offers the same choices wherever the cursor stands
 * in the word, never the part before the cursor as a word ("oth" in "oth|er"), in the real keyboard service with the
 * lexicon (Robolectric, desktop check R).
 *   SATZ_RENDER_LEX=1 SATZ_RENDER_CLASS=ink.satz.CheckRevisitedWord render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckRevisitedWord {
    private SatzIME ime;private Field ic;private int sel=-1;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
    }
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private static void pass(long ms){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(ms,TimeUnit.MILLISECONDS);}
    private Object get(Class<?> c,Object o,String name){try{java.lang.reflect.Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(ReflectiveOperationException e){throw new AssertionError(e);}}
    private void open(){
        FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();ime.onCreateInputView();
        for(int i=0;i<500&&(!ime.vault().ready||get(SatzIME.class,ime,"spelling")==null||get(SatzIME.class,ime,"predictor")==null);i++){try{Thread.sleep(20);}catch(InterruptedException e){break;}idle();}
        assertNotNull("predictor loaded",get(SatzIME.class,ime,"predictor"));
    }
    private void field(String initial){
        ic=new Field(new View(ime));ic.text.append(initial);Selection.setSelection(ic.text,initial.length());
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        e.packageName="org.example";e.fieldId=1;e.initialSelStart=e.initialSelEnd=initial.length();
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();sel=initial.length();
    }
    /** A tap into the text: the app moves the cursor and reports it. */
    private void tap(int at){Selection.setSelection(ic.text,at);ime.onUpdateSelection(sel,sel,at,at,-1,-1);sel=at;pass(100);}
    @SuppressWarnings("unchecked")
    private List<String> strip(){
        for(int i=0;i<100;i++){try{Thread.sleep(20);}catch(InterruptedException e){break;}idle();}
        return (List<String>)get(Board.class,ime.board,"candidates");
    }
    private void word(String text,String word,boolean three){
        field(text);int start=text.indexOf(word);assertTrue(start>=0);
        List<String> first=null;
        for(int i=1;i<word.length();i++){
            tap(start+i);List<String> s=strip();
            System.out.println(word.substring(0,i)+"|"+word.substring(i)+": "+s);
            for(int k=1;k<i+1;k++){String part=word.substring(0,k);
                if(!part.equals(word))assertFalse("the part before the cursor is no offer ("+word.substring(0,i)+"|): "+s,s.contains(part)&&!Arrays.asList("I","a").contains(part));}
            if(first==null)first=s;else assertEquals("same strip wherever the cursor stands in \""+word+"\"",first,s);
        }
        if(three)assertEquals("three offers in \""+word+"\": "+first,3,first.size());
        tap(text.length());
    }
    /** Places of the strip that show no word: none answers a tap (maintainer's choice of 15.12.2026). Returns how many there were. */
    private int emptyPlaces(){
        android.widget.LinearLayout row=(android.widget.LinearLayout)get(Board.class,ime.board,"strip");int empty=0;
        String name=ime.getString(ink.satz.keyboard.R.string.kb_a11y_empty_suggestion);
        for(int i=0;i<row.getChildCount();i++){View v=row.getChildAt(i);
            if(v.getContentDescription()==null||!name.contentEquals(v.getContentDescription()))continue;empty++;
            assertFalse("an empty place is not tappable",v.isClickable());assertFalse("no press on an empty place",v.performClick());}
        return empty;
    }
    /** The free places take real words one letter away, never the lexicon's stumps and typing errors (review of #515). */
    @Test public void neighboursAreWords(){
        open();Predictor pr=(Predictor)get(SatzIME.class,ime,"predictor");pr.context("we should help","");
        Map<String,List<String>> bad=new LinkedHashMap<>();
        bad.put("other",Arrays.asList("othe","oher","ocher"));bad.put("each",Arrays.asList("eac"));bad.put("because",Arrays.asList("becuase","becasue","becaus"));
        bad.put("their",Arrays.asList("ther","thei","theyr"));bad.put("strasse",Arrays.asList("strass","strausse"));
        for(Map.Entry<String,List<String>> e:bad.entrySet()){List<String> n=pr.neighbours(e.getKey(),8);System.out.println(e.getKey()+" -> "+n);
            for(String b:e.getValue())assertFalse(e.getKey()+" offers "+b+": "+n,n.contains(b)||n.contains(Predictor.upper(b)));}
        assertTrue("Hause keeps Haus",pr.neighbours("Hause",8).contains("Haus"));
        // In the strip: "other" has two longer forms, the third place comes from the neighbours.
        field("We should help each other more often. ");int at="We should help each ot".length();tap(at);List<String> s=strip();
        assertEquals("three for other: "+s,3,s.size());assertTrue("third from the neighbours: "+s,pr.neighbours("other",3).contains(s.get(2)));
    }
    /** A word from the strip for a revisited word comes back with one Undo, at the end of the text too (#516). */
    private void undoOnce(String text,String word,int into,String pick){
        field(text);int at=text.indexOf(word)+into;tap(at);strip();
        ime.choose(pick);sel=-1;tap(Selection.getSelectionEnd(ic.text));String chosen=ic.text.toString();
        System.out.println(word+" -> "+pick+": \""+chosen+"\"");assertTrue("the strip word is in: "+chosen,chosen.contains(pick));
        ime.undoEdit(false);pass(100);
        assertEquals("one Undo gives back \""+word+"\" after "+pick,text,ic.text.toString());
    }
    @Test public void undoBringsWordBack(){
        open();
        undoOnce("We should help each other","other",3,"Otter");          // common end "er" (#516)
        undoOnce("We should help each other","other",3,"others");         // common start
        undoOnce("We should help each other","other",3,"mother");         // nothing in common at the end
        undoOnce("We should help each other more often.","other",3,"Otter"); // text after the word
    }
    @Test public void emptyPlaceIsQuiet(){
        open();field("Wir sehen uns ");strip();
        ime.board.suggestions(Arrays.asList("morgen"));idle();
        assertEquals("two empty places beside one word",2,emptyPlaces());
    }
    @Test public void cursorInWord(){
        open();
        word("We should help each other more often. ","other",true);
        word("We should help each other more often. ","each",false);
        word("Wir sollten einander öfter helfen. ","einander",false);
        word("Kannst du mir morgen helfen? ","morgen",false);
    }
}
