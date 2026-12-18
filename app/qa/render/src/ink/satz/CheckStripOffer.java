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
 * Date and result offers in the strip (#321, #322), desktop check (R): which text brings which offer, and in the real keyboard
 * service that the offer comes only where it may, writes only on a tap, as one change, and nothing once the text moved on.
 *   SATZ_RENDER_CLASS=ink.satz.CheckStripOffer render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckStripOffer {
    private static final LocalDate THURSDAY=LocalDate.of(2026,12,10);
    private static String date(String t){return String.valueOf(StripOffer.date(t,THURSDAY));}
    private static String calc(String t,boolean german){return String.valueOf(StripOffer.calc(t,german));}

    @Test public void dates(){
        assertEquals("DATE Fr., 11.12. -1 + (Fr., 11.12.) ",date("bis morgen "));
        assertEquals("DATE Fr., 11.12. -1 + (Fr., 11.12.) ",date("Morgen "));            // sentence start
        assertEquals("DATE Fr., 11.12. -1 + (Fr., 11.12.) ",date("Ok. Morgen "));
        assertEquals("null",date("Guten Morgen "));                                         // the noun
        assertEquals("DATE Do., 10.12. -1 + (Do., 10.12.) ",date("heute "));
        assertEquals("DATE Sa., 12.12. -1 + (Sa., 12.12.) ",date("übermorgen "));
        assertEquals("DATE Fr., 11.12. -1 +, 11.12. ",date("am Freitag "));
        assertEquals("DATE Do., 17.12. -1 +, 17.12. ",date("am Donnerstag "));                // today's weekday: a week ahead
        assertEquals("DATE Mo., 14.12. -1 +, 14.12. ",date("nächsten Montag "));
        assertEquals("null",date("letzten Freitag "));
        assertEquals("null",date("jeden Freitag "));
        assertEquals("DATE Fri, Dec 11 -1 +, Dec 11 ",date("see you friday "));
        assertEquals("DATE Fri, Dec 11 -1 + (Fri, Dec 11) ",date("see you tomorrow "));
        assertEquals("null",date("last Friday "));
        assertEquals("null",date("bis morgen"));                                            // not yet ended
        assertEquals("null",date("bis morgen  "));
        assertEquals("null",date("morgens "));
        assertEquals("null",date("heute morgen "));                                         // the morning
        assertEquals("null",date("jeden morgen "));
        assertEquals("null",date("am Morgen "));
        assertEquals("null",date("Freitags "));
        assertEquals("DATE So., 3.1. -1 +, 3.1. ",String.valueOf(StripOffer.date("Sonntag ",LocalDate.of(2026,12,31))));
    }
    @Test public void sums(){
        assertEquals("CALC = 84 -0 +84",calc("12*7=",true));
        assertEquals("CALC = 84 -0 + 84",calc("das sind 12 * 7 =",true));
        assertEquals("CALC = 84 -0 +84",calc("12 * 7 = ",true));
        assertEquals("CALC = 84 -0 +84",calc("das sind 12*7=",true));                       // same with words before
        assertEquals("CALC = 7 -0 +7",calc("10-3=",true));
        // A date or number written before the sum is no part of it (#359): only the sum after it is reckoned.
        assertEquals("CALC = 7 -0 +7",calc("Bis morgen (Sa., 12.12.) 3+4=",true));
        assertEquals("CALC = 7 -0 +7",calc("Treffen am Mittwoch, 16.12. 3+4=",true));
        assertEquals("CALC = 19 -0 + 19",calc("Es sind 12 + 7 =",true));                     // the whole sum still wins
        assertEquals("null",calc("Seite 12 7=",true));                                     // no operator, no offer
        // Review of #361: digits grouped by spaces or a number before the sum are never cut off.
        for(String t:new String[]{"1 000 * 2=","3 000+5=","1 234,5 * 2=","Preis 1 500 - 200=","Tel 0170 5*3=","100 5*3=","am 1.12.2026 3+4=","2*(3+4) (5+6)="})
            assertEquals(t,"null",calc(t,true));
        assertEquals("null",calc("2024-12-10 =",true));                                     // a date
        assertEquals("null",calc("9^64=",true));                                            // too long to be useful
        assertEquals("CALC = 6 -0 +6",calc("1,5x4=",true));
        assertEquals("CALC = 2,5 -0 +2,5",calc("10/4=",true));
        assertEquals("CALC = 2.5 -0 +2.5",calc("10/4=",false));
        assertEquals("CALC = 3000 -0 +3000",calc("1.500*2=",true));                         // German grouping
        assertEquals("CALC = 3000 -0 +3000",calc("1,500*2=",false));                        // English grouping
        assertEquals("CALC = 3 -0 +3",calc("1.5*2=",true));
        assertEquals("CALC = 3000,5 -0 +3000,5",calc("1.500,25*2=",true));
        assertEquals("CALC = 2000000 -0 +2000000",calc("1.000.000*2=",true));
        assertEquals("CALC = 30 -0 +30",calc("200*15%=",true));
        assertEquals("CALC = 20 -0 +20",calc("(2+3)*4=",true));
        assertEquals("CALC = -3 -0 +-3",calc("2-5=",true));
        assertEquals("CALC = 0,3333333333 -0 +0,3333333333",calc("1/3=",true));
        assertEquals("null",calc("1/0=",true));
        assertEquals("null",calc("11.12.=",true));                                          // a date, no sum
        assertEquals("null",calc("42=",true));
        assertEquals("null",calc("x=",true));
        assertEquals("null",calc("a=b",true));
        assertEquals("null",calc("12*7",true));                                             // no "=" yet
        assertEquals("null",calc("1,5.2*2=",true));
    }
    @Test public void units(){
        assertEquals("CALC 3,11 mi -6 + = 3,11 mi",calc("5 km in mi",true));
        assertEquals("CALC 8.05 km -6 + = 8.05 km",calc("5 mi to km",false));
        assertEquals("CALC 68 °F -5 + = 68 °F",calc("20 °C in F",true));
        assertEquals("CALC -17,78 °C -11 + = -17,78 °C",calc("0 °F in celsius",true));
        assertEquals("CALC 220,46 lbs -7 + = 220,46 lbs",calc("100 kg in lbs",true));
        assertEquals("CALC 500 ml -6 + = 500 ml",calc("0,5 l in ml",true));
        assertEquals("CALC 62,14 mph -7 + = 62,14 mph",calc("100 km/h in mph",true));
        assertEquals("null",calc("ich bin in Berlin",true));
        assertEquals("null",calc("5 Leute in m",true));
        assertEquals("null",calc("5 kg in km",true));                                       // different kinds
        assertEquals("null",calc("5 km in km",true));
        assertEquals("null",calc("2 Pfund in kg",true));                                    // German Pfund left out
        assertEquals("null",calc("3-5 km in mi",true));                                     // a range
    }

    // ---- In the keyboard service ----

    private SatzIME ime;private Field ic;private int sel=-1;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();int depth;String seen;final List<String> updates=new ArrayList<>();
        /** Refuses the next commit of this text, as an editor may (a field with a length limit). */
        String refuse;
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
        private boolean after(boolean r){if(depth==0)publish();return r;}
        private void publish(){String now=text.toString();if(!now.equals(seen)){updates.add(now);seen=now;}}
        @Override public boolean beginBatchEdit(){depth++;return true;}
        @Override public boolean endBatchEdit(){if(depth>0&&--depth==0)publish();return depth>0;}
        @Override public boolean commitText(CharSequence t,int p){if(t.toString().equals(refuse)){refuse=null;return false;}return after(super.commitText(t,p));}
        @Override public boolean setComposingText(CharSequence t,int p){return after(super.setComposingText(t,p));}
        @Override public boolean deleteSurroundingText(int b,int a){return after(super.deleteSurroundingText(b,a));}
        @Override public boolean finishComposingText(){return after(super.finishComposingText());}
        @Override public boolean setComposingRegion(int a,int b){return after(super.setComposingRegion(a,b));}
        /** The editor's own position, as most editors report it; noExtract stands for one that reports none. */
        boolean noExtract;
        @Override public android.view.inputmethod.ExtractedText getExtractedText(android.view.inputmethod.ExtractedTextRequest r,int flags){
            if(noExtract)return null;
            android.view.inputmethod.ExtractedText e=new android.view.inputmethod.ExtractedText();e.text=text.toString();e.startOffset=0;
            e.selectionStart=Selection.getSelectionStart(text);e.selectionEnd=Selection.getSelectionEnd(text);return e;
        }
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
    @Test public void tapWritesOnce(){
        open();
        LocalDate tomorrow=LocalDate.now().plusDays(1);
        assertEquals("Bis morgen ("+StripOffer.dateLabel(tomorrow,true)+") ",tap("bis morgen "));
        assertEquals("12*7=84",tap("12*7="));
        assertEquals("Das sind 5 km = 3,11 mi",tap("das sind 5 km in mi"));
        assertEquals("composing ended","",ime.composing);
    }
    /** One tap, one Undo: the text before the tap comes back whole, with its last space (#584). */
    @Test public void oneUndoTakesItBack(){
        open();
        for(String typed:new String[]{"bis morgen ","see you tomorrow ","das sind 5 km in mi","5 kg in lb","12*7="}){
            tap(typed);String shown=ic.text.toString();
            ime.undoEdit(false);report();
            String back=ic.text.toString();
            assertTrue("one Undo brings back \""+typed+"\", not \""+back+"\" (was \""+shown+"\")",back.equalsIgnoreCase(typed));
            assertEquals("cursor at the end",back.length(),Selection.getSelectionEnd(ic.text));
        }
        // An editor that does not report its place keeps the old way: still written once.
        field(InputType.TYPE_TEXT_FLAG_MULTI_LINE);ic.noExtract=true;type("das sind 5 km in mi");StripOffer o=ime.stripOffer();assertNotNull(o);
        ime.useStripOffer(o);report();assertEquals("Das sind 5 km = 3,11 mi",ic.text.toString());
    }
    @Test public void onlyWhereAllowed(){
        open();
        field(InputType.TYPE_TEXT_FLAG_MULTI_LINE);type("bis morgen");assertNull("word not ended",ime.stripOffer());
        type(" ");assertNotNull(ime.stripOffer());
        type("w");assertNull("gone with the next letter",ime.stripOffer());
        field(InputType.TYPE_TEXT_FLAG_MULTI_LINE);type("12*7=");assertNotNull(ime.stripOffer());
        Selection.setSelection(ic.text,0,2);ime.onUpdateSelection(sel,sel,0,2,-1,-1);idle();assertNull("not over a selection",ime.stripOffer());
        field(InputType.TYPE_TEXT_VARIATION_PASSWORD);type("12*7=");assertNull("password field",ime.stripOffer());
        field(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);type("12*7=");assertNull("e-mail field",ime.stripOffer());
        ime.prefs.edit().putBoolean("private",true).commit();
        field(InputType.TYPE_TEXT_FLAG_MULTI_LINE);type("12*7=");assertNull("private mode",ime.stripOffer());
        ime.prefs.edit().putBoolean("private",false).commit();
    }
    @Test public void refusedTextGivesBackTheSpace(){
        open();
        field(InputType.TYPE_TEXT_FLAG_MULTI_LINE);type("bis morgen ");StripOffer o=ime.stripOffer();assertNotNull(o);
        ic.refuse=o.insert;ime.useStripOffer(o);report();
        assertEquals("Bis morgen ",ic.text.toString());
    }
    @Test public void staleOfferWritesNothing(){
        open();
        field(InputType.TYPE_TEXT_FLAG_MULTI_LINE);type("12*7=");StripOffer o=ime.stripOffer();assertNotNull(o);
        // The app changes the text before the tap arrives: the offer no longer fits and nothing is written.
        ic.text.replace(0,ic.text.length(),"12*8=");Selection.setSelection(ic.text,5);
        ime.useStripOffer(o);report();
        assertEquals("12*8=",ic.text.toString());
    }
}
