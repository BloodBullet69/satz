package ink.satz.test;
import android.app.*;
import android.content.*;
import android.os.*;
import android.graphics.Rect;
import android.view.accessibility.*;
import android.accessibilityservice.AccessibilityServiceInfo;
import java.io.*;
import java.util.*;
import org.json.*;

public class PanelTest extends TypingTest {
    private Bundle config;
    private boolean gboard;
    private android.net.LocalServerSocket opticalServer;
    private android.net.LocalSocket opticalClient;
    private DataOutputStream opticalFrames;
    private BufferedReader opticalWords;
    private final Map<String,Rect> letters=new HashMap<>();
    public void onCreate(Bundle b){config=b;super.onCreate(b);}
    void capture(AccessibilityNodeInfo node,Map<String,Rect> strip){
        if(node==null)return;
        String id=node.getViewIdResourceName();CharSequence desc=name(node);
        if(gboard&&node.getText()!=null&&node.isVisibleToUser()){
            Rect b=new Rect();node.getBoundsInScreen(b);String text=node.getText().toString().toLowerCase(Locale.ROOT);
            if(b.centerY()>=1510&&b.centerY()<=1630&&text.matches("[\\p{L}’' -]+"))strip.put(text,b);
        }
        if(gboard&&"com.google.android.inputmethod.latin:id/softkey_holder_fixed_candidates".equals(id)){
            for(int i=0;i<node.getChildCount();i++){AccessibilityNodeInfo child=node.getChild(i);if(child==null||!child.isVisibleToUser()||child.getContentDescription()==null)continue;
                Rect b=new Rect();child.getBoundsInScreen(b);strip.put(child.getContentDescription().toString().toLowerCase(Locale.ROOT),b);}
        }else if(!gboard&&desc!=null&&desc.toString().startsWith("Suggest ")&&node.isVisibleToUser()){
            Rect b=new Rect();node.getBoundsInScreen(b);strip.put(desc.toString().substring(8).toLowerCase(Locale.ROOT),b);
        }
        for(int i=0;i<node.getChildCount();i++)capture(node.getChild(i),strip);
    }
    Map<String,Rect> strip(){
        if(Build.VERSION.SDK_INT>=33)ui.clearCache();Map<String,Rect> out=new LinkedHashMap<>();
        for(AccessibilityWindowInfo window:ui.getWindows())if(window.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD)capture(window.getRoot(),out);
        if(opticalFrames!=null){
            android.graphics.Bitmap whole=ui.takeScreenshot(),row=null;
            try{
                row=android.graphics.Bitmap.createBitmap(whole,0,1519,1080,110);
                ByteArrayOutputStream data=new ByteArrayOutputStream();
                row.compress(android.graphics.Bitmap.CompressFormat.PNG,100,data);
                opticalFrames.writeInt(data.size());data.writeTo(opticalFrames);opticalFrames.flush();
                String line=opticalWords.readLine();if(line==null)throw new EOFException("Optical reader stopped");
                String[] words=line.split("\t",-1);
                if(words.length!=3)throw new IOException("Expected three physical candidate slots");
                int[] centers={245,540,838};
                for(int i=0;i<3;i++)if(!words[i].isBlank())
                    out.putIfAbsent(words[i].trim().toLowerCase(Locale.ROOT),new Rect(centers[i],1575,centers[i]+1,1576));
            }catch(IOException error){throw new IllegalStateException(error);}
            finally{if(row!=null)row.recycle();whole.recycle();}
        }
        return out;
    }
    void input(String value){
        for(char key:value.toCharArray()){
            Rect r=letters.get(key==' '?"Space":String.valueOf(key));if(r==null)throw new AssertionError("Missing geometry for "+key);
            touch(r,0);SystemClock.sleep(40);
        }
    }
    JSONObject effort(String h,String word)throws Exception{
        int taps=0;boolean accepted=false;String typed="";
        while(typed.length()<word.length()){
            Map<String,Rect> options=strip();
            if(word.length()-typed.length()>1&&options.containsKey(word)){touch(options.get(word),0);taps++;accepted=true;break;}
            String next=word.substring(typed.length(),typed.length()+1);input(next);typed+=next;taps++;SystemClock.sleep(120);
        }
        SystemClock.sleep(100);
        boolean before=value().trim().equalsIgnoreCase(h+" "+word);
        if(!value().endsWith(" "))input(" ");SystemClock.sleep(150);
        return new JSONObject().put("letter_taps",word.length()).put("word_entry_taps",taps).put("accepted",accepted)
            .put("correct_before_separator",before).put("correct_after_separator",value().trim().equalsIgnoreCase(h+" "+word));
    }
    JSONObject stripLatency()throws Exception{
        String[] histories={"Ich brauche ","Can we ","Wir schicken ","I like "};
        String[] prefixes={"mor","pro","ter","com","sch","app"};
        List<Long> delays=new ArrayList<>();int unchanged=0,invalid=0;
        for(int i=0;i<24;i++){
            String h=histories[i%histories.length],p=prefixes[i%prefixes.length];
            field(h,TEXT,0);input(p.substring(0,2));SystemClock.sleep(160);
            if(!value().equalsIgnoreCase(h+p.substring(0,2))){invalid++;continue;}
            Set<String> before=strip().keySet();long start=System.nanoTime();
            touch(letters.get(p.substring(2)),0);
            while(System.nanoTime()-start<850_000_000L&&before.equals(strip().keySet()))SystemClock.sleep(5);
            long elapsed=System.nanoTime()-start;
            if(!value().equalsIgnoreCase(h+p)){invalid++;continue;}
            if(elapsed>=850_000_000L)unchanged++;else delays.add(elapsed);
        }
        String pkg=gboard?"com.google.android.inputmethod.latin":config.getString("pkg","ink.satz.keyboard");
        if(!Arrays.asList("ink.satz.keyboard","ink.satz.reference","com.google.android.inputmethod.latin").contains(pkg))throw new IllegalArgumentException(pkg);
        int pss=number("TOTAL PSS:\\s+(\\d+)",shell("dumpsys meminfo "+pkg));
        if(pss<1)throw new AssertionError("Missing PSS for "+pkg);
        Collections.sort(delays);JSONObject result=new JSONObject().put("attempts",24).put("changed",delays.size()).put("unchanged_or_timeout",unchanged).put("text_invalid",invalid).put("visible_process_pss_kib",pss);
        if(!delays.isEmpty())for(int p:new int[]{50,95})result.put("changed_p"+p+"_ms",delays.get((p*delays.size()+99)/100-1)/1e6);
        return result;
    }
    JSONObject damagedPrefixes()throws Exception{
        JSONArray rows=new JSONArray();Map<String,Integer> seen=new HashMap<>();
        String file=config.containsKey("fresh")?"fresh-damaged.tsv":"mistaps.tsv";
        try(BufferedReader br=new BufferedReader(new InputStreamReader(getContext().getAssets().open(file),"UTF-8"))){
            for(String line;(line=br.readLine())!=null;){
                String[] row=line.split("\t",-1);String group=row[0],h=row[1],w=row[2],p=row[3];
                int start=h.lastIndexOf(' ')+1;String last=h.substring(start);
                if(seen.getOrDefault(group,0)>=5||!last.matches("[a-z]{2,9}")||!p.matches("[a-z]{3,5}"))continue;
                seen.merge(group,1,Integer::sum);
                field(h.substring(0,start),TEXT,0);input(last+" ");SystemClock.sleep(160);boolean boundary=value().equalsIgnoreCase(h+" ");
                input(p);SystemClock.sleep(180);boolean exact=value().equalsIgnoreCase(h+" "+p);
                Map<String,Rect> options=strip();boolean found=options.containsKey(w);boolean accepted=false;
                if(found){touch(options.get(w),0);SystemClock.sleep(120);accepted=value().trim().equalsIgnoreCase(h+" "+w);}
                rows.put(new JSONObject().put("group",group).put("word",w).put("typed",p).put("boundary_text_ok",boundary)
                    .put("prefix_text_ok",exact).put("reference_offered",found).put("accepted_ok",accepted));
            }
        }
        return new JSONObject().put("rows",rows);
    }
    JSONObject personalizedStrip(String history,String first,String second)throws Exception{
        int cut=history.lastIndexOf(' ')+1;
        field(history.substring(0,cut),TEXT,0);input(history.substring(cut)+" ");SystemClock.sleep(180);
        boolean valid=value().equalsIgnoreCase(history+" ");Set<String> candidates=strip().keySet();
        input(first.substring(0,3));SystemClock.sleep(180);
        return new JSONObject().put("context_valid",valid).put("first",candidates.contains(first))
            .put("two_word",candidates.contains(first+" "+second)).put("prefix3",strip().containsKey(first));
    }
    JSONObject shortSpace()throws Exception{
        // Same user-visible strings and QWERTY layout on both installed keyboards.
        String[][] inputs={{"Das","isr","ist"},{"sehr","gur","gut"},{"wenn","siw","sie"},
            {"auf","def","der"},{"thank","yoi","you"},{"do","yoi","you"},
            {"this","isz","is"},{"of","thw","the"},{"Das","ist","ist"},
            {"this","is","is"},{"Sag","Hallo","Hallo"},{"Hello","Max","Max"}};
        JSONArray results=new JSONArray();
        for(String[] r:inputs){
            String history=r[0]+" ";field(history,TEXT,0);input(r[1].toLowerCase(Locale.ROOT));SystemClock.sleep(120);
            boolean valid=value().equalsIgnoreCase(history+r[1]);input(" ");SystemClock.sleep(160);
            String actual=value();
            results.put(new JSONObject().put("context",r[0]).put("typed",r[1]).put("wanted",r[2])
                    .put("input_valid",valid).put("output",actual).put("correct",actual.equalsIgnoreCase(history+r[2]+" ")));
        }
        return new JSONObject().put("rows",results);
    }
    JSONObject correctionOnSpace()throws Exception{
        JSONArray rows=new JSONArray();Map<String,Set<String>> seen=new HashMap<>();
        try(BufferedReader br=new BufferedReader(new InputStreamReader(getContext().getAssets().open("everyday.tsv"),"UTF-8"))){
            for(String line;(line=br.readLine())!=null;){
                String[] r=line.split("\t",-1);String group=r[0],word=r[2],history=r[1]+" ";
                if(group.startsWith("repeat")||!word.matches("[a-z]{4,12}"))continue;
                Set<String> words=seen.computeIfAbsent(group,k->new LinkedHashSet<>());
                int index=words.size();if(index>=12||words.contains(word))continue;
                int mid=1+Math.floorMod(history.hashCode(),word.length()-2);
                String typed=word;
                if(index<8)switch(index%4){
                    case 0:typed=word.substring(0,mid)+word.charAt(mid+1)+word.charAt(mid)+word.substring(mid+2);break;
                    case 1:typed=word.substring(0,mid)+word.substring(mid+1);break;
                    case 2:typed=word.substring(0,mid)+word.charAt(mid)+word.substring(mid);break;
                    case 3:String keys="qwertyuiopasdfghjklzxcvbnm";int col=keys.indexOf(word.charAt(word.length()-1));
                        typed=word.substring(0,word.length()-1)+keys.charAt(col==keys.length()-1?col-1:col+1);break;
                }
                if(index<8&&word.equals(typed))continue;
                words.add(word);field(history,TEXT,0);input(typed);SystemClock.sleep(120);
                boolean valid=value().equalsIgnoreCase(history+typed);input(" ");SystemClock.sleep(160);
                String result=value();boolean correct=result.equalsIgnoreCase(history+word+" "),literal=result.equalsIgnoreCase(history+typed+" ");
                rows.put(new JSONObject().put("group",group).put("reference",word).put("typed",typed).put("input_valid",valid)
                    .put("correct",correct).put("literal",literal));
            }
        }
        if(rows.length()!=48)throw new AssertionError("Expected 48 paired trials, got "+rows.length());
        return new JSONObject().put("rows",rows);
    }
    JSONObject hardSpelling()throws Exception{
        JSONArray rows=new JSONArray();Map<String,Set<String>> seen=new HashMap<>();
        try(BufferedReader br=new BufferedReader(new InputStreamReader(getContext().getAssets().open("everyday.tsv"),"UTF-8"))){
            for(String line;(line=br.readLine())!=null;){
                String[] r=line.split("\t",-1);String group=r[0],word=r[2].toLowerCase(Locale.ROOT);
                if(group.startsWith("repeat")||!word.matches("[a-z]{6,16}"))continue;
                Set<String> used=seen.computeIfAbsent(group,k->new LinkedHashSet<>());
                if(used.size()>=6||used.contains(word))continue;
                int mid=word.length()/2,end=word.length()-1;
                String typo;
                switch(used.size()%3){
                    case 0:typo=word.substring(0,mid)+word.charAt(mid)+word.substring(mid)+word.charAt(end);break;
                    case 1:typo=word.substring(1,mid)+word.substring(mid+1);break;
                    default:typo=word.substring(0,mid)+word.substring(mid+1,end)+word.charAt(end)+word.charAt(end);
                }
                if(typo.equals(word)||used.size()%3==2&&word.charAt(mid)==word.charAt(end))continue;
                used.add(word);String history=r[1].trim()+" ";
                field(history,TEXT,0);input(typo);SystemClock.sleep(250);
                boolean valid=value().equalsIgnoreCase(history+typo);
                Map<String,Rect> candidates=strip();boolean inserted=false;
                if(valid&&candidates.containsKey(word)){
                    touch(candidates.get(word),0);SystemClock.sleep(180);inserted=value().trim().equalsIgnoreCase((history+word).trim());
                }
                rows.put(new JSONObject().put("group",group).put("word",word).put("typed",typo)
                    .put("valid",valid).put("strip",new JSONArray(candidates.keySet())).put("inserted",inserted));
            }
        }
        if(rows.length()!=24)throw new AssertionError("Incomplete paired panel: "+rows.length());
        return new JSONObject().put("rows",rows);
    }
    JSONObject editorReuse()throws Exception{
        String[][] cases={
            {"de","Heute teste ich Farnlupit. Im Bericht steht","farnlupit"},
            {"en","We discussed Kestrelune in the morning. Please review","kestrelune"},
            {"de-en","Das Modul heisst Mornavex. Please check","mornavex"},
            {"en-de","The board uses Silbenquarz. Wir testen","silbenquarz"},
            {"en","The note mentions Garnalux twice. Please review","evening"},
            {"de","Das Projekt Wolkenlot startet morgen. Wir brauchen","hilfe"},
            {"de-en","Im Labor arbeitet Sam. The result is","ready"},
            {"en-de","The new team meets on Tuesday. Wir treffen","morgen"}
        };
        JSONArray rows=new JSONArray();
        for(String[] r:cases){
            String h=r[1],w=r[2];field(h+" ",TEXT,0);SystemClock.sleep(250);
            JSONObject row=new JSONObject().put("group",r[0]).put("word",w).put("baseline_editor_ok",value().equals(h+" "));
            row.put("effort",effort(h,w));rows.put(row);
        }
        return new JSONObject().put("rows",rows);
    }
    JSONObject sameDay()throws Exception{
        JSONArray rows=new JSONArray();
        for(String[] words:new String[][]{{"my tag","lumaveld","opaldesk"},{"mein code","farnopal","morvex"},{"use name","zintaro","cloudfarn"}}){
            String h=words[0],w=words[1],s=words[2];JSONObject before=personalizedStrip(h,w,s);int correct=0;
            for(int i=0;i<4;i++){field("Probe ",TEXT,0);input(h+" "+w+" "+s+" x");SystemClock.sleep(160);
                if(value().equalsIgnoreCase("Probe "+h+" "+w+" "+s+" x"))correct++;}
            JSONObject after=personalizedStrip(h,w,s);
            field(h+" ",TEXT,0);input(w+" ");SystemClock.sleep(180);
            rows.put(new JSONObject().put("first",w).put("second",s).put("training_edits_correct",correct)
                .put("before",before).put("after",after).put("second_context_valid",value().equalsIgnoreCase(h+" "+w+" "))
                .put("second_offered",strip().containsKey(s)));
        }
        return new JSONObject().put("rows",rows);
    }
    public void onStart(){
        Bundle out=new Bundle();JSONArray rows=new JSONArray();
        try{
            gboard="gboard".equals(config.getString("ime"));
            if(gboard&&config.containsKey("optical")){
                opticalServer=new android.net.LocalServerSocket("satz_visible_strip_qa");opticalClient=opticalServer.accept();
                opticalClient.setSoTimeout(20000);
                opticalFrames=new DataOutputStream(opticalClient.getOutputStream());
                opticalWords=new BufferedReader(new InputStreamReader(opticalClient.getInputStream(),"UTF-8"));
            }
            ui=getUiAutomation();AccessibilityServiceInfo info=ui.getServiceInfo();info.flags|=AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS|AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;ui.setServiceInfo(info);
            host=(Fixture)startActivitySync(new Intent(getTargetContext(),Fixture.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            SystemClock.sleep(700);field("Test ",TEXT,0);SystemClock.sleep(350);
            boolean switchedLayout=false;
            if(!gboard){
                for(int i=0;i<6&&!keys().containsKey("y");i++)field("Test ",TEXT,0);
                find("y",false);find("z",false);
                Map<String,Rect> current=keys();if(current.get("y").centerY()>current.get("z").centerY()){tool("Layout");switchedLayout=true;}
                letters.putAll(keys());
            }
            else{
                String[] keyboard={"qwertyuiop","asdfghjkl","zxcvbnm"};
                for(int r=0;r<3;r++)for(int j=0;j<keyboard[r].length();j++){
                    int x=(int)(1080*(new double[]{.05,.10,.20}[r]+j*.10)),y=new int[]{1710,1870,2023}[r];
                    letters.put(""+keyboard[r].charAt(j),new Rect(x,y,x+1,y+1));}
                letters.put("Space",new Rect(545,2180,546,2181));
            }
            if("position".equals(config.getString("study"))){
                field("test",TEXT,0);Rect space=keys().get("Space");int[] nav={-1};
                runOnMainSync(()->nav[0]=host.getWindow().getDecorView().getRootWindowInsets().getInsets(android.view.WindowInsets.Type.navigationBars()).bottom);
                int y=space.bottom-3;touch(new Rect(space.centerX(),y,space.centerX()+1,y+1),0);equal("test ");
                out.putString("result",new JSONObject().put("space_bottom_px",space.bottom).put("visible_nav_bottom_px",nav[0])
                    .put("navigation_mode",shell("settings get secure navigation_mode").trim()).put("screen",shell("wm size").trim()).put("edge_tap",true).toString());
                finish(Activity.RESULT_OK,out);return;
            }
            if("appearance".equals(config.getString("study"))){
                for(String layout:new String[]{"qwerty","qwertz"}){
                    field("",TEXT,0);
                    if(layout.equals("qwertz"))tool("Layout");
                    SystemClock.sleep(600);
                    Map<String,Rect> board=keys();
                    boolean de=board.get("z").centerY()<board.get("y").centerY();
                    if(de!=layout.equals("qwertz"))throw new AssertionError("Unexpected layout "+layout);
                    android.graphics.Bitmap whole=ui.takeScreenshot();
                    try{
                        for(char ch:"1234567890qwertzuiopasdfghjklyxcvbnm".toCharArray()){
                            Rect key=board.get(String.valueOf(ch));
                            for(int x:new int[]{key.left+2,key.centerX(),key.right-3}){
                                for(int y:new int[]{key.top+2,key.bottom-3}){
                                    if(whole.getPixel(x,y)!=android.graphics.Color.BLACK)throw new AssertionError("Visible key fill at "+ch);
                                }
                            }
                        }
                        for(String probe:new String[]{"q","a","n"}){
                            Rect bounds=board.get(probe);int ink=0;
                            for(int x=bounds.centerX();x<bounds.right-1;x++)
                                for(int y=bounds.top;y<bounds.top+bounds.height()/3;y++)
                                    if(whole.getPixel(x,y)==0xffb3bdb8)ink++;
                            if(ink<3)throw new AssertionError("Missing secondary hint on "+probe+" "+layout+" pixels "+ink);
                        }
                        int bar=board.get("Tools").top-5;
                        android.graphics.Bitmap crop=android.graphics.Bitmap.createBitmap(whole,0,bar,whole.getWidth(),whole.getHeight()-bar);
                        try(OutputStream f=new FileOutputStream(new File(host.getExternalFilesDir(null),"satz-"+layout+".png"))){
                            crop.compress(android.graphics.Bitmap.CompressFormat.PNG,100,f);
                        }finally{crop.recycle();}
                    }finally{whole.recycle();}
                    Rect q=board.get("q"),w=board.get("w");
                    if(q.right!=w.left)throw new AssertionError("Gap between touch targets");
                    touch(new Rect(q.right-2,q.centerY(),q.right,q.centerY()+1),0);
                    for(int i=0;i<20&&!value().equalsIgnoreCase("q");i++)SystemClock.sleep(20);
                    touch(new Rect(w.left,w.centerY(),w.left+2,w.centerY()+1),0);
                    for(int i=0;i<20&&!value().equalsIgnoreCase("qw");i++)SystemClock.sleep(20);
                    if(!value().equalsIgnoreCase("qw"))throw new AssertionError("Edge input: "+value());
                }
                out.putString("result","{\"layouts\":2,\"black_surface_verified\":true,\"adjacent_touch_targets_verified\":true}");
                finish(Activity.RESULT_OK,out);return;
            }
            if("hard-spelling".equals(config.getString("study"))){out.putString("result",hardSpelling().toString());finish(Activity.RESULT_OK,out);return;}
            if("short-space".equals(config.getString("study"))){
                try{out.putString("result",shortSpace().toString());}finally{if(switchedLayout)tool("Layout");}
                finish(Activity.RESULT_OK,out);return;
            }
            if("space-correction".equals(config.getString("study"))){
                out.putString("result",correctionOnSpace().toString());finish(Activity.RESULT_OK,out);return;
            }
            if("latency".equals(config.getString("study"))){
                out.putString("result",stripLatency().toString());finish(Activity.RESULT_OK,out);return;
            }
            if("damaged".equals(config.getString("study"))){
                out.putString("result",damagedPrefixes().toString());finish(Activity.RESULT_OK,out);return;
            }
            if("editor-reuse".equals(config.getString("study"))){out.putString("result",editorReuse().toString());finish(Activity.RESULT_OK,out);return;}
            if("same-day".equals(config.getString("study"))){
                out.putString("result",sameDay().toString());finish(Activity.RESULT_OK,out);return;
            }
            if("phrase".equals(config.getString("study"))){
                field("Die ",TEXT,0);input("satzzeit ");find("Suggest Morgenprobe Nordanker",false);
                tap("Suggest Morgenprobe Nordanker");equal("Die satzzeit Morgenprobe Nordanker ");
                field("",android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD,0);
                input("satzzeit ");if(!strip().isEmpty())throw new AssertionError("Private field exposed candidates");
                out.putString("result","{\"accepted_phrase\":true,\"password_strip_empty\":true}");finish(Activity.RESULT_OK,out);return;
            }
            boolean effortMode="effort".equals(config.getString("study"));Map<String,Integer> used=new HashMap<>();
            String panel=config.containsKey("fresh")?(effortMode?"fresh-effort.tsv":"fresh-live.tsv"):"live.tsv";
            try(BufferedReader br=new BufferedReader(new InputStreamReader(getContext().getAssets().open(panel),"UTF-8"))){
                for(String l;(l=br.readLine())!=null;){
                    String[] part=l.split("\t");String h=part[2],w=part[3];int cut=h.lastIndexOf(' ')+1;
                    if(effortMode&&(!w.matches("[a-z]{4,16}")||used.getOrDefault(part[1],0)>=5))continue;
                    used.merge(part[1],1,Integer::sum);
                    field(h.substring(0,cut),TEXT,0);input(h.substring(cut)+" ");SystemClock.sleep(180);
                    JSONObject row=new JSONObject().put("id",part[0]).put("group",part[1]).put("word",w);
                    row.put("boundary_text_ok",value().equalsIgnoreCase(h+" "));row.put("boundary",new JSONArray(strip().keySet()));
                    if(effortMode){row.put("effort",effort(h,w));rows.put(row);continue;}
                    input(w.substring(0,2));SystemClock.sleep(180);Map<String,Rect> words=strip();
                    row.put("prefix_text_ok",value().equalsIgnoreCase(h+" "+w.substring(0,2))).put("prefix2",new JSONArray(words.keySet()));
                    if(config.containsKey("inspect")&&rows.length()==0){
                        android.graphics.Bitmap image=ui.takeScreenshot();try(OutputStream f=new FileOutputStream(new File(host.getExternalFilesDir(null),"strip.png"))){image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,f);}image.recycle();
                    }
                    if(words.containsKey(w)){touch(words.get(w),0);SystemClock.sleep(90);row.put("accept_ok",value().trim().equalsIgnoreCase(h+" "+w));}
                    rows.put(row);
                    if(rows.length()>=Integer.parseInt(config.getString("limit","999")))break;
                }
            }
            JSONArray safety=new JSONArray();
            String[] literals=config.containsKey("fresh")?
                new String[]{"eisfarn","milofeld","quellspur","sonnenast","nightrelay","wortkanal","flusspaket","birkennode","mintwerk","buildbrief","oakshift","schichtpfad"}:
                new String[]{"nordquell","zephyrton","datenstromwerk","mirafox","terminkontext","webhook","skybridge","sonderfreigabe","kronental","sprintreview","stadtlicht","quellpfad"};
            if(effortMode){for(String name:literals){
                field("Name ",TEXT,0);input(name);SystemClock.sleep(140);boolean before=value().equalsIgnoreCase("Name "+name);
                input(" ");SystemClock.sleep(180);safety.put(new JSONObject().put("literal",name).put("before_ok",before).put("after_ok",value().trim().equalsIgnoreCase("Name "+name)));
            }}
            out.putString("result",new JSONObject().put("rows",rows).put("literal_safety",safety).toString());finish(Activity.RESULT_OK,out);
        }catch(Throwable failure){out.putString("error",android.util.Log.getStackTraceString(failure));finish(Activity.RESULT_CANCELED,out);}
    }
}
