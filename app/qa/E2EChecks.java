package ink.satz.test;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** End-to-end replay of Satz-Tippspuren through the real keyboard.
 *  Reads assets/e2e.jsonl (app/everyday/zwilling_e2e.py: public sentences, taps as row and position within the row's
 *  letter keys, the desktop decision per word), injects every tap as a touch on the keyboard window, Space after each word,
 *  and compares the field text at the end of every sentence in four editors: a plain EditText, one that applies every
 *  edit 40 ms late (like web apps that batch their updates), a WebView textarea and a TYPE_NULL editor that only gets key
 *  events. Every tap waits until the field shows a change (at most 600 ms), which gives the time from tap to text per key;
 *  the EditText runs a second pass with taps 35 ms apart and no waiting (no time per key there, and a tap without effect
 *  cannot be told apart). A run whose touches failed to inject, or where a waited tap changed nothing, is marked invalid.
 *  Words of a sentence whose shape is wrong (missing, doubled or glued words) are counted apart, not scored as right or wrong.
 *  The desktop decision assumed the target words before it; it is compared only while the field still shows exactly those.
 *  Only counts leave the device: no typed, target or field text is reported. The automatic capital and learning are off
 *  (AppChecks e2e-prepare-*), so the keyboard decides on the same inputs as the desktop replay. */
final class E2EChecks {
    private static final long WAIT=600,GAP=35;
    private final TypingTest t;
    private final Map<String,Rect> keys;
    private final String[] rows;
    private E2EChecks(TypingTest t,boolean german)throws Exception{
        this.t=t;rows=german?new String[]{"qwertzuiop","asdfghjkl","yxcvbnm"}:new String[]{"qwertyuiop","asdfghjkl","zxcvbnm"};
        t.find("h",false);t.ui.waitForIdle(300,6000);keys=t.keys();
        for(String row:rows)for(char c:row.toCharArray())if(!keys.containsKey(String.valueOf(c)))throw new AssertionError("Missing key "+c);
        if(!keys.containsKey("Space"))throw new AssertionError("Missing Space");
        // The layout must be the one the traces were made for: the first letter of the bottom row sits left of the second.
        Rect first=keys.get(rows[2].substring(0,1)),second=keys.get(rows[2].substring(1,2));
        if(first.centerX()>=second.centerX()||keys.get(rows[0].substring(5,6)).top!=keys.get("q").top)throw new AssertionError("Unexpected layout for "+(german?"QWERTZ":"QWERTY"));
    }

    static JSONObject run(TypingTest t,String lang)throws Exception{
        List<JSONObject> sentences=new ArrayList<>();
        try(BufferedReader in=new BufferedReader(new InputStreamReader(t.getContext().getAssets().open("e2e.jsonl"),StandardCharsets.UTF_8))){
            for(String line;(line=in.readLine())!=null;){JSONObject s=new JSONObject(line);if(s.getString("lang").equals(lang))sentences.add(s);}
        }
        if(sentences.isEmpty())throw new AssertionError("No "+lang+" sentences in e2e.jsonl");
        E2EChecks c=new E2EChecks(t,lang.equals("de"));
        JSONObject result=new JSONObject().put("lang",lang).put("sentences",sentences.size());
        result.put("edit",c.editor("edit",sentences,true));
        result.put("edit_fast",c.editor("edit",sentences,false));
        result.put("delayed",c.editor("delayed",sentences,true));
        result.put("web",c.editor("web",sentences,true));
        result.put("legacy",c.editor("legacy",sentences,true));
        boolean valid=true;for(String k:new String[]{"edit","edit_fast","delayed","web","legacy"})valid&=result.getJSONObject(k).getBoolean("valid");
        return result.put("valid",valid).put("desktop_context","target words before each word (fixed history); counted only while the field matches it");
    }

    private Rect key(String name){return keys.get(name);}
    private float[] point(JSONArray tap)throws JSONException{
        String letters=rows[tap.getInt(0)];
        Rect a=key(letters.substring(0,1)),b=key(letters.substring(letters.length()-1));
        float x=a.left+(float)tap.getDouble(1)*(b.right-a.left),y=a.top+(float)tap.getDouble(2)*(a.bottom-a.top);
        return new float[]{Math.min(b.right-1,Math.max(a.left,x)),Math.min(a.bottom-1,Math.max(a.top,y))};
    }
    private int injectFailures;
    private void inject(float x,float y,boolean sync){
        long down=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);if(!t.ui.injectInputEvent(e,sync))injectFailures++;e.recycle();
            if(action==MotionEvent.ACTION_DOWN)SystemClock.sleep(sync?8:6);
        }
    }

    private String kind;
    private String read()throws Exception{
        switch(kind){
            case "web":{String v=t.javascript("document.querySelector('textarea').value");return v==null||v.equals("null")?"":new JSONTokener(v).nextValue().toString();}
            case "legacy":return t.host.rawValue;
            default:return t.value();
        }
    }
    private void open(String editor)throws Exception{
        kind=editor;
        switch(editor){
            case "edit":t.runOnMainSync(()->t.host.delayed=false);t.field("",TypingTest.TEXT,0);break;
            case "delayed":t.runOnMainSync(()->t.host.delayed=true);t.field("",TypingTest.TEXT,0);break;
            case "web":t.browserOpen();break;
            case "legacy":t.runOnMainSync(()->{t.host.rawValue="";t.host.legacy();});SystemClock.sleep(900);break;
        }
        t.find("h",false);t.ui.waitForIdle(250,5000);
    }
    private void clear()throws Exception{
        switch(kind){
            case "web":t.javascript("document.querySelector('textarea').value=''");break;
            case "legacy":t.host.rawValue="";break;
            default:t.field("",TypingTest.TEXT,0);break;
        }
        SystemClock.sleep(300);
    }
    /** Taps one key; with wait, returns the milliseconds until the field changed (-1: no change within WAIT). */
    private long tap(float[] p,boolean wait)throws Exception{
        String before=wait?read():null;long start=SystemClock.uptimeMillis();
        inject(p[0],p[1],wait);
        if(!wait){SystemClock.sleep(GAP-6);return 0;}
        while(SystemClock.uptimeMillis()-start<WAIT){if(!read().equals(before))return SystemClock.uptimeMillis()-start;SystemClock.sleep(2);}
        return -1;
    }

    private JSONObject editor(String editor,List<JSONObject> sentences,boolean wait)throws Exception{
        open(editor);injectFailures=0;
        Rect space=key("Space");float[] spacePoint={space.centerX(),space.centerY()};
        int words=0,clean=0,mistyped=0,right=0,left=0,falseOnClean=0,repaired=0,wrongWord=0,asDesktop=0,comparable=0,divergent=0,unscored=0,structure=0,sentencesRight=0,silent=0,letters=0;
        List<Long> letterTimes=new ArrayList<>(),spaceTimes=new ArrayList<>();
        for(JSONObject s:sentences){
            clear();
            JSONArray ws=s.getJSONArray("words");
            for(int i=0;i<ws.length();i++){
                JSONArray taps=ws.getJSONObject(i).getJSONArray("taps");
                for(int k=0;k<taps.length();k++){long ms=tap(point(taps.getJSONArray(k)),wait);letters++;if(ms<0)silent++;else if(wait)letterTimes.add(ms);}
                long ms=tap(spacePoint,wait);if(ms<0)silent++;else if(wait)spaceTimes.add(ms);
            }
            SystemClock.sleep(wait?250:1200);
            String text=read();
            // Tokens as the field shows them: words separated by single spaces, one space at the end.
            String[] got=text.endsWith(" ")?text.substring(0,text.length()-1).split(" ",-1):text.split(" ",-1);
            boolean shaped=text.endsWith(" ")&&!text.contains("  ")&&got.length==ws.length();
            if(!shaped)structure++;
            boolean all=shaped,sameContext=true;
            for(int i=0;i<ws.length();i++){
                JSONObject w=ws.getJSONObject(i);String typed=w.getString("typed"),target=w.getString("target"),expect=w.getString("expect");
                words++;
                // A misshaped sentence (missing, doubled or glued words) cannot be lined up word by word: its words are not scored.
                if(!shaped){unscored++;all=false;continue;}
                String fin=got[i].toLowerCase(Locale.ROOT);
                boolean isClean=typed.equals(target);
                if(isClean)clean++;else mistyped++;
                if(fin.equals(target))right++;else all=false;
                if(fin.equals(typed))left++;
                // The desktop decision assumed the target words before it; compare only while the field shows exactly those.
                if(sameContext){comparable++;if(fin.equals(expect))asDesktop++;}else divergent++;
                if(!fin.equals(target))sameContext=false;
                if(isClean&&!fin.equals(typed))falseOnClean++;
                if(!isClean&&fin.equals(target))repaired++;
                if(!isClean&&!fin.equals(target)&&!fin.equals(typed))wrongWord++;
            }
            if(all)sentencesRight++;
        }
        JSONObject r=new JSONObject().put("editor",editor).put("pace",wait?"each tap waits for the field (max "+WAIT+" ms)":"taps "+GAP+" ms apart")
            .put("sentences",sentences.size()).put("sentences_misshaped",structure).put("sentences_all_right",sentencesRight)
            .put("words",words).put("words_unscored_in_misshaped_sentences",unscored).put("clean",clean).put("mistyped",mistyped).put("right",right).put("left_as_typed",left)
            .put("desktop_comparable",comparable).put("as_desktop_decision",asDesktop).put("words_after_divergent_context",divergent)
            .put("false_on_clean",falseOnClean).put("repaired",repaired).put("wrong_word_for_mistyped",wrongWord)
            .put("taps",letters).put("inject_failures",injectFailures).put("taps_without_change",wait?silent:JSONObject.NULL);
        // Invalid: the touches did not all reach the system, or (with waiting) a tap changed nothing. Then a low count of false
        // replacements means nothing; the numbers stay in the result for the diagnosis.
        boolean valid=injectFailures==0&&(!wait||silent==0);
        r.put("valid",valid);if(!valid)r.put("invalid_reason",injectFailures>0?"touch injection failed":"taps without effect on the field");
        if(wait){r.put("letter_ms_p50",pct(letterTimes,.5)).put("letter_ms_p95",pct(letterTimes,.95)).put("space_ms_p50",pct(spaceTimes,.5)).put("space_ms_p95",pct(spaceTimes,.95));}
        return r;
    }
    private static long pct(List<Long> v,double q){if(v.isEmpty())return -1;List<Long> s=new ArrayList<>(v);Collections.sort(s);return s.get((int)(q*(s.size()-1)));}
}
