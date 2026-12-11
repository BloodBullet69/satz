package ink.satz;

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
 * The strip designs (StripStyle, page "Strip design") as the keyboard draws them: the four presets with words and with tools,
 * a mixed one, and the strip editor, in a dark, a light and a gradient design. The voice key shows (a stand-in recording).
 * Synthetic words only, no lexicon. Desktop render (R). One sheet per design, strip-<design>.png.
 *   SATZ_RENDER_CLASS=ink.satz.RenderStripStyles render.sh x x <out> [-Drender.themes=satz-schwarz,standard-hell,nordlicht]
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderStripStyles {
    private SatzIME ime;private Field ic;private int sel;private View root;private int fieldId;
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
    private void type(String keys){
        for(int i=0;i<keys.length();i++){
            char c=keys.charAt(i);if(Character.isLetter(c))ime.letter(String.valueOf(c),null);else ime.separator(String.valueOf(c));
            int s=Selection.getSelectionEnd(ic.text),c0=BaseInputConnection.getComposingSpanStart(ic.text),c1=BaseInputConnection.getComposingSpanEnd(ic.text);
            ime.onUpdateSelection(sel,sel,s,s,c0,c1);sel=s;idle();
        }
    }
    private ViewGroup strip(){return (ViewGroup)((ViewGroup)root).getChildAt(0);}
    private void lay(){for(int i=0;i<3;i++){root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,1080,root.getMeasuredHeight());}}
    private void settle(){for(int i=0;i<4;i++){idle();lay();}}
    private void empty(){ime.board.reset();ime.board.render();field();settle();}
    private void words(){
        ime.board.reset();ime.board.render();field();type("Ich bin ");settle();
        for(int i=0;i<6;i++){ime.board.suggestions(Arrays.asList("gleich","da","noch"));settle();if(hasWord())break;}
    }
    private boolean hasWord(){List<View> all=new ArrayList<>();collect(root,all);for(View v:all)if(KeyNames.id(v).equals("Suggest gleich"))return true;return false;}
    private static void collect(View v,List<View> out){out.add(v);if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)collect(((ViewGroup)v).getChildAt(i),out);}

    private final List<Bitmap> shots=new ArrayList<>();
    private void head(String text){Bitmap b=Bitmap.createBitmap(1080,110,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(0xff0e0f10);Paint p=new Paint(1);p.setColor(0xfff0f3f1);p.setTextSize(42);p.setTypeface(Typeface.create(Typeface.DEFAULT,600,false));c.drawText(text,36,72,p);shots.add(b);}
    private void shot(String caption,float part){
        lay();int keys=strip().getHeight()+Math.round((root.getHeight()-strip().getHeight())*part);
        android.text.TextPaint tp=new android.text.TextPaint(1);tp.setColor(0xffb3bdb8);tp.setTextSize(32);
        android.text.StaticLayout sl=caption==null?null:android.text.StaticLayout.Builder.obtain(caption,0,caption.length(),tp,1008).build();
        int cap=sl==null?0:sl.getHeight()+36;
        Bitmap b=Bitmap.createBitmap(1080,cap+keys+8,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(0xff0e0f10);
        if(sl!=null){c.save();c.translate(36,20);sl.draw(c);c.restore();}
        c.save();c.translate(0,cap);c.clipRect(0,0,1080,keys);root.draw(c);c.restore();shots.add(b);
    }
    private void sheet(File out,String name)throws IOException{
        int h=0;for(Bitmap b:shots)h+=b.getHeight()+12;
        Bitmap sheet=Bitmap.createBitmap(1080,h,Bitmap.Config.ARGB_8888);Canvas cv=new Canvas(sheet);cv.drawColor(0xff0e0f10);int y=0;
        for(Bitmap b:shots){cv.drawBitmap(b,0,y,null);y+=b.getHeight()+12;}
        try(OutputStream o=new FileOutputStream(new File(out,name+".png"))){sheet.compress(Bitmap.CompressFormat.PNG,100,o);}
        shots.clear();
    }

    @Test public void strips()throws Exception{
        RuntimeEnvironment.setQualifiers(System.getProperty("render.locale","de")+"-w411dp-h891dp-420dpi");
        FakeKeyStore.install();
        ime=Robolectric.buildService(SatzIME.class).create().get();
        File voice=VoiceDraft.file(ime);voice.getParentFile().mkdirs();new FileOutputStream(voice).close(); // so the voice key shows
        SharedPreferences prefs=ime.getSharedPreferences("preferences",0);
        root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        FrameLayout host=new FrameLayout(a);host.addView(root,new FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        for(int i=0;i<200&&!ime.vault().ready;i++){Thread.sleep(10);idle();}
        File out=new File(System.getProperty("render.out","out"));out.mkdirs();
        String[] names={"Klassisch (ab Werk, wie bisher)","Schwarz (A)","Kapsel (B)","Schlicht (C)"};
        for(String theme:System.getProperty("render.themes","satz-schwarz,standard-hell,nordlicht").split(",")){
            prefs.edit().putString("theme",theme).commit();
            head("Leiste · "+theme);
            for(int i=0;i<StripStyle.PRESETS.length;i++){
                SharedPreferences.Editor e=prefs.edit();StripStyle.preset(e,i);e.commit();
                words();shot(names[i],.12f);empty();shot(null,0);
            }
            // Mixed by hand (the maintainer's example): black with tools, the capsule with words.
            SharedPreferences.Editor e=prefs.edit();StripStyle.preset(e,0);e.commit();StripStyle.set(prefs,StripStyle.TOOLS,"black");StripStyle.set(prefs,StripStyle.WORDS,"capsule");StripStyle.set(prefs,StripStyle.VOICE,"light");
            words();shot("Eigene: Wörter in der Kapsel, Werkzeuge auf Schwarz, Diktierknopf hell",.12f);empty();shot(null,0);
            e=prefs.edit();StripStyle.preset(e,0);e.commit();
            empty();shot("Leeres Feld, Tipp auf das Raster: Leiste bearbeiten (Klassisch)",0);
            ime.board.editing=true;ime.board.paintStrip();settle();shot(null,0);
            e=prefs.edit();StripStyle.preset(e,2);e.commit();ime.board.editing=true;ime.board.paintStrip();settle();shot("Bearbeiten in der Kapsel",0);
            ime.board.editing=false;
            for(String k:StripStyle.KEYS)prefs.edit().remove(k).remove(StripStyle.STYLE).commit();
            sheet(out,"strip-"+theme);System.out.println("drawn "+theme);
        }
    }
}
