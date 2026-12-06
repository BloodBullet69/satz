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
        type("hello");tap("Space");type("welt");tap("Delete");type("t");
        String value=javascript("document.querySelector('textarea').value");
        if(!"\"Hello welt\"".equals(value))throw new AssertionError("WebView text "+value);
        mark("WebView composition commit and deletion");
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
    /** Key preview (setting keyPreview): press, release, press the next key. On: the letter stands above each pressed key, a release hides it,
     *  and its window stays until a pause (a window added for each press came too late for a quick tap, 0.8.4). Off: nothing appears. */
    JSONObject keyPreview(boolean shown)throws Exception{
        field("Test ",TEXT,0);EverydayChecks gesture=new EverydayChecks(this);
        Rect s=bounds("s"),g=bounds("g");JSONObject seen=new JSONObject();
        int before=popups();
        long down=SystemClock.uptimeMillis();gesture.event(down,MotionEvent.ACTION_DOWN,s.centerX(),s.centerY());
        boolean first=bubbleSoon(s);String firstLetter=letterAbove(s);
        gesture.event(down,MotionEvent.ACTION_UP,s.centerX(),s.centerY());
        boolean cleared=bubbleGone(s);int kept=popups()-before;
        down=SystemClock.uptimeMillis();gesture.event(down,MotionEvent.ACTION_DOWN,g.centerX(),g.centerY());
        boolean second=bubbleSoon(g),moved=!bubbleAbove(s);String secondLetter=letterAbove(g);
        gesture.event(down,MotionEvent.ACTION_UP,g.centerX(),g.centerY());
        boolean empty=bubbleGone(g);
        down=SystemClock.uptimeMillis();gesture.event(down,MotionEvent.ACTION_DOWN,s.centerX(),s.centerY());
        boolean third=bubbleSoon(s);String thirdLetter=letterAbove(s);
        gesture.event(down,MotionEvent.ACTION_UP,s.centerX(),s.centerY());SystemClock.sleep(2800);int left=popups()-before;
        equal("Test sgs");
        // Same key, same letter shape; other key, other shape: a preview that kept an old letter would fail here.
        boolean letters=!shown||firstLetter.equals(thirdLetter)&&!firstLetter.equals(secondLetter);
        seen.put("expected",shown).put("first",first).put("cleared_on_release",cleared).put("popups_after_release",kept)
            .put("second",second).put("only_above_second",moved).put("cleared_again",empty).put("third",third).put("letter_follows_key",letters).put("popups_after_pause",left);
        if(first!=shown||second!=shown||third!=shown||!letters||!cleared||!moved||!empty||kept!=(shown?1:0)||left!=0)throw new AssertionError("Key preview "+seen);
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
                field("Das ",TEXT,0);type("isz ");tap("Delete");equal("Das isz");inspectDecision("diag_reason_undone","You undid the correction.");
                field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);
                type("abc");inspectDecision("diag_none_title","No decision recorded yet");
                out.putString("result",new JSONObject().put("passed",passed).toString());finish(Activity.RESULT_OK,out);return;
            }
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
                out.putString("result",keyPreview(study.endsWith("-shown")).toString());finish(Activity.RESULT_OK,out);return;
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
