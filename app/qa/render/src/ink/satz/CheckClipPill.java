package ink.satz;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/**
 * The copy offer as a pill (the maintainer's choice E of 2026-12-16) in the real keyboard service, desktop check R: in an
 * ordinary field the pill stands at the start and words or tools stay beside it; a tap pastes once, a long press puts it away;
 * password, e-mail and address fields keep the row of before. Writes one image per design for the look. Synthetic text only.
 *   SATZ_RENDER_CLASS=ink.satz.CheckClipPill render.sh x x <out> [-Drender.themes=satz-schwarz,standard-hell]
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CheckClipPill {
    private SatzIME ime;private Field ic;private View root;private int fieldId,sel;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
    }
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private int width=1080;
    private void lay(){for(int i=0;i<3;i++){idle();root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,width,root.getMeasuredHeight());}}
    private void start(){start("de-w411dp-h891dp-420dpi");}
    private void start(String qualifiers){
        RuntimeEnvironment.setQualifiers(qualifiers);
        Vault.instance=null;FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        FrameLayout host=new FrameLayout(a);host.addView(root,new FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        for(int i=0;i<200&&!ime.vault().ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}idle();}
    }
    private void field(int type,String typed){
        ime.board.reset();ime.board.render();
        ic=new Field(new View(ime));ic.text.append(typed);Selection.setSelection(ic.text,typed.length());sel=typed.length();
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=type;e.packageName="org.example";e.fieldId=++fieldId;e.initialSelStart=sel;e.initialSelEnd=sel;
        ime.onStartInput(e,false);ime.onStartInputView(e,false);lay();
    }
    private void copy(String t){
        ClipboardManager b=(ClipboardManager)RuntimeEnvironment.getApplication().getSystemService(Context.CLIPBOARD_SERVICE);
        b.setPrimaryClip(ClipData.newPlainText("synthetic",t));
        try{android.content.ClipDescription.class.getMethod("setTimestamp",long.class).invoke(b.getPrimaryClip().getDescription(),System.currentTimeMillis());}catch(ReflectiveOperationException e){throw new AssertionError(e);}
        idle();
    }
    private ViewGroup strip(){return (ViewGroup)((ViewGroup)root).getChildAt(0);}
    private View named(ViewGroup g,String id){for(int i=0;i<g.getChildCount();i++){View v=g.getChildAt(i);if(KeyNames.id(v).equals(id))return v;if(v instanceof ViewGroup){View f=named((ViewGroup)v,id);if(f!=null)return f;}}return null;}
    private int words(){int n=0;ViewGroup s=strip();for(int i=0;i<s.getChildCount();i++)if(KeyNames.id(s.getChildAt(i)).startsWith("Suggest "))n++;return n;}
    private static final int TEXT=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;
    private static final String CLIP="https://example.org/termine/weihnachtsmarkt";

    @Test public void pillBesideToolsAndWords()throws Exception{
        start();
        copy(CLIP);field(TEXT,"");
        View pill=named(strip(),"Paste copied text");assertNotNull("pill in an empty field",pill);
        assertNotNull("tools stay beside the pill",named(strip(),"Clipboard"));assertNull("no cross",named(strip(),"Dismiss copied text"));
        assertTrue("pill under half the strip",pill.getWidth()<540);
        copy(CLIP);field(TEXT,"Hier der Link, ");
        for(int i=0;i<3;i++){ime.board.suggestions(Arrays.asList("ist","war","kommt"));lay();}
        assertNotNull("pill mid-sentence",named(strip(),"Paste copied text"));assertEquals("two words beside the pill",2,words());
        named(strip(),"Paste copied text").performClick();lay();
        assertEquals("tap pastes once","Hier der Link, "+CLIP,ic.text.toString());
        assertNull("offer gone after the paste",named(strip(),"Paste copied text"));
        Thread.sleep(5);copy("Zweiter synthetischer Text");field(TEXT,"");
        named(strip(),"Paste copied text").performLongClick();lay();
        assertNull("long press puts it away",named(strip(),"Paste copied text"));assertEquals("nothing written","",ic.text.toString());
        assertNotNull("tools still there",named(strip(),"Clipboard"));
    }
    @Test public void protectedFieldsKeepTheRow()throws Exception{
        start();
        copy("jemand@example.org");field(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,"");
        assertNotNull("e-mail field keeps the row with its cross",named(strip(),"Dismiss copied text"));
        Thread.sleep(5);copy("satz.example/weg");field(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI,"");
        assertNotNull("address field keeps the row",named(strip(),"Dismiss copied text"));
    }
    @Test public void looks()throws Exception{
        start();SharedPreferences prefs=ime.getSharedPreferences("preferences",0);
        File out=new File(System.getProperty("render.out","out"));out.mkdirs();
        for(String theme:System.getProperty("render.themes","satz-schwarz,standard-hell").split(",")){
            prefs.edit().putString("theme",theme).commit();List<Bitmap> shots=new ArrayList<>();
            Thread.sleep(5);copy(CLIP);field(TEXT,"");shots.add(shot());
            Thread.sleep(5);copy(CLIP);field(TEXT,"Hier der Link, ");for(int i=0;i<3;i++){ime.board.suggestions(Arrays.asList("ist","war","kommt"));lay();}shots.add(shot());
            int h=0;for(Bitmap b:shots)h+=b.getHeight()+14;Bitmap sheet=Bitmap.createBitmap(1080,h,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(sheet);c.drawColor(0xff181818);int y=0;
            for(Bitmap b:shots){c.drawBitmap(b,0,y,null);y+=b.getHeight()+14;}
            try(OutputStream o=new FileOutputStream(new File(out,"kopier-pille-"+theme+".png"))){sheet.compress(Bitmap.CompressFormat.PNG,100,o);}
        }
    }
    private Bitmap shot(){lay();int h=strip().getHeight()+Math.round((root.getHeight()-strip().getHeight())*.3f);Bitmap b=Bitmap.createBitmap(1080,h,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.clipRect(0,0,1080,h);root.draw(c);return b;}
    private void touch(View v,int action,long down,long at){
        android.view.MotionEvent e=android.view.MotionEvent.obtain(down,at,action,v.getWidth()/2f,v.getHeight()/2f,0);v.dispatchTouchEvent(e);e.recycle();
    }
    /** #543: a hold released after the long-press time, before Android's own long press ran (nothing idles between DOWN and UP),
     *  puts the offer away and writes nothing; a short tap pastes exactly once. Real touch events, not performLongClick. */
    @Test public void lateLongPressWritesNothing()throws Exception{
        start();
        copy("Synthetisch gehalten");field(TEXT,"");View pill=named(strip(),"Paste copied text");assertNotNull(pill);
        long t=android.os.SystemClock.uptimeMillis(),late=t+android.view.ViewConfiguration.getLongPressTimeout()+200;
        touch(pill,android.view.MotionEvent.ACTION_DOWN,t,t);touch(pill,android.view.MotionEvent.ACTION_UP,t,late);lay();
        for(int i=0;i<5;i++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));lay();}
        assertEquals("nothing written","",ic.text.toString());assertNull("offer put away",named(strip(),"Paste copied text"));
        Thread.sleep(5);copy("Synthetisch getippt");field(TEXT,"");pill=named(strip(),"Paste copied text");
        t=android.os.SystemClock.uptimeMillis();touch(pill,android.view.MotionEvent.ACTION_DOWN,t,t);touch(pill,android.view.MotionEvent.ACTION_UP,t,t+60);
        for(int i=0;i<5;i++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400));lay();}
        assertEquals("short tap pastes once","Synthetisch getippt",ic.text.toString());
    }
    /** #542: the Android node keeps the stable test id beside the labelled long-press action. */
    @Test public void nodeKeepsTestId()throws Exception{
        start();copy("Synthetisch markiert");field(TEXT,"");View pill=named(strip(),"Paste copied text");
        android.view.accessibility.AccessibilityNodeInfo info=pill.createAccessibilityNodeInfo();
        assertEquals("test id at the node","Paste copied text",info.getExtras().getString(KeyNames.EXTRA));
        boolean labelled=false;for(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction a:info.getActionList())if(a.getId()==android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK&&a.getLabel()!=null)labelled=true;
        assertTrue("labelled long-press action",labelled);
    }
    /** #544: in split keys on a tablet (900 and 1280 dp, landscape) a long clip leaves the tools of the left half visible and
     *  tappable; only the preview ends with "…". */
    @Test public void splitKeepsTools()throws Exception{
        for(int dpw:new int[]{900,1280}){
            start("de-sw600dp-w"+dpw+"dp-h600dp-land-mdpi");width=dpw;
            ime.getSharedPreferences("preferences",0).edit().putBoolean(Board.SPLIT,true).commit();
            StringBuilder w=new StringBuilder();for(int i=0;i<80;i++)w.append('W');
            Thread.sleep(5);copy(w.toString());field(TEXT,"");
            assertTrue(dpw+": split",Board.split(ime,ime.prefs));
            View pill=named(strip(),"Paste copied text");assertNotNull(dpw+": pill",pill);
            for(String tool:new String[]{"Tools","Clipboard","Emoji"}){View v=named(strip(),tool);assertNotNull(dpw+": "+tool,v);assertTrue(dpw+": "+tool+" has room ("+v.getWidth()+")",v.getWidth()>=24);}
            View clip=named(strip(),"Clipboard");int[] a=new int[2],b=new int[2];pill.getLocationInWindow(a);clip.getLocationInWindow(b);
            assertTrue(dpw+": pill stays left of the tools",a[0]+pill.getWidth()<=b[0]+2);
            width=1080;
        }
    }
}
