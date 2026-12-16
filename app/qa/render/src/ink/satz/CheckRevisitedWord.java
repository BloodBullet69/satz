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
    /** Long words with few forms filled the strip with one or two words (maintainer's finding of 16.12.2026): words that begin
     *  like them fill the rest, a misspelling takes them from its correction, and a strip that was full stays as it was. */
    @Test public void longWordsFillTheStrip(){
        open();Predictor pr=(Predictor)get(SatzIME.class,ime,"predictor");
        Map<String,String[]> cases=new LinkedHashMap<>();
        cases.put("Das ist offensichtlich ein Straftatbestand",new String[]{"Straftatbestand","Straftatbestände"});
        cases.put("Das war offensichtlich nicht gewollt. ",new String[]{"offensichtlich","offensichtliche"});
        cases.put("Wir treffen uns ausserhalb der Stadt. ",new String[]{"ausserhalb","außerhalb"});
        for(Map.Entry<String,String[]> e:cases.entrySet()){
            String text=e.getKey(),word=e.getValue()[0];field(text);int start=text.indexOf(word);
            for(int at:new int[]{start+1,start+word.length()/2,start+word.length()}){
                tap(at);List<String> s=strip();System.out.println(word+" @"+(at-start)+": "+s);
                assertEquals("three offers for \""+word+"\": "+s,3,s.size());
                assertEquals("the first word keeps its place: "+s,e.getValue()[1],s.get(0));
                // Real words only, never a stump: "Straftaten" is a word, "Straftatbes" would not be.
                for(String w:s.subList(1,3))assertTrue("a known word, no stump: "+w+" in "+s,pr.known(w));
                // Never a beginning of the word itself (#515), also when it is a word: no "Straftat" for "Straftatbestand".
                for(String w:s)assertFalse("a beginning of the word: "+w+" in "+s,Predictor.norm(word).startsWith(Predictor.norm(w)));
            }
        }
        // Words of the review of #554 offered only their own beginnings ("Frank" for "Frankreich").
        for(String text:new String[]{"Er lebt seit Jahren in Frankreich. ","Das gilt gegebenenfalls auch hier. ","Die Reihenfolge ist egal. "}){
            String word=text.split(" ")[text.startsWith("Er")?5:text.startsWith("Das")?3:1].replace(".","");field(text);tap(text.indexOf(word)+2);
            for(String w:strip())assertFalse(word+" offers its beginning "+w,Predictor.norm(word).startsWith(Predictor.norm(w)));
        }
        // "außerhalb" leads, its relatives follow, not "aussehen" from the misspelling.
        field("Wir treffen uns ausserhalb der Stadt. ");tap("Wir treffen uns ausse".length());List<String> s=strip();
        assertFalse("no relative of the misspelling: "+s,s.contains("aussehen"));
        // A strip that was full stays as it was.
        field("Er wohnt in der Kaserne. ");tap("Er wohnt in der Kas".length());
        assertEquals(Arrays.asList("Kasernen","Kaserolle","Kaiser"),strip());
    }
    /** Edge cases of #554: forms that differ only in the apostrophe count once (#170); an unknown word takes no words of
     *  another language and none where the language of the text is unclear (#555): a place stays empty instead. */
    @Test public void fillsKeepLanguageAndApostrophe(){
        open();Predictor pr=(Predictor)get(SatzIME.class,ime,"predictor");
        field("We moved to southern California last year. ");tap("We moved to southern Califo".length());List<String> s=strip();
        System.out.println("California: "+s);Set<String> seen=new HashSet<>();
        for(String w:s)assertTrue("one word twice, only the apostrophe differs: "+s,seen.add(Predictor.fold(Predictor.norm(w))));
        // An unknown English word on QWERTZ: no German words beside it.
        field("I think this is the theonereasonwhy page. ");tap("I think this is the theone".length());s=strip();System.out.println("theonereasonwhy (English): "+s);
        for(String w:s){double en=pr.englishShare(Predictor.norm(w));assertTrue("a German word beside an English text: "+w+" in "+s,en<0||en>=.5);}
        // Without a clear language before it: no relatives at all.
        assertTrue(pr.relatives("theonereasonwhy","http www loveallpeople org",3).isEmpty());
        assertTrue(pr.relatives("theonereasonwhy","",3).isEmpty());
        // A clearly German text keeps its fills for an unknown word.
        for(String w:pr.relatives("Gastmannschaftsbus","wir fuhren mit dem",3)){double en=pr.englishShare(Predictor.norm(w));assertTrue("German text, English word "+w,en<.5);}
    }
    @Test public void cursorInWord(){
        open();
        word("We should help each other more often. ","other",true);
        word("We should help each other more often. ","each",false);
        word("Wir sollten einander öfter helfen. ","einander",false);
        word("Kannst du mir morgen helfen? ","morgen",false);
    }
}
