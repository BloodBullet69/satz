package ink.satz;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Words on keys of fixed width (action key, word buttons of the dictation strip) at the system font scale (render.font):
 * prints whether each word stays whole on one line inside the key's drawn shape, and draws them. Desktop check (R).
 * SATZ_RENDER_CLASS=ink.satz.RenderFit render.sh x x <out> -Drender.font=1.3
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderFit {
    @Test public void fit()throws Exception{
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-420dpi");
        RuntimeEnvironment.setFontScale(Float.parseFloat(System.getProperty("render.font","1.3")));
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        Context c=a;
        LinearLayout page=new LinearLayout(c);page.setOrientation(LinearLayout.VERTICAL);page.setBackgroundColor(Color.BLACK);
        // Action key: 1.4 of the bottom row's weight, about 159 px wide at 420 dpi, pill inset 3 dp.
        String[] actions={"Go","Search","Send","Next","Done","Los","Suchen","Senden","Weiter","Fertig"};
        java.util.List<TextView> checked=new java.util.ArrayList<>();java.util.List<Integer> sides=new java.util.ArrayList<>();
        for(String word:actions){
            LinearLayout row=new LinearLayout(c);page.addView(row,-1,Style.dp(c,46));
            TextView v=Style.label(c,word,14,0xff000000);v.setSingleLine(true);
            v.setBackground(new android.graphics.drawable.InsetDrawable(Style.bg(0xffa9d6b0,28,c),Style.dp(c,3),Style.dp(c,5),Style.dp(c,3),Style.dp(c,5)));
            Board.fitText(v,14,8);row.addView(v,159,-1);checked.add(v);sides.add(8);
        }
        for(String word:new String[]{"Keep","Discard","Back","Insert again","Retry here","Behalten","Verwerfen","Zurück","Einfügen","Erneut"}){
            LinearLayout bar=new LinearLayout(c);page.addView(bar,-1,Style.dp(c,42));
            View v=Dictation.control(bar,"x",word,word.equals("Verwerfen")||word.equals("Discard"));checked.add((TextView)v);sides.add(10);
        }
        a.setContentView(page);
        for(int i=0;i<6;i++){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();page.measure(View.MeasureSpec.makeMeasureSpec(1079,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2340,View.MeasureSpec.EXACTLY));page.layout(0,0,1079,2340);}
        int bad=0;
        for(int i=0;i<checked.size();i++){
            TextView v=checked.get(i);Paint p=new Paint(v.getPaint());float w=p.measureText(v.getText().toString());
            float room=v.getWidth()-2*Style.dp(c,sides.get(i));boolean ok=w<=room+.5f;if(!ok)bad++;
            System.out.println((ok?"ok   ":"OVER ")+v.getText()+": text "+Math.round(w)+" px in "+Math.round(room)+" px, size "+Math.round(v.getTextSize()/c.getResources().getDisplayMetrics().scaledDensity*10)/10f+" sp");
        }
        System.out.println(bad==0?"all words fit":bad+" words do not fit");
        Bitmap b=Bitmap.createBitmap(1079,Math.max(1,page.getHeight()),Bitmap.Config.ARGB_8888);page.draw(new Canvas(b));
        new File(System.getProperty("render.out","out")).mkdirs();
        try(OutputStream o=new FileOutputStream(new File(System.getProperty("render.out","out"),"fit.png"))){b.compress(Bitmap.CompressFormat.PNG,100,o);}
    }
}
