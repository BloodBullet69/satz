package ink.satz.test;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.*;
import android.content.*;
import android.graphics.Rect;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.accessibility.*;
import android.view.inputmethod.*;
import java.util.*;
import org.json.*;

/** Real touchscreen injection into the selected IME. Read the resulting Editable from another package. */
public class TypingTest extends Instrumentation {
    Fixture host; UiAutomation ui; final JSONArray passed=new JSONArray();
    static final int TEXT=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE;
    private String study; private boolean speed,outside,hardwareControl,gboardControl,rotation;
    public void onCreate(Bundle b){super.onCreate(b);String mode=b.getString("mode","");study=mode;speed="speed".equals(mode);outside=mode.startsWith("outside");hardwareControl=mode.equals("outside-control");gboardControl=mode.equals("outside-gboard");rotation="rotation".equals(mode);start();}
    void field(String initial,int type,int flags){runOnMainSync(()->host.field(initial,type,flags));SystemClock.sleep(850);}
    String value(){String[] text={""};runOnMainSync(()->text[0]=host.editor.getText().toString());return text[0];}
    void equal(String expected){String actual=value();for(int i=0;i<12&&!expected.equals(actual);i++){SystemClock.sleep(25);actual=value();}if(!expected.equals(actual))throw new AssertionError("Expected "+expected+"; got "+actual);}
    void mark(String name){passed.put(name);}
    /** Satz names its keys with a fixed English id (node extra "ink.satz.key", KeyNames, #103), whatever language TalkBack speaks.
     *  Other keyboards (Gboard in the outside studies) have no id; their description stands in. */
    static CharSequence name(AccessibilityNodeInfo node){
        String id=node.getExtras().getString("ink.satz.key");return id!=null?id:node.getContentDescription();
    }
    void scan(AccessibilityNodeInfo node,Map<String,Rect> keys){
        if(node==null)return;
        CharSequence desc=name(node);if(desc!=null&&node.isVisibleToUser()){
            Rect b=new Rect();node.getBoundsInScreen(b);if(!b.isEmpty())keys.put(desc.toString(),b);
        }
        for(int i=0;i<node.getChildCount();i++)scan(node.getChild(i),keys);
    }
    Map<String,Rect> keys(){
        Map<String,Rect> result=new LinkedHashMap<>();
        if(Build.VERSION.SDK_INT>=33)ui.clearCache();
        for(AccessibilityWindowInfo window:ui.getWindows())if(window.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD)scan(window.getRoot(),result);
        return result;
    }
    String find(String name,boolean prefix){
        Map<String,Rect> map=Collections.emptyMap();
        for(int i=0;i<36;i++){map=keys();for(String k:map.keySet())if(prefix?k.startsWith(name):k.equals(name))return k;SystemClock.sleep(70);}
        throw new AssertionError("Missing "+name+" among "+map.keySet());
    }
    void press(String key,long hold){
        touch(bounds(key),hold);
        SystemClock.sleep(key.length()>1?170:40);
    }
    Rect bounds(String key){
        for(int i=0;i<36;i++){Rect rect=keys().get(key);if(rect!=null)return rect;SystemClock.sleep(70);}
        throw new AssertionError("Missing touch target "+key+" among "+keys().keySet());
    }
    void touch(Rect r,long hold){
        long now=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent event=MotionEvent.obtain(now,SystemClock.uptimeMillis(),action,r.centerX(),r.centerY(),0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);ui.injectInputEvent(event,true);event.recycle();
            if(action==MotionEvent.ACTION_DOWN&&hold>0)SystemClock.sleep(hold);
        }
    }
    void tap(String key){press(key,0);}
    void border(String key){
        Rect bounds=bounds(key);
        int x=bounds.left+2,y=bounds.centerY();
        touch(new Rect(x,y,x+1,y+1),0);
    }
    void type(String word){for(char ch:word.toCharArray())tap(ch==' '?"Space":String.valueOf(ch));}
    void tool(String key){if(!keys().containsKey(key))tap("Tools");tap(key);}
    boolean shows(AccessibilityNodeInfo node,String text){
        if(node==null)return false;if(node.isVisibleToUser()&&node.getText()!=null&&text.contentEquals(node.getText()))return true;
        for(int i=0;i<node.getChildCount();i++)if(shows(node.getChild(i),text))return true;return false;
    }
    /** Waits until the keyboard window shows this text (on) or no longer shows it (off). */
    void showing(String text,boolean on,long timeout){
        long end=SystemClock.uptimeMillis()+timeout;
        while(true){if(Build.VERSION.SDK_INT>=33)ui.clearCache();boolean seen=false;
            for(AccessibilityWindowInfo w:ui.getWindows())if(w.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD&&shows(w.getRoot(),text))seen=true;
            if(seen==on)return;if(SystemClock.uptimeMillis()>end)throw new AssertionError((on?"Missing text ":"Still showing ")+text);SystemClock.sleep(70);}
    }
    /** A visible text as Satz itself shows it (keyboard or settings): read from Satz's resources in the current system language (#100, #106),
     *  so the checks expect the same words on an English and a German emulator. A missing resource fails the check. */
    String keyboardText(String name){
        try{Context satz=getContext().createPackageContext("ink.satz.keyboard",0);int id=satz.getResources().getIdentifier(name,"string","ink.satz.keyboard");
            if(id==0)throw new AssertionError("Missing keyboard string "+name);return satz.getResources().getString(id);}
        catch(android.content.pm.PackageManager.NameNotFoundException e){throw new AssertionError("Satz not installed");}
    }
    boolean startsWith(AccessibilityNodeInfo node,String text){
        if(node==null)return false;if(node.isVisibleToUser()&&node.getText()!=null&&node.getText().toString().startsWith(text))return true;
        for(int i=0;i<node.getChildCount();i++)if(startsWith(node.getChild(i),text))return true;return false;
    }
    /** The strip's hint (kb_hint_private_input, "Private input") shows while private mode is on in a protected field. */
    void privateHint(boolean on){
        String hint=keyboardText("kb_hint_private_input");
        for(int i=0;i<36;i++){if(Build.VERSION.SDK_INT>=33)ui.clearCache();boolean seen=false;
            for(AccessibilityWindowInfo w:ui.getWindows())if(w.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD&&shows(w.getRoot(),hint))seen=true;
            if(seen==on)return;SystemClock.sleep(70);}
        throw new AssertionError("private mode not "+(on?"on":"off"));
    }
    String javascript(String script)throws Exception{
        java.util.concurrent.CountDownLatch ready=new java.util.concurrent.CountDownLatch(1);
        String[] answer={null};
        runOnMainSync(()->host.web.evaluateJavascript(script,value->{answer[0]=value;ready.countDown();}));
        if(!ready.await(5,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("WebView fixture did not respond");
        return answer[0];
    }
    void browserTyping()throws Exception{
        browserOpen();
        type("hello");tap("Space");type("welt");tap("Delete");type("t");
        String value=javascript("document.querySelector('textarea').value");
        if(!"\"Hello welt\"".equals(value))throw new AssertionError("WebView text "+value);
        mark("WebView composition commit and deletion");
    }
    /** Opens the WebView fixture and focuses its textarea by touch (browserTyping, E2EChecks). */
    void browserOpen()throws Exception{
        runOnMainSync(()->((InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(host.editor.getWindowToken(),0));
        SystemClock.sleep(350);runOnMainSync(host::browser);
        boolean focused=false;
        for(int i=0;i<50&&!focused;i++){
            String position=javascript("(()=>{let t=document.querySelector('textarea');if(!t)return null;let r=t.getBoundingClientRect();return [(r.x+r.width/2)/innerWidth,(r.y+r.height/2)/innerWidth]})()");
            if(position!=null&&position.startsWith("[")){
                JSONArray point=new JSONArray(position);
                int[] location=new int[3];runOnMainSync(()->{int[] xy=new int[2];host.web.getLocationOnScreen(xy);
                    location[0]=xy[0];location[1]=xy[1];location[2]=host.web.getWidth();});
                int x=location[0]+(int)(point.getDouble(0)*location[2]),y=location[1]+(int)(point.getDouble(1)*location[2]);
                touch(new Rect(x,y,x+1,y+1),0);
                focused="true".equals(javascript("document.activeElement?.tagName==='TEXTAREA'"));
            }
            if(!focused)SystemClock.sleep(200);
        }
        if(!focused)throw new AssertionError("Touch did not focus the WebView textarea");
        find("h",false);ui.waitForIdle(400,6000);
    }
    void clipboard(String text,boolean sensitive){
        runOnMainSync(()->{ClipData clip=ClipData.newPlainText("fixture",text);if(sensitive){PersistableBundle flags=new PersistableBundle();flags.putBoolean("android.content.extra.IS_SENSITIVE",true);clip.getDescription().setExtras(flags);}
            ((ClipboardManager)host.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(clip);});
        SystemClock.sleep(600);
    }
    String shell(String command)throws Exception{
        try(java.io.InputStream stream=new ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command));Scanner scanner=new Scanner(stream)){
            scanner.useDelimiter("\\A");return scanner.hasNext()?scanner.next():"";
        }
    }
    int number(String pattern,String report){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile(pattern).matcher(report);return m.find()?Integer.parseInt(m.group(1)):-1;
    }
    /** Very fast typing (#171), injected without waiting. Taps: each key held 6 ms, 40/30/20 ms apart. Rollover: two thumbs,
     *  each key held 70 ms and the next one landing 35 ms after the last, so every key is still down when the next lands
     *  (the case of the automatic capital and the space after a sentence end). Every key writes in the order the fingers
     *  lifted; no letter goes missing. The text is synthetic. */
    JSONObject fastTyping()throws Exception{
        String text="das ist ein langer test mit schnellem tippen und vielen worten. gut so ",expected="Das ist ein langer test mit schnellem tippen und vielen worten. Gut so ";
        JSONObject result=new JSONObject();int failures=0;
        for(int gap:new int[]{40,30,20,-35}){
            JSONArray wrong=new JSONArray();int runs=4;
            for(int run=0;run<runs;run++){
                field("",TEXT,0);find("h",false);ui.waitForIdle(250,5000);Map<String,Rect> coords=keys();List<Rect> path=new ArrayList<>();
                for(char c:text.toCharArray())path.add(coords.get(c==' '?"Space":c=='.'?"Period":String.valueOf(c)));
                if(gap>0)for(Rect r:path){
                    long down=SystemClock.uptimeMillis();
                    for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
                        MotionEvent event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,r.centerX(),r.centerY(),0);
                        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);ui.injectInputEvent(event,false);event.recycle();
                        SystemClock.sleep(action==MotionEvent.ACTION_DOWN?6:gap-6);
                    }
                }else rollover(path,-gap);
                SystemClock.sleep(1200);String got=value();if(!expected.equals(got))wrong.put(got);
            }
            failures+=wrong.length();
            result.put(gap>0?"tap_"+gap+"_ms":"rollover_"+(-gap)+"_ms",new JSONObject().put("runs",runs).put("wrong",wrong.length()).put("texts",wrong));
        }
        if(failures>0)throw new AssertionError("Fast typing changed the text: "+result);
        return result.put("passed",true);
    }
    /** A finger runs through the centres of the word's keys in straight lines, a point every 8 ms at about 12 key widths a second. */
    void swipe(String word){swipe(word,0);}
    /** The same, landing {@code beside} key widths left of the first key's edge (in the margin of a shorter row) and running to its centre first. */
    void swipe(String word,float beside){
        Map<String,Rect> coords=keys();List<float[]> way=new ArrayList<>();float[] last=null;float pace=0;
        if(beside>0){Rect r=coords.get(word.substring(0,1));if(r==null)throw new AssertionError("Missing key "+word.charAt(0));last=new float[]{Math.max(1,r.left-beside*r.width()),r.exactCenterY()};way.add(last);}
        for(char c:word.toCharArray()){
            Rect r=coords.get(String.valueOf(c));
            if(r==null){int fold="äöüß".indexOf(c);if(fold>=0)r=coords.get(String.valueOf("aous".charAt(fold)));} // without the umlaut row: over the plain letter
            if(r==null)throw new AssertionError("Missing key "+c+" among "+coords.keySet());
            float[] p={r.exactCenterX(),r.exactCenterY()};pace=r.width()*.012f*8;
            if(last==null)way.add(p);
            else{int n=Math.max(1,Math.round((float)Math.hypot(p[0]-last[0],p[1]-last[1])/pace));for(int k=1;k<=n;k++)way.add(new float[]{last[0]+(p[0]-last[0])*k/n,last[1]+(p[1]-last[1])*k/n});}
            last=p;
        }
        // Every point carries the time it was meant for, as a touch screen reports its scans: when the injection itself runs
        // late, the swipe the keyboard sees is still an even one (uneven gaps alone changed a close reading).
        String before=value();long down=SystemClock.uptimeMillis();
        for(int i=0;i<=way.size();i++){
            float[] p=way.get(Math.min(i,way.size()-1));long at=down+i*8L,wait=at-SystemClock.uptimeMillis();
            if(wait>0)SystemClock.sleep(wait);
            MotionEvent event=MotionEvent.obtain(down,at,i==0?MotionEvent.ACTION_DOWN:i==way.size()?MotionEvent.ACTION_UP:MotionEvent.ACTION_MOVE,p[0],p[1],0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);ui.injectInputEvent(event,true);event.recycle();
        }
        // From the finger lifting to the word standing in the field, as the test sees it (a few milliseconds coarse).
        long up=SystemClock.uptimeMillis();
        while(SystemClock.uptimeMillis()-up<450){if(!value().equals(before)){swipeAnswers.add(SystemClock.uptimeMillis()-up);break;}SystemClock.sleep(4);}
        SystemClock.sleep(Math.max(150,450-(SystemClock.uptimeMillis()-up)));
    }
    final List<Long> swipeAnswers=new ArrayList<>();
    List<String> offered(){List<String> out=new ArrayList<>();for(String k:keys().keySet())if(k.startsWith("Suggest "))out.add(k.substring(8));return out;}
    /**
     * Swipe typing with the switch on (AppChecks swipe-on before this study): clean swipes through the key centres write
     * their words with spaces and capitals, the strip offers other readings and a tap replaces the word, Delete takes a
     * swiped word back whole, typing and swiping mix, and a password field does not swipe.
     */
    JSONObject swipeTyping()throws Exception{
        JSONObject result=new JSONObject();
        field("",TEXT,0);find("h",false);ui.waitForIdle(250,5000);SystemClock.sleep(1500);   // the swipe model loads with the field
        for(String w:new String[]{"das","ist","sehr","gut"})swipe(w);
        equal("Das ist sehr gut ");mark("swiped sentence with spaces and capitals");
        tap("Period");equal("Das ist sehr gut. ");mark("punctuation takes the place of the swiped word's space");
        // Which word the model reads for the clean line over "heute" is reported (after_period); what follows holds for any word.
        String lead="Das ist sehr gut. ";swipe("heute");String first=value(),word=first.startsWith(lead)&&first.endsWith(" ")?first.substring(lead.length(),first.length()-1):"";
        if(word.isEmpty()||word.contains(" ")||!Character.isUpperCase(word.charAt(0)))throw new AssertionError("Swipe after a period: "+first);
        result.put("after_period",word).put("after_period_right",word.equals("Heute"));mark("a swipe after a period writes one word with a capital and a space");
        List<String> others=offered();
        if(others.isEmpty()||others.contains(word))throw new AssertionError("Strip after a swipe: "+others);
        result.put("readings",new JSONArray(others));
        tap("Suggest "+others.get(0));equal(lead+others.get(0)+" ");mark("a reading from the strip replaces the swiped word");
        if(!offered().contains(word))throw new AssertionError("First reading no longer offered: "+offered());
        tap("Suggest "+word);equal(first);
        tap("Delete");equal(lead);mark("Delete takes the swiped word back whole");
        swipe("heute");String again=value();
        if(again.equals(first)||again.equals(lead))throw new AssertionError("Same swipe after Delete: "+again);
        tap("Delete");equal("Das ist sehr gut. ");mark("the same swipe brings the next reading");
        type("und");swipe("gut");equal("Das ist sehr gut. Und gut ");mark("a typed word is closed as typed before the swipe");
        type("so");tap("Space");equal("Das ist sehr gut. Und gut so ");mark("typing goes on after a swipe");
        field("Sag bitte",TEXT,0);runOnMainSync(()->host.editor.setSelection(3));SystemClock.sleep(400);
        swipe("das");equal("Sag das bitte");tap("Delete");equal("Sag bitte");mark("between two words the space that was there stays");
        // Where the middle row is shorter, fingers often land in the margin beside its first key (3 of 304 real swipes did).
        field("",TEXT,0);find("h",false);Rect edge=keys().get("a");
        if(edge!=null&&edge.left>=edge.width()*.4f){
            swipe("auch",.3f);String got=value().trim();
            if(got.isEmpty()||got.contains(" "))throw new AssertionError("Swipe from beside a: "+value());
            result.put("beside_a",got).put("beside_a_right",got.equals("Auch"));mark("a swipe may begin in the margin beside a");
        }else result.put("beside_a","no margin");
        field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);find("h",false);
        swipe("test");equal("");mark("a password field does not swipe");
        // Clean swipes of common words, one per fresh field: reported, not required (the model's reading is measured on real traces elsewhere).
        String[] words={"heute","morgen","vielleicht","danke","wirklich","zusammen","natürlich","schön","können","immer",
            "today","tomorrow","because","really","together","thanks","people","always","something","important"};
        JSONArray missed=new JSONArray();int right=0;
        for(String w:words){
            field("",TEXT,0);find("h",false);swipe(w);String got=value().trim();
            if(got.equalsIgnoreCase(w))right++;else missed.put(w+" -> "+got);
        }
        result.put("clean_words",words.length).put("clean_words_right",right).put("clean_words_missed",missed);
        List<Long> ms=new ArrayList<>(swipeAnswers);Collections.sort(ms);
        if(!ms.isEmpty())result.put("answer_samples",ms.size()).put("answer_p50_ms",ms.get(ms.size()/2)).put("answer_p95_ms",ms.get(Math.min(ms.size()-1,(int)Math.ceil(ms.size()*.95)-1))).put("answer_max_ms",ms.get(ms.size()-1));
        return result.put("passed",passed);
    }
    /** Two fingers taking turns: each key goes down {@code step} ms after the last and lifts {@code step} ms after the next landed. */
    void rollover(List<Rect> path,int step){
        long down=SystemClock.uptimeMillis();Rect held=null;int heldId=0;
        for(int i=0;i<=path.size();i++){
            Rect next=i<path.size()?path.get(i):null;int nextId=1-heldId;
            // A doubled letter is typed by one finger twice: that finger lifts before it lands again.
            if(held!=null&&next==held){inject(down,MotionEvent.ACTION_UP,0,new int[]{heldId},held);SystemClock.sleep(step);held=null;down=SystemClock.uptimeMillis();}
            if(held==null){inject(down,MotionEvent.ACTION_DOWN,0,new int[]{nextId},next);}
            else if(next!=null){
                inject(down,MotionEvent.ACTION_POINTER_DOWN,1,new int[]{heldId,nextId},held,next);
                SystemClock.sleep(step);
                inject(down,MotionEvent.ACTION_POINTER_UP,0,new int[]{heldId,nextId},held,next);
            }else inject(down,MotionEvent.ACTION_UP,0,new int[]{heldId},held);
            if(next==null)break;
            held=next;heldId=nextId;SystemClock.sleep(step);
        }
    }
    private void inject(long down,int action,int index,int[] ids,Rect... at){
        MotionEvent.PointerProperties[] p=new MotionEvent.PointerProperties[ids.length];MotionEvent.PointerCoords[] c=new MotionEvent.PointerCoords[ids.length];
        for(int i=0;i<ids.length;i++){p[i]=new MotionEvent.PointerProperties();p[i].id=ids[i];p[i].toolType=MotionEvent.TOOL_TYPE_FINGER;
            c[i]=new MotionEvent.PointerCoords();c[i].x=at[i].centerX();c[i].y=at[i].centerY();c[i].pressure=1;c[i].size=1;}
        MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action|(index<<MotionEvent.ACTION_POINTER_INDEX_SHIFT),ids.length,p,c,0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
        try{ui.injectInputEvent(e,false);}finally{e.recycle();}
    }
    JSONObject speedTest()throws Exception{
        shell("dumpsys gfxinfo ink.satz.keyboard reset");
        String text="meet me am montag with sam tomorrow";Map<String,Rect> coords=keys();
        long start=System.nanoTime();for(char c:text.toCharArray()){touch(coords.get(c==' '?"Space":String.valueOf(c)),0);SystemClock.sleep(32);}
        equal("Meet me am montag with sam tomorrow");double elapsed=(System.nanoTime()-start)/1e6;
        field("Hallo ",TEXT,0);type("satzq");List<Double> delays=new ArrayList<>();coords=keys();
        for(int i=0;i<24;i++){
            start=System.nanoTime();touch(coords.get("a"),0);
            for(int j=0;!keys().containsKey("Suggest See you tomorrow");j++){if(j>80)throw new AssertionError("missing shortcut in latency test");SystemClock.sleep(3);}
            delays.add((System.nanoTime()-start)/1e6);
            touch(coords.get("Delete"),0);equal("Hallo satzq");
            for(int j=0;keys().containsKey("Suggest See you tomorrow");j++){if(j>80)throw new AssertionError("stale suggestion");SystemClock.sleep(3);}
        }
        String frames=shell("dumpsys gfxinfo ink.satz.keyboard");
        Collections.sort(delays);return new JSONObject().put("burst_correct",true).put("characters",text.length()).put("burst_ms",elapsed)
            .put("rendered_frames",number("Total frames rendered: (\\d+)",frames)).put("janky_frames",number("Janky frames: (\\d+)",frames)).put("frame_p95_ms",number("95th percentile: (\\d+)ms",frames))
            .put("touch_to_accessible_strip_samples",delays.size()).put("p50_ms",delays.get(11)).put("p95_ms",delays.get(22)).put("max_ms",delays.get(23));
    }
    JSONObject settingsSearch()throws Exception{
        ui.setRotation(UiAutomation.ROTATION_FREEZE_0);
        try{
            getTargetContext().startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP));
            AccessibilityNodeInfo search=null;
            for(int i=0;i<30&&search==null;i++){
                SystemClock.sleep(120);AccessibilityNodeInfo root=ui.getRootInActiveWindow();if(root==null)continue;
                for(AccessibilityNodeInfo node:root.findAccessibilityNodeInfosByText("Search settings"))if(node.isVisibleToUser()){search=node;break;}
            }
            if(search==null)throw new AssertionError("Android Settings search missing");Rect pos=new Rect();search.getBoundsInScreen(pos);touch(pos,0);
            for(int i=0;i<60;i++){AccessibilityNodeInfo window=ui.getRootInActiveWindow();
                if(window!=null&&"com.google.android.settings.intelligence".contentEquals(String.valueOf(window.getPackageName()))&&editableText(window)!=null)break;
                SystemClock.sleep(75);}
            SystemClock.sleep(750);
            if(gboardControl){SystemClock.sleep(1100);for(int[] xy:new int[][]{{162,1710},{972,1870},{108,1870},{756,2023}}){
                touch(new Rect(xy[0],xy[1],xy[0]+1,xy[1]+1),0);SystemClock.sleep(90);}
            }else{
                find("w",false);ui.waitForIdle(300,6000);if(hardwareControl){for(char ch:"wlan".toCharArray()){sendStringSync(String.valueOf(ch));SystemClock.sleep(90);}}else type("wlan");
            }
            verifyExternalText("wlan");SystemClock.sleep(600);verifyExternalText("wlan");ui.setRotation(UiAutomation.ROTATION_FREEZE_90);SystemClock.sleep(1100);
            if(Build.VERSION.SDK_INT>=33)ui.clearCache();AccessibilityNodeInfo root=ui.getRootInActiveWindow();
            String rotated=editableText(root);if(rotated==null)throw new AssertionError("Lost editor");
            JSONObject result=new JSONObject().put("application","Android Settings search").put("portrait_query","wlan").put("restored_query",rotated)
                .put("rotation_preserved_query","wlan".equalsIgnoreCase(rotated));
            if(gboardControl)return result.put("keyboard","Preinstalled Gboard");
            if(!keys().containsKey("Space")&&root!=null){for(AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByText(rotated)){
                if(n.isEditable()){n.getBoundsInScreen(pos);touch(pos,0);break;}}}
            find("Space",false);ui.waitForIdle(300,6000);tap("Space");type("test");verifyExternalText(rotated+" test");
            return result.put("keyboard",hardwareControl?"Hardware control and Satz":"Satz").put("landscape_typing",true);
        }finally{ui.setRotation(UiAutomation.ROTATION_FREEZE_0);ui.setRotation(UiAutomation.ROTATION_UNFREEZE);}
    }
    void verifyExternalText(String value){
        for(int i=0;i<22;i++){
            if(Build.VERSION.SDK_INT>=33)ui.clearCache();AccessibilityNodeInfo root=ui.getRootInActiveWindow();
            if(root!=null)for(AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByText(value))
                if(n.isEditable()&&value.equalsIgnoreCase(String.valueOf(n.getText())))return;
            SystemClock.sleep(75);
        }
        AccessibilityNodeInfo root=ui.getRootInActiveWindow();
        throw new AssertionError("External editor expected "+value+"; current editable "+editableText(root));
    }
    String editableText(AccessibilityNodeInfo root){
        if(root==null)return null;if(root.isEditable())return String.valueOf(root.getText());
        for(int i=0;i<root.getChildCount();i++){String child=editableText(root.getChild(i));if(child!=null)return child;}return null;
    }
    JSONObject touchHistogram(boolean enabled)throws Exception{
        field("Test ",TEXT,0);
        String input="hello ".repeat(enabled?15:2)+"h";
        type(input);equal("Test "+input);
        mark("literal letters from separate app");
        if(enabled){
            field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);
            type("zebra x");equal("zebra x");mark("password");
            field("",TEXT,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
            type("zebra x");equal("zebra x");mark("editor-requested privacy");
            field("",TEXT,0);
            tool("Private");type("zebra x");equal("zebra x");tool("Private");mark("keyboard private mode");
            field("",TEXT,0);
            press("u",800);tap("Space");type("x");equal("ü x");mark("held alternate");
            field("",InputType.TYPE_CLASS_NUMBER,0);
            type("427");equal("427");mark("numeric editor");
        }
        runOnMainSync(host::finish);
        SystemClock.sleep(500);
        return new JSONObject().put("passed",passed);
    }
    /** True if most pixels of the area above a key are not background: the preview fills it, letters of the row above alone do not. */
    private boolean bubbleAbove(Rect key){
        android.graphics.Bitmap shot=ui.takeScreenshot();
        try{
            int lit=0,all=0,h=key.height();
            for(int y=key.top-h*9/10;y<key.top-h/10;y+=3)for(int x=key.left+key.width()/8;x<key.right-key.width()/8;x+=3){
                int c=shot.getPixel(x,y);all++;if(android.graphics.Color.red(c)+android.graphics.Color.green(c)+android.graphics.Color.blue(c)>75)lit++;
            }
            return lit>all*8/10;
        }finally{shot.recycle();}
    }
    private boolean bubbleSoon(Rect key){
        for(int i=0;i<8;i++){if(bubbleAbove(key))return true;SystemClock.sleep(40);}return false;
    }
    private boolean bubbleGone(Rect key){
        for(int i=0;i<8;i++){if(!bubbleAbove(key))return true;SystemClock.sleep(40);}return false;
    }
    /** The letter's shape above this key (bright pixels), read once the preview has settled. Its window is not in the accessibility tree. */
    private String letterAbove(Rect key){
        SystemClock.sleep(250);android.graphics.Bitmap shot=ui.takeScreenshot();StringBuilder mask=new StringBuilder();
        try{
            for(int y=key.top-key.height();y<key.top;y+=2)for(int x=key.left+key.width()/8;x<key.right-key.width()/8;x+=2)
                mask.append(android.graphics.Color.green(shot.getPixel(x,y))>150?'1':'0');
        }finally{shot.recycle();}
        return mask.toString();
    }
    private int popups()throws Exception{
        String report=shell("dumpsys window windows");int n=0;
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("Window #\\d+ Window\\{\\S+ u\\d+ PopupWindow:").matcher(report);while(m.find())n++;return n;
    }
    /** Key preview (setting keyPreview): press, release, press the next key. On: the empty window already stands when the field opens
     *  (a window added on the first press came too late for a quick tap, 0.8.4, and so did one added again after a pause, 07.12.2026),
     *  the letter stands above each pressed key, a release hides it, and the window stays while the keyboard is open. Off: nothing appears. */
    JSONObject keyPreview(boolean shown,int type)throws Exception{
        field("Test ",type,0);EverydayChecks gesture=new EverydayChecks(this);
        Rect s=bounds("s"),g=bounds("g");JSONObject seen=new JSONObject();
        SystemClock.sleep(400);int ready=popups();
        long down=SystemClock.uptimeMillis();gesture.event(down,MotionEvent.ACTION_DOWN,s.centerX(),s.centerY());
        boolean first=bubbleSoon(s);String firstLetter=letterAbove(s);
        gesture.event(down,MotionEvent.ACTION_UP,s.centerX(),s.centerY());
        boolean cleared=bubbleGone(s);int kept=popups();
        down=SystemClock.uptimeMillis();gesture.event(down,MotionEvent.ACTION_DOWN,g.centerX(),g.centerY());
        boolean second=bubbleSoon(g),moved=!bubbleAbove(s);String secondLetter=letterAbove(g);
        gesture.event(down,MotionEvent.ACTION_UP,g.centerX(),g.centerY());
        boolean empty=bubbleGone(g);
        down=SystemClock.uptimeMillis();gesture.event(down,MotionEvent.ACTION_DOWN,s.centerX(),s.centerY());
        boolean third=bubbleSoon(s);String thirdLetter=letterAbove(s);
        gesture.event(down,MotionEvent.ACTION_UP,s.centerX(),s.centerY());SystemClock.sleep(2800);int left=popups();
        equal("Test sgs");
        // Same key, same letter shape; other key, other shape: a preview that kept an old letter would fail here.
        boolean letters=!shown||firstLetter.equals(thirdLetter)&&!firstLetter.equals(secondLetter);
        seen.put("expected",shown).put("window_before_first_press",ready).put("first",first).put("cleared_on_release",cleared).put("popups_after_release",kept)
            .put("second",second).put("only_above_second",moved).put("cleared_again",empty).put("third",third).put("letter_follows_key",letters).put("popups_after_pause",left);
        if(first!=shown||second!=shown||third!=shown||!letters||!cleared||!moved||!empty||ready!=(shown?1:0)||kept!=(shown?1:0)||left!=(shown?1:0))throw new AssertionError("Key preview "+seen);
        return seen;
    }
    private AccessibilityNodeInfo settingsText(String label){
        for(int i=0;i<30;i++){
            AccessibilityNodeInfo root=ui.getRootInActiveWindow();
            if(root!=null)for(AccessibilityNodeInfo node:root.findAccessibilityNodeInfosByText(label))
                if(label.contentEquals(node.getText()==null?"":node.getText()))return node;
            SystemClock.sleep(120);
        }
        throw new AssertionError("Missing settings text: "+label);
    }
    private void openSetting(String label){
        AccessibilityNodeInfo node=settingsText(label);
        while(node!=null&&!node.isClickable())node=node.getParent();
        if(node==null||!node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            throw new AssertionError("Could not open "+label);
    }
    /** Opens Personal Engine → Correction and expects the decision text (a Satz string resource, by name) and, for a decision, both words.
     *  The mark keeps its fixed English name, so results compare across languages. */
    private void inspectDecision(String expected,String mark){
        host.startActivity(new Intent().setClassName("ink.satz.keyboard","ink.satz.Settings"));
        openSetting(keyboardText("intel_engine"));openSetting(keyboardText("feature_correction"));settingsText(keyboardText(expected));
        if(!expected.equals("diag_none_title")){settingsText("isz");settingsText("ist");}
        mark(mark);
        for(int i=0;i<3;i++){sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);SystemClock.sleep(120);}
    }
    public void onStart(){
        Bundle out=new Bundle();
        try{
            ui=getUiAutomation();AccessibilityServiceInfo info=ui.getServiceInfo();info.flags|=AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;ui.setServiceInfo(info);
            if(outside){out.putString("result",settingsSearch().toString());finish(Activity.RESULT_OK,out);return;}
            Intent intent=new Intent(getTargetContext(),Fixture.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
            host=(Fixture)startActivitySync(intent);SystemClock.sleep(900);field("",TEXT,0);
            // Instrumenting the IME process can make Android rebind it after the next fixture opens.
            for(int i=0;i<6&&!keys().containsKey("h");i++)field("",TEXT,0);
            find("h",false);ui.waitForIdle(300,6000);
            if(study.equals("touch-histogram-off")||study.equals("touch-histogram-on")){
                out.putString("result",touchHistogram(study.endsWith("-on")).toString());
                finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("memory-typing")){
                // Typed twice in a note field, a suggestion chosen, a correction kept, one taken back, two protected fields.
                field("",TEXT,0);type("kobaltwiese kobaltwiese ende ");
                // A word left by a jump back into it is not confirmed: the next letter must not count it.
                field("",TEXT,0);type("kobaltwiese ");runOnMainSync(()->host.editor.setSelection(3));SystemClock.sleep(350);type("x");
                field("see you ",TEXT,0);type("tomo");tap(find("Suggest tomorrow",false));type("ok ");equal("see you tomorrow ok ");
                field("Das ",TEXT,0);type("isz ok ");equal("Das ist ok ");
                field("Das ",TEXT,0);type("isz ");equal("Das ist ");tap("Delete");equal("Das isz");type(" ok ");equal("Das isz ok ");
                field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);type("geheimfarn geheimfarn ende ");
                field("",TEXT,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);type("sperrlotus sperrlotus ende ");
                // A typo repaired with the cursor inside the word (moved there, Delete, moved one step, letter, moved out) is a repair.
                String revised="das ist wahrscheinlcih so ";field(revised,TEXT,0);
                runOnMainSync(()->host.editor.setSelection("das ist wahrscheinlc".length()));SystemClock.sleep(350);
                tap("Delete");equal("das ist wahrscheinlih so ");
                runOnMainSync(()->host.editor.setSelection("das ist wahrscheinli".length()));SystemClock.sleep(350);
                type("c");equal("das ist wahrscheinlich so ");
                runOnMainSync(()->host.editor.setSelection("das ist wahrscheinlich so ".length()));SystemClock.sleep(350);
                // Delete at the end of the word takes it up again as composing text; leaving it by a cursor move still counts.
                field("das ist vielleihct so ",TEXT,0);
                runOnMainSync(()->host.editor.setSelection("das ist vielleihct".length()));SystemClock.sleep(350);
                tap("Delete");tap("Delete");tap("Delete");type("cht");equal("das ist vielleicht so ");
                runOnMainSync(()->host.editor.setSelection("das ist vielleicht so ".length()));SystemClock.sleep(350);
                // Leaving the field with the cursor still inside the changed word ends the revision too.
                field("das ist sicherlcih so ",TEXT,0);
                runOnMainSync(()->host.editor.setSelection("das ist sicherlc".length()));SystemClock.sleep(350);
                tap("Delete");runOnMainSync(()->host.editor.setSelection("das ist sicherli".length()));SystemClock.sleep(350);
                type("c");equal("das ist sicherlich so ");
                field("",TEXT,0);SystemClock.sleep(1500); // Leaving the fields writes the memory.
                out.putString("result",new JSONObject().put("typed",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("activity-typing")){
                field("Mit ",TEXT,0);type("sufmerksanleit");tap(find("Suggest Aufmerksamkeit",false));
                field("Das ",TEXT,0);type("isz ");equal("Das ist ");tap("Delete");equal("Das isz");
                field("Das ",TEXT,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);type("isz ");tap("Delete");
                out.putString("result",new JSONObject().put("editor_actions",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("decision-diagnostics")){
                field("Das ",TEXT,0);type("isz ");equal("Das ist ");inspectDecision("diag_applied","Correction applied");
                // #286: a search or address field and the home screen on the way to the page keep the decision.
                field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,0);
                ui.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);SystemClock.sleep(1200);
                inspectDecision("diag_applied","Kept after app switch");
                field("Das ",TEXT,0);type("isz ");tap("Delete");equal("Das isz");inspectDecision("diag_reason_undone","You undid the correction.");
                field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);
                type("abc");inspectDecision("diag_none_title","No decision recorded yet");
                // A field that asks not to learn (incognito) still erases it.
                field("Das ",TEXT,0);type("isz ");equal("Das ist ");field("",TEXT,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
                inspectDecision("diag_none_title","Erased by incognito field");
                out.putString("result",new JSONObject().put("passed",passed).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("e2e-de")||study.equals("e2e-en")){out.putString("result",E2EChecks.run(this,study.substring(4)).toString());finish(Activity.RESULT_OK,out);return;}
            if(study.equals("web-editor")){browserTyping();out.putString("result",new JSONObject().put("passed",passed).toString());finish(Activity.RESULT_OK,out);return;}
            if(study.equals("touch-on")||study.equals("touch-off")){
                field("Das ",TEXT,0);type("is");border("z");equal(study.equals("touch-on")?"Das ist":"Das isz");
                field("Das ",TEXT,0);type("isz");equal("Das isz");
                field("Name ",TEXT,0);type("xq");border("z");equal("Name xqz");
                field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);type("is");border("z");equal("isz");
                out.putString("result",new JSONObject().put("mode",study).put("border_and_center",true).put("unknown_prefix",true)
                    .put("password_literal",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("sent-endings")){out.putString("result",PhoneChecks.sentEndings(this).toString());finish(Activity.RESULT_OK,out);return;}
            if(study.equals("personal-multi-repair")){
                field("Mit ",TEXT,0);type("sufmerksanleit ");equal("Mit sufmerksanleit ");
                field("Mit ",TEXT,0);type("sufmerksanleit");tap(find("Suggest Aufmerksamkeit",false));type("x");
                field("Mit ",TEXT,0);type("sufmerksanleit ");equal("Mit Aufmerksamkeit ");
                tap("Delete");equal("Mit sufmerksanleit");
                out.putString("result",new JSONObject().put("two_days_literal",true).put("third_day_selected",true)
                    .put("learned_on_space",true).put("undo",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("editor-switch-cue")){
                field("I need Prüfprotokoll. I ",TEXT,0);type("need ");
                tap(find("Suggest Prüfprotokoll",false));equal("I need Prüfprotokoll. I need Prüfprotokoll ");
                out.putString("result",new JSONObject().put("bilingual_repeat_accepted",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("fuzzy-repair")){
                field("Mit ",TEXT,0);
                type("sufmerksanleit");
                tap(find("Suggest Aufmerksamkeit",false));
                if(!value().trim().equals("Mit Aufmerksamkeit"))throw new AssertionError("Unexpected editor value: "+value());
                out.putString("result",new JSONObject().put("three_errors_first_letter",true).put("accepted_in_editor",true).toString());
                finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("missing-spaces")){
                // Next-word suggestion after a comma, and a replaced last word, each keep their spaces.
                field("Ich sage ",TEXT,0);type("hallo");tap("Comma");String next=find("Suggest ",true);tap(next);equal("Ich sage hallo, "+next.substring(8)+" ");
                field("Wir sehen ",TEXT,0);type("uns ");equal("Wir sehen uns ");tap("Delete");equal("Wir sehen uns");
                String other=find("Suggest ",true);tap(other);equal("Wir sehen "+other.substring(8)+" ");
                field("Wir sehen uns",TEXT,0);runOnMainSync(()->host.editor.setSelection(11));SystemClock.sleep(350);
                String revisit=find("Suggest ",true);tap(revisit);equal("Wir sehen "+revisit.substring(8)+" ");
                tap("Space");equal("Wir sehen "+revisit.substring(8)+" ");
                // After a sentence break the bar shows only personal starters, which a fresh profile may not have yet.
                field("Das war der ",TEXT,0);type("satz");tap("Period");SystemClock.sleep(400);String sentence="";
                for(String key:keys().keySet())if(key.startsWith("Suggest ")){sentence=key;break;}
                if(!sentence.isEmpty()){tap(sentence);String lead="Das war der satz. "+sentence.substring(8)+" ";equal(lead);tap("Space");equal(lead);}
                type("x");tap("Space");tap("Space");if(!value().endsWith("  "))throw new AssertionError("Typed spaces must not be swallowed: "+value());
                // Punctuation swaps with the space behind a word: one Satz wrote itself (chosen suggestion, automatic correction) or one typed
                // right after a word ("ist ." gives "ist. "). Space out of habit after a suggestion writes nothing and changes nothing;
                // Backspace and Space keep the space, and Delete right after the swap gives back the typed order.
                // Colon and semicolon never swap: they begin emoticons.
                field("Wir sehen ",TEXT,0);type("un");String glued=find("Suggest ",true);tap(glued);tap("Period");equal("Wir sehen "+glued.substring(8)+". ");
                field("Wir sehen ",TEXT,0);type("un");String habit=find("Suggest ",true);tap(habit);tap("Space");tap("Period");equal("Wir sehen "+habit.substring(8)+". ");
                field("Wir sehen ",TEXT,0);type("un");String kept=find("Suggest ",true);tap(kept);tap("Delete");tap("Space");tap("Period");equal("Wir sehen "+kept.substring(8)+" .");
                field("Das ",TEXT,0);type("isz ");equal("Das ist ");tap("Comma");equal("Das ist, ");
                field("Das ",TEXT,0);type("ist ");tap("Period");equal("Das ist. ");type("gut");equal("Das ist. Gut");
                field("Das ",TEXT,0);type("ist ");tap("Period");tap("Delete");equal("Das ist .");
                field("Wir sehen ",TEXT,0);type("un");String smiley=find("Suggest ",true);tap(smiley);tap("Symbols");tap(":");tap("Symbols");equal("Wir sehen "+smiley.substring(8)+" :");
                field("Wir sehen uns",TEXT,0);runOnMainSync(()->host.editor.setSelection(10,13));SystemClock.sleep(400);
                String marked=find("Suggest ",true);tap(marked);equal("Wir sehen "+marked.substring(8));
                out.putString("result",new JSONObject().put("after_comma",next.substring(8)).put("after_delete",other.substring(8))
                    .put("revisited_last_word",revisit.substring(8)).put("after_period",sentence.isEmpty()?"no suggestion shown":sentence.substring(8)).put("space_not_doubled",true)
                    .put("selected_word_no_space",true).put("punctuation_swaps_with_space",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("review-060")){
                field("Das kontingent reicht.",TEXT,0);
                runOnMainSync(()->host.editor.setSelection(7));SystemClock.sleep(300);
                tap(find("Suggest Kontingent",false));equal("Das Kontingent reicht.");
                tap("Space");equal("Das Kontingent reicht.");
                int[] pos={-1};runOnMainSync(()->pos[0]=host.editor.getSelectionEnd());
                if(pos[0]!="Das Kontingent ".length())throw new AssertionError("Cursor after existing Space "+pos[0]);
                field("Unser meetignx later.",TEXT,0);
                runOnMainSync(()->host.editor.setSelection("Unser meetignx".length()));SystemClock.sleep(300);
                tap("Delete");tap(find("Suggest meeting",false));equal("Unser meeting later.");
                runOnMainSync(()->pos[0]=host.editor.getSelectionEnd());
                if(pos[0]!="Unser meeting".length())throw new AssertionError("Cursor after repair "+pos[0]);
                field("Das ",TEXT,0);type("isz ");equal("Das ist ");tap("Delete");equal("Das isz");
                out.putString("result",new JSONObject().put("case_only_review",true).put("existing_separator",true)
                    .put("repair_after_delete",true).put("isz_space_and_undo",true).toString());
                finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("phrase-prefix")){
                String suggestion="Suggest Morgenprobe Nordanker";
                field("Die satzzeit ",TEXT,0);
                type("mo");find("Suggest Morgenprobe",false);find(suggestion,false);
                tap(suggestion);equal("Die satzzeit Morgenprobe Nordanker ");
                field("Die satzzeit ",TEXT,0);type("m");SystemClock.sleep(350);
                if(keys().containsKey(suggestion))throw new AssertionError("One-letter phrase");
                field("Fremder Kontext ",TEXT,0);type("mo");SystemClock.sleep(350);
                if(keys().containsKey(suggestion))throw new AssertionError("Wrong phrase context");
                field("Die satzzeit ",TEXT,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);type("mo");SystemClock.sleep(350);
                if(keys().containsKey(suggestion))throw new AssertionError("Personal phrase in protected field");
                out.putString("result",new JSONObject().put("prefix","mo").put("accepted","Morgenprobe Nordanker")
                    .put("single_word_also_visible",true).put("one_letter_other_context_and_private_excluded",true).toString());
                finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("key-preview-shown")||study.equals("key-preview-hidden")){
                out.putString("result",keyPreview(study.endsWith("-shown"),TEXT).toString());finish(Activity.RESULT_OK,out);return;
            }
            // Preview on: a field without suggestions (a search or address field) shows it too, a password field never does.
            if(study.equals("key-preview-search-shown")||study.equals("key-preview-password-hidden")){
                int type=study.contains("search")?InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS:InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;
                out.putString("result",keyPreview(study.endsWith("-shown"),type).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("text-actions")){
                // Actions for marked text (#320) and the learning pause (#323). Marked words get Abc/ABC/abc, quotes and brackets in the
                // strip; an action changes exactly the marking, Undo takes one action back per tap, a second tap on quotes takes them off.
                // A single marked word keeps its words, Tools leads to the actions. Password fields get none. Holding Private starts
                // the pause: the strip names its end; a tap on Private ends it. Fails (code 0) on any other result.
                field("Treffen wir uns morgen beim bahnhof?",TEXT,0);
                runOnMainSync(()->host.editor.setSelection(16,35));SystemClock.sleep(450);
                tap("Text upper");equal("Treffen wir uns MORGEN BEIM BAHNHOF?");
                tap("Text quotes");equal("Treffen wir uns „MORGEN BEIM BAHNHOF“?");
                // Undo takes the actions back one at a time and stays for the next tap (maintainer, 2026-12-11).
                tap("Undo text action");equal("Treffen wir uns MORGEN BEIM BAHNHOF?");
                tap("Undo text action");equal("Treffen wir uns morgen beim bahnhof?");
                tap("Text title");equal("Treffen wir uns Morgen Beim Bahnhof?");
                tap("Text parens");equal("Treffen wir uns (Morgen Beim Bahnhof)?");tap("Text parens");equal("Treffen wir uns Morgen Beim Bahnhof?");
                runOnMainSync(()->{if(host.editor.getSelectionStart()!=16||host.editor.getSelectionEnd()!=35)throw new AssertionError("Marking not kept");});
                mark("marked words: case, quotes, brackets, undo");
                field("Treffen wir uns morgen beim bahnhof?",TEXT,0);
                runOnMainSync(()->host.editor.setSelection(28,35));SystemClock.sleep(450);
                find("Suggest ",true);if(keys().containsKey("Text upper"))throw new AssertionError("Actions in place of the words of a marked word");
                tap("Tools");tap("Text upper");equal("Treffen wir uns morgen beim BAHNHOF?");mark("single word keeps its words, Tools leads to actions");
                field("geheim123",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);
                runOnMainSync(()->host.editor.setSelection(0,9));SystemClock.sleep(450);
                if(keys().keySet().stream().anyMatch(k->k.startsWith("Text ")))throw new AssertionError("Actions in a password field");mark("no actions in a password field");
                field("",TEXT,0);
                String pause=keyboardText("kb_hint_learn_pause");pause=pause.substring(0,pause.indexOf("%1$s")).trim();
                if(!keys().containsKey("Private"))tap("Tools");press("Private",900);
                boolean seen=false;for(int i=0;i<36&&!seen;i++){if(Build.VERSION.SDK_INT>=33)ui.clearCache();
                    for(AccessibilityWindowInfo w:ui.getWindows())if(w.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD&&startsWith(w.getRoot(),pause))seen=true;if(!seen)SystemClock.sleep(70);}
                if(!seen)throw new AssertionError("No pause end in the strip");
                type("zebra");equal("zebra");mark("holding Private pauses learning with its end in the strip");
                tool("Private");privateHint(false);mark("a tap on Private ends the pause");
                out.putString("result",new JSONObject().put("passed",passed).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("selected-word")){
                for(boolean relative:new boolean[]{false,true}){
                    runOnMainSync(()->host.relativeOnly=relative);
                    field("Unser meetign, later.",TEXT,0);
                    runOnMainSync(()->host.editor.setSelection(6,13));SystemClock.sleep(350);
                    tap(find("Suggest meeting",false));equal("Unser meeting, later.");
                    runOnMainSync(()->{if(host.editor.getSelectionStart()!=13||host.editor.getSelectionEnd()!=13)
                        throw new AssertionError("Cursor after selected word replacement");});
                    runOnMainSync(()->host.editor.setSelection(7,11));SystemClock.sleep(400);
                    for(String key:keys().keySet())if(key.startsWith("Suggest "))throw new AssertionError("Partial selection offered "+key);
                    runOnMainSync(()->host.editor.setSelection(0,13));SystemClock.sleep(400);
                    for(String key:keys().keySet())if(key.startsWith("Suggest "))throw new AssertionError("Phrase selection offered "+key);
                }
                out.putString("result",new JSONObject().put("native_and_relative_selection",true).put("punctuation_and_cursor",true)
                    .put("partial_and_phrase_excluded",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("relative-editor")){
                runOnMainSync(()->host.relativeOnly=true);
                JSONArray comparison=new JSONArray();
                for(String[] example:new String[][]{{"greg couch ","wi","be","will"},{"great ","compute","repair","computer"},
                        {"go ahead and ","forwar","to","forward"},{"die christen dürften sich nicht ","dar","beschränken","darauf"}}){
                    JSONObject row=new JSONObject();
                    for(String boundary:new String[]{". "," "}){
                        field(example[0]+example[1]+boundary+example[2],TEXT,0);
                        runOnMainSync(()->host.editor.setSelection(example[0].length()+1));SystemClock.sleep(600);
                        find("Suggest ",true);
                        JSONArray order=new JSONArray();
                        for(String key:keys().keySet())if(key.startsWith("Suggest "))order.put(key.substring(8));
                        row.put(boundary.equals(" ")?"following":"sentence_break",order);
                    }
                    comparison.put(row.put("target",example[3]));
                }
                boolean promoted=false;
                for(int i=0;i<comparison.length();i++){
                    JSONObject row=comparison.getJSONObject(i);
                    String target=row.getString("target");
                    if(target.equalsIgnoreCase(row.getJSONArray("following").optString(0))
                            &&!target.equalsIgnoreCase(row.getJSONArray("sentence_break").optString(0)))promoted=true;
                }
                if(!promoted)throw new AssertionError("No following-word promotion in the editor: "+comparison);
                field("Unser meetign, later.",TEXT,0);
                runOnMainSync(()->host.editor.setSelection(8));SystemClock.sleep(300);
                tap(find("Suggest meeting",false));equal("Unser meeting, later.");
                int[] selection={-1};runOnMainSync(()->selection[0]=host.editor.getSelectionEnd());
                if(selection[0]!=13)throw new AssertionError("cursor after replacement "+selection[0]);
                field("das is weiter",TEXT,0);
                runOnMainSync(()->host.editor.setSelection(6));SystemClock.sleep(250);
                type("z ");equal("das ist weiter");
                tap("Delete");equal("das isz weiter");
                out.putString("result",new JSONObject().put("relative_queries_only",true).put("following_word_rank",comparison).put("replacement_and_cursor",true)
                    .put("space_after_edit_and_undo",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("voice-gestures")){
                field("vorher nachher",TEXT,0);
                Rect before=keys().get(find("h",false));
                tap("Microphone");find("Recording audio",false);
                if(!before.equals(keys().get("h")))throw new AssertionError("Keyboard moved during recording");
                tap("Cancel dictation");equal("vorher nachher");
                Rect mic=keys().get(find("Microphone",false));EverydayChecks gesture=new EverydayChecks(this);
                long down=SystemClock.uptimeMillis();int x=mic.centerX(),y=mic.centerY();
                // Hold and slide were removed in 0.7.10: a long press is a tap, it starts recording and releasing does not end it.
                gesture.event(down,MotionEvent.ACTION_DOWN,x,y);SystemClock.sleep(850);
                if(keys().containsKey("Finish recording"))throw new AssertionError("holding started recording before release");
                gesture.event(down,MotionEvent.ACTION_UP,x,y);
                SystemClock.sleep(300);find("Recording audio",false);find("Finish recording",false);tap("Cancel dictation");equal("vorher nachher");
                tap("Microphone");find("Recording audio",false);field("anderes Feld",TEXT,0);
                find("Microphone",false);equal("anderes Feld");
                tap("Microphone");find("Retry dictation here",false);
                tap("Cancel dictation");tap("Keep audio");find("Retry dictation here",false);
                tap("Cancel dictation");tap("Discard recording");equal("anderes Feld");
                field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);
                if(keys().containsKey("Microphone"))throw new AssertionError("microphone offered in password");
                out.putString("result",new JSONObject().put("tap_cancel_preserves_text",true).put("long_press_is_tap",true)
                    .put("editor_restart_cancels",true).put("password_excluded",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("voice-public")||study.equals("voice-retry")){
                // The host driver streams public PCM into the dedicated emulator's virtual microphone.
                field("Anfang Ende",TEXT,0);
                runOnMainSync(()->host.editor.setSelection(7));SystemClock.sleep(350);
                java.io.File dir=host.getExternalFilesDir(null);
                java.io.File ready=new java.io.File(dir,"voice-ready"),done=new java.io.File(dir,"voice-done");
                if(done.exists()&&!done.delete())throw new AssertionError("Previous audio marker");
                tap("Microphone");
                if(study.equals("voice-public")){find("Recording audio",false);ready.createNewFile();}
                else {
                    runOnMainSync(()->host.editor.setFilters(new android.text.InputFilter[]{(source,start,end,dest,dstart,dend)->""}));
                    tap("Retry dictation here");
                    long until=SystemClock.uptimeMillis()+140000;
                    while(!keys().containsKey("Retry dictation here")&&SystemClock.uptimeMillis()<until)SystemClock.sleep(350);
                    find("Retry dictation here",false);equal("Anfang Ende");
                    runOnMainSync(()->host.editor.setFilters(new android.text.InputFilter[0]));
                    // The unverified attempt leaves its insertion marker, so a retry asks before inserting again.
                    tap("Retry dictation here");tap("Confirm retry");
                }
                try{
                    long until=SystemClock.uptimeMillis()+90000;
                    if(study.equals("voice-public")){
                    while(!done.exists()&&SystemClock.uptimeMillis()<until)SystemClock.sleep(100);
                    if(!done.exists())throw new AssertionError("No public audio supplied");
                    tap("Finish recording");
                    }
                    until=SystemClock.uptimeMillis()+140000;
                    while(value().equals("Anfang Ende")&&SystemClock.uptimeMillis()<until)SystemClock.sleep(200);
                    String text=value(),lower=text.toLowerCase(Locale.ROOT);
                    if(!text.startsWith("Anfang ")||!text.endsWith(" Ende")||!lower.contains("wurst")||!lower.contains("country"))
                        throw new AssertionError("Unexpected public transcript in editor: "+text);
                    int[] cursor={-1};runOnMainSync(()->cursor[0]=host.editor.getSelectionEnd());
                    if(cursor[0]!=text.length()-4)throw new AssertionError("Wrong final cursor "+cursor[0]);
                    out.putString("result",new JSONObject().put("automatic_insert",true).put("retried_filtered_insertion",study.equals("voice-retry"))
                        .put("cursor",cursor[0]).put("editor",text).toString());
                }finally{ready.delete();done.delete();}
                finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("accepted-context")){out.putString("result",PhoneChecks.acceptedContext(this).toString());finish(Activity.RESULT_OK,out);return;}
            if(study.equals("repair-touch")){out.putString("result",PhoneChecks.repairs(this).toString());finish(Activity.RESULT_OK,out);return;}
            if(study.equals("phone-feedback")){out.putString("result",PhoneChecks.run(this).toString());finish(Activity.RESULT_OK,out);return;}
            if(study.equals("chrome")){out.putString("result",PhoneChecks.chrome(this).toString());finish(Activity.RESULT_OK,out);return;}
            if(study.startsWith("everyday")){out.putString("result",(study.equals("everyday-options")?new EverydayChecks(this).options():new EverydayChecks(this).run(study.equals("everyday-reload"))).toString());finish(Activity.RESULT_OK,out);return;}
            if(study.equals("sentence-capital")){
                // Capital only after a sentence end and its space (#177); a new line also starts a sentence.
                field("Seite ",TEXT,0);type("www");tap("Period");type("google");tap("Period");type("de");equal("Seite www.google.de");
                field("Das ist ",TEXT,0);type("gut");tap("Period");type("und");equal("Das ist gut.und");
                field("Das ist ",TEXT,0);type("gut");tap("Period");tap("Space");type("und");equal("Das ist gut. Und");
                out.putString("result",new JSONObject().put("no_capital_after_bare_period",true).put("capital_after_period_and_space",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(study.equals("compound-umlaut")){
                // Missing umlauts in a compound the lexicon lacks (#262): a word begun with Shift mid-sentence gets its umlauts at Space,
                // Backspace right after gives back the letters as typed, a correct unknown compound stays as typed. At a sentence start (automatic
                // capital, no Shift) the rule does not apply; the earlier space correction already writes Gemüsesuppe there, before and after #262.
                // Records every field text, so the same test runs against a build before the rule; fails (code 0) on any other text.
                // The sentence start runs first: Backspace after a replacement records a declined correction, which would rest the word.
                String[][] cases={
                    {"f_sentence_start","","gemusesuppe","Gemüsesuppe "},
                    {"a_gemuesesuppe","Es gibt heute ","gemusesuppe","Es gibt heute Gemüsesuppe "},
                    {"e_backspace_undo",null,null,"Es gibt heute Gemusesuppe"},
                    {"b_wassermuehle","Wir besuchen die alte ","wassermuhle","Wir besuchen die alte Wassermühle "},
                    {"c_gefuehlsausbruch","Das war ein ","gefuhlsausbruch","Das war ein Gefühlsausbruch "},
                    {"d_katzenbaum","Der ","katzenbaum","Der Katzenbaum "}};
                JSONObject result=new JSONObject();boolean all=true;
                for(String[] c:cases){
                    if(c[1]!=null){field(c[1],TEXT,0);find("Space",false);ui.waitForIdle(250,5000);if(!c[1].isEmpty())tap("Shift");type(c[2]);tap("Space");}
                    else tap("Delete");
                    String got=value();for(int i=0;i<16&&!c[3].equals(got);i++){SystemClock.sleep(25);got=value();}
                    boolean ok=c[3].equals(got);all&=ok;
                    result.put(c[0],new JSONObject().put("typed",c[1]==null?"Backspace":(c[1].isEmpty()?"":"Shift+")+c[2]+" Space").put("expected",c[3]).put("text",got).put("ok",ok));
                }
                out.putString("result",result.put("passed",all).toString());finish(all?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);return;
            }
            if(study.equals("swipe-typing")){out.putString("result",swipeTyping().toString());finish(Activity.RESULT_OK,out);return;}
            if(study.equals("shift-gate")){
                // The Space decision of its own for words begun with Shift mid-sentence (ShiftGate, PR #275): heavier slips on a German noun are
                // repaired at Space (before the change they stayed as typed, replay on key centres), Backspace right after gives back the letters
                // as typed, and unknown names typed correctly and a genitive s stay. Records every field text; fails (code 0) on any other text.
                // The undo runs last: Backspace after a replacement records a declined correction, which would rest the word.
                String[][] cases={
                    {"a_swap_and_slip","Sie fragt nach dem ","formluat","Sie fragt nach dem Formular "},
                    {"b_two_slips","Wir reden morgen über die ","unterlahem","Wir reden morgen über die Unterlagen "},
                    {"c_three_letters_off","Hast du schon die ","fotsrre","Hast du schon die Gitarre "},
                    {"d_swap_and_slip","Ich denke an den ","kalvoer","Ich denke an den Klavier "},
                    {"e_unknown_name","Wir fahren nach ","ocracoke","Wir fahren nach Ocracoke "},
                    {"f_unknown_name","Sie heißt ","mirela","Sie heißt Mirela "},
                    {"g_genitive_s","Das ist ","wolfgangs","Das ist Wolfgangs "},
                    {"h_ausweis","Ich denke an den ","ausqesi","Ich denke an den Ausweis "},
                    {"i_backspace_undo",null,null,"Ich denke an den Ausqesi"}};
                JSONObject result=new JSONObject();boolean all=true;
                for(String[] c:cases){
                    if(c[1]!=null){field(c[1],TEXT,0);find("Space",false);ui.waitForIdle(250,5000);tap("Shift");type(c[2]);tap("Space");}
                    else tap("Delete");
                    String got=value();for(int i=0;i<16&&!c[3].equals(got);i++){SystemClock.sleep(25);got=value();}
                    boolean ok=c[3].equals(got);all&=ok;
                    result.put(c[0],new JSONObject().put("typed",c[1]==null?"Backspace":"Shift+"+c[2]+" Space").put("expected",c[3]).put("text",got).put("ok",ok));
                }
                out.putString("result",result.put("passed",all).toString());finish(all?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);return;
            }
            if(study.equals("mark-correction")){
                // Correction before punctuation (#179): a mark typed right behind a word does what Space does to it and takes the place of
                // the space; the next sentence starts as usual; a name the lexicon lacks, a correct word and "www.example.org" stay; a letter
                // right behind a full stop takes a replacement before it back (idealo.de, by letters alone "ideal."); Delete
                // right after gives back the letters as typed without the mark, and the mark typed again leaves them. Records every field
                // text; fails (code 0) on any other text. The undo runs last: it records a declined correction, which would rest the word.
                // Keys: P Period, C Comma, Q "?" on the symbol layer, S Space, D Delete, ^ Shift before the next letter; letters as typed.
                String[][] cases={
                    {"a_period","Ich habe heute ","nciht P","Ich habe heute nicht."},
                    {"b_comma","Wir sehen uns ","mprgen C","Wir sehen uns morgen,"},
                    {"c_question_mark_shift","Hast du noch eine ","^fraeg Q","Hast du noch eine Frage?"},
                    {"d_period_shift","Das ist ein ","^prblem P","Das ist ein Problem."},
                    {"e_next_sentence","Ich habe heute ","nciht P S das","Ich habe heute nicht. Das"},
                    {"f_unknown_name","Wir fahren nach ","^ocracoke P","Wir fahren nach Ocracoke."},
                    {"g_correct_word","Das ist ","gut P","Das ist gut."},
                    {"h_web_address","Siehe ","www P example P org","Siehe www.example.org"},
                    {"h2_shop_address","Siehe ","idealo P de","Siehe idealo.de"},
                    {"i_space_then_period","Ich habe heute ","nciht S P","Ich habe heute nicht. "},
                    {"j_corrected","Ich komme ","morgne P","Ich komme morgen."},
                    {"k_delete_gives_back",null,"D","Ich komme morgne"},
                    {"l_mark_again_stays",null,"P","Ich komme morgne."}};
                JSONObject result=new JSONObject();boolean all=true;
                for(String[] c:cases){
                    if(c[1]!=null){field(c[1],TEXT,0);find("Space",false);ui.waitForIdle(250,5000);}
                    for(String key:c[2].split(" ")){
                        if(key.equals("P"))tap("Period");else if(key.equals("C"))tap("Comma");else if(key.equals("S"))tap("Space");else if(key.equals("D"))tap("Delete");
                        else if(key.equals("Q")){tap("Symbols");tap("?");tap("Symbols");}
                        else if(key.startsWith("^")){tap("Shift");type(key.substring(1));}
                        else type(key);
                    }
                    String got=value();for(int i=0;i<16&&!c[3].equals(got);i++){SystemClock.sleep(25);got=value();}
                    boolean ok=c[3].equals(got);all&=ok;
                    result.put(c[0],new JSONObject().put("typed",(c[1]==null?"":c[1]+"| ")+c[2]).put("expected",c[3]).put("text",got).put("ok",ok));
                }
                out.putString("result",result.put("passed",all).toString());finish(all?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);return;
            }
            if(study.equals("compound-parts")){
                // Compounds read from lexicon parts (CompoundGate, docs/research/komposita-korrektur.md): a word begun with Shift
                // mid-sentence that the lexicon lacks is read from its taps as word + linking element + lexicon noun and replaced at Space;
                // Backspace right after gives back the letters as typed. A correct unknown compound, a typed final s, a missing linking s
                // alone, a word typed without Shift and a sentence start stay. Cases were checked by replay on key centres. Records every
                // field text and how long the field took to change after Space (ms, emulator time incl. the editor round trip, for a paired
                // comparison against a build before the rule), so the same test runs on that build; fails (code 0) on any other text.
                // The undo runs right after the first replacement: it records a declined correction, so that word is not used again.
                // "^" before the letters means Shift; "D" is Delete.
                String[][] cases={
                    {"a_kundentermin","Der nächste ","^kundentermim","Der nächste Kundentermin "},
                    {"b_backspace_undo",null,"D","Der nächste Kundentermim"},
                    {"c_hausaufgabenhilfe","Ich brauche ","^hausaufgabenhilge","Ich brauche Hausaufgabenhilfe "},
                    {"d_zahnarzttermin","Morgen ist mein ","^zahnarzttermun","Morgen ist mein Zahnarzttermin "},
                    {"e_versicherungsnummer","Bitte nenne mir deine ","^versicherungsnummwr","Bitte nenne mir deine Versicherungsnummer "},
                    {"f_wohnungsbesichtigung","Morgen ist die ","^wohnungsbesichtigunf","Morgen ist die Wohnungsbesichtigung "},
                    {"g_letter_missing","Das steht im ","^verfassungsrtikel","Das steht im Verfassungsartikel "},
                    {"h_correct_unknown","Der ","^katzenbaum","Der Katzenbaum "},
                    {"i_correct_unknown","Im ","^fahrradkeller","Im Fahrradkeller "},
                    {"j_name","Wir fahren mit ","^transwestern","Wir fahren mit Transwestern "},
                    {"k_final_s_stays","Der nächste ","^kundentermins","Der nächste Kundentermins "},
                    {"l_linking_s_only","Morgen ist die ","^wohnungbesichtigung","Morgen ist die Wohnungbesichtigung "},
                    {"m_no_shift","Ich brauche ","hausaufgabenhilge","Ich brauche hausaufgabenhilge "},
                    {"n_sentence_start","","hausaufgabenhilge","Hausaufgabenhilge "}};
                JSONObject result=new JSONObject();boolean all=true;JSONArray settle=new JSONArray();
                for(String[] c:cases){
                    long ms=-1;
                    if(c[1]!=null){
                        field(c[1],TEXT,0);find("Space",false);ui.waitForIdle(250,5000);
                        String word=c[2];if(word.startsWith("^")){tap("Shift");word=word.substring(1);}
                        type(word);ui.waitForIdle(150,3000);
                        Rect space=bounds("Space");String before=value();long start=SystemClock.uptimeMillis();touch(space,0);
                        String now=value();while(now.equals(before)&&SystemClock.uptimeMillis()-start<3000){SystemClock.sleep(2);now=value();}
                        ms=SystemClock.uptimeMillis()-start;if(!now.equals(before))settle.put(ms);
                        SystemClock.sleep(170);
                    }else tap("Delete");
                    String got=value();for(int i=0;i<16&&!c[3].equals(got);i++){SystemClock.sleep(25);got=value();}
                    boolean ok=c[3].equals(got);all&=ok;
                    JSONObject row=new JSONObject().put("typed",c[1]==null?"Backspace":(c[2].startsWith("^")?"Shift+"+c[2].substring(1):c[2])+" Space")
                        .put("expected",c[3]).put("text",got).put("ok",ok);
                    if(ms>=0)row.put("space_ms",ms);
                    result.put(c[0],row);
                }
                out.putString("result",result.put("space_ms_all",settle).put("passed",all).toString());finish(all?Activity.RESULT_OK:Activity.RESULT_CANCELED,out);return;
            }
            if(study.equals("fast-typing")){out.putString("result",fastTyping().toString());finish(Activity.RESULT_OK,out);return;}
            if(speed){out.putString("result",speedTest().toString());finish(Activity.RESULT_OK,out);return;}
            if(rotation){
                try{type("hallo team");equal("Hallo team");ui.setRotation(UiAutomation.ROTATION_FREEZE_90);SystemClock.sleep(950);
                    verifyExternalText("Hallo team");find("Space",false);ui.waitForIdle(300,6000);tap("Space");type("test");verifyExternalText("Hallo team test");
                }finally{ui.setRotation(UiAutomation.ROTATION_FREEZE_0);ui.setRotation(UiAutomation.ROTATION_UNFREEZE);}
                out.putString("result",new JSONObject().put("native_editor_text_survived_recreation",true).put("continued_in_landscape",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            type("hallo");equal("Hallo");
            int[] range={-1,-1};runOnMainSync(()->{range[0]=BaseInputConnection.getComposingSpanStart(host.editor.getText());range[1]=BaseInputConnection.getComposingSpanEnd(host.editor.getText());});
            if(range[0]!=0||range[1]!=5)throw new AssertionError("Composition "+Arrays.toString(range));mark("composing span and sentence capitalization");
            type(" team ");equal("Hallo team ");find("Suggest ",true);mark("mixed literal typing and boundary strip");
            type("satzqa");String shortcut=find("Suggest See you tomorrow",false);tap(shortcut);equal("Hallo team See you tomorrow ");mark("stored shortcut via suggestion");
            field("Mein ",TEXT,0);type("satzpro");tap(find("Suggest Satzprobename",false));equal("Mein Satzprobename ");mark("personal dictionary completion");
            field("",TEXT,0);type("gr");press("u",700);press("s",700);type("e");equal("Grüße");mark("German long-press characters");
            tap("Space");type("update");tap("Delete");type("e");equal("Grüße update");tap("Space");mark("composing backspace and mixed language");
            tool("Cursor");tap("Move left");tap("Return to keys");tap("Period");equal("Grüße update. ");mark("cursor move and insertion");
            field("Alpha Beta",TEXT,0);runOnMainSync(()->host.editor.setSelection(6,10));SystemClock.sleep(150);type("test");equal("Alpha test");mark("selection replacement");
            field("Wir treffen uns ",TEXT,0);type("mro");find("Suggest morgen",false);tap("Space");equal("Wir treffen uns mro ");mark("transposed prefix offers correction and preserves literal");
            field("Mein  Termin",TEXT,0);runOnMainSync(()->host.editor.setSelection(5));SystemClock.sleep(230);type("satzpro");tap(find("Suggest Satzprobename",false));type("am");equal("Mein Satzprobename amTermin");mark("acceptance reuses existing space");
            field("X👨‍👩‍👧‍👦",TEXT,0);tap("Delete");equal("X");mark("grapheme deletion");
            field("",TEXT,0);int y=keys().get("y").centerY();tool("Layout");if(keys().get("y").centerY()==y)throw new AssertionError("layout did not switch");tool("Layout");mark("QWERTZ and QWERTY geometry");
            tap("1");tap("Symbols");tap("@");tap("Symbols");equal("1@");mark("number and symbol rows");
            // The first opening loads the emoji index on a thread and then rebuilds the whole panel; a tap on "Search emoji" during
            // that rebuild can be lost (#95). Wait until the index is there, then until the search mode and its keys are shown.
            tap("Emoji");find("Search emoji",false);showing(keyboardText("kb_emoji_loading"),false,10000);
            tap("Search emoji");find("Browse emoji",false);find("s",false);type("sonnenblume");tap("sunflower");equal("1@🌻");mark("German emoji search and insert");
            // #241: an apostrophe from the symbol layer joins the word being typed instead of replacing it.
            field("",TEXT,0);type("es geht");tap("Symbols");tap("'");tap("Symbols");equal("Es geht'");mark("symbol apostrophe keeps the word");
            // A clip the history refuses (digits only) as the current one, so opening or enabling the history takes in no clip left by an earlier run.
            clipboard("0000",false);field("",TEXT,0);tool("Clipboard");find("Back",false);SystemClock.sleep(350);if(keys().containsKey("Enable clipboard history"))tap("Enable clipboard history");
            clipboard("Satz QA clipboard",false);tap("Add to favorites");find("Remove from favorites",false);
            tap("Insert Satz QA clipboard");equal("Satz QA clipboard");mark("clipboard capture pin favorite and paste");
            field("",TEXT,0);tool("Clipboard");clipboard("Satz QA sensitive",true);if(keys().containsKey("Insert Satz QA sensitive"))throw new AssertionError("Sensitive clip stored");tap("Remove clip");tap("Back");mark("sensitive clipboard exclusion and removal");
            // Quick paste (holding the clipboard tool) passes the strip offer of the same clip over, as tapping the offer does (#183).
            field("",TEXT,0);clipboard("Satz QA schnell",false);find("Paste copied text",false);if(!keys().containsKey("Clipboard"))tap("Tools");press("Clipboard",700);
            equal("Satz QA schnell");SystemClock.sleep(300);if(keys().containsKey("Paste copied text"))throw new AssertionError("Offer stays after quick paste");mark("quick paste passes the strip offer over");
            // A copy button (a code block in a chat app) gives long text: it is offered and pasted whole.
            StringBuilder block=new StringBuilder();for(int i=1;i<=150;i++)block.append("Satz QA Block Zeile ").append(i).append('\n');String longClip=block.toString();
            field("",TEXT,0);clipboard(longClip,false);tap(find("Paste copied text",false));equal(longClip);mark("long copied block offered and pasted whole");
            // A small action leaves the offer standing; real writing (a second finished word) or the small cross puts it away (2026-12-08).
            field("",TEXT,0);clipboard("Satz QA bleibt",false);find("Paste copied text",false);tap("Delete");find("Paste copied text",false);type("ab ");find("Paste copied text",false);
            type("cd ");SystemClock.sleep(300);if(keys().containsKey("Paste copied text"))throw new AssertionError("Offer stays after two written words");
            // Since choice E (2026-12-16) the offer is a pill beside the tools: a long press puts it away, the tools stay.
            field("",TEXT,0);clipboard("Satz QA weg",false);find("Paste copied text",false);if(!keys().containsKey("Clipboard"))throw new AssertionError("Tools hidden by the offer");
            press("Paste copied text",900);SystemClock.sleep(300);if(keys().containsKey("Paste copied text"))throw new AssertionError("Offer stays after a long press");equal("");
            mark("copied text offer survives a delete and one word, goes after two words or a long press");
            // A password field offers a password copied in the last 45 seconds as dots only (SecretClip), here one a password
            // manager marks as sensitive; its text is in no key name. Pasted, it reaches no learning: neither a word suggestion
            // in an ordinary field nor the clipboard history knows it afterwards.
            field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);clipboard("Zqxmurlpaket7",true);find("Paste copied password",false);
            if(keys().containsKey("Paste copied text")||keys().keySet().stream().anyMatch(k->k.contains("Zqxmurl")))throw new AssertionError("Password text in the strip");
            tap("Paste copied password");equal("Zqxmurlpaket7");SystemClock.sleep(300);if(keys().containsKey("Paste copied password"))throw new AssertionError("Offer stays after paste");
            type(" zqxmurlpaket ");field("",TEXT,0);type("zqxmur");SystemClock.sleep(300);
            if(keys().keySet().stream().anyMatch(k->k.toLowerCase(Locale.ROOT).contains("zqxmurlpaket")))throw new AssertionError("Password learned");
            field("",TEXT,0);tool("Clipboard");find("Back",false);SystemClock.sleep(350);if(keys().keySet().stream().anyMatch(k->k.contains("Zqxmurl")))throw new AssertionError("Password in clipboard history");tap("Back");
            // A password copied while a password field is open, not marked sensitive (from a note): dots there, never as text in
            // an ordinary field afterwards, and not in the clipboard history.
            field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);clipboard("Zqxnotizpass9",false);find("Paste copied password",false);
            field("",TEXT,0);SystemClock.sleep(600);if(keys().containsKey("Paste copied text"))throw new AssertionError("Password offered as text in an ordinary field");
            tool("Clipboard");find("Back",false);SystemClock.sleep(350);if(keys().keySet().stream().anyMatch(k->k.contains("Zqxnotiz")))throw new AssertionError("Password in clipboard history");tap("Back");
            mark("copied password offered as dots and never learned");
            // Not in an incognito password field, not a clip of several lines, and gone 45 seconds after the copy.
            field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);clipboard("Satz QA geheim",false);SystemClock.sleep(600);
            if(keys().containsKey("Paste copied password")||keys().containsKey("Paste copied text"))throw new AssertionError("Offer in incognito password field");
            field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);clipboard("Zeile eins\nZeile zwei",false);SystemClock.sleep(600);
            if(keys().containsKey("Paste copied password"))throw new AssertionError("Offer of several lines in password field");
            clipboard("Zqx8geheim",false);find("Paste copied password",false);SystemClock.sleep(45500);
            if(keys().containsKey("Paste copied password"))throw new AssertionError("Password offer outlives 45 seconds");mark("no password offer incognito, of several lines or after 45 seconds");
            // Copied with the keyboard hidden, as from a page's copy button or a selection's Copy: a browser selection is text/html.
            // Two copies in a row both arrive, so the history does not rely on reading the last clip when the keyboard opens.
            // The last editor is TYPE_NULL, as Chrome reports while a page has no focused field: that is not a protected field.
            field("",InputType.TYPE_NULL,0);runOnMainSync(()->((InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(host.editor.getWindowToken(),0));SystemClock.sleep(600);
            runOnMainSync(()->((ClipboardManager)host.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newHtmlText("fixture","Satz QA hidden html","<b>Satz QA hidden html</b>")));SystemClock.sleep(250);
            clipboard("Satz QA hidden plain",false);SystemClock.sleep(250);
            field("",TEXT,0);tool("Clipboard");find("Insert Satz QA hidden html",false);find("Insert Satz QA hidden plain",false);tap("Back");mark("clipboard capture with keyboard hidden");
            field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);type("qwertz");equal("qwertz");
            if(keys().keySet().stream().anyMatch(k->k.startsWith("Suggest ")||k.equals("Clipboard")||k.equals("Private")))throw new AssertionError("Private tools exposed");
            tap("Delete");equal("qwert");mark("password literal entry delete and privacy");
            // Fields without suggestions offer copied text too, beside their switches: Private stays in reach (#188 follow-up).
            field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI,0);clipboard("satz.example/weg",false);tap(find("Paste copied text",false));
            equal("satz.example/weg");SystemClock.sleep(300);if(keys().containsKey("Paste copied text"))throw new AssertionError("Offer stays after paste in address field");mark("copied text offered in an address field");
            field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,0);clipboard("satz-qa@example.org",false);find("Paste copied text",false);
            if(!keys().containsKey("Private"))throw new AssertionError("Private hidden by the offer");tap("Paste copied text");equal("satz-qa@example.org");mark("copied text offered beside Private in an e-mail field");
            field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,0);tool("Private");privateHint(true);type("zmailprobe");equal("zmailprobe");
            tool("Private");privateHint(false);if(!keys().containsKey("Private"))tap("Tools");find("Private",false);mark("e-mail field private mode on and off");
            field("",TEXT,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);type("zprivatprobe x");equal("zprivatprobe x");if(keys().containsKey("Clipboard"))throw new AssertionError("No learning flag");mark("no-personalized-learning field");
            field("",InputType.TYPE_CLASS_NUMBER,0);tap("4");tap("2");equal("42");mark("numeric editor");
            field("",InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_SEND);type("ok");tap("Send");
            if(host.action!=EditorInfo.IME_ACTION_SEND)throw new AssertionError("Send action");equal("Ok");mark("editor Send action");
            field("Zeile",TEXT,0);tap("Enter");type("zwei");equal("Zeile\nZwei");mark("multiline Enter");
            field("Wir treffen uns ",TEXT,0);type("mo");find("Suggest ",true);equal("Wir treffen uns mo");mark("restored ordinary editor");
            android.graphics.Bitmap screenshot=ui.takeScreenshot();
            try(java.io.OutputStream file=new java.io.FileOutputStream(new java.io.File(host.getExternalFilesDir(null),"writing.png"))){
                screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG,100,file);
            }screenshot.recycle();
            int visiblePss=number("TOTAL PSS:\\s+(\\d+)",shell("dumpsys meminfo ink.satz.keyboard"));
            browserTyping();
            runOnMainSync(host::legacy);SystemClock.sleep(650);type("term x");tap("Delete");SystemClock.sleep(150);
            if(!host.rawValue.equals("term "))throw new AssertionError("Raw key stream "+host.rawValue);mark("legacy TYPE_NULL editor key events");
            JSONObject result=new JSONObject().put("passed",passed).put("visible_ime_process_pss_kib",visiblePss);out.putString("result",result.toString());finish(Activity.RESULT_OK,out);
        }catch(Throwable failure){out.putString("error","After "+passed+" "+android.util.Log.getStackTraceString(failure));finish(Activity.RESULT_CANCELED,out);}
    }
}
