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
 * Date and result offers in the strip (#321, #322) as Board draws them: typed into a stand-in editor, so the offer comes the
 * way it does on the phone, then drawn with the strip and the first key row, per design. The words beside it are set by hand
 * (no lexicon here). Desktop check (R).
 *   SATZ_RENDER_CLASS=ink.satz.RenderOffers render.sh x x <out> [-Drender.themes=satz-schwarz,standard-hell]
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderOffers {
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
    @Test public void offers()throws Exception{
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-420dpi");
        RuntimeEnvironment.setFontScale(Float.parseFloat(System.getProperty("render.font","1")));
        FakeKeyStore.install();
        ime=Robolectric.buildService(SatzIME.class).create().get();
        SharedPreferences prefs=ime.getSharedPreferences("preferences",0);
        View root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        FrameLayout host=new FrameLayout(a);host.addView(root,new FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        for(int i=0;i<200&&!ime.vault().ready;i++){Thread.sleep(10);idle();}
        String[][] cases={{"Bis morgen ","und","früh","um"},{"Treffen am Mittwoch ","um","in","beim"},{"Bis übermorgen ","und","früh","um"},{"Wir sehen uns Freitag ","um","in","beim"},{"12*7=","","",""},{"Das sind 5 km in mi","mit","mich","mir"},{"Lust auf Pizza","Pizza","Pizzas","🍕"}};
        String themes=System.getProperty("render.themes","satz-schwarz,standard-hell");
        File out=new File(System.getProperty("render.out","out"));out.mkdirs();
        for(String theme:themes.split(",")){
            prefs.edit().putString("theme",theme).commit();
            {
                List<Bitmap> shots=new ArrayList<>();
                for(String[] c:cases){
                    ime.board.reset();ime.board.render();field();type(c[0]);
                    List<String> words=new ArrayList<>();for(int i=1;i<c.length;i++)if(!c[i].isEmpty())words.add(c[i]);
                    for(int i=0;i<10;i++){Thread.sleep(20);idle();}ime.board.suggestions(words);
                    System.out.println(theme+" \""+ic.text+"\" offer "+ime.stripOffer());
                    shots.add(shot(root,c[0]));
                }
                int h=0;for(Bitmap b:shots)h+=b.getHeight()+20;
                Bitmap sheet=Bitmap.createBitmap(1080,h,Bitmap.Config.ARGB_8888);Canvas cv=new Canvas(sheet);cv.drawColor(0xff181818);int y=0;
                for(Bitmap b:shots){cv.drawBitmap(b,0,y,null);y+=b.getHeight()+20;}
                try(OutputStream o=new FileOutputStream(new File(out,theme+".png"))){sheet.compress(Bitmap.CompressFormat.PNG,100,o);}
            }
        }
    }
    /** The typed text as a caption, then the strip and the first key rows. */
    private Bitmap shot(View root,String typed){
        for(int i=0;i<4;i++){idle();root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,1080,root.getMeasuredHeight());}
        int keys=Math.min(root.getHeight(),(int)(root.getHeight()*.42f)),cap=96;
        Bitmap b=Bitmap.createBitmap(1080,cap+keys,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(0xfff4f4f2);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(0xff1a1a1a);p.setTextSize(40);c.drawText(typed+"|",36,62,p);
        c.save();c.translate(0,cap);c.clipRect(0,0,1080,keys);root.draw(c);c.restore();
        return b;
    }
}
