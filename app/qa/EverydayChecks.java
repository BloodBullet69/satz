package ink.satz.test;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.inputmethod.EditorInfo;
import java.io.*;
import java.util.*;
import org.json.*;

final class EverydayChecks {
    final TypingTest t;
    EverydayChecks(TypingTest test){t=test;}
    void event(long down,int action,int x,int y){
        MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try{if(!t.ui.injectInputEvent(e,true))throw new AssertionError("Touch injection failed");}finally{e.recycle();}
    }
    void capture(String name)throws IOException{
        Bitmap image=t.ui.takeScreenshot();
        try(OutputStream out=new FileOutputStream(new File(t.host.getExternalFilesDir(null),name+".png"))){
            image.compress(Bitmap.CompressFormat.PNG,100,out);
        }finally{image.recycle();}
    }
    void glide(boolean cancel)throws Exception{
        Rect a=t.keys().get("a");
        int cell=Math.round(39*t.host.getResources().getDisplayMetrics().density);
        long down=SystemClock.uptimeMillis();
        event(down,MotionEvent.ACTION_DOWN,a.centerX(),a.centerY());SystemClock.sleep(750);
        if(!cancel)capture("alternates");
        int x=a.centerX()+(cancel?0:cell),y=cancel?a.bottom+a.height():a.top-cell/2;
        event(down,MotionEvent.ACTION_MOVE,x,y);event(down,MotionEvent.ACTION_UP,x,y);
    }
    JSONObject options()throws Exception{
        if(t.keys().get("y").centerY()<t.keys().get("z").centerY())t.tool("Layout");
        t.field("hier ",t.TEXT,0);for(String ch:new String[]{"ä","ö","ü"})t.tap(ch);t.equal("hier äöü");
        t.press("a",750);t.equal("hier äöüä");glide(false);t.equal("hier äöüä@");
        return new JSONObject().put("dedicated_umlaut_keys_typed",true).put("optional_a_default_and_slid_at",true);
    }
    JSONObject run(boolean reload)throws Exception{
        if(reload){
            t.tool("Emoji");t.tap("Recent");t.find("sunflower",false);t.tap("Frequent");t.tap("sunflower");t.equal("🌻");
            return new JSONObject().put("encrypted_history_survived_process_restart",true);
        }
        if(t.keys().get("y").centerY()<t.keys().get("z").centerY())t.tool("Layout");
        t.field("hier ",t.TEXT,0);
        t.press("q",750);t.press("n",750);t.equal("hier %!");
        t.field("hier ",t.TEXT,0);t.press("a",750);t.equal("hier @");
        glide(false);t.equal("hier @ä");glide(true);t.equal("hier @ä");
        t.field("",t.TEXT,0);glide(false);t.equal("Ä");
        for(String ch:new String[]{"ä","ö","ü"})if(t.keys().containsKey(ch))throw new AssertionError("Unexpected dedicated umlaut "+ch);
        t.field("",t.TEXT,0);t.press("o",750);t.equal("Ö");
        t.mark("glide select, downward cancel, Q/N symbols and uppercase umlaut");
        String history="Wir testen Vexalunium heute. Morgen prüfen wir ";
        t.field(history,t.TEXT,0);t.type("vexa");t.tap(t.find("Suggest Vexalunium",false));t.equal(history+"Vexalunium ");
        t.field("Neues Feld ",t.TEXT,0);t.type("vexa");SystemClock.sleep(450);
        if(t.keys().containsKey("Suggest Vexalunium"))throw new AssertionError("Editor memory crossed fields");
        t.field(history,t.TEXT,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);t.type("vexa");
        if(t.keys().containsKey("Suggest Vexalunium"))throw new AssertionError("Private field exposed history");
        t.mark("accepted current-editor rare word, isolated next editor and private editor");
        t.field("",t.TEXT,0);Rect space=t.keys().get("Space");capture("keyboard");
        t.tool("Emoji");t.find("People",false);t.ui.waitForIdle(500,5000);t.tap("People");SystemClock.sleep(350);capture("emoji");t.find("raised hand",false);
        Rect start=t.keys().get("raised hand"),end=t.keys().get("raising hands");
        if(end!=null){
            long down=SystemClock.uptimeMillis();int x=start.centerX(),y=end.centerY();
            event(down,MotionEvent.ACTION_DOWN,x,y);
            for(int j=1;j<=6;j++){SystemClock.sleep(45);event(down,MotionEvent.ACTION_MOVE,x,y+(start.centerY()-y)*j/6);}
            event(down,MotionEvent.ACTION_UP,x,start.centerY());SystemClock.sleep(550);
            if(t.keys().containsKey("raised hand"))throw new AssertionError("Emoji grid did not scroll");
            t.tap("Smileys");t.tap("People");t.find("raised hand",false);t.mark("emoji grid scroll and category reset");
        }
        t.press("raised hand",750);t.tap("raised hand: medium skin tone");t.equal("✋🏽");
        t.tap("Search emoji");t.type("sunflower");t.tap("sunflower");t.tap("sunflower");t.equal("✋🏽🌻🌻");
        t.tap("Browse emoji");t.find("Recent",false);t.ui.waitForIdle(400,4000);t.tap("Recent");t.find("sunflower",false);
        t.tap("Frequent");t.find("sunflower",false);t.mark("category, skin tone, repeated inserts, recent and frequent");
        return new JSONObject().put("passed",t.passed).put("space_bottom_px",space.bottom)
            .put("display",t.shell("wm size").trim()).put("navigation_mode",t.shell("settings get secure navigation_mode").trim());
    }
}

