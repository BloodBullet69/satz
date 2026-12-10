package ink.satz;

import android.content.SharedPreferences;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Charakter in the real keyboard service (Robolectric, desktop check R): Classic keeps no play at all, protected
 * fields neither; in Lively the streak and the pace reach the Vault only as two numbers, a delete keeps the streak,
 * nothing else lands there, and erasing removes them.
 *   SATZ_RENDER_CLASS=ink.satz.CheckCharakter render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckCharakter {
    private SatzIME ime;private SharedPreferences prefs;
    private void field(int type){
        EditorInfo e=new EditorInfo();e.inputType=type;e.packageName="org.example";e.fieldId=type;
        ime.onStartInput(e,false);ime.onStartInputView(e,false);
    }
    private void open(){
        FakeKeyStore.install();ime=Robolectric.buildService(SatzIME.class).create().get();ime.onCreateInputView();prefs=ime.getSharedPreferences("preferences",0);
        for(int i=0;i<200&&!ime.vault().ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){break;}org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    }
    private static Object data(Vault v){try{java.lang.reflect.Field f=Vault.class.getDeclaredField("data");f.setAccessible(true);return f.get(v);}catch(ReflectiveOperationException e){throw new AssertionError(e);}}
    @Test public void classicHasNoPlay(){
        open();field(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        assertNull("Classic: no play, every hook is a null check",ime.play);
        assertNull("Classic: no paint layer on the keyboard",fx());
    }
    private Object fx(){try{java.lang.reflect.Field f=ime.board.root.getClass().getDeclaredField("fx");f.setAccessible(true);return f.get(ime.board.root);}catch(ReflectiveOperationException e){throw new AssertionError(e);}}
    private String space(){return ((android.widget.TextView)ime.board.key("Space")).getText().toString();}
    @Test public void playfulReachesTheBoard(){
        open();prefs.edit().putInt(Charakter.PREF,Charakter.PLAYFUL).commit();field(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        assertSame("the board is the stage",ime.board,ime.play.stage);
        assertNotNull("keys by id",ime.board.key("Space"));assertNotNull(ime.board.key("Delete"));assertNotNull(ime.board.key("Period"));
        String languages=space();
        for(int i=0;i<Charakter.FLOW_FROM;i++)ime.play.word("wort");
        assertTrue("in the flow on the space bar: "+space(),space().contains("×"+Charakter.FLOW_FROM));
        ime.play.deleted();
        assertEquals("a delete gives the languages back",languages,space());
        prefs.edit().putInt(Charakter.PREF,Charakter.CLASSIC).commit();field(InputType.TYPE_CLASS_TEXT);
        assertNull("back in Classic the layer is gone",fx());
    }
    @Test public void protectedFieldsStayQuiet(){
        open();prefs.edit().putInt(Charakter.PREF,Charakter.PLAYFUL).commit();
        field(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);assertNull("password field",ime.play);
        field(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);assertNull("address field",ime.play);
        prefs.edit().putBoolean("private",true).commit();field(InputType.TYPE_CLASS_TEXT);assertNull("private mode",ime.play);
    }
    @Test public void privateModeInTheFieldEndsPlay(){
        open();prefs.edit().putInt(Charakter.PREF,Charakter.LIVELY).commit();field(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        assertNotNull(ime.play);
        for(int i=0;i<5;i++)ime.play.word("vorher");
        ime.privacy();
        assertNull("private mode switched on in the field ends the play at once",ime.play);
        assertNull("and takes the paint layer away",fx());
        assertEquals("the streak before going private is kept, nothing private after it",5,ime.vault().best("streak"));
        ime.privacy();
        assertNotNull("private mode off: the play comes back",ime.play);
        assertSame(ime.board,ime.play.stage);
    }
    @Test public void bigMomentsStayShortAndLeaveTheStrip(){
        open();prefs.edit().putInt(Charakter.PREF,Charakter.PLAYFUL).commit();field(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        android.view.View root=ime.board.root;
        root.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080,android.view.View.MeasureSpec.EXACTLY),android.view.View.MeasureSpec.makeMeasureSpec(0,android.view.View.MeasureSpec.UNSPECIFIED));
        root.layout(0,0,1080,root.getMeasuredHeight());
        int stripBottom=((android.view.ViewGroup)root).getChildAt(0).getBottom();
        for(Charakter.Trigger t:new Charakter.Trigger[]{Charakter.Trigger.HUSH,Charakter.Trigger.NIGHT}){
            EffectLayer fx=ime.board.effects();fx.heat=new Charakter.Rhythm();fx.clear();assertNull("clear takes the heat line away",fx.heat);long from=EffectLayer.now();fx.trigger(t);
            long[][] shades=fx.shadeTimes();assertTrue(t+" draws",shades.length>0);
            for(long[] sh:shades){
                assertTrue(t+" ends within "+Style.FX_MOMENT_MAX+" ms: "+(sh[1]-from),sh[1]-from<=Style.FX_MOMENT_MAX);
                assertTrue(t+" stays quiet: alpha "+sh[2]/1000f,sh[2]<=200);
                assertTrue(t+" leaves the strip free",sh[3]>=stripBottom);
            }
        }
    }
    @Test public void stepperReportsWhenTheDragEnds(){
        android.content.Context c=org.robolectric.RuntimeEnvironment.getApplication();Kit ui=new Kit(c);
        android.widget.LinearLayout parent=new android.widget.LinearLayout(c);List<Integer> got=new ArrayList<>();
        android.widget.LinearLayout box=ui.stepper(parent,new String[]{"A","B","C"},0,got::add);
        parent.measure(android.view.View.MeasureSpec.makeMeasureSpec(900,android.view.View.MeasureSpec.EXACTLY),android.view.View.MeasureSpec.makeMeasureSpec(0,android.view.View.MeasureSpec.UNSPECIFIED));parent.layout(0,0,900,parent.getMeasuredHeight());
        android.view.View rail=box.getChildAt(0);float y=rail.getHeight()/2f;
        rail.dispatchTouchEvent(android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_DOWN,5,y,0));
        rail.dispatchTouchEvent(android.view.MotionEvent.obtain(0,10,android.view.MotionEvent.ACTION_MOVE,rail.getWidth()/2f,y,0));
        assertTrue("nothing reported mid-drag: "+got,got.isEmpty());
        rail.dispatchTouchEvent(android.view.MotionEvent.obtain(0,20,android.view.MotionEvent.ACTION_MOVE,rail.getWidth()-5,y,0));
        rail.dispatchTouchEvent(android.view.MotionEvent.obtain(0,30,android.view.MotionEvent.ACTION_UP,rail.getWidth()-5,y,0));
        assertEquals("one report, the stop where the finger lifted",Collections.singletonList(2),got);
    }
    /** A swipe up or down that starts on the rail scrolls the page and leaves the value (E finding on PR #344, three steppers on the page "Swipe trail"). */
    @Test public void stepperLeavesVerticalSwipesToThePage(){
        android.content.Context c=org.robolectric.RuntimeEnvironment.getApplication();Kit ui=new Kit(c);
        android.widget.LinearLayout parent=new android.widget.LinearLayout(c);List<Integer> got=new ArrayList<>();
        android.widget.LinearLayout box=ui.stepper(parent,new String[]{"A","B","C","D","E"},4,got::add);
        parent.measure(android.view.View.MeasureSpec.makeMeasureSpec(900,android.view.View.MeasureSpec.EXACTLY),android.view.View.MeasureSpec.makeMeasureSpec(0,android.view.View.MeasureSpec.UNSPECIFIED));parent.layout(0,0,900,parent.getMeasuredHeight());
        android.view.View rail=box.getChildAt(0);float y=rail.getHeight()/2f;
        rail.dispatchTouchEvent(android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_DOWN,40,y,0));
        rail.dispatchTouchEvent(android.view.MotionEvent.obtain(0,10,android.view.MotionEvent.ACTION_MOVE,46,y-80,0));
        rail.dispatchTouchEvent(android.view.MotionEvent.obtain(0,20,android.view.MotionEvent.ACTION_CANCEL,46,y-200,0));
        assertTrue("a vertical swipe changes nothing: "+got,got.isEmpty());
        rail.dispatchTouchEvent(android.view.MotionEvent.obtain(0,12,android.view.MotionEvent.ACTION_DOWN,40,y,0));
        rail.dispatchTouchEvent(android.view.MotionEvent.obtain(0,14,android.view.MotionEvent.ACTION_MOVE,60,y-80,0));
        rail.dispatchTouchEvent(android.view.MotionEvent.obtain(0,16,android.view.MotionEvent.ACTION_UP,200,y-120,0));
        assertTrue("a vertical swipe the page did not scroll still changes nothing on lifting: "+got,got.isEmpty());
        rail.dispatchTouchEvent(android.view.MotionEvent.obtain(0,30,android.view.MotionEvent.ACTION_DOWN,5,y,0));
        rail.dispatchTouchEvent(android.view.MotionEvent.obtain(0,40,android.view.MotionEvent.ACTION_UP,5,y,0));
        assertEquals("a tap still chooses",Collections.singletonList(0),got);
    }
    @Test public void bestsAreNumbersOnly()throws Exception{
        open();prefs.edit().putInt(Charakter.PREF,Charakter.LIVELY).commit();field(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        assertNotNull(ime.play);
        for(int i=0;i<12;i++)ime.play.word("wort");
        ime.play.deleted();
        assertEquals("the streak is kept when it ends",12,ime.vault().best("streak"));
        for(int i=0;i<3;i++)ime.play.word("kurz");ime.play.deleted();
        assertEquals("a shorter streak does not replace it",12,ime.vault().best("streak"));
        ime.play.separator('.');
        org.json.JSONObject kept=((org.json.JSONObject)data(ime.vault())).optJSONObject(Vault.BEST);
        Iterator<String> keys=kept.keys();Set<String> names=new TreeSet<>();while(keys.hasNext())names.add(keys.next());
        assertEquals("only the numbers, nothing else",new TreeSet<>(Collections.singletonList("streak")),names);
        ime.vault().clear(Vault.BEST);
        assertEquals("erased",0,ime.vault().best("streak"));
    }
}
