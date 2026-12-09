package ink.satz;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;
import static ink.satz.AppChecks.require;

/** Exercise the real prompt activity and vault without changing the Android clock. Dedicated emulator only. */
public class PracticeChecks extends Instrumentation {
    public void onCreate(Bundle b){super.onCreate(b);start();}
    /** Visible texts from Satz's resources in the system language (#106), so the check runs in English and German alike. */
    private String text(int id){return getTargetContext().getString(id);}
    private View find(View view,boolean edit){
        if(edit?view instanceof EditText:view instanceof TextView&&text(ink.satz.keyboard.R.string.practice_check).contentEquals(((TextView)view).getText()))return view;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View v=find(group.getChildAt(i),edit);if(v!=null)return v;}}
        return null;
    }
    private TextView named(View v,String name){
        if(v instanceof TextView&&name.contentEquals(((TextView)v).getText()))return (TextView)v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){TextView t=named(g.getChildAt(i),name);if(t!=null)return t;}}
        return null;
    }
    public void onStart(){
        Bundle out=new Bundle();SharedPreferences pref=getTargetContext().getSharedPreferences("preferences",0);
        Map<String,?> orig=pref.getAll();String[] backup={null};Vault[] vault={null};
        // clear("practice") also drops the declined corrections, so they are kept aside with the touch data (#300).
        String[] touchGroups={"touch","touchHistogram","declined"};Object[] touchBackup=new Object[touchGroups.length];boolean[] touched={false};
        try{
            runOnMainSync(()->vault[0]=Vault.get(getTargetContext()));
            for(int i=0;i<80;i++){boolean[] ready={false};runOnMainSync(()->ready[0]=vault[0].ready);if(ready[0])break;SystemClock.sleep(50);}
            pref.edit().putBoolean("learn",true).putBoolean("private",false).putBoolean("touchPersonal",true).putLong("practiceDay",-1).putString(Lang.PREF,Lang.BOTH).commit();   // the prompts below are the bilingual ones (#301)
            // Practice picks the day's focus from slips and touch data when it opens (#121), so both are set aside first:
            // without them the day's sentences are PracticeSet.today(day).
            Throwable[] setup={null};
            runOnMainSync(()->{try{
                Vault v=vault[0];require(v.ready,"vault");backup[0]=v.list("practice").toString();
                java.lang.reflect.Field state=Vault.class.getDeclaredField("data");state.setAccessible(true);
                JSONObject data=(JSONObject)state.get(v);
                for(int i=0;i<touchGroups.length;i++)touchBackup[i]=data.opt(touchGroups[i]);
                touched[0]=true;v.clear("practice");v.clear("touch");
            }catch(Throwable failure){setup[0]=failure;}});
            if(setup[0]!=null)throw setup[0];
            PracticeActivity activity=(PracticeActivity)startActivitySync(new Intent(getTargetContext(),PracticeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            Throwable[] error={null};
            runOnMainSync(()->{try{
                Vault v=vault[0];
                require(v.practiceFocus(Vault.day()).isEmpty(),"focus without data");
                List<String> pack=PracticeSet.today(Vault.day());require(pack.size()==10&&new HashSet<>(pack).size()==10,"ten unique prompts");
                require(pack.equals(PracticeSet.today(Vault.day()))&&!pack.equals(PracticeSet.today(Vault.day()+1)),"repeatable daily rotation");
                String target=pack.get(0);java.util.regex.Matcher m=java.util.regex.Pattern.compile("[\\p{L}]{4,}").matcher(target);
                require(m.find(),"word in prompt");String good=m.group(),bad=good.substring(0,2)+good.charAt(1)+good.substring(2);
                View root=activity.getWindow().getDecorView();EditText input=(EditText)find(root,true);require(input!=null,"prompt entry");
                String first=target.substring(0,1).toLowerCase(Locale.ROOT);
                input.requestFocus();PracticeActivity.recordTap(new TouchTap("DE/46/1/10",first,"",Insights.KeyStats.bin(.3,0),-1),.3,1);
                PracticeActivity.recordTap(new TouchTap("DE/46/1/10",first,"",Insights.KeyStats.bin(.4,0),-1),.4,1);
                require(v.touchSummary().isEmpty(),"saved a tap before exercise confirmation");
                input.setText(target.substring(0,m.start())+bad+" ");find(root,false).performClick();
                require(input.getText().subSequence(input.getSelectionStart(),input.getSelectionEnd()).toString().equals(bad),"mistake selected for replacement");
                require(v.list("practice").length()==0,"saved before confirmation");
                input.setText(target);find(root,false).performClick();
                require(pref.getInt("practiceIndex",0)==1&&v.list("practice").length()==1,"confirmed exercise");
                require(v.touchSummary().size()==1&&v.touchSummary().get(0).contains("1 taps"),"first attempt once per position");
                Map<String,double[]> calibration=Collections.singletonMap("DE/46/1/10/"+first,new double[]{8,4});
                for(int i=0;i<5;i++)v.confirmTouches(calibration,target.hashCode());
                require(v.touchBias("DE/46/1/10",first)==0,"single exercise influenced touch");
                v.confirmTouches(calibration,21);require(v.touchBias("DE/46/1/10",first)==0,"two exercises influenced touch");
                v.confirmTouches(calibration,22);require(v.touchBias("DE/46/1/10",first)>0&&v.touchBias("DE/46/1/10",first)<=.18,"limited horizontal offset");
                require(v.touchBias("other",first)==0,"geometry isolation");
                v.clear("touch");require(v.touchSummary().isEmpty()&&v.touchBias("DE/46/1/10",first)==0,"touch reset");
                require(v.practiced(bad)==null,"single observation promoted");
                v.practiceError(bad,good,Vault.day());require(v.list("practice").getJSONObject(0).getJSONArray("seen").length()==1,"same day double count");
                v.practiceError(bad,good,Vault.day()+1);require(v.practiced(bad)==null,"two days promoted");
                v.practiceError(bad,good,Vault.day()+2);require(Predictor.norm(good).equals(v.practiced(bad)),"three-day correction");
                v.practiceError("tommorrow","tomorrow",101);v.practiceError("comming","coming",102);v.practiceError("tommorrow","tomorrow",103);
                require(v.practicePatterns().contains("m>"),"shared practice evidence");
                String other=bad.substring(0,bad.length()-1);v.practiceError(bad,other,Vault.day()+3);
                require(v.practiced(bad)==null,"conflicting evidence");
                v.clear("practice");require(v.practiced(bad)==null&&v.practicePatterns().isEmpty(),"forget learned corrections");
                // A slip fixed on two earlier days becomes the day's focus; today's fixes do not count yet (#121).
                v.practiceError("schreibne","schreiben",Vault.day()-2);v.practiceError("gehne","gehen",Vault.day());
                require(v.practiceFocus(Vault.day()).isEmpty(),"focus from one day or today's slip");
                v.practiceError("schreibne","schreiben",Vault.day()-1);
                PracticeSet.Focus focus=v.practiceFocus(Vault.day());
                require(focus.targets.size()==1&&"ne>en".equals(focus.targets.get(0).pattern),"slip focus");
                List<String> aimed=PracticeSet.today(Vault.day(),focus);int hits=0;
                for(String sentence:aimed)if(sentence.toLowerCase(Locale.ROOT).contains("en"))hits++;
                require(aimed.size()==10&&new HashSet<>(aimed).size()==10&&hits>=PracticeSet.FOCUSED,"sentences aimed at the slip");
                require(aimed.equals(PracticeSet.today(Vault.day(),focus))&&PracticeSet.aims(Vault.day(),focus).size()>=PracticeSet.FOCUSED,"focused day repeatable");
                v.clear("practice");require(v.practiceFocus(Vault.day()).isEmpty(),"focus forgotten with the corrections");
                for(int i=1;i<10;i++){
                    ((EditText)find(root,true)).setText(pack.get(i));find(root,false).performClick();
                }
                require(find(root,true)==null&&named(root,text(ink.satz.keyboard.R.string.practice_goal_done))!=null,"daily completion");
                named(root,text(ink.satz.keyboard.R.string.practice_more)).performClick();
                require(named(root,PracticeSet.prompt(Vault.day(),10))!=null,"bonus prompt");
                ((EditText)find(root,true)).setText(PracticeSet.prompt(Vault.day(),10));find(root,false).performClick();
                require(pref.getInt("practiceIndex",0)==11&&pref.getInt("practiceLimit",0)==20,"saved bonus progress");
                Set<String> unique=new HashSet<>(pack);
                for(int i=10;i<200;i++)require(unique.add(PracticeSet.prompt(Vault.day(),i)),"repeat in first 200 prompts");
                for(int i=0;i<5;i++)v.confirmExercise(bad,good,Vault.day(),12);
                v.confirmExercise(bad,good,Vault.day(),13);require(v.practiced(bad)==null,"two prompts promoted");
                v.confirmExercise(bad,good,Vault.day(),14);require(Predictor.norm(good).equals(v.practiced(bad)),"three distinct confirmed prompts");
                v.confirmExercise(bad,other,Vault.day(),15);require(v.practiced(bad)==null,"ambiguous prompt repair");
                activity.finish();
            }catch(Throwable failure){error[0]=failure;}});
            if(error[0]!=null)throw error[0];
            out.putString("result",new JSONObject().put("daily_prompt_and_progress",true).put("confirmed_only",true).put("distinct_days",true)
                .put("optional_bonus_progress",true).put("same_day_distinct_prompts",true).put("transfer_across_words",true).put("ambiguity_and_forgetting",true)
                .put("touch_confirmation_gating_and_reset",true).put("focus_from_own_slips",true).toString());
        }catch(Throwable failure){out.putString("error",android.util.Log.getStackTraceString(failure));}
        finally{
            runOnMainSync(()->{if(backup[0]!=null){vault[0].clear("practice");try{
                JSONArray old=new JSONArray(backup[0]);for(int i=0;i<old.length();i++){JSONObject item=old.getJSONObject(i);vault[0].list("practice").put(item);}
                if(touched[0]){
                    vault[0].clear("touch");
                    java.lang.reflect.Field state=Vault.class.getDeclaredField("data");state.setAccessible(true);
                    JSONObject data=(JSONObject)state.get(vault[0]);
                    for(int i=0;i<touchGroups.length;i++)if(touchBackup[i]!=null)data.put(touchGroups[i],touchBackup[i]);
                }
                // The rows put back above do not mark the Vault changed; without this the flush skips them.
                java.lang.reflect.Method changed=Vault.class.getDeclaredMethod("changed");changed.setAccessible(true);changed.invoke(vault[0]);
                vault[0].flush();
            }catch(Exception bad){throw new AssertionError(bad);}}});
            SharedPreferences.Editor restore=pref.edit();
            for(String key:new String[]{"learn","private","touchPersonal","practiceIndex","practiceLimit","practiceDay",Lang.PREF}){
                Object val=orig.get(key);if(val==null)restore.remove(key);else if(val instanceof Long)restore.putLong(key,(Long)val);else if(val instanceof Integer)restore.putInt(key,(Integer)val);else if(val instanceof String)restore.putString(key,(String)val);else restore.putBoolean(key,(Boolean)val);
            }restore.commit();
        }
        finish(out.containsKey("error")?Activity.RESULT_CANCELED:Activity.RESULT_OK,out);
    }
}

