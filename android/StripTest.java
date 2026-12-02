package lab.keyboard.fixture;

import android.app.*;
import android.content.*;
import android.os.*;
import android.graphics.Rect;
import android.view.*;
import android.view.accessibility.*;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.widget.EditText;
import android.util.Base64;
import org.json.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

public class StripTest extends Instrumentation {
    Bundle args;
    final JSONArray diagnostics=new JSONArray();
    public void onCreate(Bundle b){super.onCreate(b);args=b;start();}
    void tap(float x,float y){
        long t=SystemClock.uptimeMillis();
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent e=MotionEvent.obtain(t,SystemClock.uptimeMillis(),action,x,y,0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);getUiAutomation().injectInputEvent(e,true);e.recycle();
        }
    }
    void read(AccessibilityNodeInfo n,Set<String> strip,int y0,int y1){
        if(n==null)return;
        Rect b=new Rect();n.getBoundsInScreen(b);
        CharSequence value=n.getText();
        if("com.google.android.inputmethod.latin:id/softkey_holder_fixed_candidates".equals(n.getViewIdResourceName())){
            for(int j=0;j<n.getChildCount();j++){
                AccessibilityNodeInfo candidate=n.getChild(j);
                if(candidate!=null && candidate.isVisibleToUser() && candidate.getContentDescription()!=null)
                    strip.add(candidate.getContentDescription().toString().toLowerCase(Locale.ROOT));
            }
        }
        if(args.containsKey("inspect") && b.centerY()>=y0 && b.centerY()<=y1)
            diagnostics.put(n.getClassName()+"|"+n.getViewIdResourceName()+"|"+value+"|"+n.getContentDescription()+"|"+b.toShortString());
        if(value!=null && b.centerY()>=y0 && b.centerY()<=y1 && n.isVisibleToUser())
            strip.add(value.toString().toLowerCase(Locale.ROOT));
        for(int i=0;i<n.getChildCount();i++)read(n.getChild(i),strip,y0,y1);
    }
    public void onStart(){
        try{
            UiAutomation a=getUiAutomation();
            AccessibilityServiceInfo info=a.getServiceInfo();
            info.flags|=AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS|AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
            a.setServiceInfo(info);
            String[] specs=args.getString("geometry").split(",");
            int[] g=Arrays.stream(specs).mapToInt(Integer::parseInt).toArray();
            JSONArray rows=new JSONArray();
            String fixture=args.containsKey("bilingual")?"bilingual.tsv":"strips.tsv";
            try(BufferedReader br=new BufferedReader(new InputStreamReader(getContext().getAssets().open(fixture),StandardCharsets.UTF_8))){
                for(String s;(s=br.readLine())!=null;){
                    String[] parts=s.split("\t");
                    String prefix=parts[2].substring(0,2);
                    Intent intent=new Intent(getTargetContext(),Editor.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    intent.putExtra("context64",parts[1]);
                    Activity act=startActivitySync(intent);
                    SystemClock.sleep(450);
                    for(char ch:prefix.toCharArray()){
                        String[] keys={"qwertyuiop","asdfghjkl","zxcvbnm"};
                        for(int i=0;i<3;i++){
                            int j=keys[i].indexOf(ch);
                            if(j>=0){
                                float first=new float[]{.05f,.10f,.20f}[i];
                                tap(1080*(first+.10f*j),g[i]);break;
                            }
                        }
                        SystemClock.sleep(65);
                    }
                    SystemClock.sleep(240);
                    LinkedHashSet<String> strip=new LinkedHashSet<>();
                    for(AccessibilityWindowInfo w:a.getWindows())if(w.getType()==AccessibilityWindowInfo.TYPE_INPUT_METHOD)
                        read(w.getRoot(),strip,g[3],g[4]);
                    String ctx=new String(Base64.decode(parts[1],Base64.DEFAULT),StandardCharsets.UTF_8);
                    String[] typed={""};
                    runOnMainSync(()->typed[0]=((EditText)((android.view.ViewGroup)act.findViewById(android.R.id.content)).getChildAt(0)).getText().toString());
                    JSONObject row=new JSONObject();
                    row.put("id",parts[0]);row.put("typed_ok",typed[0].equals(ctx+prefix));
                    row.put("strip_size",strip.size());row.put("hit",strip.contains(parts[2]));
                    rows.put(row);
                    runOnMainSync(act::finish);
                    if(args.containsKey("inspect"))break;
                }
            }
            Bundle end=new Bundle();end.putString("result",rows.toString());
            if(args.containsKey("inspect"))end.putString("diagnostics",diagnostics.toString());
            finish(Activity.RESULT_OK,end);
        }catch(Exception e){Bundle b=new Bundle();b.putString("error",android.util.Log.getStackTraceString(e));finish(Activity.RESULT_CANCELED,b);}
    }
}

