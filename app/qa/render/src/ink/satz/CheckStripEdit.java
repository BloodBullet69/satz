package ink.satz;

import android.content.SharedPreferences;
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
 * The strip editor (the maintainer's choice of 2026-12-11, SPEC leiste-entwuerfe): Tools in an empty ordinary field opens it; a tap puts a
 * tool in or out, holding and dragging sorts (Cursor too), TalkBack moves by one place, "Done", Tools again, a key or another
 * field close it, and protected fields never show it. The pref "tools" holds the result. Real keyboard service (Robolectric, R).
 *   SATZ_RENDER_CLASS=ink.satz.CheckStripEdit render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
public class CheckStripEdit {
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

    private String tools(){return ime.prefs.getString("tools",Board.TOOLS);}
    /** The editing runs on the strip as it stood before Snippets left the default (2026-12-11): five tools, Snippets among them. */
    private void former(){ime.prefs.edit().putString("tools",Board.TOOLS_BEFORE).commit();}
    private void edit(){open();former();field("");layout();tap("Tools");layout();assertTrue(keys().toString(),keys().contains("Edit done"));}

    @Test public void tapPutsInAndTakesOut(){
        edit();
        List<String> row=keys();assertTrue(row.contains("Edit Cursor"));assertTrue(row.contains("Edit design"));assertFalse("voice key beside Done",row.contains("Microphone"));
        assertTrue("switched-off tools after the others: "+row,row.indexOf("Edit Cursor")>row.indexOf("Edit Undo"));
        tap("Edit Clipboard");layout();assertEquals("Emoji,Snippets,Layout,Undo",tools());assertTrue(keys().contains("Edit done"));
        tap("Edit Cursor");layout();assertEquals("Emoji,Snippets,Layout,Undo,Cursor",tools());
        tap("Edit Clipboard");layout();assertEquals("Emoji,Snippets,Layout,Undo,Cursor,Clipboard",tools());
        // Everything out is allowed, as on the toolbar page.
        for(String n:new String[]{"Emoji","Snippets","Layout","Undo","Cursor","Clipboard"}){tap("Edit "+n);layout();}
        assertEquals("",tools());
        tap("Edit done");layout();assertFalse(keys().contains("Edit done"));assertTrue(keys().contains("Settings"));
    }
    @Test public void dragSortsAlsoCursor(){
        edit();tap("Edit Cursor");layout();assertEquals("Clipboard,Emoji,Snippets,Layout,Undo,Cursor",tools());
        View cursor=key("Edit Cursor");int[] at=new int[2];cursor.getLocationOnScreen(at);
        float x=at[0]+cursor.getWidth()/2f,y=at[1]+cursor.getHeight()/2f,pitch=cursor.getWidth()+Style.dp(ime,4);
        long t0=android.os.SystemClock.uptimeMillis();
        cursor.dispatchTouchEvent(android.view.MotionEvent.obtain(t0,t0,android.view.MotionEvent.ACTION_DOWN,x-at[0],y-at[1],0));
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(android.view.ViewConfiguration.getLongPressTimeout()+50));
        // Five places to the left, past Clipboard: Cursor first.
        // The view is not moved while dragged (its neighbours are), so its own coordinates follow the finger; raw x is x here.
        for(int k=1;k<=6;k++){cursor.dispatchTouchEvent(android.view.MotionEvent.obtain(t0,t0+600+k*16,android.view.MotionEvent.ACTION_MOVE,x-at[0]-k*pitch,y-at[1],0));idle();}
        cursor.dispatchTouchEvent(android.view.MotionEvent.obtain(t0,t0+800,android.view.MotionEvent.ACTION_UP,x-at[0]-6*pitch,y-at[1],0));idle();layout();
        assertEquals("Cursor,Clipboard,Emoji,Snippets,Layout,Undo",tools());
        assertTrue("editor stays open after a drag",keys().contains("Edit done"));
    }
    @Test public void talkBackMovesByOnePlace(){
        edit();View emoji=key("Edit Emoji");
        assertTrue(emoji.performAccessibilityAction(R.id.strip_move_left,null));layout();assertEquals("Emoji,Clipboard,Snippets,Layout,Undo",tools());
        assertTrue(key("Edit Clipboard").performAccessibilityAction(R.id.strip_move_right,null));layout();assertEquals("Emoji,Snippets,Clipboard,Layout,Undo",tools());
        assertEquals(ime.getString(R.string.kb_a11y_edit_out,KeyNames.spoken(ime,"Cursor")),key("Edit Cursor").getContentDescription().toString());
    }
    @Test public void closedByToolsKeysAndAnotherField(){
        edit();tap("Tools");layout();assertFalse(keys().contains("Edit done"));
        tap("Tools");layout();assertTrue(keys().contains("Edit done"));
        // A key of the keyboard closes it.
        View q=key("q");q.dispatchTouchEvent(android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_DOWN,5,5,0));idle();layout();
        assertFalse("editor open after a key: "+keys(),keys().contains("Edit done"));
        q.dispatchTouchEvent(android.view.MotionEvent.obtain(0,10,android.view.MotionEvent.ACTION_CANCEL,5,5,0));idle();
        tap("Tools");layout();assertTrue(keys().contains("Edit done"));
        field("");layout();assertFalse("editor open in another field",keys().contains("Edit done"));
    }
    @Test public void otherKeysCloseItToo(){
        // Space, Shift and Delete as well as a letter (a swipe starts on a letter key too).
        for(String id:new String[]{"Space","Shift","Delete"}){
            edit();View k=key(id);k.dispatchTouchEvent(android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_DOWN,5,5,0));idle();layout();
            assertFalse("editor open after "+id,keys().contains("Edit done"));k.dispatchTouchEvent(android.view.MotionEvent.obtain(0,10,android.view.MotionEvent.ACTION_CANCEL,5,5,0));idle();
        }
    }
    @Test public void notWithTheDeletedOffer(){
        // Marked text just deleted: the offer to bring it back stands; Tools leads to the tools, not the editor (review of #365).
        open();field("");type("Bis morgen gleich. ");int n=ic.text.length();Selection.setSelection(ic.text,0,n);report();ime.delete();report();layout();
        assertTrue(keys().toString(),keys().contains("Bring back deleted text"));
        tap("Tools");layout();assertFalse(keys().contains("Edit done"));
    }
    @Test public void englishOnlyKeepsLayoutInItsPlace(){
        open();former();ime.prefs.edit().putString(Lang.PREF,Lang.ENGLISH).commit();field("");layout();tap("Tools");layout();
        assertFalse(keys().contains("Edit Layout"));
        tap("Edit Clipboard");layout();assertEquals("Emoji,Snippets,Layout,Undo",tools());
        tap("Edit Snippets");layout();assertEquals("Emoji,Layout,Undo",tools());
        tap("Edit Cursor");layout();assertEquals("Emoji,Layout,Undo,Cursor",tools());
        ime.prefs.edit().remove(Lang.PREF).commit();
    }
    @Test public void reachedWithSentenceStarters(){
        // Learned sentence starters fill the empty field with words: Tools shows the tools, a second tap opens the editor (E of #365).
        open();field("");layout();ime.board.suggestions(Arrays.asList("Hallo","Ich","Wir"));layout();
        assertTrue(keys().contains("Suggest Hallo"));tap("Tools");layout();assertTrue(keys().contains("Clipboard"));assertFalse(keys().contains("Edit done"));
        tap("Tools");layout();assertTrue("editor not reached: "+keys(),keys().contains("Edit done"));
        tap("Edit done");layout();assertTrue("words back after Done: "+keys(),keys().contains("Suggest Hallo"));
        // With text in the field the second tap goes back to the words, as always.
        type("Bis ");ime.board.suggestions(Arrays.asList("morgen","dann","bald"));layout();tap("Tools");layout();tap("Tools");layout();
        assertFalse(keys().toString(),keys().contains("Edit done"));assertTrue(keys().toString(),keys().contains("Suggest morgen"));
    }
    @Test public void notInProtectedFields(){
        open();password=true;field("");layout();
        if(keys().contains("Tools")){tap("Tools");layout();}
        assertFalse(keys().contains("Edit done"));assertFalse(keys().contains("Edit Clipboard"));
    }
    @Test public void defaultStripIsBlackClassicKeepsTheBand(){
        // Without any strip design pref the strip stands on the keyboard's black with the hairline (maintainer, 2026-12-11);
        // the preset Classic gives the band back exactly as up to 0.10.2 (pixel check: RenderThemes with Classic).
        open();field("");layout();
        View strip=((ViewGroup)root).getChildAt(0);
        assertEquals(StripStyle.DEFAULT,StripStyle.preset(ime.prefs));
        assertTrue(strip.getBackground() instanceof StripStyle.Line);
        SharedPreferences.Editor e=ime.prefs.edit();StripStyle.preset(e,0);e.commit();ime.board.render();layout();
        strip=((ViewGroup)root).getChildAt(0);
        assertTrue(strip.getBackground() instanceof android.graphics.drawable.ColorDrawable);
        assertEquals(ime.board.look.stripFill,((android.graphics.drawable.ColorDrawable)strip.getBackground()).getColor());
    }
    @Test public void designSignAndSettingsStartOver(){
        // The design sign opens the Design page and the Settings tool the start page, even with Settings open at another
        // page: the intent reaches the open Settings (onNewIntent) instead of only bringing its task to the front (maintainer's phone test of 0.10.2).
        edit();tap("Edit design");
        android.content.Intent i=Shadows.shadowOf(ime).getNextStartedActivity();assertNotNull(i);
        assertEquals("Design",i.getStringExtra("page"));
        int flags=android.content.Intent.FLAG_ACTIVITY_NEW_TASK|android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP|android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP;
        assertEquals(flags,i.getFlags()&flags);
        ime.settings();android.content.Intent home=Shadows.shadowOf(ime).getNextStartedActivity();assertNull(home.getStringExtra("page"));assertEquals(flags,home.getFlags()&flags);
        ime.prefs.edit().putBoolean("setupSeen",true).commit();
        org.robolectric.android.controller.ActivityController<Settings> c=Robolectric.buildActivity(Settings.class).create().start().resume().visible();
        Settings st=c.get();
        c.newIntent(new android.content.Intent(st,Settings.class).putExtra("page","Personal details"));idle();assertEquals("Personal details",page(st));
        c.newIntent(i);idle();assertEquals("Design",page(st));
        c.newIntent(home);idle();assertEquals("Keyboard",page(st));
        c.newIntent(new android.content.Intent(st,Settings.class).putExtra("page","Personal details"));idle();
        c.newIntent(new android.content.Intent(st,Settings.class));idle();assertEquals("an intent from elsewhere keeps the page","Personal details",page(st));
    }
    @Test public void designPageSwipesThroughDesigns(){
        // Design page: a sideways swipe across the big picture switches to the next design, back again the other way;
        // a mostly vertical move switches nothing (the page scrolls). Strip, Charakter rows stand under the picture.
        open();ime.prefs.edit().putBoolean("setupSeen",true).commit();
        org.robolectric.android.controller.ActivityController<Settings> c=Robolectric.buildActivity(Settings.class).create().start().resume().visible();
        Settings st=c.get();c.newIntent(new android.content.Intent(st,Settings.class).putExtra("page","Design"));idle();assertEquals("Design",page(st));
        List<KeyboardTheme.Design> all=KeyboardTheme.all(st);String first=KeyboardTheme.shown(st,ime.prefs).id;int at=0;for(int i=0;i<all.size();i++)if(all.get(i).id.equals(first))at=i;
        assertFalse(ime.prefs.getBoolean(DesignPage.GUIDE_SEEN,false));
        swipe(st,400,-600,0);assertEquals(all.get((at+1)%all.size()).id,ime.prefs.getString(KeyboardTheme.PREF_THEME,""));
        assertTrue("the first gesture puts the guide away",ime.prefs.getBoolean(DesignPage.GUIDE_SEEN,false));
        swipe(st,400,600,0);assertEquals(all.get(at).id,ime.prefs.getString(KeyboardTheme.PREF_THEME,""));
        swipe(st,400,-200,500);assertEquals("vertical move keeps the design",all.get(at).id,ime.prefs.getString(KeyboardTheme.PREF_THEME,""));
        // Sideways across the strip: the next strip preset, the design stays.
        assertEquals(StripStyle.DEFAULT,StripStyle.preset(ime.prefs));
        swipe(st,20,-600,0);assertEquals(StripStyle.DEFAULT+1,StripStyle.preset(ime.prefs));assertEquals(all.get(at).id,ime.prefs.getString(KeyboardTheme.PREF_THEME,""));
        swipe(st,20,600,0);assertEquals(StripStyle.DEFAULT,StripStyle.preset(ime.prefs));
    }
    private static void swipe(Settings st,float y,float dx,float dy){
        View root=st.getWindow().getDecorView();int w=1080;root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(4000,View.MeasureSpec.AT_MOST));root.layout(0,0,w,root.getMeasuredHeight());
        View p=preview(root);assertNotNull("no preview",p);long t=android.os.SystemClock.uptimeMillis();float x=540;
        p.dispatchTouchEvent(android.view.MotionEvent.obtain(t,t,android.view.MotionEvent.ACTION_DOWN,x,y,0));
        for(int i=1;i<=5;i++)p.dispatchTouchEvent(android.view.MotionEvent.obtain(t,t+i*16,android.view.MotionEvent.ACTION_MOVE,x+dx*i/5,y+dy*i/5,0));
        p.dispatchTouchEvent(android.view.MotionEvent.obtain(t,t+100,android.view.MotionEvent.ACTION_UP,x+dx,y+dy,0));idle();
    }
    private static View preview(View v){
        if(v instanceof KeyboardPreview)return v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View f=preview(((ViewGroup)v).getChildAt(i));if(f!=null)return f;}
        return null;
    }
    private static String page(Settings st){
        try{java.lang.reflect.Field f=Settings.class.getDeclaredField("page");f.setAccessible(true);return (String)f.get(st);}catch(ReflectiveOperationException e){throw new AssertionError(e);}
    }
}
