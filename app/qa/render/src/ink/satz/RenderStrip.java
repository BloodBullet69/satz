package ink.satz;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.Arrays;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The keyboard's suggestion strip as Board draws it, once with the tools (empty field) and once per set of suggestions:
 * prints the voice key's width and, per word, its text size and whether it is shown whole, and draws the strips.
 * Desktop check (R). SATZ_RENDER_CLASS=ink.satz.RenderStrip render.sh x x <out> [-Drender.font=1.0]
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderStrip {
    @Test public void strip()throws Exception{
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-420dpi");
        RuntimeEnvironment.setFontScale(Float.parseFloat(System.getProperty("render.font","1.0")));
        FakeKeyStore.install();
        SatzIME ime=Robolectric.buildService(SatzIME.class).create().get();
        View root=ime.onCreateInputView();
        // Attached to a window like the keyboard's, so layout and posted work run as on the device.
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        FrameLayout host=new FrameLayout(a);host.setBackgroundColor(Color.BLACK);host.addView(root,new FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        String[][] sets={{},{"Hallo","Haus","hat"},{"Entschuldigung","entschuldigen","Entschuldigungen"},{"wahrscheinlich","Wahrscheinlichkeit","Bundesverfassungsgericht"}};
        java.util.List<Bitmap> shots=new java.util.ArrayList<>();
        for(String[] set:sets){
            ime.board.suggestions(Arrays.asList(set));
            for(int i=0;i<6;i++){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();root.measure(View.MeasureSpec.makeMeasureSpec(1079,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,1079,root.getMeasuredHeight());}
            ViewGroup strip=(ViewGroup)((ViewGroup)root).getChildAt(0);
            StringBuilder line=new StringBuilder(set.length==0?"tools: ":"words: ");
            for(int i=0;i<strip.getChildCount();i++){
                View v=strip.getChildAt(i);String id=KeyNames.id(v);
                if(id.equals("Microphone")||id.equals("Tools"))line.append(id).append(' ').append(v.getWidth()).append(" px  ");
                if(v instanceof TextView&&id.startsWith("Suggest ")){
                    TextView t=(TextView)v;android.text.Layout l=t.getLayout();boolean whole=l==null||l.getEllipsisCount(0)==0;
                    line.append(t.getText()).append(' ').append(Math.round(t.getTextSize()/ime.getResources().getDisplayMetrics().scaledDensity*10)/10f).append(" sp ").append(whole?"whole":"CUT").append(" (").append(Math.round(t.getPaint().measureText(t.getText().toString()))).append("/").append(t.getWidth()).append(")  ");
                }
            }
            System.out.println(line);
            Bitmap b=Bitmap.createBitmap(1079,strip.getHeight(),Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(Color.BLACK);strip.draw(c);shots.add(b);
        }
        int h=0;for(Bitmap b:shots)h+=b.getHeight()+12;
        Bitmap sheet=Bitmap.createBitmap(1079,h,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(sheet);c.drawColor(0xff202020);int y=0;
        for(Bitmap b:shots){c.drawBitmap(b,0,y,null);y+=b.getHeight()+12;}
        new File(System.getProperty("render.out","out")).mkdirs();
        try(OutputStream o=new FileOutputStream(new File(System.getProperty("render.out","out"),"strip.png"))){sheet.compress(Bitmap.CompressFormat.PNG,100,o);}
    }
}
