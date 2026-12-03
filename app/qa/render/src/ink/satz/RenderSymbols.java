package ink.satz;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Letter and symbol layer of the board as Board draws them: prints the centre of m and of "?" (and of the keys left of them)
 * and draws both layers. Desktop check (R). SATZ_RENDER_CLASS=ink.satz.RenderSymbols render.sh x x <out>
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderSymbols {
    private static void lay(View root){
        for(int i=0;i<6;i++){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,1080,root.getMeasuredHeight());}
    }
    private static void centres(View v,StringBuilder out,String... ids){
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)centres(((ViewGroup)v).getChildAt(i),out,ids);
        String id=KeyNames.id(v);for(String want:ids)if(want.equals(id)){int[] at=new int[2];v.getLocationInWindow(at);out.append(id).append('=').append(at[0]+v.getWidth()/2).append("(w").append(v.getWidth()).append(") ");}
    }
    @Test public void layers()throws Exception{
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-420dpi");
        FakeKeyStore.install();
        SatzIME ime=Robolectric.buildService(SatzIME.class).create().get();
        View root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        FrameLayout host=new FrameLayout(a);host.setBackgroundColor(Color.BLACK);host.addView(root,new FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        java.util.List<Bitmap> shots=new java.util.ArrayList<>();
        for(boolean symbols:new boolean[]{false,true}){
            ime.symbols=symbols;ime.board.render();lay(root);
            StringBuilder line=new StringBuilder(symbols?"symbols: ":"letters: ");
            centres(root,line,"Shift","More symbols","x","!","m","?","Delete","Space");System.out.println(line);
            Bitmap b=Bitmap.createBitmap(1080,root.getHeight(),Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(Color.BLACK);root.draw(c);shots.add(b);
        }
        int h=0;for(Bitmap b:shots)h+=b.getHeight()+12;
        Bitmap sheet=Bitmap.createBitmap(1080,h,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(sheet);c.drawColor(0xff202020);int y=0;
        for(Bitmap b:shots){c.drawBitmap(b,0,y,null);y+=b.getHeight()+12;}
        new File(System.getProperty("render.out","out")).mkdirs();
        try(OutputStream o=new FileOutputStream(new File(System.getProperty("render.out","out"),"symbols.png"))){sheet.compress(Bitmap.CompressFormat.PNG,100,o);}
    }
}
