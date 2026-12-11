package ink.satz;

import android.graphics.*;
import android.text.*;
import android.text.style.BackgroundColorSpan;
import android.view.*;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The keyboard with marked text (#320) and during a learning pause (#323), as Board draws it, one image per state with a
 * plain stand-in field above (marked.png). Desktop check (R); synthetic text only.
 *   SATZ_RENDER_CLASS=ink.satz.RenderMarked render.sh x x <out> [-Drender.locale=de]
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderMarked {
    /** Main looper and the prediction worker settle: the strip is painted from the worker's result. */
    private static void idle(){for(int i=0;i<8;i++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100));try{Thread.sleep(40);}catch(InterruptedException e){return;}}}
    @Test public void marked()throws Exception{
        RuntimeEnvironment.setQualifiers((System.getProperty("render.locale","de").equals("de")?"de-":"")+"w411dp-h891dp-420dpi");
        FakeKeyStore.install();
        SatzIME ime=Robolectric.buildService(SatzIME.class).create().get();
        View root=ime.onCreateInputView();
        for(int i=0;i<200&&!ime.vault().ready;i++){Thread.sleep(10);idle();}
        ime.prefs.edit().putString("layout","QWERTZ").commit();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        FrameLayout host=new FrameLayout(a);host.setBackgroundColor(Color.BLACK);host.addView(root,new FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        SpannableStringBuilder text=new SpannableStringBuilder();
        BaseInputConnection ic=new BaseInputConnection(new View(ime),true){@Override public Editable getEditable(){return text;}};
        java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);
        List<Bitmap> shots=new ArrayList<>();List<String> captions=new ArrayList<>();
        // 1 marked words, 2 after ABC, 3 one word with its suggestions, 4 the same after Tools, 5 a learning pause, 6 before: tools.
        String[] states={"words","upper","one","oneTools","pause","plain"};
        for(String state:states){
            text.clear();text.clearSpans();
            String value=state.startsWith("one")?"Treffen wir uns morgen beim bahnhof?":state.equals("pause")||state.equals("plain")?"Nur kurz für die Überraschung: Geschenk für M":"Treffen wir uns morgen beim bahnhof?";
            text.append(value);int s0=state.startsWith("one")?28:16,s1=35;if(state.equals("pause")||state.equals("plain")){s0=s1=value.length();}
            Selection.setSelection(text,s0,s1);
            EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;e.packageName="org.example";e.initialSelStart=s0;e.initialSelEnd=s1;
            if(ime.privateMode)ime.privacy();
            ime.onStartInput(e,false);ime.onStartInputView(e,false);ime.board.reset();idle();
            ime.onUpdateSelection(s0,s0,s0,s1,-1,-1);idle();
            if(state.equals("upper")){ime.textAction(TextActions.Kind.UPPER);ime.onUpdateSelection(s0,s1,Selection.getSelectionStart(text),Selection.getSelectionEnd(text),-1,-1);idle();}
            // Without the lexicon in the render there are no words for the marked one: these stand in for what the phone shows.
            if(state.startsWith("one")){idle();ime.board.suggestions(Arrays.asList("Bahnhof","Bahnhofs","Bahnhöfe"));}
            System.out.println(state+": actions "+ime.textActionsOffered()+", undo "+ime.textUndoOffered());
            if(state.equals("pause"))ime.pausePrivacy();
            for(int i=0;i<4;i++){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();layout(root);}
            if(state.equals("oneTools")){View tools=find((ViewGroup)root,"Tools");tools.performClick();for(int i=0;i<4;i++){idle();layout(root);}}
            Bitmap kb=Bitmap.createBitmap(1079,root.getMeasuredHeight(),Bitmap.Config.ARGB_8888);Canvas c=new Canvas(kb);c.drawColor(Color.BLACK);root.draw(c);
            // The field above: the text with the marking as an app would show it.
            TextView field=new TextView(a);SpannableString shown=new SpannableString(text);int m0=Selection.getSelectionStart(text),m1=Selection.getSelectionEnd(text);
            if(m1>m0)shown.setSpan(new BackgroundColorSpan(0xff3e7a62),m0,m1,0);
            field.setText(m1==m0?TextUtils.concat(shown,"|"):shown);field.setTextColor(0xffe8ece9);field.setTextSize(17);field.setPadding(48,40,48,40);field.setBackgroundColor(0xff1b1d1e);
            field.measure(View.MeasureSpec.makeMeasureSpec(1079,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(300,View.MeasureSpec.EXACTLY));field.layout(0,0,1079,300);
            Bitmap shot=Bitmap.createBitmap(1079,300+kb.getHeight(),Bitmap.Config.ARGB_8888);Canvas sc=new Canvas(shot);sc.drawColor(0xff1b1d1e);field.draw(sc);sc.drawBitmap(kb,0,300,null);
            shots.add(shot);captions.add(state);
            try(OutputStream o=new FileOutputStream(new File(out(),"marked-"+state+".png"))){shot.compress(Bitmap.CompressFormat.PNG,100,o);}
        }
        System.out.println("states: "+captions+"  pause until set: "+(ime.pauseUntil()>0));
    }
    private static File out(){File d=new File(System.getProperty("render.out","out"));d.mkdirs();return d;}
    private static void layout(View root){root.measure(View.MeasureSpec.makeMeasureSpec(1079,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,1079,root.getMeasuredHeight());}
    private static View find(ViewGroup g,String id){
        for(int i=0;i<g.getChildCount();i++){View v=g.getChildAt(i);if(id.equals(KeyNames.id(v)))return v;if(v instanceof ViewGroup){View r=find((ViewGroup)v,id);if(r!=null)return r;}}
        return null;
    }
}
