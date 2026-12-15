package ink.satz;

import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.widget.TextView;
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
 * Findings on the phone with 0.11.0 (maintainer, 2026-12-11): the calculator stays open when the app restarts the field (a tap
 * into it), and Enter held where it sends starts a line also when Android's own long press is late. Real keyboard service (R).
 *   SATZ_RENDER_CLASS=ink.satz.CheckCalcKeep render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckCalcKeep {
    private SatzIME ime;private View root;private Field ic;private int s0,s1;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();int actions;
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
        @Override public boolean performEditorAction(int a){actions++;return true;}
    }
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private void open(){
        FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        android.widget.FrameLayout host=new android.widget.FrameLayout(a);host.addView(root,new android.widget.FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        for(int i=0;i<200&&!ime.vault().ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}idle();}
    }
    private void field(String initial,int type,int action){
        ic=new Field(new View(ime));ic.text.append(initial);Selection.setSelection(ic.text,initial.length());
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=type;e.imeOptions=action;e.packageName="org.example";e.fieldId=7;
        e.initialSelStart=initial.length();e.initialSelEnd=initial.length();
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mInputEditorInfo");f.setAccessible(true);f.set(ime,e);} // getCurrentInputEditorInfo (the action key)
        catch(ReflectiveOperationException x){throw new AssertionError(x);}
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();s0=s1=initial.length();report();layout();
    }
    private static final int TEXT=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;
    private void report(){
        int a=Selection.getSelectionStart(ic.text),b=Selection.getSelectionEnd(ic.text);
        ime.onUpdateSelection(s0,s1,a,b,BaseInputConnection.getComposingSpanStart(ic.text),BaseInputConnection.getComposingSpanEnd(ic.text));s0=a;s1=b;idle();
    }
    private List<String> keys(){List<String> out=new ArrayList<>();collect(root,out);return out;}
    private static void collect(View v,List<String> out){
        Object id=v.getTag(R.id.key_id);if(id!=null&&v.isShown())out.add(id.toString());
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)collect(((ViewGroup)v).getChildAt(i),out);
    }
    /** The emoji key of the bottom row (the strip has an Emoji tool too). */
    private View emojiKey(){List<View> all=new ArrayList<>();every(root,"Emoji",all);assertFalse(all.isEmpty());return all.get(all.size()-1);}
    private static void every(View v,String id,List<View> out){if(id.equals(v.getTag(R.id.key_id))&&v.isShown())out.add(v);if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)every(((ViewGroup)v).getChildAt(i),id,out);}
    private View key(String id){View v=find(root,id);assertNotNull("no "+id+" among "+keys(),v);return v;}
    private static View find(View v,String id){
        if(id.equals(v.getTag(R.id.key_id))&&v.isShown())return v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View f=find(((ViewGroup)v).getChildAt(i),id);if(f!=null)return f;}
        return null;
    }
    private void tap(String id){View v=key(id);assertTrue(id+" is dimmed",v.isEnabled());v.performClick();report();layout();}
    private void layout(){for(int i=0;i<3;i++){idle();root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,1080,root.getMeasuredHeight());}}
    private EditorInfo editor(int id){
        EditorInfo e=new EditorInfo();e.inputType=TEXT;e.packageName="org.example";e.fieldId=id;return e;
    }
    private String strip(){StringBuilder b=new StringBuilder();texts(root,b);return b.toString();}
    private static void texts(View v,StringBuilder b){if(v instanceof TextView&&v.isShown())b.append(((TextView)v).getText()).append('|');if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)texts(((ViewGroup)v).getChildAt(i),b);}
    @Test public void calculatorStaysOpenWhenTheFieldRestarts(){
        open();field("",TEXT,0);emojiKey().performLongClick();layout();tap("5");tap("+");tap("3");
        // The app restarts input in the same field, as a tap into it does in some apps.
        ime.onStartInput(editor(7),true);ime.onStartInputView(editor(7),true);idle();layout();
        assertTrue("the calculator stays: "+keys(),keys().contains("Insert result"));
        assertTrue("with its sum: "+strip(),strip().contains("5 + 3"));
        tap("=");tap("Insert result");assertEquals("8",ic.text.toString());
    }
    @Test public void calculatorStaysAfterAQuickHideAndShow(){
        open();field("",TEXT,0);emojiKey().performLongClick();layout();tap("7");
        ime.onFinishInputView(false);ime.onStartInput(editor(7),false);ime.onStartInputView(editor(7),false);idle();layout();
        assertTrue("the calculator stays: "+keys(),keys().contains("Insert result"));
    }
    @Test public void anotherFieldGetsTheLetters(){
        open();field("",TEXT,0);emojiKey().performLongClick();layout();tap("7");
        ime.onStartInput(editor(8),true);ime.onStartInputView(editor(8),true);idle();layout();
        assertFalse("another field gets the letters: "+keys(),keys().contains("Insert result"));assertTrue(keys().contains("q"));
    }
    @Test public void closedCalculatorDoesNotComeBack(){
        open();field("",TEXT,0);emojiKey().performLongClick();layout();tap("Symbols");
        ime.onStartInput(editor(7),true);ime.onStartInputView(editor(7),true);idle();layout();
        assertFalse(keys().contains("Insert result"));
    }
    /** Down, then up after the long-press time, without Android's own long press having run (it is late on the phone). */
    private void holdLate(View v){
        long t=android.os.SystemClock.uptimeMillis(),up=t+android.view.ViewConfiguration.getLongPressTimeout()+60;
        android.view.MotionEvent d=android.view.MotionEvent.obtain(t,t,android.view.MotionEvent.ACTION_DOWN,v.getWidth()/2f,v.getHeight()/2f,0);
        android.view.MotionEvent u=android.view.MotionEvent.obtain(t,up,android.view.MotionEvent.ACTION_UP,v.getWidth()/2f,v.getHeight()/2f,0);
        v.dispatchTouchEvent(d);v.dispatchTouchEvent(u);d.recycle();u.recycle();report();layout();
    }
    @Test public void enterHeldLateStartsALineAndDoesNotSend(){
        open();field("Hallo",TEXT,EditorInfo.IME_ACTION_SEND);
        holdLate(key("Send"));
        assertEquals("no send",0,((Field)ic).actions);assertEquals("Hallo\n",ic.text.toString());
    }
    @Test public void enterTappedStillSends(){
        open();field("Hallo",TEXT,EditorInfo.IME_ACTION_SEND);
        View v=key("Send");long t=android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent d=android.view.MotionEvent.obtain(t,t,android.view.MotionEvent.ACTION_DOWN,v.getWidth()/2f,v.getHeight()/2f,0);
        android.view.MotionEvent u=android.view.MotionEvent.obtain(t,t+80,android.view.MotionEvent.ACTION_UP,v.getWidth()/2f,v.getHeight()/2f,0);
        v.dispatchTouchEvent(d);v.dispatchTouchEvent(u);idle();
        assertEquals("a tap sends",1,((Field)ic).actions);assertEquals("Hallo",ic.text.toString());
    }
    @Test public void emojiHeldLateOpensTheCalculator(){
        open();field("",TEXT,0);holdLate(emojiKey());
        assertTrue("the calculator: "+keys(),keys().contains("Insert result"));
    }
    @Test public void resultChipWritesTheResult(){
        open();field("",TEXT,0);emojiKey().performLongClick();layout();tap("6");tap("×");tap("7");
        tap("Result");assertEquals("42",ic.text.toString());
    }
    @Test public void numberModeOffersTheResultOfTheSumInTheField(){
        open();field("",TEXT,0);emojiKey().performLongClick();layout();tap("Calculator mode");
        assertFalse("no offer before a sum",keys().contains("Result"));
        tap("1");tap("2");tap("+");tap("3");tap("0");assertEquals("12+30",ic.text.toString());
        tap("Result");assertEquals("12+30=42",ic.text.toString());
        assertTrue("number mode stays open",keys().contains("Number mode"));
        ime.prefs.edit().putBoolean("calcDirect",false).commit();
    }
    @Test public void holdKeysShowWhatHoldingGives(){
        // The period shows a sign only when its hold gives one (setting "periodHold", maintainer 2026-12-15).
        ime=null;open();ime.prefs.edit().putString("periodHold",KeyCustom.PERIOD_SET).commit();field("",TEXT,0);
        assertTrue(emojiKey().getForeground() instanceof AlternateKeys.Corner);assertTrue(key("Period").getForeground() instanceof AlternateKeys.Corner);
        ime.prefs.edit().putBoolean("hints",false).commit();open();field("",TEXT,0);
        assertNull("off with the letters' signs",key("Period").getForeground());ime.prefs.edit().putBoolean("hints",true).remove("periodHold").commit();
    }
    @Test public void switchTurnsTheCalculatorOffAndTheToolOpensIt(){
        ime=null;open();ime.prefs.edit().putBoolean("calcHold",false).commit();field("",TEXT,0);
        assertNull("no sign",emojiKey().getForeground());assertFalse("no hold",emojiKey().isLongClickable());
        ime.board.open("Calculator");layout();assertTrue("the tool opens it: "+keys(),keys().contains("Insert result"));
        ime.prefs.edit().remove("calcHold").commit();
    }
    @Test public void longSumInTheFieldIsNotCutIntoAWrongResult(){
        open();field("",TEXT,0);emojiKey().performLongClick();layout();tap("Calculator mode");
        StringBuilder b=new StringBuilder("1");for(int i=0;i<32;i++)b.append("+1");ic.text.append(b);Selection.setSelection(ic.text,ic.text.length());report();ime.board.render();layout();
        assertFalse("no result from a cut sum",keys().contains("Result"));
        ime.prefs.edit().putBoolean("calcDirect",false).commit();
    }
    @Test public void hoverKeepsTheCornerSign(){
        open();field("",TEXT,0);View e=emojiKey();
        e.dispatchGenericMotionEvent(android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_HOVER_ENTER,5,5,0));
        e.dispatchGenericMotionEvent(android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_HOVER_EXIT,5,5,0));
        assertTrue(e.getForeground() instanceof AlternateKeys.Corner);
    }
    @Test public void webFieldWithAnotherLabelGetsTheLetters(){
        open();field("",TEXT,0);emojiKey().performLongClick();layout();tap("7");
        EditorInfo other=editor(7);other.hintText="Betreff";
        ime.onStartInput(other,true);ime.onStartInputView(other,true);idle();layout();
        assertFalse("another web field gets the letters: "+keys(),keys().contains("Insert result"));
    }
    /** #391: past 64 signs before the cursor, "x" and "^" are part of the sum, so it is never cut behind them into a wrong result. */
    private String numberModeResult(String before){
        open();field("",TEXT,0);emojiKey().performLongClick();layout();tap("Calculator mode");
        ic.text.append(before);Selection.setSelection(ic.text,ic.text.length());report();ime.board.render();layout();
        String out=keys().contains("Result")?null:"none";
        if(out==null){tap("Result");out=ic.text.toString().substring(before.length());}
        ime.prefs.edit().putBoolean("calcDirect",false).commit();return out;
    }
    private static String as(int n){StringBuilder b=new StringBuilder();for(int i=0;i<n;i++)b.append('a');return b.toString();}
    @Test public void longTextBeforePowerAndTimesGivesTheWholeResult(){
        assertEquals("64 signs","=12",numberModeResult(as(58)+" 2^3+4"));
        assertEquals("65 signs, ^","=12",numberModeResult(as(59)+" 2^3+4"));
        assertEquals("65 signs, x","=10",numberModeResult(as(59)+" 2x3+4"));
        assertEquals("65 signs, *","=10",numberModeResult(as(59)+" 2*3+4"));
    }
    @Test public void longSumWithPowerOrTimesIsNotCut(){
        StringBuilder b=new StringBuilder();for(int i=0;i<30;i++)b.append("1+");
        assertEquals("30x 1+ before 2^3+4","none",numberModeResult(b+"2^3+4"));
        assertEquals("30x 1+ before 2x3+4","none",numberModeResult(b+"2x3+4"));
    }
}
