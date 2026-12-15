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
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * #352, paired measurement: phrases that begin with a number, typed in lower case through the board's keys with autocorrect on,
 * at the start of an empty field and after a finished sentence ("Ok. "), the two places where the capital of a new sentence
 * is on, and in the middle of one ("Also ") as the reference. Writes one line per case (MEASURE, place, typed, written, expected) to -Dmeasure.out (default /tmp/measure-digit-shift.tsv); run on main and on the branch and compare.
 * Synthetic development phrases, no held-out set, no threshold set from them.
 *   SATZ_RENDER_LEX=1 SATZ_RENDER_CLASS=ink.satz.MeasureDigitShift render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class MeasureDigitShift {
    /** Typed in lower case, and what is right after the number (German nouns capital, units, verbs and English words small). */
    static final String[][] CASES={
        {"5 km in mi","5 km in mi"},{"3 kg mehl","3 kg Mehl"},{"10 min warten","10 min warten"},{"2 mal klingeln","2 mal klingeln"},
        {"20 uhr passt","20 Uhr passt"},{"3 tage noch","3 Tage noch"},{"5 minuten noch","5 Minuten noch"},{"2 personen kommen","2 Personen kommen"},
        {"10 euro reichen","10 Euro reichen"},{"4 leute kommen","4 Leute kommen"},{"7 stunden fahrt","7 Stunden Fahrt"},{"2 bier bitte","2 Bier bitte"},
        {"3 oder 4","3 oder 4"},{"5 bis 6","5 bis 6"},{"2 und 3","2 und 3"},{"8 ist gut","8 ist gut"},
        {"3 apples left","3 apples left"},{"5 more minutes","5 more minutes"},{"2 days left","2 days left"},{"10 people came","10 people came"},
        {"1 sec","1 sec"},{"30 grad heute","30 Grad heute"},{"4 wochen urlaub","4 Wochen Urlaub"},{"6 monate her","6 Monate her"},
    };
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
        for(int i=0;i<3000&&spelling()==null;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}idle();}
        assertNotNull("spelling model did not load",spelling());
    }
    private Object spelling(){
        try{java.lang.reflect.Field f=SatzIME.class.getDeclaredField("spelling");f.setAccessible(true);return f.get(ime);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private int id=100;
    private void field(String initial){
        ic=new Field(new View(ime));ic.text.append(initial);Selection.setSelection(ic.text,initial.length());
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;e.packageName="org.example";e.fieldId=id++;
        e.initialSelStart=initial.length();e.initialSelEnd=initial.length();e.setInitialSurroundingText(initial);
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mInputEditorInfo");f.setAccessible(true);f.set(ime,e);}
        catch(ReflectiveOperationException x){throw new AssertionError(x);}
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();s0=s1=initial.length();report();layout();
    }
    private void report(){
        int a=Selection.getSelectionStart(ic.text),b=Selection.getSelectionEnd(ic.text);
        ime.onUpdateSelection(s0,s1,a,b,BaseInputConnection.getComposingSpanStart(ic.text),BaseInputConnection.getComposingSpanEnd(ic.text));s0=a;s1=b;idle();
    }
    private void layout(){for(int i=0;i<2;i++){idle();root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,1080,root.getMeasuredHeight());}}
    private static View find(View v,String id){
        if(id.equals(v.getTag(R.id.key_id))&&v.isShown())return v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View f=find(((ViewGroup)v).getChildAt(i),id);if(f!=null)return f;}
        return null;
    }
    /** Letters by their keys (the board's shift decides the case), digits as the number row sends them, Space by its key. */
    private void type(String keys){
        for(int i=0;i<keys.length();i++){
            char c=keys.charAt(i);
            if(c==' '){find(root,"Space").performClick();}
            else if(Character.isLetter(c)){View k=find(root,String.valueOf(c));assertNotNull("key "+c,k);k.performClick();}
            else ime.separator(String.valueOf(c));
            report();layout();
        }
        find(root,"Space").performClick();report();layout();
    }
    @Test public void measure() throws java.io.IOException{
        StringBuilder out=new StringBuilder();
        open();int[] right=new int[3];int n=0;
        for(String[] c:CASES){
            for(int place=0;place<3;place++){
                String lead=place==0?"":place==1?"Ok. ":"Also ";field(lead);type(c[0]);
                String written=ic.text.toString().substring(lead.length()).trim();
                boolean ok=written.equals(c[1]);if(ok)right[place]++;
                out.append("MEASURE\t"+(place==0?"start":place==1?"after-sentence":"mid-sentence")+"\t"+c[0]+"\t"+written+"\t"+c[1]+"\t"+(ok?"right":"WRONG")).append('\n');
            }
            n++;
        }
        out.append("MEASURE-SUM\tstart "+right[0]+"/"+n+"\tafter-sentence "+right[1]+"/"+n+"\tmid-sentence (reference) "+right[2]+"/"+n).append('\n');
        java.nio.file.Files.write(java.nio.file.Paths.get(System.getProperty("measure.out","/tmp/measure-digit-shift.tsv")),out.toString().getBytes("UTF-8"));
        System.out.print(out);
    }
}
