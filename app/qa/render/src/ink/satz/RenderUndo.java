package ink.satz;

import android.content.SharedPreferences;
import android.graphics.*;
import android.text.Editable;
import android.text.InputType;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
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
 * Undo and Redo as Board draws them: the Undo tool dimmed and active, the Undo row after a tap (the maintainer's feedback of 2026-12-11),
 * the offer after marked text was deleted, the cursor panel, an empty field with Tools and Undo for marked text. Typed into a stand-in editor; no lexicon, so the tools show.
 * Desktop render (R).
 *   SATZ_RENDER_CLASS=ink.satz.RenderUndo render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderUndo {
    private SatzIME ime;private Field ic;private int sel;
    private final class Field extends BaseInputConnection{
        final SpannableStringBuilder text=new SpannableStringBuilder();
        Field(View v){super(v,true);}
        @Override public Editable getEditable(){return text;}
    }
    private static void idle(){Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    private void field(){
        ic=new Field(new View(ime));Selection.setSelection(ic.text,0);
        try{java.lang.reflect.Field f=android.inputmethodservice.InputMethodService.class.getDeclaredField("mStartedInputConnection");f.setAccessible(true);f.set(ime,ic);}
        catch(ReflectiveOperationException e){throw new AssertionError(e);}
        EditorInfo e=new EditorInfo();e.inputType=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;e.packageName="org.example";e.fieldId=++fieldId;
        ime.onStartInput(e,false);ime.onStartInputView(e,false);idle();sel=0;
    }
    private int fieldId;
    private void type(String keys){
        for(int i=0;i<keys.length();i++){
            char c=keys.charAt(i);
            if(Character.isLetter(c))ime.letter(String.valueOf(c),null);else ime.separator(String.valueOf(c));
            int s=Selection.getSelectionEnd(ic.text),c0=BaseInputConnection.getComposingSpanStart(ic.text),c1=BaseInputConnection.getComposingSpanEnd(ic.text);
            ime.onUpdateSelection(sel,sel,s,s,c0,c1);sel=s;idle();
        }
    }
    private void report(int a,int b){int s0=Selection.getSelectionStart(ic.text),s1=Selection.getSelectionEnd(ic.text);ime.onUpdateSelection(a,b,s0,s1,BaseInputConnection.getComposingSpanStart(ic.text),BaseInputConnection.getComposingSpanEnd(ic.text));sel=s1;idle();}
    @Test public void undo()throws Exception{
        RuntimeEnvironment.setQualifiers(System.getProperty("render.locale","de")+"-w411dp-h891dp-420dpi");
        FakeKeyStore.install();
        ime=Robolectric.buildService(SatzIME.class).create().get();
        SharedPreferences prefs=ime.getSharedPreferences("preferences",0);
        View root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        FrameLayout host=new FrameLayout(a);host.addView(root,new FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        for(int i=0;i<200&&!ime.vault().ready;i++){Thread.sleep(10);idle();}
        String themes=System.getProperty("render.themes","satz-schwarz,standard-hell");
        File out=new File(System.getProperty("render.out","out"));out.mkdirs();
        for(String theme:themes.split(",")){
            prefs.edit().putString("theme",theme).commit();
            List<Bitmap> shots=new ArrayList<>();
            ime.board.reset();ime.board.render();field();shots.add(shot(root,"1 · Leeres Feld: Rückgängig gedimmt",false));
            type("Bin gleich da, ich bringe noch Brot mit.");shots.add(shot(root,"2 · Bin gleich da, ich bringe noch Brot mit.",false));
            ime.board.open("Undo");report(sel,sel);shots.add(shot(root,"3 · Nach Rückgängig: "+ic.text+" (Rückgängig-Reihe)",false));
            ime.board.open("Undo");report(sel,sel);shots.add(shot(root,"4 · Noch einmal: "+ic.text,false));
            ime.board.open("Redo");ime.board.open("Redo");report(sel,sel);shots.add(shot(root,"5 · Zweimal Wiederholen: "+ic.text,false));
            type(" ");shots.add(shot(root,"6 · Nächste Taste: Reihe weg, Werkzeuge wie vorher",false));
            ime.board.reset();ime.board.render();field();type("Lieber Paul, danke für gestern.");
            int n=ic.text.length();Selection.setSelection(ic.text,0,n);report(n,n);ime.delete();report(0,n);
            shots.add(shot(root,"7 · Alles markiert und gelöscht",false));
            ime.board.reset();ime.board.render();field();shots.add(shot(root,"9 · Leeres Feld: Werkzeuge mit Menü-Knopf",false));
            ime.board.reset();ime.board.render();field();type("Wir sehen uns morgen");int m=ic.text.length();
            Selection.setSelection(ic.text,10,m);report(m,m);shots.add(shot(root,"11 · Markiert: Zurück gedimmt an seinem Platz",false));
            for(TextActions.Kind k:new TextActions.Kind[]{TextActions.Kind.UPPER,TextActions.Kind.PARENS,TextActions.Kind.QUOTES}){
                int a0=Selection.getSelectionStart(ic.text),b0=Selection.getSelectionEnd(ic.text);ime.textAction(k);report2(a0,b0);}
            shots.add(shot(root,"12 · Nach ABC, ( ) und „ “: "+ic.text,false));
            {int a0=Selection.getSelectionStart(ic.text),b0=Selection.getSelectionEnd(ic.text);ime.undoTextAction();report2(a0,b0);}
            shots.add(shot(root,"13 · Einmal Zurück: "+ic.text+" (Zurück bleibt)",false));
            ime.board.open("Cursor");shots.add(shot(root,"8 · Cursor-Feld",true));
            for(int i=0;i<shots.size();i++)try(OutputStream o=new FileOutputStream(new File(out,theme+"-"+(i+1)+".png"))){shots.get(i).compress(Bitmap.CompressFormat.PNG,100,o);}
            int h=0;for(Bitmap b:shots)h+=b.getHeight()+20;
            Bitmap sheet=Bitmap.createBitmap(1080,h,Bitmap.Config.ARGB_8888);Canvas cv=new Canvas(sheet);cv.drawColor(0xff181818);int y=0;
            for(Bitmap b:shots){cv.drawBitmap(b,0,y,null);y+=b.getHeight()+20;}
            try(OutputStream o=new FileOutputStream(new File(out,"undo-"+theme+".png"))){sheet.compress(Bitmap.CompressFormat.PNG,100,o);}
        }
    }
    private void report2(int a,int b){ime.onUpdateSelection(a,b,Selection.getSelectionStart(ic.text),Selection.getSelectionEnd(ic.text),-1,-1);idle();}
    private static View find(View v,String id){
        if(id.equals(v.getTag(ink.satz.keyboard.R.id.key_id))&&v.isShown())return v;
        if(v instanceof android.view.ViewGroup)for(int i=0;i<((android.view.ViewGroup)v).getChildCount();i++){View f=find(((android.view.ViewGroup)v).getChildAt(i),id);if(f!=null)return f;}
        return null;
    }
    /** The typed text as a caption, then the strip and the first key rows. */
    private Bitmap shot(View root,String typed,boolean whole){
        for(int i=0;i<4;i++){idle();root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,1080,root.getMeasuredHeight());}
        int keys=whole?root.getHeight():Math.min(root.getHeight(),(int)(root.getHeight()*.42f)),cap=96;
        Bitmap b=Bitmap.createBitmap(1080,cap+keys,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(0xfff4f4f2);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(0xff1a1a1a);p.setTextSize(40);c.drawText(typed,36,62,p);
        c.save();c.translate(0,cap);c.clipRect(0,0,1080,keys);root.draw(c);c.restore();
        return b;
    }
}
