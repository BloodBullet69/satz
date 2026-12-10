package ink.satz;

import android.content.SharedPreferences;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Split keys on a wide tablet (#338): letters, Shift and symbols, joined and split, in the chosen designs, one image each
 * (<theme>-<joined|split>-<state>.png). Prints the left and right edge of every letter key of the split letters, so the
 * halves can be checked against SPLIT_KEYS. Desktop check (R).
 *   SATZ_RENDER_CLASS=ink.satz.RenderSplit render.sh x x <out> -Drender.screen=sw800dp-w1280dp-h800dp-land-xhdpi -Drender.width=2560
 *     [-Drender.themes=satz-schwarz,satz-hell]
 */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderSplit {
    private static final int W=Integer.parseInt(System.getProperty("render.width","2560"));
    private static void lay(View root){
        for(int i=0;i<8;i++){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();root.measure(View.MeasureSpec.makeMeasureSpec(W,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));root.layout(0,0,W,root.getMeasuredHeight());}
    }
    @Test public void split()throws Exception{
        RuntimeEnvironment.setQualifiers(System.getProperty("render.screen","sw800dp-w1280dp-h800dp-land-xhdpi"));
        FakeKeyStore.install();
        SatzIME ime=Robolectric.buildService(SatzIME.class).create().get();
        SharedPreferences prefs=ime.getSharedPreferences("preferences",0);
        View root=ime.onCreateInputView();
        android.app.Activity a=Robolectric.buildActivity(android.app.Activity.class).create().start().resume().visible().get();
        FrameLayout host=new FrameLayout(a);host.addView(root,new FrameLayout.LayoutParams(-1,-2));a.setContentView(host);
        File out=new File(System.getProperty("render.out","out"));out.mkdirs();
        for(String theme:System.getProperty("render.themes","satz-schwarz").split(","))for(boolean split:new boolean[]{false,true})for(String state:new String[]{"letters","shift","symbols"}){
            prefs.edit().putString("theme",theme).putBoolean(Board.SPLIT,split).commit();
            ime.board.reset();ime.symbols=state.equals("symbols");ime.numeric=false;ime.shift=state.equals("shift");ime.locked=false;ime.board.render();
            if(!state.equals("symbols"))ime.board.suggestions(Arrays.asList("unterwegs","unter","unterwegs."));
            lay(root);
            Bitmap b=Bitmap.createBitmap(W,root.getHeight(),Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(0xff2a2a30);root.draw(c); // app grey: the free room of split keys shows it
            try(OutputStream o=new FileOutputStream(new File(out,theme+"-"+(split?"split":"joined")+"-"+state+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,o);}
            if(state.equals("letters"))System.out.println(theme+" "+(split?"split":"joined")+" "+edges(root));
        }
    }
    /** Letter keys as "q 4-120" (px from the left of the keyboard), row by row. */
    private static String edges(View root){
        StringBuilder sb=new StringBuilder();ViewGroup g=(ViewGroup)root;
        for(int i=0;i<g.getChildCount();i++){
            if(!(g.getChildAt(i) instanceof ViewGroup))continue;ViewGroup row=(ViewGroup)g.getChildAt(i);sb.append("\n ");
            for(int k=0;k<row.getChildCount();k++){View v=row.getChildAt(k);String id=KeyNames.id(v);if(id.isEmpty())id=v.getTag()!=null?"|gap|":"_";
                sb.append(id).append(' ').append(row.getLeft()+v.getLeft()).append('-').append(row.getLeft()+v.getRight()).append("  ");}
        }
        return sb.toString();
    }
}
