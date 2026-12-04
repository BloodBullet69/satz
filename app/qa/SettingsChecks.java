package ink.satz;

import ink.satz.keyboard.R;
import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import org.json.*;

/** Drives the installed activity's native controls and dialogs, then restores the affected preferences. */
public class SettingsChecks extends Instrumentation {
    Settings activity;SharedPreferences prefs;JSONArray passed=new JSONArray();
    public void onCreate(Bundle b){super.onCreate(b);start();}
    View item(View v,String label){
        if(v instanceof TextView && ((TextView)v).getText().toString().startsWith(label))return v;
        if(label.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;
        if(v instanceof ViewGroup){ViewGroup group=(ViewGroup)v;for(int i=0;i<group.getChildCount();i++){View found=item(group.getChildAt(i),label);if(found!=null)return found;}}
        return null;
    }
    void click(String label){
        boolean[] found={false};
        runOnMainSync(()->{View v=item(activity.getWindow().getDecorView(),label);if(v!=null){found[0]=true;v.performClick();}});
        if(!found[0])throw new AssertionError("Missing control "+label);
        SystemClock.sleep(120);
    }
    /**
     * Taps a label on the open dialog card. The card rises into place, so the tap waits until the label has stood at
     * the same spot for four rounds (a little longer than the card moves) and then goes to its middle.
     */
    void dialog(String text){
        android.graphics.Rect last=null;int still=0;
        for(int i=0;i<60;i++){
            AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();android.graphics.Rect r=null;
            if(root!=null)for(AccessibilityNodeInfo node:root.findAccessibilityNodeInfosByText(text)){
                if(!text.equalsIgnoreCase(String.valueOf(node.getText())))continue;
                r=new android.graphics.Rect();node.getBoundsInScreen(r);break;
            }
            still=r!=null&&r.equals(last)?still+1:0;last=r;
            if(still>=4){
                long t=SystemClock.uptimeMillis();for(int act:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
                    MotionEvent e=MotionEvent.obtain(t,SystemClock.uptimeMillis(),act,r.centerX(),r.centerY(),0);
                    e.setSource(InputDevice.SOURCE_TOUCHSCREEN);getUiAutomation().injectInputEvent(e,true);e.recycle();}
                SystemClock.sleep(350);return;
            }
            SystemClock.sleep(80);
        }
        throw new AssertionError("Missing dialog choice "+text);
    }
    /** Labels and choices come from Satz's own resources in the system language (#106), so the check runs in English and German alike. */
    String s(int id,Object... args){return activity.getString(id,args);}
    String option(int array,int index){return activity.getResources().getStringArray(array)[index];}
    void check(String name,boolean pass){if(!pass)throw new AssertionError(name);passed.put(name);}
    AccessibilityNodeInfo editable(AccessibilityNodeInfo root){
        if(root==null)return null;if(root.isEditable())return root;
        for(int i=0;i<root.getChildCount();i++){AccessibilityNodeInfo field=editable(root.getChild(i));if(field!=null)return field;}
        return null;
    }
    public void onStart(){
        Bundle out=new Bundle();int status=Activity.RESULT_CANCELED;
        prefs=getTargetContext().getSharedPreferences("preferences",0);
        java.util.Map<String,?> original=prefs.getAll();
        try{
            activity=(Settings)startActivitySync(new Intent(getTargetContext(),Settings.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            if(!prefs.getBoolean("setupSeen",false))runOnMainSync(activity::onBackPressed);
            SystemClock.sleep(700);click(s(R.string.home_dictation));
            // Since 0.8.0 the model may be missing: then the page offers its two steps instead of the try field.
            if(ink.satz.VoiceModel.available(activity))click(s(R.string.voice_clear));
            else{View[] step={null};runOnMainSync(()->step[0]=item(activity.getWindow().getDecorView(),s(R.string.voice_model_step_download)));check("dictation without model offers the download",step[0]!=null);}
            // The design browser also has a row of its own on home.
            click(activity.getString(R.string.home_back_description));click(s(R.string.design_title));
            {View[] intro={null};runOnMainSync(()->intro[0]=item(activity.getWindow().getDecorView(),s(R.string.design_intro)));check("design page from home",intro[0]!=null);}
            click(activity.getString(R.string.home_back_description));click(s(R.string.home_keys));click(s(R.string.keys_height));dialog(option(R.array.keys_heights,4));check("height dialog",prefs.getInt("height",46)==54);
            click(s(R.string.keys_height_landscape));dialog(option(R.array.keys_heights_landscape,2));check("landscape height dialog",prefs.getInt("heightLand",35)==40);
            click(s(R.string.keys_layout));dialog("QWERTY");check("layout dialog",prefs.getString("layout","").equals("QWERTY"));
            // The accent moved to the page "Design" with the keyboard designs; a tile there chooses a design at once.
            prefs.edit().putString("theme","satz-schwarz").remove("themeAccent").commit();
            click(s(R.string.design_title));click(option(R.array.keys_accents,1));check("accent selection",prefs.getInt("accent",0)==0xffadd9ef&&"ice".equals(prefs.getString("themeAccent","")));
            click(ink.satz.KeyboardTheme.design(activity,"mitternacht").name(activity));check("design choice","mitternacht".equals(prefs.getString("theme","")));
            click(activity.getString(R.string.home_back_description));
            click(s(R.string.keys_haptic_style));dialog(option(R.array.keys_haptic_levels,0));check("haptic selection",prefs.getInt("hapticLevel",2)==0);
            boolean numbers=prefs.getBoolean("numbers",true);click(s(R.string.keys_numbers));check("number row toggle",prefs.getBoolean("numbers",true)!=numbers);
            click(activity.getString(R.string.home_back_description));click(s(R.string.home_prediction));boolean learn=prefs.getBoolean("learn",true);click(s(R.string.pred_learn));check("learning switch",prefs.getBoolean("learn",true)!=learn);
            click(activity.getString(R.string.home_back_description));click(s(R.string.home_keys));click(s(R.string.keys_umlauts));check("enable dedicated umlaut row",prefs.getBoolean("umlautKeys",false));
            click(s(R.string.keys_hold_a));dialog("ä / Ä");check("change primary A alternate",prefs.getBoolean("aUmlaut",false));
            click(activity.getString(R.string.home_back_description));click(s(R.string.home_prediction));boolean correct=prefs.getBoolean("autocorrect",true);click(s(R.string.pred_autocorrect));check("automatic correction switch",prefs.getBoolean("autocorrect",true)!=correct);
            click(activity.getString(R.string.home_back_description));click(s(R.string.home_keys));boolean hints=prefs.getBoolean("hints",true);click(s(R.string.keys_hints));check("hint toggle",prefs.getBoolean("hints",true)!=hints);
            click(s(R.string.keys_hold));dialog(option(R.array.keys_holds,0));check("hold time",prefs.getInt("holdMs",0)==150);
            click(s(R.string.keys_cursor_speed));dialog(option(R.array.keys_cursor_speeds,3));check("cursor speed",prefs.getInt("cursorStride",14)==10);
            boolean preview=prefs.getBoolean("keyPreview",false);click(s(R.string.keys_preview));check("key preview toggle",prefs.getBoolean("keyPreview",false)!=preview);
            click(s(R.string.keys_lift));dialog(option(R.array.keys_lifts,2));check("bottom lift",prefs.getInt("lift",0)==12);
            // Advanced keys: a sign for q, a swap on ?123, the calculator pad, then everything reset in one go.
            prefs.edit().remove("hintKeys").remove("symbolKeys").remove("numpad").commit();
            click(s(R.string.adv_title));click(s(R.string.adv_key,"q",prefs.getString("layout","QWERTZ").equals("QWERTZ")?"%":"@"));dialog("1");check("advanced: sign for q","q1".equals(prefs.getString("hintKeys","")));
            click(option(R.array.adv_layers,1));click(s(R.string.adv_sign,"@"));click(s(R.string.adv_sign,"#"));check("advanced: swap on ?123",prefs.getString("symbolKeys","").startsWith("1234567890#@$"));
            click(option(R.array.adv_layers,3));click(s(R.string.adv_numpad));dialog(option(R.array.adv_numpad_orders,1));check("advanced: calculator pad","calc".equals(prefs.getString("numpad","")));
            click(s(R.string.adv_reset_all));dialog(s(R.string.adv_reset));check("advanced: reset all",!prefs.contains("hintKeys")&&!prefs.contains("symbolKeys")&&!prefs.contains("numpad"));
            click(activity.getString(R.string.home_back_description));
            click(activity.getString(R.string.home_back_description));click(s(R.string.home_prediction));boolean copy=prefs.getBoolean("editorContext",true);click(s(R.string.pred_editor));check("editor retrieval toggle",prefs.getBoolean("editorContext",true)!=copy);boolean starts=prefs.getBoolean("sentenceStarts",true);click(s(R.string.pred_sentence_starts));check("sentence start toggle",prefs.getBoolean("sentenceStarts",true)!=starts);boolean phrases=prefs.getBoolean("phrases",false);click(s(R.string.pred_phrases));check("phrase toggle",prefs.getBoolean("phrases",false)!=phrases);
            click(activity.getString(R.string.home_back_description));click(s(R.string.home_keys));click(s(R.string.toolbar_title));click(s(R.string.toolbar_move,s(R.string.tool_emoji)));check("toolbar reorder",prefs.getString("tools","").startsWith("Emoji"));
            click(s(R.string.tool_clipboard));check("toolbar visibility",!prefs.getString("tools","").contains("Clipboard"));
            // Back returns to where the page was opened from: Toolbar → Keys and appearance → home.
            click(activity.getString(R.string.home_back_description));click(activity.getString(R.string.home_back_description));click(s(R.string.home_prediction));click(s(R.string.pred_dictionary));click(s(R.string.pred_add_word));
            boolean written=false;for(int tries=0;tries<25&&!written;tries++){
                getUiAutomation().clearCache();AccessibilityNodeInfo entry=editable(getUiAutomation().getRootInActiveWindow());
                if(entry==null){SystemClock.sleep(120);continue;}
                Bundle arg=new Bundle();arg.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"Satzdialogprobe");
                written=entry.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,arg);SystemClock.sleep(120);
            }
            check("dictionary dialog editing",written);dialog(s(R.string.settings_save));click("Satzdialogprobe");dialog(s(R.string.settings_remove));
            check("dictionary removal",Vault.get(activity).explicit("Satzdialogprobe").isEmpty());
            // Setup step 3 "Choose a design" (shown while Satz is the keyboard in use): skipping it moves on to the microphone.
            prefs.edit().remove("setupDesign").commit();
            click(activity.getString(R.string.home_back_description));click(activity.getString(R.string.home_back_description));click(s(R.string.home_about));click(s(R.string.setup_title));
            View[] skip={null};runOnMainSync(()->skip[0]=item(activity.getWindow().getDecorView(),s(R.string.setup_design_later)));
            if(skip[0]!=null){click(s(R.string.setup_design_later));check("setup design step skipped",prefs.getBoolean("setupDesign",false));}
            runOnMainSync(activity::onBackPressed);SystemClock.sleep(400);
            out.putString("result",new JSONObject().put("passed",passed).toString());status=Activity.RESULT_OK;
        }catch(Throwable failure){out.putString("error","After "+passed+" "+android.util.Log.getStackTraceString(failure));}
        finally{
            SharedPreferences.Editor restore=prefs.edit();
            for(String key:new String[]{"setupSeen","hintKeys","symbolKeys","numpad","height","heightLand","layout","accent","hapticStyle","hapticLevel","cursorStride","keyPreview","numbers","learn","tools","hints","holdMs","lift","editorContext","sentenceStarts","phrases","umlautKeys","aUmlaut","autocorrect","theme","themeAccent","themeSystem","setupDesign"}){
                Object v=original.get(key);if(v==null)restore.remove(key);else if(v instanceof Integer)restore.putInt(key,(Integer)v);else if(v instanceof Boolean)restore.putBoolean(key,(Boolean)v);else restore.putString(key,(String)v);
            }
            restore.commit();
        }
        finish(status,out);
    }
}
