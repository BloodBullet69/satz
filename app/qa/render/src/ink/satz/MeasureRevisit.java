package ink.satz;

import android.text.*;
import android.view.View;
import android.view.inputmethod.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/** Paired measurement: strip for a word the cursor goes back into, one line per panel case to -Dmeasure.out. */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class MeasureRevisit {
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
    }
    private void field(String initial){
        ic=new Field(new View(ime));ic.text.append(initial);Selection.setSelection(ic.text,initial.length());
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        e.packageName="org.example";e.fieldId=1;e.initialSelStart=e.initialSelEnd=initial.length();
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();sel=initial.length();
    }
    private void tap(int at){Selection.setSelection(ic.text,at);ime.onUpdateSelection(sel,sel,at,at,-1,-1);sel=at;pass(100);}
    private void drain(){android.os.Handler w=(android.os.Handler)get(SatzIME.class,ime,"worker");
        for(int r=0;r<3;r++){CountDownLatch l=new CountDownLatch(1);w.post(l::countDown);try{l.await(10,TimeUnit.SECONDS);}catch(InterruptedException e){}idle();}}
    @SuppressWarnings("unchecked")
    private List<String> strip(){drain();return (List<String>)get(Board.class,ime.board,"candidates");}
    @Test public void measure() throws Exception{
        open();List<String> out=new ArrayList<>();
        for(String line:Files.readAllLines(Paths.get(System.getProperty("measure.panel")))){
            String[] c=line.split("\t");String text=c[1]+" ";int at=Integer.parseInt(c[2]);String w=c[3];
            field(text);drain();long t0=System.nanoTime();tap(at+w.length()/2);List<String> s=strip();long ms=(System.nanoTime()-t0)/1000000;
            out.add(c[0]+"\t"+w+"\t"+String.join("|",s)+"\t"+ms);
        }
        Files.write(Paths.get(System.getProperty("measure.out")),out);
        System.out.println("MEASURED "+out.size());
    }
}
