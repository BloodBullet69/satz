package ink.satz;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Scroll position across a round trip (parent page scrolled, a row opened, Back): prints where the parent stands right after
 * Back and after the engine's totals have arrived. Desktop check (R), no pictures. SATZ_RENDER_CLASS=ink.satz.RenderScroll.
 * render.trips: comma list of "Parent>Row label>Fraction" (fraction of the parent's scroll range scrolled before the tap).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RenderScroll {
    @Test public void trips()throws Exception{
        FakeKeyStore.install();
        Locale.setDefault(Locale.US);
        RuntimeEnvironment.setQualifiers("en-w411dp-h"+System.getProperty("render.height","780")+"dp-420dpi");
        Context app=RuntimeEnvironment.getApplication();
        SharedPreferences prefs=app.getSharedPreferences("preferences",0);
        prefs.edit().putBoolean("setupSeen",true).commit();
        String state=System.getProperty("render.state","filled");
        if(state.equals("filled"))Fixtures.fill(app,prefs);else if(state.equals("few"))Fixtures.few(app,prefs);
        RenderScreens.idle();
        int failed=0;
        for(String trip:System.getProperty("render.trips").split(",")){
            String[] p=trip.split(">");float fraction=Float.parseFloat(System.getProperty("render.fraction",".6"));
            Bundle saved=new Bundle();saved.putString("page",p[0]);
            ActivityController<Settings> c=Robolectric.buildActivity(Settings.class).create(saved).start().resume().visible().windowFocusChanged(true);
            RenderScreens.idle();Settings a=c.get();
            int[] left=new int[p.length];int[] ranges=new int[p.length];
            for(int i=0;i<p.length-1;i++){
                ScrollView s=scroll(a);
                View target=RenderScreens.labelled(a.getWindow().getDecorView(),p[i+1]);
                if(target==null)throw new IllegalArgumentException("nothing to tap for \""+p[i+1]+"\" on "+p[i]);
                int range=Math.max(0,s.getChildAt(0).getHeight()-s.getHeight()+s.getPaddingTop()+s.getPaddingBottom());
                // Scrolled so that the row is on screen, about where a thumb would have brought it.
                int row=top(target,s.getChildAt(0));int y=Math.max(0,Math.min(range,Math.round(row-s.getHeight()*fraction)));
                s.scrollTo(0,y);RenderScreens.idle();left[i]=s.getScrollY();ranges[i]=range;
                while(!target.hasOnClickListeners()&&target.getParent() instanceof View)target=(View)target.getParent();
                target.performClick();RenderScreens.idle();
            }
            for(int i=p.length-2;i>=0;i--){
                a.onBackPressed();
                // As on a phone: new data (the keyboard's store, the engine's totals) can arrive before the page's first layout.
                if(Boolean.getBoolean("render.poke"))for(Runnable r:Vault.get(a).listeners)r.run();
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20));
                int first=scroll(a).getScrollY();
                RenderScreens.idle();Thread.sleep(300);RenderScreens.idle();
                int later=scroll(a).getScrollY();
                boolean ok=first==left[i]&&later==left[i];if(!ok)failed++;
                System.out.println((ok?"ok   ":"JUMP ")+trip+" back to "+p[i]+": left at "+left[i]+" of "+ranges[i]+", after Back "+first+", settled "+later);
            }
            c.pause().stop().destroy();RenderScreens.idle();
        }
        System.out.println(failed==0?"all trips kept their place":failed+" trips jumped");
    }
    static int top(View v,View in){int y=0;while(v!=in&&v!=null){y+=v.getTop();v=(View)v.getParent();}return y;}
    static ScrollView scroll(Settings a){
        ViewGroup content=a.findViewById(android.R.id.content);View root=content.getChildAt(0);
        return root instanceof ScrollView?(ScrollView)root:(ScrollView)((ViewGroup)root).getChildAt(0);
    }
}
