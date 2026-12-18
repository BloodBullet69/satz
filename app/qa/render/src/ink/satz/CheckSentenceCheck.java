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
 * Satz-Check (plan A1) in the real keyboard service (Robolectric, desktop check R): a sentence is tapped on the laid-out keys,
 * slips land between two keys; after its full stop and space the strip offers the checked sentence, a tap writes it in one
 * edit, a key typed first puts it away, a text changed or moved meanwhile is not written over, private input and leaving the
 * field drop the sentence's words, and protected fields offer nothing.
 * Needs the lexicon and the context model:
 *   SATZ_RENDER_LEX=1 SATZ_RENDER_CONTEXT=1 SATZ_RENDER_CLASS=ink.satz.CheckSentenceCheck render.sh x x <out> [-Dcheck.probe=true]
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class CheckSentenceCheck {
    private static final int W=1080;
    private SatzIME ime;private Field ic;private View root;private SharedPreferences prefs;private int sel=-1;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
        /** The editor's own position, as most editors report it; noExtract stands for one that reports none. */
        boolean noExtract;
        @Override public android.view.inputmethod.ExtractedText getExtractedText(android.view.inputmethod.ExtractedTextRequest r,int flags){
            if(noExtract)return null;
            android.view.inputmethod.ExtractedText e=new android.view.inputmethod.ExtractedText();e.text=text.toString();e.startOffset=0;
            e.selectionStart=Selection.getSelectionStart(text);e.selectionEnd=Selection.getSelectionEnd(text);return e;
        }
    }
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private static void pass(long ms){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(ms,TimeUnit.MILLISECONDS);}
    private static boolean await(BooleanSupplier done){
        for(int i=0;i<1000;i++){idle();if(done.getAsBoolean())return true;try{Thread.sleep(10);}catch(InterruptedException e){break;}}
        idle();return done.getAsBoolean();
    }
    private void lay(){for(int i=0;i<4;i++){root.measure(View.MeasureSpec.makeMeasureSpec(W,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,W,root.getMeasuredHeight());}}
    private void open(){
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-420dpi");FakeKeyStore.install();
        ime=Robolectric.buildService(SatzIME.class).create().get();prefs=ime.getSharedPreferences("preferences",0);
        root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        FrameLayout host=new FrameLayout(a);host.addView(root,new FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        assertTrue("vault opens",await(()->ime.vault().ready));
        ime.vault().clear("learn");
    }
    private void field(int type){
        ic=new Field(new View(ime));Selection.setSelection(ic.text,0);
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=type;e.packageName="org.example";e.fieldId=++fields;
        ime.onStartInput(e,false);ime.onStartInputView(e,false);sel=-1;report();lay();
        assertTrue("lexicon loads",await(()->get("spelling")!=null));
        answer();
    }
    private int fields;
    private static final int TEXT=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;
    private void report(){
        int s=Selection.getSelectionEnd(ic.text),c0=BaseInputConnection.getComposingSpanStart(ic.text),c1=BaseInputConnection.getComposingSpanEnd(ic.text);
        ime.onUpdateSelection(sel,sel,s,s,c0,c1);sel=s;idle();
    }
    private String value(){return ic.text.toString();}
    private Object get(String name){try{java.lang.reflect.Field f=SatzIME.class.getDeclaredField(name);f.setAccessible(true);return f.get(ime);}catch(ReflectiveOperationException e){throw new AssertionError(e);}}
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
    private void touch(long down,int action,float x,float y){
        MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);
        try{root.dispatchTouchEvent(e);}finally{e.recycle();}
    }
    private void tapAt(float[] c){long down=SystemClock.uptimeMillis();touch(down,MotionEvent.ACTION_DOWN,c[0],c[1]);pass(40);touch(down,MotionEvent.ACTION_UP,c[0],c[1]);report();pass(60);}
    private void answer(){
        for(int i=0;i<3;i++){
            java.util.concurrent.CountDownLatch done=new java.util.concurrent.CountDownLatch(1);((android.os.Handler)get("worker")).post(done::countDown);
            try{assertTrue("worker answers",done.await(60,TimeUnit.SECONDS));}catch(InterruptedException e){throw new AssertionError(e);}
            idle();
        }
    }
    /**
     * Taps typed letter by letter; where meant differs, the finger lands between the typed key and the meant one (LEAN of the
     * way from the typed key), a slip that leaves the typed letter. " " is Space, "." the full stop, "," the comma.
     */
    private static final float LEAN=.42f;
    private void tapSentence(String typed,String meant){
        for(int i=0;i<typed.length();i++){
            char t=typed.charAt(i),m=meant.charAt(i);
            if(t==' '){tapAt(centre("Space"));answer();continue;}
            if(t=='.'){tapAt(centre("Period"));answer();continue;}
            if(t==','){tapAt(centre("Comma"));answer();continue;}
            float[] a=centre(String.valueOf(Character.toLowerCase(t)));
            if(t!=m){float[] b=centre(String.valueOf(Character.toLowerCase(m)));a=new float[]{a[0]+LEAN*(b[0]-a[0]),a[1]+LEAN*(b[1]-a[1])};}
            tapAt(a);
        }
        answer();answer();
    }
    private SatzIME.SentenceOffer offer(){return ime.sentenceOffer();}
    private static String shown(SatzIME.SentenceOffer o){StringBuilder b=new StringBuilder();for(String[] w:o.words)b.append(w[0].equals(w[1])?w[1]:"["+w[1]+"]");return b.toString();}

    private static final String[][] PROBES={
        {"Ich bon gleich da. ","Ich bin gleich da. "},
        {"Das idt echt gut. ","Das ist echt gut. "},
        {"Hast du morgen Zeot fur mich. ","Hast du morgen Zeit fur mich. "},
        {"Er hst das Buch nicht gelesen. ","Er hat das Buch nicht gelesen. "},
        {"Wir sind gleich bei dor. ","Wir sind gleich bei dir. "},
        {"Ich weis nicht ob das gehz. ","Ich weis nicht ob das geht. "},
        {"Kommst du heute Abend mot. ","Kommst du heute Abend mit. "},
        {"Das Wetter ist heute sehr shon. ","Das Wetter ist heute sehr shon. "},
        {"Ich habe es dir doch gesagr. ","Ich habe es dir doch gesagt. "},
        {"Bis morgen und schlaf gur. ","Bis morgen und schlaf gut. "}};
    private static final String[][] PROBES_EN={
        {"I will sned you the fiel tomorrow. ","I will send you the file tomorrow. "},
        {"Can you snd me the lonk. ","Can you snd me the link. "},
        {"I am not sure if it wotks. ","I am not sure if it works. "},
        {"See you tomorrow at the oark. ","See you tomorrow at the park. "},
        {"We should meet fot lunch next week. ","We should meet for lunch next week. "},
        {"Thanks for yout help today. ","Thanks for your help today. "}};
    private static final String TYPED="Bis morgen und schlaf gur. ",MEANT="Bis morgen und schlaf gut. ";
    private void sentence(){field(TEXT);tapSentence(TYPED,MEANT);assertEquals("Space leaves the slip","Bis morgen und schlaf gur. ",value());}
    private boolean learned(String word){return ime.vault().list("learn").toString().toLowerCase(java.util.Locale.ROOT).contains("\""+word+"\"");}
    /** What a taken sentence teaches, for a slip the Space correction would not leave standing (the newest history step gets it). */
    private void teach(String[][] words){
        try{java.lang.reflect.Method m=SatzIME.class.getDeclaredMethod("learnTakenSentence",SatzIME.SentenceOffer.class);m.setAccessible(true);
            m.invoke(ime,new SatzIME.SentenceOffer("","",words,0));}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    private int count(String kind){org.json.JSONArray rows=ime.vault().list("activityDays");return rows.length()==0?0:rows.optJSONObject(rows.length()-1).optInt(kind);}
    @Test public void offersWritesAndStepsAside(){
        open();prefs.edit().putBoolean("activityCounts",true).commit();
        // Offered after the full stop and the space, the whole sentence in the strip, the changed word marked.
        sentence();SatzIME.SentenceOffer o=offer();assertNotNull("offered",o);
        assertEquals("strip","Bis morgen und schlaf [gut].",shown(o));
        View cell=find((ViewGroup)root,"Use checked sentence");assertNotNull("strip shows it",cell);
        // A tap writes it in one edit; the cursor stays at the end; Undo takes it back.
        cell.performClick();report();answer();
        assertEquals("written",MEANT,value());assertEquals("cursor at the end",MEANT.length(),Selection.getSelectionEnd(ic.text));
        assertNull("offer gone",offer());assertTrue("undo possible",ime.canUndo());
        // "gur" is a word of the lexicon: the check changed it for its context, so it is no slip to learn (review of #613, M1).
        assertFalse("known word not kept as a slip",ime.vault().list("practice").toString().contains("\"gur\""));
        assertTrue("known word still counted",learned("gur"));
        // A slip outside the lexicon (the Space correction leaves most of them to itself, so the pair is handed in directly):
        // its repair is kept as a strip choice would be, today's count of it as a typed word goes (maintainer, 2026-12-18).
        ime.vault().observe("","gutx",Vault.day());assertTrue(learned("gutx"));
        teach(new String[][]{{"Bis morgen und schlaf ","Bis morgen und schlaf "},{"gutx","gut"},{".","."}});
        assertTrue("repair kept",ime.vault().list("practice").toString().contains("\"gutx\""));assertTrue("in the strip's mistakes",ime.vault().mistakes().contains("gutx"));
        assertFalse("slip not counted as a typed word today",learned("gutx"));
        assertTrue("the other words still counted",learned("schlaf"));
        ime.undoEdit(false);report();assertEquals("undo brings back the sentence",TYPED,value());
        assertFalse("undo of the sentence lets its pair rest (review of #613, K1)",ime.vault().mistakes().contains("gutx"));
        assertEquals("cursor at the end after undo (#595)",TYPED.length(),Selection.getSelectionEnd(ic.text));assertEquals(TYPED.length(),Selection.getSelectionStart(ic.text));
        // Usage counts of the Satz-Check (activity counts on): offered, taken, taken back; numbers only (P4, 2026-12-18).
        assertEquals("offered once",1,count("CHECK_OFFERED"));assertEquals("taken once",1,count("CHECK_TAKEN"));assertEquals("taken back once",1,count("CHECK_UNDONE"));
        ime.undoEdit(true);report();assertEquals("redo writes it again",MEANT,value());assertEquals("cursor at the end after redo",MEANT.length(),Selection.getSelectionEnd(ic.text));
        ime.undoEdit(false);report();assertEquals(TYPED,value());assertEquals(TYPED.length(),Selection.getSelectionEnd(ic.text));
        // Two sentences taken, then Undo back through both: each puts the cursor back at its own sentence end and counts (#595).
        field(TEXT);int undone=count("CHECK_UNDONE");
        sentence();ime.useSentenceOffer(offer());report();assertEquals(MEANT,value());
        tapSentence(TYPED,MEANT);assertNotNull("second sentence offered",offer());ime.useSentenceOffer(offer());report();assertEquals(MEANT+MEANT,value());
        ime.undoEdit(false);report();assertEquals("newer one back",MEANT+TYPED,value());assertEquals((MEANT+TYPED).length(),Selection.getSelectionEnd(ic.text));
        for(int i=0;i<40&&!value().equals(TYPED);i++){ime.undoEdit(false);report();}
        assertEquals("older one back",TYPED,value());assertEquals("cursor at the older sentence end",TYPED.length(),Selection.getSelectionEnd(ic.text));
        assertEquals("both taken back counted",undone+2,count("CHECK_UNDONE"));
        // A key typed first puts it away and nothing changes.
        sentence();assertNotNull(offer());tapAt(centre("w"));answer();assertNull("a key puts it away",offer());
        assertEquals("text as typed","Bis morgen und schlaf gur. W",value());
        // × puts it away.
        sentence();assertNotNull(offer());find((ViewGroup)root,"Dismiss checked sentence").performClick();idle();assertNull("dismissed",offer());assertEquals(TYPED,value());
        // Text changed by the app meanwhile: the tap writes nothing over it.
        sentence();o=offer();assertNotNull(o);
        int at=ic.text.toString().indexOf("gur");ic.text.replace(at,at+3,"guy");idle();
        ime.useSentenceOffer(o);report();assertEquals("changed text stays","Bis morgen und schlaf guy. ",value());
        // Autocorrection off: no offer.
        prefs.edit().putBoolean("autocorrect",false).commit();field(TEXT);tapSentence(TYPED,TYPED);assertNull("off with autocorrection",offer());
        prefs.edit().putBoolean("autocorrect",true).commit();
        // With the umlaut row on, the taps are read on its geometry: the same slip is offered the same way (review of #591).
        prefs.edit().putBoolean("umlautKeys",true).commit();ime.board.reset();ime.board.render();lay();
        sentence();o=offer();assertNotNull("offered with umlaut row",o);assertEquals("umlaut row","Bis morgen und schlaf [gut].",shown(o));
        prefs.edit().putBoolean("umlautKeys",false).commit();ime.board.reset();ime.board.render();lay();
        // The editor writes before the sentence and moves its cursor while that move is not reported yet: the tap writes nothing (#597).
        sentence();o=offer();assertNotNull(o);
        ic.text.insert(0,"X");idle();
        ime.useSentenceOffer(o);assertEquals("moved text stays","X"+TYPED,value());report();
        // An editor that reports no position of its own: nothing is written (#597).
        sentence();o=offer();assertNotNull(o);ic.noExtract=true;
        ime.useSentenceOffer(o);assertEquals("no position, nothing written",TYPED,value());ic.noExtract=false;report();
        // Private input on and off within a sentence: its words and taps are gone, the sentence end offers nothing (#598).
        field(TEXT);tapSentence("Bis morgen und schlaf gur","Bis morgen und schlaf gut");
        assertFalse("words kept while typing",((List<?>)get("checkWords")).isEmpty());
        ime.privacy();idle();assertTrue("private input drops them",((List<?>)get("checkWords")).isEmpty());ime.privacy();idle();
        tapSentence(". ",". ");assertNull("nothing offered after private input",offer());
        // Private input with an offer standing: it goes.
        sentence();assertNotNull(offer());ime.privacy();idle();assertNull("offer gone in private input",offer());ime.privacy();idle();
        // Leaving the field: the words leave memory.
        field(TEXT);tapSentence("Bis morgen","Bis morgen");assertFalse(((List<?>)get("checkWords")).isEmpty());
        ime.onFinishInput();assertTrue("leaving drops them",((List<?>)get("checkWords")).isEmpty());
        // An offer whose words read as on screen is never shown (QA of #591).
        sentence();o=offer();assertNotNull(o);
        String[][] same=new String[o.words.length][];for(int i=0;i<same.length;i++)same[i]=new String[]{o.words[i][0],o.words[i][0]};
        try{java.lang.reflect.Field f=SatzIME.class.getDeclaredField("sentenceOffer");f.setAccessible(true);f.set(ime,new SatzIME.SentenceOffer(o.old,o.old,same,o.at));}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        assertNull("no visible change, no offer",offer());
        // A password field: no offer.
        field(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);tapSentence(TYPED,MEANT);assertNull("password field",offer());
        int offered=count("CHECK_OFFERED");
        prefs.edit().putBoolean("activityCounts",false).commit();field(TEXT);sentence();assertNotNull(offer());assertEquals("switch off, nothing counted",offered,count("CHECK_OFFERED"));
    }
    @Test public void probe(){
        org.junit.Assume.assumeTrue(Boolean.getBoolean("check.probe"));
        open();
        if(Boolean.getBoolean("check.english")){prefs.edit().putString("layout","QWERTY").commit();}
        for(String[] p:Boolean.getBoolean("check.english")?PROBES_EN:PROBES){
            field(TEXT);long t0=System.nanoTime();tapSentence(p[0],p[1]);
            SatzIME.SentenceOffer o=offer();
            System.out.println("probe \""+p[0].trim()+"\" -> screen \""+value().trim()+"\" offer "+(o==null?"none":shown(o)+" | old \""+o.old+"\" fresh \""+o.fresh+"\""));
        }
    }
}
