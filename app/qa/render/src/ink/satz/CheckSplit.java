package ink.satz;

import android.content.SharedPreferences;
import android.graphics.Rect;
import android.inputmethodservice.InputMethodService;
import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.*;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Split keys on a wide tablet (#338) in the real keyboard service (Robolectric, desktop check R): the halves hold the keys of
 * their side, taps on them write their letters and hand the touch decoder the row without the gap, the gap takes no touch
 * (touchable region), two fingers drawn apart split the keys and pushed together join them without writing, two thumbs
 * typing at once neither split nor join the keys and write what joined keys write for the same touches, and phones and upright tablets never split.
 *   SATZ_RENDER_CLASS=ink.satz.CheckSplit render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class CheckSplit {
    private SatzIME ime;private View root;private SharedPreferences prefs;private Field ic;private long t=1000;
    private static final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
    }
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private void open(String screen,boolean split){
        RuntimeEnvironment.setQualifiers(screen);FakeKeyStore.install();
        ime=Robolectric.buildService(SatzIME.class).create().get();prefs=ime.getSharedPreferences("preferences",0);
        prefs.edit().putBoolean(Board.SPLIT,split).putBoolean("autocorrect",false).commit();
        root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        FrameLayout host=new FrameLayout(a);host.addView(root,new FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        for(int i=0;i<200&&!ime.vault().ready;i++){try{Thread.sleep(10);}catch(InterruptedException e){}idle();}
        ic=new Field(new View(ime));
        try{java.lang.reflect.Field f=InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;e.packageName="org.example";
        ime.onStartInput(e,false);ime.onStartInputView(e,false);ime.board.render();lay();
    }
    private void lay(){
        int w=ime.getResources().getDisplayMetrics().widthPixels;
        for(int i=0;i<4;i++){idle();root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,w,root.getMeasuredHeight());}
    }
    /** Centre of a key in the keyboard's coordinates. */
    private float[] at(String id){
        View k=ime.board.key(id);assertNotNull(id,k);View row=(View)k.getParent();
        return new float[]{row.getLeft()+k.getLeft()+k.getWidth()/2f,row.getTop()+k.getTop()+k.getHeight()/2f};
    }
    private MotionEvent event(int action,float[]... points){
        MotionEvent.PointerProperties[] p=new MotionEvent.PointerProperties[points.length];MotionEvent.PointerCoords[] c=new MotionEvent.PointerCoords[points.length];
        for(int i=0;i<points.length;i++){p[i]=new MotionEvent.PointerProperties();p[i].id=i;p[i].toolType=MotionEvent.TOOL_TYPE_FINGER;c[i]=new MotionEvent.PointerCoords();c[i].x=points[i][0];c[i].y=points[i][1];c[i].pressure=1;c[i].size=1;}
        return MotionEvent.obtain(1000,t+=16,action,points.length,p,c,0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
    }
    private void send(MotionEvent e){root.dispatchTouchEvent(e);e.recycle();idle();}
    private void tap(float[] p){send(event(MotionEvent.ACTION_DOWN,p));send(event(MotionEvent.ACTION_UP,p));}
    private String typed(){return ic.text.toString();}
    private boolean split(){return prefs.getBoolean(Board.SPLIT,false);}

    private static final String TABLET="sw800dp-w1280dp-h800dp-land-xhdpi";
    @Test public void halvesHoldTheirSide(){
        open(TABLET,true);
        float middle=ime.getResources().getDisplayMetrics().widthPixels/2f;
        for(char c:"qwertasdfgyxcv".toCharArray())assertTrue(c+" left",at(String.valueOf(c))[0]<middle);
        for(char c:"zuiophjklbnm".toCharArray())assertTrue(c+" right",at(String.valueOf(c))[0]>middle);
        int spaces=0;ViewGroup bottom=(ViewGroup)ime.board.key("Enter").getParent();
        for(int k=0;k<bottom.getChildCount();k++)if("Space".equals(KeyNames.id(bottom.getChildAt(k))))spaces++;
        assertEquals("a space under each thumb",2,spaces);
    }
    @Test public void tapsWriteTheirLettersAndTheDecoderSeesNoGap(){
        open(TABLET,true);
        String word="qwertzuiopasdfghjklyxcvbnm";
        for(char c:word.toCharArray())tap(at(String.valueOf(c)));
        assertEquals(word,typed().toLowerCase(java.util.Locale.ROOT));
        // The row the decoder is handed is the keys without the gap: ten letter widths, as on joined keys.
        View q=ime.board.key("q");assertEquals(10*q.getWidth(),ime.tapRowWidth,10);
        tap(at("Space"));
    }
    @Test public void gapTakesNoTouch(){
        open(TABLET,true);
        InputMethodService.Insets out=new InputMethodService.Insets();ime.onComputeInsets(out);
        assertEquals(InputMethodService.Insets.TOUCHABLE_INSETS_REGION,out.touchableInsets);
        int[] o=new int[2];root.getLocationInWindow(o);
        float[] q=at("q"),p=at("p"),g=at("g"),h=at("h");
        assertTrue(out.touchableRegion.contains(o[0]+(int)q[0],o[1]+(int)q[1]));
        assertTrue(out.touchableRegion.contains(o[0]+(int)p[0],o[1]+(int)p[1]));
        int mid=(int)((g[0]+h[0])/2);
        assertFalse("gap in the letters",out.touchableRegion.contains(o[0]+mid,o[1]+(int)g[1]));
        assertFalse("gap in the strip",out.touchableRegion.contains(o[0]+mid,o[1]+5));
        Rect bounds=out.touchableRegion.getBounds();assertTrue(bounds.width()>=root.getWidth()-2);
    }
    @Test public void pinchSplitsAndJoinsWithoutWriting(){
        open(TABLET,false);
        float[] g=at("g"),h=at("h");float each=60*ime.getResources().getDisplayMetrics().density;
        send(event(MotionEvent.ACTION_DOWN,g));send(event(MotionEvent.ACTION_POINTER_DOWN|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),g,h));
        for(int i=1;i<=6;i++)send(event(MotionEvent.ACTION_MOVE,new float[]{g[0]-each*i/6,g[1]},new float[]{h[0]+each*i/6,h[1]}));
        send(event(MotionEvent.ACTION_POINTER_UP|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),new float[]{g[0]-each,g[1]},new float[]{h[0]+each,h[1]}));
        send(event(MotionEvent.ACTION_UP,new float[]{g[0]-each,g[1]}));lay();
        assertTrue("split after drawing apart",split());assertEquals("nothing written","",typed());
        assertNotNull("gap",((ViewGroup)ime.board.key("q").getParent()).findViewWithTag("gap"));
        g=at("g");h=at("h");
        send(event(MotionEvent.ACTION_DOWN,g));send(event(MotionEvent.ACTION_POINTER_DOWN|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),g,h));
        for(int i=1;i<=6;i++)send(event(MotionEvent.ACTION_MOVE,new float[]{g[0]+each*i/6,g[1]},new float[]{h[0]-each*i/6,h[1]}));
        send(event(MotionEvent.ACTION_POINTER_UP|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),new float[]{g[0]+each,g[1]},new float[]{h[0]-each,h[1]}));
        send(event(MotionEvent.ACTION_UP,new float[]{g[0]+each,g[1]}));lay();
        assertFalse("joined after pushing together",split());assertEquals("nothing written","",typed());
    }
    /** Two thumbs at once, each moving a little: the keys stay split, and what they write is what joined keys write for the same touches. */
    private String thumbs(String screen,boolean split,String a,String b){
        open(screen,split);float[] f=at(a),j=at(b);
        send(event(MotionEvent.ACTION_DOWN,f));send(event(MotionEvent.ACTION_POINTER_DOWN|(1<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),f,j));
        send(event(MotionEvent.ACTION_MOVE,new float[]{f[0]+6,f[1]},new float[]{j[0]-6,j[1]}));
        send(event(MotionEvent.ACTION_POINTER_UP,new float[]{f[0]+6,f[1]},new float[]{j[0]-6,j[1]}));send(event(MotionEvent.ACTION_UP,new float[]{j[0]-6,j[1]}));
        assertEquals("split unchanged",split,split());return typed();
    }
    @Test public void twoThumbsTypingDoNotSplit(){
        assertEquals(thumbs("sw800dp-w800dp-h1280dp-port-xhdpi",false,"f","j"),thumbs(TABLET,true,"f","j"));
        assertEquals(thumbs("sw800dp-w800dp-h1280dp-port-xhdpi",false,"t","z"),thumbs(TABLET,true,"t","z"));
        thumbs(TABLET,false,"g","h");
    }
    /** Split keys learn in their own touch profile "S46", kept apart from joined ones ("T46"), and the vault keeps them (review of #343). */
    @Test public void splitTapsLearnInTheirOwnProfile(){
        open(TABLET,true);prefs.edit().putBoolean("touchEverydayStats",true).putBoolean("learn",true).commit();
        String split=ime.touchProfile(ime.board.key("q").getWidth());
        assertTrue(split,split.startsWith("DE/S46/2/"));
        for(int i=0;i<30;i++)ime.vault().recordTouchBin(split,"q",31);
        assertTrue(ime.vault().touchProfiles().toString(),ime.vault().touchProfiles().contains(split));
        prefs.edit().putBoolean(Board.SPLIT,false).commit();ime.board.render();lay();
        String joined=ime.touchProfile(ime.board.key("q").getWidth());
        assertTrue(joined,joined.startsWith("DE/T46/2/"));assertNotEquals(split,joined);
        for(int i=0;i<30;i++)ime.vault().recordTouchBin(joined,"q",31);
        assertTrue(ime.vault().touchProfiles().contains(joined));
    }
    @Test public void cursorPanelIsWholeAndTouchable(){
        open(TABLET,true);ime.board.open("Cursor");lay();
        assertNull("no gap in the strip",root.findViewWithTag("gap"));
        InputMethodService.Insets out=new InputMethodService.Insets();out.touchableInsets=InputMethodService.Insets.TOUCHABLE_INSETS_FRAME;ime.onComputeInsets(out);
        assertNotEquals(InputMethodService.Insets.TOUCHABLE_INSETS_REGION,out.touchableInsets);
    }
    @Test public void tallTabletsNeverSplitUpright(){
        open("sw924dp-w924dp-h1480dp-port-xhdpi",true);
        assertNull(((ViewGroup)ime.board.key("q").getParent()).findViewWithTag("gap"));
    }
    @Test public void phonesAndUprightTabletsNeverSplit(){
        for(String screen:new String[]{"w411dp-h891dp-420dpi","w891dp-h411dp-land-420dpi","sw800dp-w800dp-h1280dp-port-xhdpi"}){
            open(screen,true);
            assertNull(screen,((ViewGroup)ime.board.key("q").getParent()).findViewWithTag("gap"));
            InputMethodService.Insets out=new InputMethodService.Insets();out.touchableInsets=InputMethodService.Insets.TOUCHABLE_INSETS_FRAME;ime.onComputeInsets(out);
            assertNotEquals(screen,InputMethodService.Insets.TOUCHABLE_INSETS_REGION,out.touchableInsets);
            for(char c:"hallo".toCharArray())tap(at(String.valueOf(c)));assertEquals(screen,"hallo",typed().toLowerCase(java.util.Locale.ROOT));
        }
    }
}
