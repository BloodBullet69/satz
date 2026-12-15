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
 * Polish package (maintainer's choices of 2026-12-11): gold Private lock that empties with the learning pause, Enter held for a
 * new line, period held for sentence signs, snippets made in the keyboard, Snippets and Layout off by default but kept for
 * those who use them, the calculator behind the held emoji key, and the number pad in four columns. Real keyboard service (R).
 *   SATZ_RENDER_CLASS=ink.satz.CheckPolish render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckPolish {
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
    private Style.Icon lock(){return (Style.Icon)key("Private");}

    @Test public void lockGoldAndEmptyingWithThePause(){
        open();field("",TEXT,0);
        Style.Icon off=lock();assertNull("an empty lock while off",off.fill);
        tap("Private");Style.Icon on=lock();
        assertEquals(Style.PRIVATE_GOLD,on.tint);assertEquals(1,on.fill.getAsDouble(),1e-9);
        tap("Private");assertNull(lock().fill);
        lock().performLongClick();report();layout();
        Style.Icon pause=lock();assertEquals(Style.PRIVATE_GOLD,pause.tint);double full=pause.fill.getAsDouble();assertTrue("a fresh pause is full: "+full,full>.99&&full<=1);
        ime.prefs.edit().putLong(LearnPause.PREF,System.currentTimeMillis()+15*60_000L).commit();
        assertEquals(.25,pause.fill.getAsDouble(),.01);
        tap("Private");assertNull(lock().fill);
    }
    @Test public void enterHeldWritesANewLineWhereItSends(){
        open();field("Hallo",TEXT,EditorInfo.IME_ACTION_SEND);
        View send=key("Send");assertTrue(send.performLongClick());report();
        assertEquals("Hallo\n",ic.text.toString());assertEquals(0,ic.actions);
        tap("Send");assertEquals(1,ic.actions);
        // A single-line field keeps Enter as it was: holding does nothing.
        field("Suche",InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_SEARCH);assertFalse(key("Search").isLongClickable());
    }
    @Test public void periodTapStillWritesThePeriod(){
        // Chosen on "Advanced keys": the sentence signs as in 0.11.0 and 0.11.1.
        open();ime.prefs.edit().putString("periodHold",KeyCustom.PERIOD_SET).commit();field("",TEXT,0);View p=key("Period");
        tapPeriod(p);assertEquals(".",ic.text.toString());
        assertTrue("held period offers signs",p.isLongClickable());
        ime.board.alternate("!");report();assertEquals(".!",ic.text.toString());
        ime.prefs.edit().remove("periodHold").commit();
    }
    @Test public void periodHoldGivesNothingByDefault(){
        // "?" and "!" sit on letters already: by default holding the period offers nothing and shows no sign (maintainer, 2026-12-15).
        ime=null;open();ime.prefs.edit().remove("periodHold").commit();field("",TEXT,0);View p=key("Period");
        assertFalse("no picker",p.isLongClickable());assertNull("no sign",p.getForeground());
        tapPeriod(p);assertEquals(".",ic.text.toString());
    }
    @Test public void periodHoldGivesTheChosenSign(){
        open();ime.prefs.edit().putString("periodHold","…").commit();field("",TEXT,0);View p=key("Period");
        assertTrue(p.isLongClickable());assertTrue(p.getForeground() instanceof AlternateKeys.Corner);
        tapPeriod(p);assertEquals(".",ic.text.toString());
        ime.board.alternate("…");report();assertEquals(".…",ic.text.toString());
        // An unknown value (older or broken) is nothing, as the default.
        ime.prefs.edit().putString("periodHold","ab").commit();open();field("",TEXT,0);assertFalse(key("Period").isLongClickable());
        ime.prefs.edit().remove("periodHold").commit();
    }
    private void tapPeriod(View p){
        long t=android.os.SystemClock.uptimeMillis();
        p.dispatchTouchEvent(android.view.MotionEvent.obtain(t,t,android.view.MotionEvent.ACTION_DOWN,5,5,0));
        p.dispatchTouchEvent(android.view.MotionEvent.obtain(t,t+40,android.view.MotionEvent.ACTION_UP,5,5,0));report();
    }
    @Test public void snippetMadeInTheKeyboard(){
        open();while(ime.vault().list("shortcuts").length()>0)ime.vault().remove("shortcuts",0);field("",TEXT,0);ime.board.open("Snippets");layout();
        tap("New snippet");assertTrue(keys().toString(),keys().contains("Save snippet"));
        for(char c:"mfg".toCharArray())ime.letter(String.valueOf(c),null);ime.separator(" ");layout();
        assertFalse("the shortcut in small letters",ime.shift);
        ime.enter();layout();assertTrue("the text starts with a capital",ime.shift);
        ime.letter("m",null);assertFalse("Shift for one letter",ime.shift);
        for(char c:"it".toCharArray())ime.letter(String.valueOf(c),null);ime.separator(" ");for(char c:"freundlichen".toCharArray())ime.letter(String.valueOf(c),null);
        ime.delete();layout();
        tap("Save snippet");
        assertEquals("nothing reached the app's field","",ic.text.toString());
        org.json.JSONArray a=ime.vault().list("shortcuts");assertEquals(1,a.length());
        assertEquals("mfg",a.optJSONObject(0).optString("key"));assertEquals("Mit freundliche",a.optJSONObject(0).optString("text"));
        assertTrue(keys().toString(),keys().contains("Insert Mit freundliche"));
    }
    @Test public void snippetNotSavedWithoutAShortcut(){
        open();while(ime.vault().list("shortcuts").length()>0)ime.vault().remove("shortcuts",0);field("",TEXT,0);ime.board.open("Snippets");layout();tap("New snippet");
        ime.enter();layout();ime.letter("x",null);layout();tap("Save snippet");
        assertEquals(0,ime.vault().list("shortcuts").length());assertTrue(keys().contains("Save snippet"));
    }
    @Test public void snippetFormKeepsAnExistingShortcut(){
        open();while(ime.vault().list("shortcuts").length()>0)ime.vault().remove("shortcuts",0);ime.vault().saveItem("shortcuts","mfg","Alt");
        field("",TEXT,0);ime.board.open("Snippets");layout();tap("New snippet");assertFalse("no emoji key in the form",keys().contains("Emoji"));
        for(char c:"mfg".toCharArray())ime.letter(String.valueOf(c),null);ime.enter();ime.letter("N",null);layout();tap("Save snippet");
        assertEquals("Alt",ime.vault().list("shortcuts").optJSONObject(0).optString("text"));assertTrue(keys().contains("Save snippet"));
    }
    @Test public void unfinishedSumWritesNothing(){
        open();field("",TEXT,0);emojiKey().performLongClick();layout();tap("5");tap("×");tap("Insert result");assertEquals("",ic.text.toString());
    }
    @Test public void negativeResultAfterEqualsIsInserted(){
        open();field("",TEXT,0);emojiKey().performLongClick();layout();tap("2");tap("−");tap("3");tap("=");tap("Insert result");assertEquals("-1",ic.text.toString());
    }
    private void keepTools(){
        // The vault is one object for the whole run, made with the first check's preferences: it reads this check's here.
        try{java.lang.reflect.Field f=Vault.class.getDeclaredField("prefs");f.setAccessible(true);f.set(ime.vault(),ime.prefs);
            java.lang.reflect.Method m=Vault.class.getDeclaredMethod("keepTools");m.setAccessible(true);m.invoke(ime.vault());}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
    @Test public void formerToolsKeptForThoseWhoUseThem(){
        open();
        // A fresh install: nothing used, no own strip is written. (The vault lives on between the checks of this run.)
        while(ime.vault().list("shortcuts").length()>0)ime.vault().remove("shortcuts",0);
        ime.prefs.edit().remove(Board.TOOLS_CHECKED).commit();keepTools();
        assertTrue(ime.prefs.getBoolean(Board.TOOLS_CHECKED,false));assertFalse("a fresh install has no own strip: "+ime.prefs.getString("tools",null)+" layout "+ime.prefs.getString("layout",null)+" n "+ime.vault().list("shortcuts").length(),ime.prefs.contains("tools"));
        assertEquals(Board.TOOLS,Board.tools(ime.prefs));
        // An update: the default strip, one snippet, the layout once switched.
        ime.prefs.edit().remove(Board.TOOLS_CHECKED).putString("layout","QWERTZ").commit();ime.vault().saveItem("shortcuts","mfg","Mit freundlichen Grüßen");
        assertEquals("before the vault answered: as before",Board.TOOLS_BEFORE,Board.tools(ime.prefs));
        keepTools();assertEquals(Board.TOOLS_BEFORE,ime.prefs.getString("tools",null));
        // Only snippets.
        ime.prefs.edit().remove(Board.TOOLS_CHECKED).remove("tools").remove("layout").commit();keepTools();
        assertEquals("Clipboard,Emoji,Snippets,Undo",ime.prefs.getString("tools",null));
        // An own strip stays as it is.
        ime.prefs.edit().remove(Board.TOOLS_CHECKED).putString("tools","Cursor,Emoji").commit();keepTools();
        assertEquals("Cursor,Emoji",ime.prefs.getString("tools",null));
    }
    @Test public void calculatorBehindTheHeldEmojiKey(){
        open();field("Summe: ",TEXT,0);
        assertTrue(emojiKey().performLongClick());layout();
        assertTrue(keys().toString(),keys().contains("Calculator mode"));
        for(String k:new String[]{"1","2","×","3"})tap(k);
        assertEquals("Summe: ",ic.text.toString());
        TextView[] shown=texts();assertTrue(Arrays.toString(shown),has(shown,"12 × 3")&&has(shown,"= 36"));
        tap("Insert result");assertEquals("Summe: 36",ic.text.toString());
        assertFalse("letters back",keys().contains("Calculator mode"));
        // Held, the sum goes in with its result.
        emojiKey().performLongClick();layout();for(String k:new String[]{"7","+","5"})tap(k);
        assertTrue(key("Insert result").performLongClick());report();assertEquals("Summe: 367 + 5 = 12",ic.text.toString());
    }
    @Test public void numberModeWritesStraightIntoTheField(){
        open();field("",TEXT,0);emojiKey().performLongClick();layout();
        tap("Calculator mode");assertTrue(keys().contains("Number mode"));
        for(String k:new String[]{"4","2","−","1"})tap(k);assertEquals("42-1",ic.text.toString());
        tap("Delete");assertEquals("42-",ic.text.toString());
        // The mode stays for next time.
        tap("Symbols");emojiKey().performLongClick();layout();assertTrue(keys().contains("Number mode"));
    }
    @Test public void numberPadInFourColumns(){
        open();field("",InputType.TYPE_CLASS_NUMBER,0);
        List<String> k=keys();
        for(String id:new String[]{"1","2","3","Minus","4","5","6","Space","7","8","9","Delete","Symbols","0","Decimal","Enter"})assertTrue(id+" in "+k,k.contains(id));
        tap("7");tap("Decimal");tap("5");assertEquals("7.5",ic.text.toString());
    }
    private TextView[] texts(){List<TextView> out=new ArrayList<>();texts(root,out);return out.toArray(new TextView[0]);}
    private static void texts(View v,List<TextView> out){if(v instanceof TextView&&v.isShown())out.add((TextView)v);if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)texts(((ViewGroup)v).getChildAt(i),out);}
    private static boolean has(TextView[] all,String text){for(TextView t:all)if(t.getText().toString().equals(text))return true;return false;}
}
