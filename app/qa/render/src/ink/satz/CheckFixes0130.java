package ink.satz;

import android.content.SharedPreferences;
import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Fixes for 0.13.0 outside the keyboard's typing path (R), each with a counter-check; synthetic text only:
 * #577 a repair whose word is shaped like a secret is not kept in the repairs the keyboard learns, #576 the dictation set-up
 * marks the download as opened only when a browser took the address, #552 in a web address field the key beside Emoji writes
 * "/" and holding it ",", every other field keeps the comma.
 *   SATZ_RENDER_CLASS=ink.satz.CheckFixes0130 render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class CheckFixes0130 {
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private Vault vault(){
        Vault.instance=null;FakeKeyStore.install();Vault v=Vault.get(RuntimeEnvironment.getApplication());
        for(int i=0;i<200&&!v.ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}idle();}
        assertTrue("vault ready",v.ready);return v;
    }
    @Test public void secretShapedRepairNotKept(){
        Vault v=vault();
        // A made-up letter run in random case that the secret check flags, typed with one letter too many.
        String right="QWeRTyUIoPaSDfGH",wrong=right+"j";
        assertTrue("test word is flagged",SecretShape.word(right)&&SecretShape.word(wrong));
        assertFalse("a typing slip between them",PracticeSet.signature(wrong,right).isEmpty());
        v.practiceError(wrong,right,Vault.day());
        assertEquals("not kept",0,v.list("practice").length());
        // Counter-check: an ordinary slip is kept as before.
        v.practiceError("schreibne","schreiben",Vault.day());
        assertEquals("ordinary slip kept",1,v.list("practice").length());
    }
    private Settings settings(){
        return Robolectric.buildActivity(Settings.class).create().start().resume().visible().get();
    }
    private void openDownload(Settings s){
        try{java.lang.reflect.Method m=Settings.class.getDeclaredMethod("openModelDownload");m.setAccessible(true);m.invoke(s);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        idle();
    }
    @Test public void downloadMarkedOnlyWithBrowser(){
        SharedPreferences p=RuntimeEnvironment.getApplication().getSharedPreferences("preferences",0);
        p.edit().remove("voiceModelLinkOpened").commit();
        // No app takes the address: the step stays open.
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true);
        Settings s=settings();openDownload(s);
        assertFalse("no browser, not marked",p.getBoolean("voiceModelLinkOpened",false));
        // Counter-check: a browser takes it, the step is marked as before.
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).checkActivities(false);openDownload(s);
        assertTrue("browser opened, marked",p.getBoolean("voiceModelLinkOpened",false));
    }

    // ---- #552 in the keyboard service ----
    private SatzIME ime;private View root;private Field ic;private int s0,s1,id;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
    }
    private static void wait(int ms){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms));}
    private void open(){
        Vault.instance=null;FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        android.widget.FrameLayout host=new android.widget.FrameLayout(a);host.addView(root,new android.widget.FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        for(int i=0;i<200&&!ime.vault().ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}idle();}
    }
    private void field(int type){
        ime.board.reset();
        ic=new Field(new View(ime));Selection.setSelection(ic.text,0);
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=type;e.packageName="org.example";e.fieldId=++id;e.initialSelStart=0;e.initialSelEnd=0;
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mInputEditorInfo");f.setAccessible(true);f.set(ime,e);}
        catch(ReflectiveOperationException x){throw new AssertionError(x);}
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();s0=s1=0;report();
        for(int i=0;i<3;i++){idle();root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,1080,root.getMeasuredHeight());}
    }
    private void report(){
        int a=Selection.getSelectionStart(ic.text),b=Selection.getSelectionEnd(ic.text);
        ime.onUpdateSelection(s0,s1,a,b,BaseInputConnection.getComposingSpanStart(ic.text),BaseInputConnection.getComposingSpanEnd(ic.text));s0=a;s1=b;idle();
    }
    private static View named(ViewGroup g,String name){for(int i=0;i<g.getChildCount();i++){View v=g.getChildAt(i);if(KeyNames.id(v).equals(name))return v;if(v instanceof ViewGroup){View f=named((ViewGroup)v,name);if(f!=null)return f;}}return null;}
    private static void touch(View v,int action,long down,long at){MotionEvent e=MotionEvent.obtain(down,at,action,v.getWidth()/2f,v.getHeight()/2f,0);v.dispatchTouchEvent(e);e.recycle();}
    private void tap(View v){long t=android.os.SystemClock.uptimeMillis();touch(v,MotionEvent.ACTION_DOWN,t,t);wait(40);touch(v,MotionEvent.ACTION_UP,t,t+40);report();}
    private void hold(View v){long t=android.os.SystemClock.uptimeMillis();touch(v,MotionEvent.ACTION_DOWN,t,t);wait(900);touch(v,MotionEvent.ACTION_UP,t,t+900);report();}
    @Test public void slashInAddressFields(){
        open();
        field(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        assertNull("no comma key in an address field",named((ViewGroup)root,"Comma"));
        View slash=named((ViewGroup)root,"Slash");assertNotNull("slash key",slash);
        tap(slash);assertEquals("a tap writes /","/",ic.text.toString());
        slash=named((ViewGroup)root,"Slash");hold(slash);assertEquals("holding gives the comma","/,",ic.text.toString());
        // Counter-checks: a text field and a search field keep the comma.
        field(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        assertNull("no slash key in a text field",named((ViewGroup)root,"Slash"));
        View comma=named((ViewGroup)root,"Comma");assertNotNull(comma);tap(comma);assertEquals(",",ic.text.toString());
        field(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        assertNotNull("e-mail field keeps the comma",named((ViewGroup)root,"Comma"));
        // The keyboard in both fields, one above the other, for the eye (written next to the other output).
        java.util.List<android.graphics.Bitmap> shots=new java.util.ArrayList<>();
        for(int type:new int[]{InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE}){
            field(type);android.graphics.Bitmap b=android.graphics.Bitmap.createBitmap(1080,root.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);root.draw(new android.graphics.Canvas(b));shots.add(b);
        }
        android.graphics.Bitmap sheet=android.graphics.Bitmap.createBitmap(1080,shots.get(0).getHeight()+shots.get(1).getHeight()+14,android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c=new android.graphics.Canvas(sheet);c.drawColor(0xff181818);c.drawBitmap(shots.get(0),0,0,null);c.drawBitmap(shots.get(1),0,shots.get(0).getHeight()+14,null);
        java.io.File out=new java.io.File(System.getProperty("render.out","out"));out.mkdirs();
        try(java.io.OutputStream o=new java.io.FileOutputStream(new java.io.File(out,"adressfeld-schraegstrich.png"))){sheet.compress(android.graphics.Bitmap.CompressFormat.PNG,100,o);}
        catch(java.io.IOException x){throw new AssertionError(x);}
    }
}
