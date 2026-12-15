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
        // The run switches the umlaut row on and expects it off at first; an emulator where it was left on starts from the default (#355).
        prefs.edit().remove("umlautKeys").commit();
        java.io.File paused=new java.io.File(getTargetContext().getNoBackupFilesDir(),"context-run.v1");
        // A real marker (a pause of the installed build) survives the check: it is put back afterwards, byte for byte.
        byte[] before=null;
        if(paused.exists())try{before=java.nio.file.Files.readAllBytes(paused.toPath());}catch(java.io.IOException unreadable){}
        try{
            // The safety net's notice: a marker that counts two unfinished starts of this build pauses the model; home says so
            // once, "Got it" dismisses it for this build. The marker goes again before anything else runs.
            try(java.io.FileOutputStream f=new java.io.FileOutputStream(paused)){f.write((Predictor.build(getTargetContext())+":"+Predictor.STRIKES).getBytes("US-ASCII"));}
            prefs.edit().remove("contextPauseNoticeSeen").commit();
            activity=(Settings)startActivitySync(new Intent(getTargetContext(),Settings.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            if(!prefs.getBoolean("setupSeen",false))runOnMainSync(activity::onBackPressed);
            SystemClock.sleep(700);
            {View[] n={null};runOnMainSync(()->n[0]=item(activity.getWindow().getDecorView(),s(R.string.context_paused_title)));check("paused model noticed on home",n[0]!=null);}
            click(s(R.string.context_paused_ok));
            {View[] n={null};runOnMainSync(()->n[0]=item(activity.getWindow().getDecorView(),s(R.string.context_paused_title)));check("notice gone after dismissing",n[0]==null&&!Predictor.pauseNoticeDue(activity));}
            paused.delete();check("no notice without the marker",!Predictor.pausedBySafetyNet(activity));
            click(s(R.string.home_dictation));
            // Since 0.8.0 the model may be missing: then the page offers its two steps instead of the try field.
            if(ink.satz.VoiceModel.available(activity))click(s(R.string.voice_clear));
            else{View[] step={null};runOnMainSync(()->step[0]=item(activity.getWindow().getDecorView(),s(R.string.voice_model_step_download)));check("dictation without model offers the download",step[0]!=null);}
            // The design browser also has a row of its own on home, in a group at the end.
            click(activity.getString(R.string.home_back_description));click(s(R.string.design_title));
            {View[] intro={null};runOnMainSync(()->intro[0]=item(activity.getWindow().getDecorView(),s(R.string.design_intro)));check("design page from home",intro[0]!=null);}
            // The Charakter stepper has a page of its own under "Design" (maintainer's wish of 2026-12-04).
            {View[] row={null};runOnMainSync(()->{java.util.ArrayList<View> all=new java.util.ArrayList<>();activity.getWindow().getDecorView().findViewsWithText(all,s(R.string.charakter_title),View.FIND_VIEWS_WITH_TEXT);for(View v:all)if(v.getParent() instanceof View&&"captions".equals(((View)v.getParent()).getTag(R.id.kit_role)))row[0]=v;if(row[0]!=null)row[0].performClick();});check("charakter row on design",row[0]!=null);SystemClock.sleep(120);}
            {View[] ms={null};runOnMainSync(()->ms[0]=item(activity.getWindow().getDecorView(),s(R.string.milestones_title)));check("charakter page shows milestones",ms[0]!=null);}
            {View[] level={null};String[] levels=activity.getResources().getStringArray(R.array.charakter_levels);runOnMainSync(()->level[0]=item(activity.getWindow().getDecorView(),levels[ink.satz.Charakter.level(prefs)]));check("charakter page from design",level[0]!=null);}
            click(activity.getString(R.string.home_back_description));
            click(activity.getString(R.string.home_back_description));click(s(R.string.home_keys));click(s(R.string.keys_size_title));click(s(R.string.keys_height));dialog(option(R.array.keys_heights,4));check("height dialog",prefs.getInt("height",46)==54);
            click(s(R.string.keys_height_landscape));dialog(option(R.array.keys_heights_landscape,2));check("landscape height dialog",prefs.getInt("heightLand",35)==40);
            // The keys page leads to four themes (2026-12-10); each row sits on the page of its theme.
            click(activity.getString(R.string.home_back_description));click(s(R.string.keys_language_title));click(s(R.string.keys_layout));dialog("QWERTY");check("layout dialog",prefs.getString("layout","").equals("QWERTY"));
            click(activity.getString(R.string.home_back_description));
            // The accent moved to the page "Design" with the keyboard designs; a tile there chooses a design at once.
            prefs.edit().putString("theme","satz-schwarz").remove("themeAccent").commit();
            click(s(R.string.design_title));click(option(R.array.keys_accents,1));check("accent selection",prefs.getInt("accent",0)==0xffadd9ef&&"ice".equals(prefs.getString("themeAccent","")));
            click(ink.satz.KeyboardTheme.design(activity,"mitternacht").name(activity));check("design choice","mitternacht".equals(prefs.getString("theme","")));
            click(activity.getString(R.string.home_back_description));
            click(s(R.string.keys_feel_title));click(s(R.string.keys_haptic_style));dialog(option(R.array.keys_haptic_levels,0));check("haptic selection",prefs.getInt("hapticLevel",2)==0);
            click(activity.getString(R.string.home_back_description));click(s(R.string.keys_language_title));boolean numbers=prefs.getBoolean("numbers",true);click(s(R.string.keys_numbers));check("number row toggle",prefs.getBoolean("numbers",true)!=numbers);
            click(activity.getString(R.string.home_back_description));click(activity.getString(R.string.home_back_description));click(s(R.string.home_prediction));boolean learn=prefs.getBoolean("learn",true);click(s(R.string.pred_learn));check("learning switch",prefs.getBoolean("learn",true)!=learn);
            click(activity.getString(R.string.home_back_description));click(s(R.string.home_keys));click(s(R.string.keys_language_title));click(s(R.string.keys_umlauts));check("enable dedicated umlaut row",prefs.getBoolean("umlautKeys",false));
            click(s(R.string.keys_hold_a));dialog("ä / Ä");check("change primary A alternate",prefs.getBoolean("aUmlaut",false));
            click(activity.getString(R.string.home_back_description));click(activity.getString(R.string.home_back_description));click(s(R.string.home_prediction));boolean correct=prefs.getBoolean("autocorrect",true);click(s(R.string.pred_autocorrect));check("automatic correction switch",prefs.getBoolean("autocorrect",true)!=correct);
            click(activity.getString(R.string.home_back_description));click(s(R.string.home_keys));click(s(R.string.keys_typing_title));boolean hints=prefs.getBoolean("hints",true);click(s(R.string.keys_hints));check("hint toggle",prefs.getBoolean("hints",true)!=hints);
            click(activity.getString(R.string.home_back_description));click(s(R.string.keys_feel_title));click(s(R.string.keys_hold));dialog(option(R.array.keys_holds,0));check("hold time",prefs.getInt("holdMs",0)==150);
            click(s(R.string.keys_cursor_speed));dialog(option(R.array.keys_cursor_speeds,3));check("cursor speed",prefs.getInt("cursorStride",14)==10);
            click(activity.getString(R.string.home_back_description));click(s(R.string.keys_typing_title));boolean preview=prefs.getBoolean("keyPreview",false);click(s(R.string.keys_preview));check("key preview toggle",prefs.getBoolean("keyPreview",false)!=preview);
            click(activity.getString(R.string.home_back_description));click(s(R.string.keys_size_title));click(s(R.string.keys_lift));dialog(option(R.array.keys_lifts,2));check("bottom lift",prefs.getInt("lift",0)==12);
            click(activity.getString(R.string.home_back_description));
            // Advanced keys: a sign for q, a swap on ?123, the calculator pad, then everything reset in one go.
            prefs.edit().remove("hintKeys").remove("symbolKeys").remove("numpad").remove("periodHold").commit();
            click(s(R.string.adv_title));click(s(R.string.adv_key,"q",prefs.getString("layout","QWERTZ").equals("QWERTZ")?"%":"@"));dialog("1");check("advanced: sign for q","q1".equals(prefs.getString("hintKeys","")));
            click(option(R.array.adv_layers,1));click(s(R.string.adv_sign,"@"));click(s(R.string.adv_sign,"#"));check("advanced: swap on ?123",prefs.getString("symbolKeys","").startsWith("1234567890#@$"));
            click(option(R.array.adv_layers,3));click(s(R.string.adv_numpad));dialog(option(R.array.adv_numpad_orders,1));check("advanced: calculator pad","calc".equals(prefs.getString("numpad","")));
            click(option(R.array.adv_layers,0));click(s(R.string.adv_period));dialog(option(R.array.adv_period_options,1));check("advanced: period hold","signs".equals(prefs.getString("periodHold","")));
            click(s(R.string.adv_reset_all));dialog(s(R.string.adv_reset));check("advanced: reset all",!prefs.contains("hintKeys")&&!prefs.contains("symbolKeys")&&!prefs.contains("numpad")&&!prefs.contains("periodHold"));
            click(activity.getString(R.string.home_back_description));
            click(activity.getString(R.string.home_back_description));click(s(R.string.home_prediction));boolean copy=prefs.getBoolean("editorContext",true);click(s(R.string.pred_editor));check("editor retrieval toggle",prefs.getBoolean("editorContext",true)!=copy);boolean starts=prefs.getBoolean("sentenceStarts",false);click(s(R.string.pred_sentence_starts));check("sentence start toggle",prefs.getBoolean("sentenceStarts",false)!=starts);boolean phrases=prefs.getBoolean("phrases",false);click(s(R.string.pred_phrases));check("phrase toggle",prefs.getBoolean("phrases",false)!=phrases);
            click(activity.getString(R.string.home_back_description));click(s(R.string.home_keys));click(s(R.string.toolbar_title));click(s(R.string.toolbar_move,s(R.string.tool_emoji)));check("toolbar reorder",prefs.getString("tools","").startsWith("Emoji"));
            click(s(R.string.tool_clipboard));check("toolbar visibility",!prefs.getString("tools","").contains("Clipboard"));
            // Back returns to where the page was opened from: Toolbar → Keys and appearance → home.
            click(activity.getString(R.string.home_back_description));click(activity.getString(R.string.home_back_description));click(s(R.string.home_prediction));click(s(R.string.pred_dictionary));click(s(R.string.pred_add_word));
            boolean written=false;for(int tries=0;tries<25&&!written;tries++){
                if(Build.VERSION.SDK_INT>=33)getUiAutomation().clearCache();AccessibilityNodeInfo entry=editable(getUiAutomation().getRootInActiveWindow());
                if(entry==null){SystemClock.sleep(120);continue;}
                Bundle arg=new Bundle();arg.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"Satzdialogprobe");
                written=entry.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,arg);SystemClock.sleep(120);
            }
            check("dictionary dialog editing",written);dialog(s(R.string.settings_save));click("Satzdialogprobe");dialog(s(R.string.settings_remove));
            check("dictionary removal",Vault.get(activity).explicit("Satzdialogprobe").isEmpty());
            // Setup step 3 "Choose languages" and step 4 "Choose a design" (shown while Satz is the keyboard in use): English only
            // sets the typing language and QWERTY and moves on to the design; skipping that moves on to the microphone.
            prefs.edit().remove("setupLanguages").remove("setupDesign").putString("layout","QWERTZ").commit();
            click(activity.getString(R.string.home_back_description));click(activity.getString(R.string.home_back_description));click(s(R.string.home_about));click(s(R.string.setup_title));
            View[] english={null};runOnMainSync(()->english[0]=item(activity.getWindow().getDecorView(),s(R.string.languages_english)));
            if(english[0]!=null){click(s(R.string.languages_english));check("setup languages step: English only",prefs.getBoolean("setupLanguages",false)&&"en".equals(prefs.getString("languages",""))&&"QWERTY".equals(prefs.getString("layout","")));}
            View[] skip={null};runOnMainSync(()->skip[0]=item(activity.getWindow().getDecorView(),s(R.string.setup_design_later)));
            if(skip[0]!=null){click(s(R.string.setup_design_later));check("setup design step skipped",prefs.getBoolean("setupDesign",false));}
            runOnMainSync(activity::onBackPressed);SystemClock.sleep(400);
            out.putString("result",new JSONObject().put("passed",passed).toString());status=Activity.RESULT_OK;
        }catch(Throwable failure){out.putString("error","After "+passed+" "+android.util.Log.getStackTraceString(failure));}
        finally{
            paused.delete();
            if(before!=null)try(java.io.FileOutputStream f=new java.io.FileOutputStream(paused)){f.write(before);}catch(java.io.IOException unwritable){}
            SharedPreferences.Editor restore=prefs.edit();
            for(String key:new String[]{"contextPauseNoticeSeen","setupSeen","hintKeys","symbolKeys","numpad","periodHold","height","heightLand","layout","layoutBefore","accent","hapticStyle","hapticLevel","cursorStride","keyPreview","numbers","learn","tools","hints","holdMs","lift","editorContext","sentenceStarts","phrases","umlautKeys","aUmlaut","autocorrect","theme","themeAccent","themeSystem","setupDesign","setupLanguages","languages"}){
                Object v=original.get(key);if(v==null)restore.remove(key);else if(v instanceof Integer)restore.putInt(key,(Integer)v);else if(v instanceof Boolean)restore.putBoolean(key,(Boolean)v);else restore.putString(key,(String)v);
            }
            restore.commit();
        }
        finish(status,out);
    }
}
