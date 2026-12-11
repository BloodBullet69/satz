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
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Stylus hover (maintainer, 2026-12-11): resting over a sign shows its name above it after a moment, leaving takes it away; a
 * finger's touch and long press show nothing new; letters get no label. Real keyboard service (Robolectric, R).
 *   SATZ_RENDER_CLASS=ink.satz.CheckHover render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckHover {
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
    }
    private boolean password;
    private void field(String initial){
        ic=new Field(new View(ime));ic.text.append(initial);Selection.setSelection(ic.text,initial.length());
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=password?InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;e.packageName="org.example";e.fieldId=7;
        e.initialSelStart=initial.length();e.initialSelEnd=initial.length();
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();s0=s1=initial.length();report();
    }
    private void report(){
        int a=Selection.getSelectionStart(ic.text),b=Selection.getSelectionEnd(ic.text);
        ime.onUpdateSelection(s0,s1,a,b,BaseInputConnection.getComposingSpanStart(ic.text),BaseInputConnection.getComposingSpanEnd(ic.text));s0=a;s1=b;idle();
    }
    private void type(String keys){
        for(int i=0;i<keys.length();i++){char c=keys.charAt(i);if(Character.isLetter(c))ime.letter(String.valueOf(c),null);else ime.separator(String.valueOf(c));report();}
    }
    /** The ids of the touch targets the keyboard shows, in order. */
    private List<String> keys(){List<String> out=new ArrayList<>();collect(root,out);return out;}
    private static void collect(View v,List<String> out){
        Object id=v.getTag(R.id.key_id);if(id!=null&&v.isShown())out.add(id.toString());
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)collect(((ViewGroup)v).getChildAt(i),out);
    }
    private View key(String id){View v=find(root,id);assertNotNull("no "+id+" among "+keys(),v);return v;}
    private static View find(View v,String id){
        if(id.equals(v.getTag(R.id.key_id))&&v.isShown())return v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View f=find(((ViewGroup)v).getChildAt(i),id);if(f!=null)return f;}
        return null;
    }
    private void tap(String id){View v=key(id);assertTrue(id+" is dimmed",v.isEnabled());v.performClick();report();}
    private void layout(){for(int i=0;i<3;i++){idle();root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,1080,root.getMeasuredHeight());}}

    private android.view.MotionEvent hover(int action,int tool){
        android.view.MotionEvent.PointerProperties[] pp={new android.view.MotionEvent.PointerProperties()};pp[0].id=0;pp[0].toolType=tool;
        android.view.MotionEvent.PointerCoords[] pc={new android.view.MotionEvent.PointerCoords()};pc[0].x=5;pc[0].y=5;
        return android.view.MotionEvent.obtain(0,0,action,1,pp,pc,0,0,1,1,0,0,android.view.InputDevice.SOURCE_STYLUS,0);
    }
    private void rest(int ms){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms));}
    @Test public void stylusRestingShowsTheName(){
        open();field("");layout();View settings=key("Settings");
        settings.dispatchGenericMotionEvent(hover(android.view.MotionEvent.ACTION_HOVER_ENTER,android.view.MotionEvent.TOOL_TYPE_STYLUS));
        rest(200);assertNull("label too early",ime.board.tipText());
        rest(500);assertEquals(settings.getContentDescription().toString(),ime.board.tipText());
        settings.dispatchGenericMotionEvent(hover(android.view.MotionEvent.ACTION_HOVER_EXIT,android.view.MotionEvent.TOOL_TYPE_STYLUS));idle();
        assertNull("label stays after leaving",ime.board.tipText());
    }
    @Test public void touchTakesTheLabelAway(){
        open();field("");layout();View undo=key("Clipboard");
        undo.dispatchGenericMotionEvent(hover(android.view.MotionEvent.ACTION_HOVER_ENTER,android.view.MotionEvent.TOOL_TYPE_STYLUS));rest(700);
        assertNotNull(ime.board.tipText());
        View q=key("q");q.dispatchTouchEvent(android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_DOWN,5,5,0));idle();
        assertNull(ime.board.tipText());q.dispatchTouchEvent(android.view.MotionEvent.obtain(0,10,android.view.MotionEvent.ACTION_CANCEL,5,5,0));idle();
    }
    @Test public void fingerLongPressAndLettersShowNothing(){
        open();field("");layout();
        View settings=key("Settings");assertFalse("finger long press acts on Settings",settings.performLongClick());rest(1000);assertNull(ime.board.tipText());
        View q=key("q");q.dispatchGenericMotionEvent(hover(android.view.MotionEvent.ACTION_HOVER_ENTER,android.view.MotionEvent.TOOL_TYPE_STYLUS));rest(1000);
        assertNull("label on a letter",ime.board.tipText());
    }
    /** As on the phone (#367): the window gets the hover, the keyboard passes it down to the sign, which shows its mark. */
    @Test public void hoverThroughTheKeyboardMarksTheSign(){
        open();field("");layout();View settings=key("Settings");int[] at=new int[2],r0=new int[2];settings.getLocationInWindow(at);root.getLocationInWindow(r0);
        float x=at[0]-r0[0]+settings.getWidth()/2f,y=at[1]-r0[1]+settings.getHeight()/2f;
        android.view.MotionEvent.PointerProperties[] pp={new android.view.MotionEvent.PointerProperties()};pp[0].id=0;pp[0].toolType=android.view.MotionEvent.TOOL_TYPE_STYLUS;
        android.view.MotionEvent.PointerCoords[] pc={new android.view.MotionEvent.PointerCoords()};pc[0].x=x;pc[0].y=y;
        for(int action:new int[]{android.view.MotionEvent.ACTION_HOVER_ENTER,android.view.MotionEvent.ACTION_HOVER_MOVE})
            root.dispatchGenericMotionEvent(android.view.MotionEvent.obtain(0,0,action,1,pp,pc,0,0,1,1,0,0,android.view.InputDevice.SOURCE_STYLUS,0));
        idle();assertTrue("sign not hovered",settings.isHovered());assertNotNull("no hover mark",settings.getForeground());
        rest(700);assertEquals(settings.getContentDescription().toString(),ime.board.tipText());
        root.dispatchGenericMotionEvent(android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_HOVER_EXIT,1,pp,pc,0,0,1,1,0,0,android.view.InputDevice.SOURCE_STYLUS,0));idle();
        assertNull("mark stays",settings.getForeground());assertNull("label stays",ime.board.tipText());
    }
}
