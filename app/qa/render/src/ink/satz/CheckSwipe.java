package ink.satz;

import android.content.SharedPreferences;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Swipe typing in the real keyboard service (Robolectric, desktop check R): touch events run over the real keys of the
 * laid-out keyboard, the word is read by the swipe model and the lexicon, and a plain editor takes the text.
 * Checked: off by default nothing changes; a swipe writes its word with a space; the strip offers the other readings
 * and a tap replaces the word; Delete takes the whole word back and the same swipe then brings the next reading; a
 * typed word before the swipe is closed as typed; taps and slips still type letters; text around the cursor keeps
 * its spaces; protected fields do not swipe; the memory is told "swiped", "chosen" or nothing.
 * Needs the lexicon and a swipe model:
 *   SATZ_RENDER_LEX=1 SATZ_RENDER_SWIPE=<swipe.onnx> SATZ_RENDER_CLASS=ink.satz.CheckSwipe render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckSwipe {
    private static final int W=1080,EVERY=8;
    /** -Dcheck.jitter=<ms>: up to so many milliseconds more between two points, as injected touches arrive on a device. */
    private static final int JITTER=Integer.getInteger("check.jitter",0);private static final java.util.Random UNEVEN=new java.util.Random(Long.getLong("check.seed",1));
    private static final double PACE=Double.parseDouble(System.getProperty("check.pace","1.6"));      // pixels per millisecond
    private SatzIME ime;private Field ic;private View root;private SharedPreferences prefs;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
        /** An editor that says no: to every deletion, or to the next so many texts it is given. */
        boolean noDelete;int noCommits;
        @Override public boolean deleteSurroundingText(int b,int a){return !noDelete&&super.deleteSurroundingText(b,a);}
        /** Runs once before the next text is taken: a tap of the writer that the editor handles first (#305). */
        Runnable first;
        /** An editor that gives at most so many characters before the cursor (0: all asked for). */
        int shortBefore;
        @Override public CharSequence getTextBeforeCursor(int n,int f){return super.getTextBeforeCursor(shortBefore>0?Math.min(n,shortBefore):n,f);}
        @Override public boolean commitText(CharSequence v,int c){if(first!=null){Runnable r=first;first=null;r.run();}if(noCommits>0){noCommits--;return false;}return super.commitText(v,c);}
    }
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private static void pass(long ms){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(ms,TimeUnit.MILLISECONDS);}
    /** Waits for the prediction worker (a real thread) while the main looper keeps running. */
    private static boolean await(BooleanSupplier done){
        for(int i=0;i<400;i++){idle();if(done.getAsBoolean())return true;try{Thread.sleep(10);}catch(InterruptedException e){break;}}
        idle();return done.getAsBoolean();
    }
    private void lay(){for(int i=0;i<4;i++){root.measure(View.MeasureSpec.makeMeasureSpec(W,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,W,root.getMeasuredHeight());}}
    private void open(boolean swipe){
        RuntimeEnvironment.setQualifiers(System.getProperty("check.screen","w411dp-h891dp-420dpi"));FakeKeyStore.install();
        ime=Robolectric.buildService(SatzIME.class).create().get();prefs=ime.getSharedPreferences("preferences",0);
        prefs.edit().putBoolean("swipe",swipe).putString("layout",System.getProperty("check.layout","QWERTZ")).commit();
        root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        FrameLayout host=new FrameLayout(a);host.addView(root,new FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        assertTrue("vault opens",await(()->ime.vault().ready));
        ime.vault().clear("learn");                 // each check starts with nothing learned (the vault outlives a check)
    }
    private void field(String initial,int cursor,int type){field(initial,cursor,type,0);}
    private void field(String initial,int cursor,int type,int options){
        ic=new Field(new View(ime));ic.text.append(initial);Selection.setSelection(ic.text,cursor);
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=type;e.imeOptions=options;e.packageName="org.example";e.fieldId=type;e.initialSelStart=e.initialSelEnd=cursor;
        ime.onStartInput(e,false);ime.onStartInputView(e,false);sel=-1;report();lay();
        assertTrue("lexicon loads",await(()->get("spelling")!=null));
        if(prefs.getBoolean("swipe",false)&&type==TEXT)assertTrue("swipe model loads",await(()->ime.swipeOn()));
    }
    private static final int TEXT=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;
    private void field(String initial){field(initial,initial.length(),TEXT);}
    private int sel=-1;
    private void report(){
        int s=Selection.getSelectionEnd(ic.text),c0=BaseInputConnection.getComposingSpanStart(ic.text),c1=BaseInputConnection.getComposingSpanEnd(ic.text);
        ime.onUpdateSelection(sel,sel,s,s,c0,c1);sel=s;idle();
    }
    private String value(){return ic.text.toString();}
    /** The editor's selection as "start-end". */
    private String cursor(){return Selection.getSelectionStart(ic.text)+"-"+Selection.getSelectionEnd(ic.text);}
    private Object get(String name){try{java.lang.reflect.Field f=SatzIME.class.getDeclaredField(name);f.setAccessible(true);return f.get(ime);}catch(ReflectiveOperationException e){throw new AssertionError(e);}}
    @SuppressWarnings("unchecked") private List<String> strip(){
        try{java.lang.reflect.Field f=Board.class.getDeclaredField("candidates");f.setAccessible(true);return new ArrayList<>((List<String>)f.get(ime.board));}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private static View find(ViewGroup g,String id){
        for(int i=0;i<g.getChildCount();i++){View v=g.getChildAt(i);if(id.equals(KeyNames.id(v)))return v;if(v instanceof ViewGroup){View f=find((ViewGroup)v,id);if(f!=null)return f;}}
        return null;
    }
    private float[] centre(String id){
        View v=find((ViewGroup)root,id);if(v==null)throw new IllegalStateException("no key "+id);
        float x=v.getWidth()/2f,y=v.getHeight()/2f;
        for(View at=v;at!=root;at=(View)at.getParent()){x+=at.getLeft();y+=at.getTop();}
        return new float[]{x,y};
    }
    /** The finger's way through the word's keys: straight between the centres, a little rounded, one point every 8 ms. */
    private List<float[]> way(String word){
        List<float[]> corners=new ArrayList<>();
        for(int i=0;i<word.length();i++){char at=word.charAt(i);int fold="äöüß".indexOf(at);if(fold>=0&&find((ViewGroup)root,String.valueOf(at))==null)at="aous".charAt(fold);   // without the umlaut row: over the plain letter
            float[] c=centre(String.valueOf(at));if(corners.isEmpty()||corners.get(corners.size()-1)[0]!=c[0]||corners.get(corners.size()-1)[1]!=c[1])corners.add(c);}
        List<float[]> out=new ArrayList<>();
        for(int i=1;i<corners.size();i++){float[] a=corners.get(i-1),b=corners.get(i);double d=Math.hypot(b[0]-a[0],b[1]-a[1]);int n=Math.max(1,(int)Math.round(d/PACE/EVERY));
            for(int k=i==1?0:1;k<=n;k++)out.add(new float[]{(float)(a[0]+(b[0]-a[0])*k/(double)n),(float)(a[1]+(b[1]-a[1])*k/(double)n)});}
        for(int pass=0;pass<(Boolean.getBoolean("check.straight")?0:3);pass++){List<float[]> s=new ArrayList<>();for(int i=0;i<out.size();i++){float[] p=out.get(i),a=out.get(Math.max(0,i-1)),b=out.get(Math.min(out.size()-1,i+1));s.add(new float[]{(a[0]+2*p[0]+b[0])/4,(a[1]+2*p[1]+b[1])/4});}out=s;}
        return out;
    }
    private void touch(long down,int action,float x,float y){
        MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);
        try{root.dispatchTouchEvent(e);}finally{e.recycle();}
    }
    /** A finger runs through the points; the editor then reports its cursor. Returns once the keyboard has answered. */
    private void run(List<float[]> way){lift(way);answer();report();pass(400);}
    /** The finger runs through the points and lifts; nothing of the answer has been written yet. */
    private void lift(List<float[]> way){
        long down=SystemClock.uptimeMillis();touch(down,MotionEvent.ACTION_DOWN,way.get(0)[0],way.get(0)[1]);
        for(int i=1;i<way.size();i++){pass(EVERY+(JITTER>0?UNEVEN.nextInt(JITTER+1):0));touch(down,MotionEvent.ACTION_MOVE,way.get(i)[0],way.get(i)[1]);}
        pass(EVERY);float[] last=way.get(way.size()-1);touch(down,MotionEvent.ACTION_UP,last[0],last[1]);
    }
    /** The prediction worker answers and the main thread takes its answer; no time passes on the main thread's clock. */
    private void answer(){
        // A swipe is answered from the prediction worker: let it finish what it was given, then the main thread.
        for(int i=0;i<2;i++){
            java.util.concurrent.CountDownLatch done=new java.util.concurrent.CountDownLatch(1);((android.os.Handler)get("worker")).post(done::countDown);
            try{assertTrue("worker answers",done.await(20,TimeUnit.SECONDS));}catch(InterruptedException e){throw new AssertionError(e);}
            idle();
        }
    }
    private void swipe(String word){run(way(word));if(Boolean.getBoolean("check.show"))System.out.println("swipe "+word+" -> \""+value()+"\" strip "+strip());}
    private void tap(String id){float[] c=centre(id);List<float[]> p=new ArrayList<>();p.add(c);p.add(c);run(p);}
    private void type(String keys){
        for(int i=0;i<keys.length();i++){
            char c=keys.charAt(i);
            if(c=='<')ime.delete();else if(Character.isLetter(c))ime.letter(String.valueOf(c),null);else ime.separator(String.valueOf(c));
            report();
        }
    }
    private String observed(){return get("observed")+"/"+get("observedOrigin");}

    /** The keys as the model sees them: reading order, and centres in key widths and rows (q at a half, a half). */
    @Test public void keysMeasuredFromTheScreen()throws Exception{
        for(String layout:new String[]{"QWERTZ","QWERTY"}){
            open(true);prefs.edit().putString("layout",layout).putBoolean("umlautKeys",false).commit();field("");
            java.lang.reflect.Method m=Board.class.getDeclaredMethod("swipeKeys");m.setAccessible(true);SwipeKeys keys=(SwipeKeys)m.invoke(ime.board);
            assertEquals(layout.equals("QWERTZ")?"qwertzuiopasdfghjklyxcvbnm":"qwertyuiopasdfghjklzxcvbnm",keys.layout);
            assertEquals(10,keys.width,1e-9);
            String[] id={"q","p","a","l",layout.equals("QWERTZ")?"y":"z","m"};double[][] want={{.5,.5},{9.5,.5},{1,1.5},{9,1.5},{2,2.5},{8,2.5}};
            for(int i=0;i<id.length;i++){float[] c=centre(id[i]);
                assertEquals(layout+" "+id[i]+" u",want[i][0],keys.u(c[0]),i<4?.02:.06);assertEquals(layout+" "+id[i]+" v",want[i][1],keys.v(c[1]),.02);
                assertEquals(c[0],keys.x(keys.u(c[0])),.01);assertEquals(c[1],keys.y(keys.v(c[1])),.01);}
            View q=find((ViewGroup)root,"q");
            assertEquals("row height over key pitch",(centre("a")[1]-centre("q")[1])/(double)(centre("w")[0]-centre("q")[0]),keys.aspect,.02);
            if(Boolean.getBoolean("check.show"))System.out.println(layout+" aspect "+keys.aspect+" key "+q.getWidth()+"x"+q.getHeight());
        }
        open(true);prefs.edit().putString("layout","QWERTZ").putBoolean("umlautKeys",true).commit();field("");
        java.lang.reflect.Method m=Board.class.getDeclaredMethod("swipeKeys");m.setAccessible(true);SwipeKeys keys=(SwipeKeys)m.invoke(ime.board);
        assertEquals("qwertzuiopüasdfghjklöäyxcvbnm",keys.layout);assertEquals(11,keys.width,1e-9);
        prefs.edit().putBoolean("umlautKeys",false).commit();
    }
    @Test public void offByDefault(){
        open(false);prefs.edit().remove("swipe").commit();field("");
        assertFalse("swiping is off until switched on",ime.swipeOn());
        swipe("hallo");
        assertEquals("a finger that leaves its key writes nothing, as before","",value());
        tap("h");tap("i");
        assertEquals("taps type","Hi",value());
    }
    /** With the app's own model (-Dcheck.exact=true) the word itself is checked; with a practice model only that one word was written. */
    private static final boolean EXACT=Boolean.getBoolean("check.exact");
    /** Swipes "hallo" and returns the word that was written after `before`, checked for its spaces. */
    private String hallo(String before,String lead,String tail,boolean capital){return hallo(before,lead,tail,capital,EXACT);}
    /** The same swipe where another reading is due: after the word was taken back, or once another reading was learned. */
    private String again(String before,String lead,String tail,boolean capital){return hallo(before,lead,tail,capital,false);}
    private String hallo(String before,String lead,String tail,boolean capital,boolean exact){
        swipe("hallo");String now=value();
        assertTrue("text before stays: \""+now+"\"",now.startsWith(before+lead)&&now.length()>before.length()+lead.length()+tail.length());
        int end=before.length()+lead.length();while(end<now.length()&&Character.isLetter(now.charAt(end)))end++;
        String word=now.substring(before.length()+lead.length(),end);
        assertFalse("a word was written: \""+now+"\"",word.isEmpty());
        assertTrue("then \""+tail+"\": \""+now+"\"",now.startsWith(tail,end));
        if(capital)assertTrue("capital at the sentence start: "+word,Character.isUpperCase(word.charAt(0)));
        if(exact)assertEquals(capital?"Hallo":"hallo",Character.isUpperCase(word.charAt(word.length()-1))?word.charAt(0)+word.substring(1).toLowerCase(java.util.Locale.ROOT):word);
        return word;
    }
    @Test public void writesWordAndOffersReadings(){
        open(true);field("");
        String word=hallo("","",""+' ',true);
        assertEquals("the word with its space",word+" ",value());
        assertEquals("the memory waits with: swiped",word+"/SWIPED",observed());
        List<String> others=strip();
        assertFalse("the strip offers other readings",others.isEmpty());
        assertFalse("not the word itself",others.contains(word));
        // A tap on another reading replaces the word, space included, and counts as chosen.
        String other=others.get(0);ime.choose(other);report();
        assertEquals(other+" ",value());
        assertEquals(other+"/CHOSEN",observed());
        assertTrue("the first reading is offered again",strip().contains(word));
        assertFalse(strip().contains(other));
        ime.choose(word);report();
        assertEquals(word+" ",value());
        // The next key leaves the word: Delete then works letter by letter, and its space goes like any other.
        type("d");
        assertEquals(word+" d",value());
        type("<<");
        assertEquals(word,value());
    }
    @Test public void deleteTakesWordBackAndSwipeAgainBringsNext(){
        open(true);field("");
        String first=hallo("","",""+' ',true);
        type("<");
        assertEquals("Delete right after the swipe takes the whole word","",value());
        assertEquals("nothing is counted for it","",get("observed"));
        String second=again("","",""+' ',true);
        assertNotEquals("the same swipe brings another reading",first,second);
        type("<");assertEquals("",value());
        String third=again("","",""+' ',true);
        assertTrue("and then a third",!third.equals(first)&&!third.equals(second));
        type("<");assertEquals("",value());
        // After a word typed in between the first reading comes first again.
        type("ja ");
        assertTrue(first.equalsIgnoreCase(hallo("Ja ","",""+' ',false)));
    }
    @Test public void afterTypedWordAndInsideText(){
        open(true);field("");
        type("gzt");String word=hallo("Gzt"," "," ",false);
        assertEquals("the typed word is closed as typed, with its space; no correction without a tap","Gzt "+word+" ",value());
        type("<");
        assertEquals("the swiped word goes, the typed one and its space stay","Gzt ",value());assertEquals("4-4",cursor());
        // At the end of a word already there: the swipe brings its own space before it.
        field("Sag");word=hallo("Sag"," "," ",false);
        assertEquals("Sag "+word+" ",value());
        type("<");assertEquals("Sag",value());assertEquals("3-3",cursor());
        // Between two words: the space that was there is kept, also when the word is taken back.
        field("Sag bitte",3,TEXT);word=hallo("Sag"," "," bitte",false);
        assertEquals("Sag "+word+" bitte",value());
        type("<");assertEquals("Sag bitte",value());
        assertEquals("the cursor is back before the space that was there (#295)","3-3",cursor());
        // Right before a word: a space after the swiped word.
        field("Sag bitte",4,TEXT);word=hallo("Sag ",""," bitte",false);
        assertEquals("Sag "+word+" bitte",value());
        type("<");assertEquals("Sag bitte",value());
        assertEquals("the cursor is back after the space that was there","4-4",cursor());
        // Before punctuation no space follows; after it one leads.
        field("Sag.",3,TEXT);word=hallo("Sag"," ",".",false);
        assertEquals("Sag "+word+".",value());
        field("Sag.");word=hallo("Sag."," "," ",true);
        assertEquals("Sag. "+word+" ",value());
        // Punctuation after a swiped word takes the place of its space, as after a word from the strip.
        type(".");
        assertEquals("Sag. "+word+". ",value());
        // A selection is replaced by the swiped word.
        field("Sag bitte was",13,TEXT);ic.setSelection(4,9);ime.onUpdateSelection(13,13,4,9,-1,-1);idle();sel=9;
        word=hallo("Sag ",""," was",false);
        assertEquals("Sag "+word+" was",value());
    }
    /**
     * The writer moves the cursor or selects text after lifting the finger, before the answer is written (#294): the
     * swipe is dropped, the text and the new cursor or selection stay as they are. The answer here comes before the
     * keyboard's own delayed check of the move (22 ms), the case that used to write the word at the new place.
     */
    @Test public void aMoveAfterTheSwipeDropsIt(){
        open(true);
        field("Sag bitte");lift(way("hallo"));
        ic.setSelection(3,3);ime.onUpdateSelection(9,9,3,3,-1,-1);sel=3;
        answer();pass(400);report();
        assertEquals("cursor moved: nothing written","Sag bitte",value());assertEquals("3-3",cursor());
        field("Sag bitte was");lift(way("hallo"));
        ic.setSelection(4,9);ime.onUpdateSelection(13,13,4,9,-1,-1);sel=9;
        answer();pass(400);
        assertEquals("text selected: nothing replaced","Sag bitte was",value());assertEquals("4-9",cursor());
        // A move or selection the editor has not reported yet when the answer comes: the live text tells (review of #294).
        field("Sag bitte");lift(way("hallo"));ic.setSelection(3,3);answer();
        assertEquals("unreported move: nothing written","Sag bitte",value());assertEquals("3-3",cursor());
        field("Sag bitte was",4,TEXT);lift(way("hallo"));ic.setSelection(4,9);answer();
        assertEquals("unreported selection forward from the cursor: nothing replaced","Sag bitte was",value());assertEquals("4-9",cursor());
        report();pass(400);
        // The next swipe at the new place writes as usual: the selection made before it is replaced.
        String word=hallo("Sag ",""," was",false);
        assertEquals("Sag "+word+" was",value());
    }
    /**
     * The tap moving the cursor reaches the editor after the keyboard's last check but before the word (#305, E: 1 of 21
     * at 20 ms): the word written at the new place is taken out again, the space it took there goes back, the cursor stays.
     */
    @Test public void aMoveJustBeforeTheWordLandsDropsIt(){
        open(true);
        field("Sag bitte");lift(way("hallo"));ic.first=()->Selection.setSelection(ic.text,3);answer();report();pass(400);
        assertNull("the move came while writing",ic.first);
        assertEquals("before a space: nothing stays","Sag bitte",value());assertEquals("3-3",cursor());
        field("Sag bitte");lift(way("hallo"));ic.first=()->Selection.setSelection(ic.text,1);answer();report();pass(400);
        assertNull(ic.first);assertEquals("inside a word: nothing stays","Sag bitte",value());assertEquals("1-1",cursor());
        field("Sag bitte",3,TEXT);lift(way("hallo"));ic.first=()->Selection.setSelection(ic.text,9);answer();report();pass(400);
        assertNull(ic.first);assertEquals("at the end: nothing stays","Sag bitte",value());assertEquals("9-9",cursor());
        // Lifted before a space (the word would take it), moved into a word: no letter after the new place goes (review of #305).
        field("Sag bitte",3,TEXT);lift(way("hallo"));ic.first=()->Selection.setSelection(ic.text,1);answer();report();pass(400);
        assertNull(ic.first);assertEquals("space at the lift, moved inside a word: no letter lost","Sag bitte",value());assertEquals("1-1",cursor());
        // An editor that gives less text than asked keeps a word written where the finger lifted.
        field("Das ist ein langer Satz und dann sag");ic.shortBefore=5;String word=hallo("Das ist ein langer Satz und dann sag"," "," ",false);
        assertEquals("Das ist ein langer Satz und dann sag "+word+" ",value());ic.shortBefore=0;
        // The next swipe writes as usual.
        field("Sag bitte");word=hallo("Sag bitte"," "," ",false);
        assertEquals("Sag bitte "+word+" ",value());
    }
    /**
     * Reports from the editor that only lag behind the keyboard's own writing (coalesced, older than the last key) do
     * not drop the swipe: the delayed check finds the cursor where the keyboard put it, and the word is written.
     */
    @Test public void aLateReportOfOwnWritingKeepsTheSwipe(){
        open(true);field("");
        type("gzt");lift(way("hallo"));
        // The editor reports the typed word without its space (an older state), then where the cursor stands now.
        ime.onUpdateSelection(2,2,3,3,-1,-1);
        answer();ime.onUpdateSelection(3,3,4,4,-1,-1);sel=4;pass(400);report();
        assertTrue("the word is written after the typed one: \""+value()+"\"",value().matches("Gzt \\p{L}+ "));
        assertEquals(value().length()+"-"+value().length(),cursor());
    }
    @Test public void tapsAndSlipsStillType(){
        open(true);field("");
        tap("h");tap("a");tap("l");tap("l");tap("o");
        assertEquals("Hallo",value());
        // A finger that slips a little on its key while typing fast still writes its letter.
        float[] c=centre("d");List<float[]> slip=new ArrayList<>();
        for(int i=0;i<=3;i++)slip.add(new float[]{c[0]+i*6,c[1]+i*3});
        type(" ");run(slip);
        assertEquals("Hallo d",value());
        // A slow drag off the key is no swipe and no letter (as before).
        type(" ");float[] k=centre("k");List<float[]> drag=new ArrayList<>();
        for(int i=0;i<=120;i++)drag.add(new float[]{k[0]-i*1.2f,k[1]});
        String before=value();run(drag);
        assertEquals("a crawl over the keys writes nothing",before,value());
    }
    /** The gap beside the middle row: a swipe may begin there with swipe typing on; a tap there writes nothing, on or off. */
    @Test public void aSwipeMayBeginBesideTheMiddleRow(){
        open(true);field("");
        if(find((ViewGroup)root,"ä")!=null)return;                     // the umlaut row fills the width: no gap
        View a=find((ViewGroup)root,"a");float[] c=centre("a");float gap=c[0]-a.getWidth()*.8f;
        assertTrue("there is a gap left of a",gap>0&&gap<c[0]-a.getWidth()/2f);
        List<float[]> tapped=new ArrayList<>();tapped.add(new float[]{gap,c[1]});tapped.add(new float[]{gap,c[1]});run(tapped);
        assertEquals("a tap in the gap writes nothing","",value());
        List<float[]> way=way("auch");way.set(0,new float[]{gap,c[1]});run(way);
        if(EXACT)assertEquals("Auch ",value());else assertTrue("a swipe from the gap writes a word: \""+value()+"\"",value().matches("\\p{Lu}\\p{L}+ "));
        // Off: the gap takes nothing, as ever.
        open(false);field("");run(way);
        assertEquals("without swipe typing a move from the gap writes nothing","",value());
    }
    /**
     * Learning from the strip: the writer swipes, the first reading is wrong, and each time they tap the reading they
     * meant and write on. After a few times the same swipe at the same place brings that reading first.
     */
    @Test public void learnsFromTheReadingChosen(){
        open(true);field("");
        String first=hallo("","",""+' ',true);List<String> others=strip();assertFalse(others.isEmpty());
        String meant=others.get(0);int rounds=0;
        for(;rounds<8;rounds++){
            ime.choose(meant);report();assertEquals(meant+" ",value());
            type("ja ");                                   // writing on confirms the chosen word
            field("");
            String now=again("","",""+' ',true);
            if(now.equals(meant))break;
            assertTrue("the reading meant is still offered: "+strip(),strip().contains(meant));
        }
        if(Boolean.getBoolean("check.show"))System.out.println("learned \""+meant+"\" over \""+first+"\" after "+(rounds+1)+" choices");
        assertTrue("the chosen reading comes first after a few choices",rounds<8);
    }
    /**
     * A swipe-only word (SwipeExtra) chosen twice in the strip stays the writer's own word (maintainer's approval of
     * 09.12.2026); chosen once it is not, and a word outside the lexicon and outside that list chosen twice is not either.
     */
    @Test public void swipeOnlyWordChosenTwiceStays()throws Exception{
        open(true);field("");
        WordMemory memory=ime.vault().memory;
        memory.observe(WordMemory.START,"Segensreiche",WordMemory.Origin.CHOSEN,WordMemory.Field.CHAT);
        memory.observe(WordMemory.START,"Xylozaubertrank",WordMemory.Origin.CHOSEN,WordMemory.Field.CHAT);
        memory.observe(WordMemory.START,"Xylozaubertrank",WordMemory.Origin.CHOSEN,WordMemory.Field.CHAT);
        memory.drain();
        assertFalse("chosen once: not yet the writer's own word",own(memory,"segensreiche"));
        memory.observe(WordMemory.START,"Segensreiche",WordMemory.Origin.CHOSEN,WordMemory.Field.CHAT);memory.drain();
        assertTrue("chosen twice: the writer's own word",own(memory,"segensreiche"));
        assertFalse("not a swipe-only word: chosen twice is not enough",own(memory,"xylozaubertrank"));
    }
    /** With swiping off the keyboard hands no list over: the memory reads it itself, and "Learned words" can list the word. */
    @Test public void swipeOnlyWordStaysWithSwipingOff()throws Exception{
        open(false);field("");
        WordMemory memory=ime.vault().memory;
        for(int i=0;i<2;i++)memory.observe(WordMemory.START,"Wochenendausflug",WordMemory.Origin.CHOSEN,WordMemory.Field.CHAT);
        memory.drain();
        assertTrue("the memory reads the list itself",await(()->{try{memory.drain();}catch(Exception e){throw new AssertionError(e);}return own(memory,"wochenendausflug");}));
        assertTrue("listed for Learned words: "+memory.chosenOwn(),listed(memory,"wochenendausflug"));
        ime.vault().forget("Wochenendausflug");
        assertFalse("not listed while it is being forgotten",listed(memory,"wochenendausflug"));
        memory.drain();
        assertFalse("forgotten on its own",own(memory,"wochenendausflug"));
        assertFalse("and no longer listed",listed(memory,"wochenendausflug"));
        for(int i=0;i<2;i++)memory.observe(WordMemory.START,"Wochenendausflug",WordMemory.Origin.CHOSEN,WordMemory.Field.CHAT);
        memory.drain();
        assertTrue("chosen twice again: listed again",listed(memory,"wochenendausflug"));
    }
    private static boolean listed(WordMemory memory,String key){for(String w:memory.chosenOwn())if(Predictor.norm(w).equals(key))return true;return false;}
    /** Whether the word is among the writer's own words of the view (not only a word that came lately). */
    private static boolean own(WordMemory memory,String key){
        WordMemory.View v=memory.view();if(v==null)return false;
        int j=java.util.Arrays.binarySearch(v.own,key);return j>=0&&v.ownPrefix[j]==WordMemory.OWN_PREFIX;
    }
    /**
     * An editor that declines a deletion or a text (review of PR #267, as #255): nothing is written twice and nothing
     * is lost. On a phone both calls report success unless the connection is gone; this guards an editor that says no.
     */
    @Test public void editorThatDeclinesLosesNothing(){
        open(true);field("");
        String word=hallo("","",""+' ',true);String other=strip().get(0);
        // A reading tapped in the strip: without the deletion the word stays as it is, alone.
        ic.noDelete=true;ime.choose(other);report();ic.noDelete=false;
        assertEquals("deletion declined: the word stands once",word+" ",value());
        // The deletion taken, the reading declined: the old word stands again.
        field("");word=hallo("","",""+' ',true);other=strip().get(0);
        ic.noCommits=1;ime.choose(other);report();
        assertEquals("reading declined: the old word is back",word+" ",value());
        // Between two words: the space after the cursor is only taken once the word stands.
        field("Sag bitte",3,TEXT);ic.noCommits=1;swipe("hallo");
        assertEquals("word declined: the text is as it was","Sag bitte",value());
        field("Sag bitte",3,TEXT);ic.noDelete=true;swipe("hallo");ic.noDelete=false;
        assertTrue("space kept by the editor: no second one: \""+value()+"\"",value().matches("Sag \\p{L}+ bitte"));
        // Delete after the swipe, declined: no space is added to the word that stays.
        field("Sag bitte",3,TEXT);word=hallo("Sag"," "," bitte",false);String stood=value();
        ic.noDelete=true;type("<");ic.noDelete=false;
        assertEquals("take-back declined: nothing changes",stood,value());
    }
    private boolean trailAlive(){
        try{java.lang.reflect.Field f=Board.class.getDeclaredField("trail");f.setAccessible(true);return ((SwipeTrail)f.get(ime.board)).alive(SystemClock.uptimeMillis());}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    /** The trail lives while the finger swipes and for its fading after; the key the finger landed on lets go. */
    @Test public void trailFollowsAndFades(){
        open(true);field("");
        List<float[]> way=way("hallo");View h=find((ViewGroup)root,"h");
        long down=SystemClock.uptimeMillis();touch(down,MotionEvent.ACTION_DOWN,way.get(0)[0],way.get(0)[1]);
        assertTrue("the key is pressed on touch",h.isPressed());assertFalse("no trail for a tap",trailAlive());
        for(int i=1;i<way.size()/2;i++){pass(EVERY);touch(down,MotionEvent.ACTION_MOVE,way.get(i)[0],way.get(i)[1]);}
        assertTrue("swiping",ime.board.swiping());assertTrue("the trail shows",trailAlive());assertFalse("the key let go",h.isPressed());
        for(int i=way.size()/2;i<way.size();i++){pass(EVERY);touch(down,MotionEvent.ACTION_MOVE,way.get(i)[0],way.get(i)[1]);}
        pass(EVERY);float[] last=way.get(way.size()-1);touch(down,MotionEvent.ACTION_UP,last[0],last[1]);
        assertFalse(ime.board.swiping());assertTrue("fading",trailAlive());
        pass(SwipeTrail.FADE_MS+20);assertFalse("gone after the fade",trailAlive());
        // Switched off in the settings: swiping works, nothing is drawn.
        prefs.edit().putBoolean("swipeTrail",false).commit();
        down=SystemClock.uptimeMillis();touch(down,MotionEvent.ACTION_DOWN,way.get(0)[0],way.get(0)[1]);
        for(int i=1;i<way.size();i++){pass(EVERY+(JITTER>0?UNEVEN.nextInt(JITTER+1):0));touch(down,MotionEvent.ACTION_MOVE,way.get(i)[0],way.get(i)[1]);}
        assertTrue(ime.board.swiping());assertFalse("no trail when switched off",trailAlive());
        touch(down,MotionEvent.ACTION_UP,last[0],last[1]);
        prefs.edit().remove("swipeTrail").commit();
    }
    /** The form chosen on the page "Swipe trail" (10.12.2026): "Off" draws nothing, a longer length keeps the trail longer, the old switch still counts while no form is chosen. */
    @Test public void trailFormsFollowTheSettings(){
        open(true);field("");
        List<float[]> way=way("hallo");float[] last=way.get(way.size()-1);
        Runnable swipe=()->{long down=SystemClock.uptimeMillis();touch(down,MotionEvent.ACTION_DOWN,way.get(0)[0],way.get(0)[1]);
            for(int i=1;i<way.size();i++){pass(EVERY);touch(down,MotionEvent.ACTION_MOVE,way.get(i)[0],way.get(i)[1]);}};
        prefs.edit().putString(SwipeTrail.PREF_STYLE,"aus").commit();
        swipe.run();assertTrue(ime.board.swiping());assertFalse("no trail with the form Off",trailAlive());
        touch(SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,last[0],last[1]);
        prefs.edit().putString(SwipeTrail.PREF_STYLE,"tasten").putInt(SwipeTrail.PREF_LENGTH,4).putBoolean("swipeTrail",false).commit();
        swipe.run();assertTrue("a chosen form wins over the old switch",trailAlive());
        pass(EVERY);touch(SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,last[0],last[1]);
        pass(SwipeTrail.Kind.KEYS.fade+20);assertTrue("still fading with the longest length",trailAlive());
        pass(SwipeTrail.Kind.KEYS.fade*SwipeTrail.LENGTH[4]/100);assertFalse("gone after its own fade",trailAlive());
        prefs.edit().remove(SwipeTrail.PREF_STYLE).remove(SwipeTrail.PREF_LENGTH).remove("swipeTrail").commit();
    }
    @Test public void protectedFieldsDoNotSwipe(){
        open(true);
        field("",0,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        assertFalse(ime.swipeOn());swipe("hallo");assertEquals("password","",value());
        field("",0,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        assertFalse(ime.swipeOn());swipe("hallo");assertEquals("e-mail address","",value());
        field("",0,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        assertFalse("incognito address bar",ime.swipeOn());swipe("hallo");assertEquals("incognito address bar","",value());
        field("");prefs.edit().putBoolean("private",true).commit();
        assertFalse("private mode",ime.swipeOn());
        prefs.edit().putBoolean("private",false).commit();
    }
    /**
     * A browser's address or search bar (#310): a web address field that asks for no suggestions, as browsers mark it,
     * and a plain search field without suggestions. The swipe writes the word and offers its readings; nothing is learned.
     */
    @Test public void addressAndSearchBarsSwipe(){
        open(true);
        int[] bars={InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS};
        for(int k=0;k<2*bars.length;k++){
            int type=bars[k/2];field("",0,type,EditorInfo.IME_ACTION_GO);String name="type "+Integer.toHexString(type)+(k%2==1?", suggestions off":"");
            if(k%2==1)ime.toggleAddressSuggestions();   // the field's own suggestion switch (address fields) does not matter to the swipe
            assertTrue(name+": restricted",ime.secret());
            assertTrue(name+": swipe model",await(()->ime.swipeOn()));
            swipe("hallo");String written=value();
            assertTrue(name+": a word with its space \""+written+"\"",written.matches("\\p{L}+ "));
            if(EXACT)assertEquals(name,"hallo ",written.toLowerCase(java.util.Locale.ROOT));
            assertEquals(name+": the memory waits with nothing","",get("observed"));
            List<String> readings=strip();
            assertFalse(name+": readings offered",readings.isEmpty());
            if(!readings.isEmpty()){   // a reading tapped in the strip takes the word's place here too
                String other=readings.get(0);ime.choose(other);report();assertEquals(name+": reading chosen",other+" ",value());
                assertEquals(name+": nothing counted for the reading","",get("observed"));
            }
        }
        assertEquals("nothing learned",0,ime.vault().memory.words());
    }
    /** For looking, nothing is required: clean swipes of the words in -Dcheck.words (commas between them, "." taps the period, "|" opens a fresh field), written to the file in -Dcheck.report. */
    @Test public void wordsForLooking()throws Exception{
        String words=System.getProperty("check.words"),to=System.getProperty("check.report");if(words==null||to==null)return;
        open(true);field("");StringBuilder out=new StringBuilder();
        for(String w:words.split(",")){
            if(w.equals("|")){field("");continue;}
            if(w.equals(".")){tap("Period");continue;}
            String before=value();swipe(w);out.append(w).append('\t').append(value().substring(Math.min(before.length(),value().length()))).append('\t').append(strip()).append('\n');
        }
        java.nio.file.Files.write(java.nio.file.Paths.get(to),out.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    /**
     * The language of what stands before counts, across the end of a sentence: the same swipe over w, a and l reads as
     * the German word after German words and as the English word after English ones.
     */
    @Test public void theLanguageBeforeCounts(){
        open(true);
        String german="Das ist wirklich sehr gut. ",english="This is really very good. ";
        field(german);swipe("wahl");String afterGerman=value().substring(german.length());
        field(english);swipe("wahl");String afterEnglish=value().substring(english.length());
        if(!EXACT)return;
        String both="after German \""+afterGerman+"\", after English \""+afterEnglish+"\"";
        assertTrue(both,afterGerman.equals("Wahl ")||afterGerman.equals("Wal "));assertEquals(both,"Wall ",afterEnglish);
    }
    /**
     * German words the lexicon lacks (SwipeExtra, assets/swipe-extra.txt) are read after German words, as written in
     * the list (lower case), and stay out after English ones.
     */
    @Test public void germanWordsOutsideTheLexicon(){
        open(true);
        String german="Wir haben jetzt ein ",english="We have a really nice ";
        field(german);swipe("fahrradkeller");String afterGerman=value().substring(german.length());
        assertTrue("the extra words were loaded",((SwipeExtra)get("swipeExtra")).size()>100000);
        field(english);swipe("fahrradkeller");String afterEnglish=value().substring(english.length());
        if(!EXACT)return;
        String both="after German \""+afterGerman+"\", after English \""+afterEnglish+"\"";
        assertEquals(both,"fahrradkeller ",afterGerman);assertNotEquals(both,"fahrradkeller ",afterEnglish);
    }
    /** Drawn-out spellings of the lists are no words to swipe; joined words with three letters in a row are. */
    @Test public void drawnOutSpellingsStayOut(){
        for(String w:new String[]{"nooooo","hmmmm","waaas","mmm","alll","tooo"})assertTrue(w,SwipeWords.stretched(w));
        for(String w:new String[]{"schritttempo","brennnessel","stilllegen","too","hmm","essen","aa"})assertFalse(w,SwipeWords.stretched(w));
    }
    @Test public void capsLockAndNoTrail(){
        open(true);prefs.edit().putBoolean("swipeTrail",false).commit();field("");
        try{java.lang.reflect.Field f=SatzIME.class.getDeclaredField("locked");f.setAccessible(true);f.setBoolean(ime,true);
            f=SatzIME.class.getDeclaredField("shift");f.setAccessible(true);f.setBoolean(ime,true);}catch(ReflectiveOperationException e){throw new AssertionError(e);}
        String word=hallo("","",""+' ',true);
        assertEquals("caps lock: all capitals",word.toUpperCase(java.util.Locale.ROOT),word);
    }
    /** A lone English "i" tapped and the next word swiped becomes "I", as at Space (SpaceCorrection.englishI); German stays (G, 09.12.2026). */
    @Test public void loneIBeforeASwipe(){
        open(true);
        field("");type("Yes and i");swipe("think");
        assertTrue("English: \""+value()+"\"",value().startsWith("Yes and I "));
        field("");type("Das war so i");swipe("gut");
        assertTrue("German: \""+value()+"\"",value().startsWith("Das war so i "));
        field("");type("i");swipe("think");
        assertTrue("no word before: \""+value()+"\"",value().startsWith("i ")||value().startsWith("I "));
    }
    /**
     * For looking (-Dcheck.probe=<file>): German words learned by typing, then English sentences swiped, in both languages
     * and with English only. Writes each swipe's word and strip; requires nothing.
     */
    @Test public void germanInEnglishProbe()throws Exception{
        String to=System.getProperty("check.probe");if(to==null)return;
        StringBuilder out=new StringBuilder();
        for(String mode:new String[]{"de-en","en"}){
            RuntimeEnvironment.getApplication().getSharedPreferences("preferences",0).edit().putString("languages",mode).commit();
            open(true);prefs.edit().putString("languages",mode).commit();
            String[] german={"hallo mein schatz ich bin gleich da ","ich habe mein handy vergessen ","hallo ich komme heute nicht ","mein auto ist kaputt ich nehme den bus "};
            for(int r=0;r<int_(System.getProperty("check.rounds","6"));r++)for(String g:german){field("");type(g);}
            for(String line:System.getProperty("check.english","hello my friend,i think my car is broken,hello i am home,my phone is here").split(",")){
                field("");out.append(mode).append('\t').append(line).append('\n');
                for(String w:line.split(" ")){
                    if(w.length()==1){type(w+" ");continue;}
                    String before=value();swipe(w);out.append("  ").append(w).append('\t').append(value().substring(Math.min(before.length(),value().length()))).append('\t').append(strip()).append('\n');
                }
            }
            // typed, not swiped: the strip after each word and after the first letter of the next
            out.append(mode).append("\tmemory words=").append(ime.vault().memory.total()).append('\n');
            for(String line:System.getProperty("check.typed","hello my friend,i think my car is broken,hello i am home,my phone is here").split(",")){
                field("");
                for(String w:line.split(" ")){type(w.substring(0,1));out.append("  ").append(w.charAt(0)).append('\t').append(strip()).append('\n');type(w.substring(1)+" ");out.append("  ").append(w).append("_\t").append(strip()).append('\n');}
            }
        }
        RuntimeEnvironment.getApplication().getSharedPreferences("preferences",0).edit().remove("languages").commit();
        java.nio.file.Files.write(java.nio.file.Paths.get(to),out.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    private static int int_(String v){return Integer.parseInt(v);}
}
