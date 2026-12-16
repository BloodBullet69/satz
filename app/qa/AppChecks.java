package ink.satz;

import android.app.*;
import android.content.Context;
import android.os.*;
import org.json.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Runs in the signed app's process. Fixture texts and references exist only in the QA APK. */
public class AppChecks extends Instrumentation {
    private Bundle args;
    public void onCreate(Bundle b){super.onCreate(b);args=b;start();}
    static boolean hit(List<String> predictions,String target){
        for(String word:predictions)if(word.equalsIgnoreCase(target))return true;
        return false;
    }
    static JSONObject times(List<Long> values)throws Exception{
        Collections.sort(values);JSONObject r=new JSONObject();
        for(int p:new int[]{50,95,99})r.put("p"+p+"_ms",values.get((values.size()*p+99)/100-1)/1e6);
        return r;
    }
    static void require(boolean test,String detail){if(!test)throw new AssertionError(detail);}
    static void awaitSnapshot(Vault vault)throws Exception{
        java.lang.reflect.Field writer=Vault.class.getDeclaredField("io");writer.setAccessible(true);
        ((java.util.concurrent.ExecutorService)writer.get(vault)).submit(()->{}).get(10,java.util.concurrent.TimeUnit.SECONDS);
    }
    private static void activityFixture(Context c,Vault v,String mode)throws Exception{
        android.content.SharedPreferences prefs=c.getSharedPreferences("preferences",0);
        String[] flags={"activityCounts","learn","private","autocorrect"};
        JSONArray backup=v.list("qaActivityBackup");
        if(mode.equals("activity-prepare")){
            if(backup.length()==0){
                JSONObject saved=new JSONObject();
                for(String f:flags)if(prefs.contains(f))saved.put(f,prefs.getBoolean(f,false));
                saved.put("rows",new JSONArray(v.list("activityDays").toString()));backup.put(saved);
            }
            v.clear("activityDays");
            prefs.edit().putBoolean("activityCounts",true).putBoolean("learn",true)
                .putBoolean("private",false).putBoolean("autocorrect",true).commit();
        }else if(mode.equals("activity-restore")){
            if(backup.length()==0)return;
            JSONObject saved=backup.getJSONObject(0);
            v.clear("activityDays");
            JSONArray rows=saved.getJSONArray("rows");
            for(int i=0;i<rows.length();i++)v.list("activityDays").put(rows.get(i));
            android.content.SharedPreferences.Editor restore=prefs.edit();
            for(String f:flags){if(saved.has(f))restore.putBoolean(f,saved.getBoolean(f));else restore.remove(f);}
            restore.commit();
            v.clear("qaActivityBackup");
        }else{
            Insights.LearningDailyLog log=v.dailyLog(30);
            require(log!=null && log.days()==30,"Missing daily activity");
            int last=log.days()-1;
            require(log.acceptedSuggestions[last]==1,"Expected one accepted suggestion, got "+log.acceptedSuggestions[last]);
            require(log.appliedCorrections[last]==0 && log.undoneCorrections[last]==1,"Immediate undo was counted as applied");
            v.clear("activityDays");
            require(v.dailyLog(30)==null,"Daily activity reset failed");
        }
    }
    /** Personal memory (stage 0): prepare forgets the probe words in the memory only, audit reads what the typing stage left. */
    private static final String[] MEMORY_PROBES={"kobaltwiese","tomorrow","ist","isz","geheimfarn","sperrlotus"};
    /** Repairs the typing stage makes with the cursor inside a word (SatzIME.trackRevision). */
    private static final String[][] REVISIONS={{"wahrscheinlcih","wahrscheinlich"},{"vielleihct","vielleicht"},{"sicherlcih","sicherlich"}};
    private static int revisionDays(Vault v,String wrong,String right,boolean remove){
        JSONArray pairs=v.list("practice");int days=0;
        for(int i=pairs.length()-1;i>=0;i--){JSONObject row=pairs.optJSONObject(i);
            if(row!=null&&wrong.equals(row.optString("key"))&&right.equals(row.optString("text"))){JSONArray seen=row.optJSONArray("seen");days=seen==null?0:seen.length();if(remove)v.remove("practice",i);}}
        return days;
    }
    private static JSONObject memoryFixture(Context c,Vault v,String mode)throws Exception{
        android.content.SharedPreferences prefs=c.getSharedPreferences("preferences",0);
        String[] flags={"learn","private","autocorrect","activityCounts"};
        JSONArray backup=v.list("qaMemoryBackup");WordMemory m=v.memory;JSONObject r=new JSONObject();
        m.drain(); // Changes run on the memory's own thread; read only after they are done.
        if(mode.equals("memory-prepare")){
            // saveItem marks the Vault changed, so the backup reaches the disk before this process ends.
            if(backup.length()==0){JSONObject saved=new JSONObject();for(String f:flags)if(prefs.contains(f))saved.put(f,prefs.getBoolean(f,false));v.saveItem("qaMemoryBackup","original",saved.toString());}
            // Vault.forget also drops the declined correction the Undo step leaves for "isz", so a second run starts the same.
            v.forget("isz");for(String w:MEMORY_PROBES)m.forget(w);for(String[] p:REVISIONS)revisionDays(v,p[0],p[1],true);m.drain();
            // Shadow counters are daily sums and follow the opt-in for daily learning activity.
            prefs.edit().putBoolean("learn",true).putBoolean("private",false).putBoolean("autocorrect",true).putBoolean("activityCounts",true).commit();
        }else if(mode.equals("memory-restore")){
            v.forget("isz");for(String w:MEMORY_PROBES)if(!w.equals("tomorrow")&&!w.equals("ist"))m.forget(w);for(String[] p:REVISIONS)revisionDays(v,p[0],p[1],true);m.drain();
            require(backup.length()>0,"memory fixture backup missing");
            JSONObject saved=new JSONObject(backup.getJSONObject(0).getString("text"));android.content.SharedPreferences.Editor restore=prefs.edit();
            for(String f:flags){if(saved.has(f))restore.putBoolean(f,saved.getBoolean(f));else restore.remove(f);}
            restore.commit();v.clear("qaMemoryBackup");
        }else{
            String S=WordMemory.START;
            require(m.count("kobaltwiese",WordMemory.Origin.TYPED)==2,"typed word counted "+m.count("kobaltwiese",WordMemory.Origin.TYPED)+" times, expected 2 (a jump back into the word must not count it)");
            require(m.count("kobaltwiese",WordMemory.Field.NOTE)>=2,"field kind not counted");
            require(m.pair(S,"kobaltwiese")[0]>=1&&m.pair("kobaltwiese","kobaltwiese")[0]>=1,"pairs not counted");
            require(m.count("tomorrow",WordMemory.Origin.CHOSEN)==1,"chosen suggestion not counted");
            require(m.count("ist",WordMemory.Origin.CORRECTED)>=1,"kept correction not counted");
            require(m.count("isz",WordMemory.Origin.RESTORED)==1&&m.count("isz",WordMemory.Origin.CORRECTED)==0,"restored spelling not counted");
            require(m.count("geheimfarn")==0,"password field learned");
            require(m.count("sperrlotus")==0,"field without personalized learning learned");
            require(revisionDays(v,REVISIONS[0][0],REVISIONS[0][1],false)==1,"repair inside the word not recorded");
            require(revisionDays(v,REVISIONS[1][0],REVISIONS[1][1],false)==1,"repair of a word taken up again not recorded");
            require(revisionDays(v,REVISIONS[2][0],REVISIONS[2][1],false)==1,"repair left by leaving the field not recorded");
            for(String[] p:REVISIONS)require(v.mistakes().contains(p[0]),"typo corrected once still offered: "+p[0]);
            int shadow=0;for(int n:m.shadow(Vault.day()))shadow+=n;
            require(shadow>0,"no shadow counters");
            v.forget("kobaltwiese");m.drain();
            require(m.count("kobaltwiese")==0&&m.pair(S,"kobaltwiese")[0]==0,"forget");
            r.put("typed",true).put("cursor_jump_not_counted",true).put("field_kind",true).put("pairs_and_sentence_start",true).put("chosen",true).put("corrected",true)
                .put("restored",true).put("revision_inside_word",true).put("revision_resumed_word",true).put("revision_field_left",true).put("corrected_once_not_offered",true).put("password_not_learned",true).put("no_personalized_learning_flag",true).put("shadow_words",shadow).put("forget",true);
        }
        return r;
    }
    /** Settings the typing, speed and accepted-context checks assume: the shipped defaults, clipboard history off so the check enables it itself. */
    private static final String[] TYPING_FLAGS={"learn","private","capital","autocorrect","numbers","clips"};
    private static final boolean[] TYPING_VALUES={true,false,true,true,true,false};
    private static void typingFixture(Context c,Vault vault,boolean restore,boolean personal)throws JSONException{
        // Keep the backup inside the encrypted vault so it survives the IME process restart.
        final String backupGroup=personal?"qaPersonalRepairFixture":"qaTypingFixture";
        android.content.SharedPreferences prefs=c.getSharedPreferences("preferences",0);
        JSONArray backup=vault.list(backupGroup);
        // Clips are part of the fixture: a favorite "Satz QA clipboard" left by an aborted run shows "Remove from favorites" and every later run fails.
        String[] groups=personal?new String[]{"practice"}:new String[]{"shortcuts","dictionary","clips"};
        if(restore){
            if(backup.length()==0)return;
            JSONObject original=new JSONObject(backup.getJSONObject(0).getString("text"));
            for(String group:groups){
                // Backups written before clips were part of the fixture have no clips entry; leave clips as they are then.
                JSONArray saved=original.optJSONArray(group);if(saved==null)continue;
                JSONArray current=vault.list(group);
                while(current.length()>0)current.remove(current.length()-1);
                for(int i=0;i<saved.length();i++)current.put(saved.get(i));
            }
            JSONObject flags=original.optJSONObject("prefs");
            if(flags!=null){
                android.content.SharedPreferences.Editor put=prefs.edit();
                for(String f:TYPING_FLAGS){if(flags.has(f))put.putBoolean(f,flags.getBoolean(f));else put.remove(f);}
                // The tools as they were (the fixture adds Cursor, which is off by default since 11.12.2026).
                if(original.optBoolean("toolsKnown")){if(original.has("tools"))put.putString("tools",original.getString("tools"));else put.remove("tools");}
                require(put.commit(),"restore typing fixture settings");
            }
            // Removing the backup also marks the restored lists dirty for the same atomic write.
            vault.remove(backupGroup,0);
        }else{
            if(backup.length()==0){
                JSONObject original=new JSONObject();
                for(String group:groups)original.put(group,new JSONArray(vault.list(group).toString()));
                if(!personal){JSONObject flags=new JSONObject();for(String f:TYPING_FLAGS)if(prefs.contains(f))flags.put(f,prefs.getBoolean(f,false));original.put("prefs",flags);original.put("toolsKnown",true);if(prefs.contains("tools"))original.put("tools",prefs.getString("tools",""));}
                vault.saveItem(backupGroup,"original",original.toString());
            }
            if(personal){
                vault.clear("practice");
                vault.saveItem("practice","sufmerksanleit","aufmerksamkeit");
                JSONObject pair=vault.list("practice").getJSONObject(0);
                pair.put("seen",new JSONArray().put(Vault.day()-2).put(Vault.day()-1));

                vault.flush();return;
            }
            vault.clear("clips");
            android.content.SharedPreferences.Editor put=prefs.edit();for(int i=0;i<TYPING_FLAGS.length;i++)put.putBoolean(TYPING_FLAGS[i],TYPING_VALUES[i]);
            put.putString("tools",Board.TOOLS_BEFORE+",Cursor"); // the typing check moves the cursor through the Cursor tool and switches Layout
            require(put.commit(),"apply typing fixture settings");
            vault.saveItem("shortcuts","satzqa","See you tomorrow");
            vault.saveItem("dictionary","Satzprobename","Satzprobename");
            require(vault.explicit("satzqa").contains("See you tomorrow")
                &&vault.explicit("satzpro").contains("Satzprobename"),"typing fixture vocabulary");
        }
        vault.flush();
    }
    public void onStart(){
        Bundle out=new Bundle();JSONObject result=new JSONObject();
        try{
            Context c=getTargetContext();
            String mode=args.getString("mode","");
            if(mode.equals("voice-draft")||mode.equals("seed-public-voice")){
                result=mode.equals("voice-draft")?DraftChecks.tenMinutes(c):DraftChecks.seed(getContext(),c);
                out.putString("result",result.toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.equals("touch-cost")){
                try(Predictor predictor=new Predictor(c)){
                    SpaceCorrection model=predictor.spellModel();
                    String[][] cases={{"is","z","t"},{"thank","f","g"},{"möch","t","z"},{"forw","a","s"},
                        {"sch","n","m"},{"tomo","r","t"},{"xq","z","t"},{"üb","e","r"}};
                    List<Long> timings=new ArrayList<>(16000);
                    double checksum=0;
                    for(int i=0;i<18000;i++){
                        String[] sample=cases[i%cases.length];
                        long start=System.nanoTime();double advantage=model.touchAdvantage(sample[0],sample[1],sample[2]);
                        long elapsed=System.nanoTime()-start;checksum+=advantage;if(i>=2000)timings.add(elapsed);
                    }
                    require(model.touchAdvantage("is","z","t")>0&&model.touchAdvantage("xq","z","t")==0,"border prior");
                    result.put("warm_prior_scoring",times(timings)).put("samples",timings.size()).put("checksum",checksum);
                }
                out.putString("result",result.toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.equals("options-on")||mode.equals("options-default")||mode.equals("options-restore")||mode.equals("touch-on")||mode.equals("touch-off")){
                android.content.SharedPreferences prefs=c.getSharedPreferences("preferences",0),saved=c.getSharedPreferences("qa-option-snapshot",0);
                String[] keys={"aUmlaut","umlautKeys","touchContext","touchPersonal"};
                if(!mode.equals("options-restore")){
                    if(!saved.contains("active")){
                        android.content.SharedPreferences.Editor capture=saved.edit().putBoolean("active",true);
                        for(String key:keys)if(prefs.contains(key))capture.putBoolean(key,prefs.getBoolean(key,false));
                        require(capture.commit(),"save option state");
                    }
                    boolean umlauts=mode.equals("options-on");
                    require(prefs.edit().putBoolean(keys[0],umlauts).putBoolean(keys[1],umlauts)
                        .putBoolean("touchContext",mode.equals("touch-on")).putBoolean("touchPersonal",false).commit(),"apply test layout");
                }else if(saved.contains("active")){
                    android.content.SharedPreferences.Editor restore=prefs.edit();
                    for(String key:keys)if(saved.contains(key))restore.putBoolean(key,saved.getBoolean(key,false));else restore.remove(key);
                    require(restore.commit()&&saved.edit().clear().commit(),"restore test layout");
                }
                out.putString("result",new JSONObject().put("mode",mode).put("ok",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.equals("e2e-prepare-de")||mode.equals("e2e-prepare-en")||mode.equals("e2e-restore")){
                // G2-lite (E2EChecks): the layout of the traces, no automatic capital (the traces are lower case) and no learning (no
                // personal key centres, nothing learned from the public sentences), so the keyboard decides on the desktop replay's inputs.
                android.content.SharedPreferences prefs=c.getSharedPreferences("preferences",0),saved=c.getSharedPreferences("qa-e2e-snapshot",0);
                String[] flags={"learn","capital","umlautKeys","aUmlaut"};
                if(!mode.equals("e2e-restore")){
                    require(!Lang.englishOnly(prefs),"the end-to-end check needs both typing languages");
                    if(!saved.contains("active")){
                        android.content.SharedPreferences.Editor capture=saved.edit().putBoolean("active",true);
                        for(String f:flags)if(prefs.contains(f))capture.putBoolean(f,prefs.getBoolean(f,false));
                        if(prefs.contains("layout"))capture.putString("layout",prefs.getString("layout","QWERTZ"));
                        require(capture.commit(),"save e2e state");
                    }
                    require(prefs.edit().putBoolean("learn",false).putBoolean("capital",false).putBoolean("umlautKeys",false).putBoolean("aUmlaut",false)
                        .putString("layout",mode.endsWith("-de")?"QWERTZ":"QWERTY").commit(),"apply e2e state");
                }else if(saved.contains("active")){
                    android.content.SharedPreferences.Editor restore=prefs.edit();
                    for(String f:flags)if(saved.contains(f))restore.putBoolean(f,saved.getBoolean(f,false));else restore.remove(f);
                    if(saved.contains("layout"))restore.putString("layout",saved.getString("layout","QWERTZ"));else restore.remove("layout");
                    require(restore.commit()&&saved.edit().clear().commit(),"restore e2e state");
                }
                out.putString("result",new JSONObject().put("mode",mode).put("ok",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.startsWith("charakter-")){
                // Level for the paired latency check (charakter-speed): the speed check runs once in Classic and once in Playful.
                android.content.SharedPreferences prefs=c.getSharedPreferences("preferences",0),saved=c.getSharedPreferences("qa-charakter-snapshot",0);
                if(!mode.equals("charakter-restore")){
                    if(!saved.contains("active")){
                        android.content.SharedPreferences.Editor capture=saved.edit().putBoolean("active",true);
                        if(prefs.contains(Charakter.PREF))capture.putInt(Charakter.PREF,prefs.getInt(Charakter.PREF,0));
                        require(capture.commit(),"save charakter state");
                    }
                    require(prefs.edit().putInt(Charakter.PREF,Integer.parseInt(mode.substring("charakter-".length()))).commit(),"apply charakter level");
                }else if(saved.contains("active")){
                    android.content.SharedPreferences.Editor restore=prefs.edit();
                    if(saved.contains(Charakter.PREF))restore.putInt(Charakter.PREF,saved.getInt(Charakter.PREF,0));else restore.remove(Charakter.PREF);
                    require(restore.commit()&&saved.edit().clear().commit(),"restore charakter state");
                }
                out.putString("result",new JSONObject().put("mode",mode).put("ok",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.startsWith("swipe-")){
                // Swipe typing (Beta, off by default) for the swipe check; swipe-restore puts the person's own choice back.
                android.content.SharedPreferences prefs=c.getSharedPreferences("preferences",0),saved=c.getSharedPreferences("qa-swipe-snapshot",0);
                if(!mode.equals("swipe-restore")){
                    if(!saved.contains("active")){
                        android.content.SharedPreferences.Editor capture=saved.edit().putBoolean("active",true);
                        if(prefs.contains("swipe"))capture.putBoolean("swipe",prefs.getBoolean("swipe",false));
                        require(capture.commit(),"save swipe state");
                    }
                    require(prefs.edit().putBoolean("swipe",mode.equals("swipe-on")).commit(),"apply swipe state");
                }else if(saved.contains("active")){
                    android.content.SharedPreferences.Editor restore=prefs.edit();
                    if(saved.contains("swipe"))restore.putBoolean("swipe",saved.getBoolean("swipe",false));else restore.remove("swipe");
                    require(restore.commit()&&saved.edit().clear().commit(),"restore swipe state");
                }
                out.putString("result",new JSONObject().put("mode",mode).put("ok",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.startsWith("key-preview-")){
                // Preview switch for the key-preview check; the fixed hold time keeps the accent picker away while a screenshot is taken.
                android.content.SharedPreferences prefs=c.getSharedPreferences("preferences",0),saved=c.getSharedPreferences("qa-preview-snapshot",0);
                if(!mode.equals("key-preview-restore")){
                    if(!saved.contains("active")){
                        android.content.SharedPreferences.Editor capture=saved.edit().putBoolean("active",true);
                        if(prefs.contains("keyPreview"))capture.putBoolean("keyPreview",prefs.getBoolean("keyPreview",false));
                        if(prefs.contains("holdMs"))capture.putInt("holdMs",prefs.getInt("holdMs",0));
                        require(capture.commit(),"save preview state");
                    }
                    require(prefs.edit().putBoolean("keyPreview",mode.equals("key-preview-on")).putInt("holdMs",5000).commit(),"apply preview state");
                }else if(saved.contains("active")){
                    android.content.SharedPreferences.Editor restore=prefs.edit();
                    if(saved.contains("keyPreview"))restore.putBoolean("keyPreview",saved.getBoolean("keyPreview",false));else restore.remove("keyPreview");
                    if(saved.contains("holdMs"))restore.putInt("holdMs",saved.getInt("holdMs",0));else restore.remove("holdMs");
                    require(restore.commit()&&saved.edit().clear().commit(),"restore preview state");
                }
                out.putString("result",new JSONObject().put("mode",mode).put("ok",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.startsWith("theme-")){
                // Keyboard design for the design screenshots: theme-<id> chooses one (the first call keeps what was chosen
                // before), theme-restore puts that back. The keyboard repaints at once (SatzIME listens to the setting).
                android.content.SharedPreferences prefs=c.getSharedPreferences("preferences",0),saved=c.getSharedPreferences("qa-theme-snapshot",0);
                String[] keys={KeyboardTheme.PREF_THEME,KeyboardTheme.PREF_ACCENT};
                if(!mode.equals("theme-restore")){
                    String id=mode.substring("theme-".length());require(KeyboardTheme.design(c,id).id.equals(id),"known design "+id);
                    if(!saved.contains("active")){
                        android.content.SharedPreferences.Editor capture=saved.edit().putBoolean("active",true);
                        for(String key:keys)if(prefs.contains(key))capture.putString(key,prefs.getString(key,""));
                        if(prefs.contains(KeyboardTheme.PREF_SYSTEM))capture.putBoolean(KeyboardTheme.PREF_SYSTEM,prefs.getBoolean(KeyboardTheme.PREF_SYSTEM,false));
                        require(capture.commit(),"save design");
                    }
                    require(prefs.edit().putString(KeyboardTheme.PREF_THEME,id).putBoolean(KeyboardTheme.PREF_SYSTEM,false).commit(),"apply design");
                }else if(saved.contains("active")){
                    android.content.SharedPreferences.Editor restore=prefs.edit();
                    for(String key:keys)if(saved.contains(key))restore.putString(key,saved.getString(key,""));else restore.remove(key);
                    if(saved.contains(KeyboardTheme.PREF_SYSTEM))restore.putBoolean(KeyboardTheme.PREF_SYSTEM,saved.getBoolean(KeyboardTheme.PREF_SYSTEM,false));else restore.remove(KeyboardTheme.PREF_SYSTEM);
                    require(restore.commit()&&saved.edit().clear().commit(),"restore design");
                }
                out.putString("result",new JSONObject().put("mode",mode).put("ok",true).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.startsWith("writer-replay-")){
                out.putString("result",WriterReplay.run(this,mode.substring("writer-replay-".length())).toString());
                finish(Activity.RESULT_OK,out);return;
            }
            if(mode.equals("repair-strip")){
                out.putString("result",CorrectionReplay.strip(getContext(),c).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.equals("rare-spelling")){
                out.putString("result",CorrectionReplay.rare(getContext(),c).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.equals("reference-spelling")||mode.equals("external-spelling")){
                out.putString("result",CorrectionReplay.references(getContext(),c,mode+".tsv").toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.startsWith("memory-")){
                Vault[] vault={null};runOnMainSync(()->vault[0]=Vault.get(c));
                boolean[] ready={false};
                for(int i=0;i<100&&!ready[0];i++){runOnMainSync(()->ready[0]=vault[0].ready&&vault[0].memory.ready());if(!ready[0])SystemClock.sleep(50);}
                require(ready[0],"vault or memory unavailable");
                Throwable[] failure={null};JSONObject[] r={null};
                runOnMainSync(()->{try{r[0]=memoryFixture(c,vault[0],mode);vault[0].flush();vault[0].memory.save();}catch(Throwable e){failure[0]=e;}});
                if(failure[0]!=null)throw new AssertionError(failure[0]);
                awaitSnapshot(vault[0]);vault[0].memory.drain();
                if(mode.equals("memory-audit")){
                    // A second reader of the same file sees the forgotten word gone and the rest kept.
                    WordMemory reread=new WordMemory(c);reread.drain();
                    require(reread.count("kobaltwiese")==0&&reread.count("tomorrow",WordMemory.Origin.CHOSEN)==1,"memory file after forget");
                    r[0].put("persisted",true);
                }
                out.putString("result",r[0].put("passed",mode).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.startsWith("activity-")){
                Vault[] vault={null};runOnMainSync(()->vault[0]=Vault.get(c));
                boolean[] ready={false};
                for(int i=0;i<80&&!ready[0];i++){runOnMainSync(()->ready[0]=vault[0].ready);if(!ready[0])SystemClock.sleep(50);}
                require(ready[0],"vault unavailable");
                Throwable[] failure={null};
                runOnMainSync(()->{try{activityFixture(c,vault[0],mode);vault[0].flush();}catch(Throwable e){failure[0]=e;}});
                if(failure[0]!=null)throw new AssertionError(failure[0]);
                awaitSnapshot(vault[0]);
                out.putString("result",new JSONObject().put("passed",mode).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.equals("module-status")){
                Insights.RuntimeHealth previous=Insights.current;
                try{
                    Insights.RuntimeHealth simulated=new Insights.RuntimeHealth();
                    Insights.current=simulated;
                    simulated.prediction=Insights.RuntimeHealth.Prediction.LEXICAL;
                    Insights.Module module=Insights.modules(c).get(2);
                    require(module.state==Insights.ModuleState.LIMITED && c.getString(ink.satz.keyboard.R.string.module_lexical).equals(module.detail),"lexical fallback status");
                    simulated.prediction=Insights.RuntimeHealth.Prediction.UNAVAILABLE;
                    require(c.getString(ink.satz.keyboard.R.string.module_dictionary_failed).equals(Insights.modules(c).get(2).detail),"dictionary failure status");
                    out.putString("result",new JSONObject().put("lexical_fallback",true).put("dictionary_failure",true).toString());
                }finally{Insights.current=previous;}
                finish(Activity.RESULT_OK,out);return;
            }
            if(mode.equals("voice-model")){
                out.putString("result",VoiceChecks.importModel(c).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.equals("speech")){
                out.putString("result",VoiceChecks.run(getContext(),c).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.equals("short-context")){
                out.putString("result",CorrectionReplay.shortContext(getContext(),c).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.equals("space-replay")){
                out.putString("result",CorrectionReplay.run(getContext(),c).toString());finish(Activity.RESULT_OK,out);return;
            }
            if(mode.equals("editor-replay")){
                out.putString("result",EditorReplay.run(getContext(),c).toString());finish(Activity.RESULT_OK,out);return;
            }
            boolean manageTypingFixture=mode.equals("typing-fixture-setup")||mode.equals("typing-fixture-restore")||mode.startsWith("personal-fixture-");
            if(manageTypingFixture||mode.equals("study-forget")||Arrays.asList("seed-endings","audit-endings","seed-accepted","audit-accepted","clean-accepted","manual-edits","learn","audit","seed-v1","upgrade","adapt","recall","horizons","seed-phrase","clean-phrase").contains(mode)){
                Vault[] v={null};runOnMainSync(()->v[0]=Vault.get(c));
                boolean[] ready={false};
                for(int i=0;i<100&&!ready[0];i++){runOnMainSync(()->ready[0]=v[0].ready);SystemClock.sleep(30);}
                require(ready[0],"vault unavailable");
                if(manageTypingFixture){
                    Throwable[] failure={null};
                    runOnMainSync(()->{
                        try{typingFixture(c,v[0],mode.endsWith("-restore"),mode.startsWith("personal-"));}
                        catch(Throwable e){failure[0]=e;}
                    });
                    if(failure[0]!=null)throw failure[0];
                    awaitSnapshot(v[0]);
                    runOnMainSync(()->ready[0]=!v[0].failed);
                    require(ready[0],"typing fixture snapshot write");
                    out.putString("result",new JSONObject().put("mode",mode).put("ok",true).toString());
                    finish(Activity.RESULT_OK,out);return;
                }
                if(mode.equals("study-forget")){
                    // The correction studies of TypingTest (compound-umlaut, shift-gate, mark-correction, compound-parts) take a
                    // replacement back with Delete, which records a declined correction, and type unknown words that stay. Left over
                    // from an earlier run on the same install, a declined word rests and the replacement step of the next run fails.
                    // VERIFY runs this before each of those studies; it forgets only the study's own made-up and test words.
                    String[] words={"gemusesuppe","wassermuhle","gefuhlsausbruch","katzenbaum","ausqesi","formluat","unterlahem","fotsrre","kalvoer",
                        "ocracoke","mirela","wolfgangs","morgne","nciht","mprgen","fraeg","prblem","kundentermim","kundentermins","hausaufgabenhilge",
                        "zahnarzttermun","versicherungsnummwr","wohnungsbesichtigunf","verfassungsrtikel","fahrradkeller","transwestern","wohnungbesichtigung"};
                    runOnMainSync(()->{for(String w:words)v[0].forget(w);v[0].flush();v[0].memory.save();});
                    awaitSnapshot(v[0]);
                    runOnMainSync(()->ready[0]=!v[0].failed);
                    require(ready[0],"study forget snapshot write");v[0].memory.drain();
                    out.putString("result",new JSONObject().put("mode",mode).put("forgotten",words.length).toString());
                    finish(Activity.RESULT_OK,out);return;
                }
                if(mode.equals("seed-endings")||mode.equals("audit-endings")){
                    boolean[] found=new boolean[4];
                    runOnMainSync(()->{
                        Vault vault=v[0];JSONArray entries=vault.list("learn");
                        String[] terms={"opalwolke","kupferfarn","silberblatt","meetign"};
                        for(int i=0;i<entries.length();i++){
                            JSONObject r=entries.optJSONObject(i);
                            for(int j=0;j<terms.length;j++)
                                if(terms[j].equalsIgnoreCase(r.optString("text"))&&(j>=2||r.optString("ctx").equals("morgen")))found[j]=true;
                        }
                        for(String w:terms)vault.forget(w);
                        vault.flush();
                    });
                    awaitSnapshot(v[0]);
                    if(mode.equals("audit-endings"))require(found[0]&&found[1]&&!found[2]&&!found[3],
                        "unexpected final-word observations "+Arrays.toString(found));
                    out.putString("result",new JSONObject().put("observed_without_space",found[0]).put("observed_after_space",found[1]).put("protected_observed",found[2]).put("likely_typo_observed",found[3]).toString());finish(Activity.RESULT_OK,out);return;
                }
                if(mode.equals("seed-accepted")||mode.equals("audit-accepted")||mode.equals("clean-accepted")){
                    // clean-accepted removes the same seeds as audit-accepted without judging them, for the cleanup after an aborted run.
                    int[] days={0,0};boolean[] invalid={false,false};
                    runOnMainSync(()->{
                        Vault vault=v[0];
                        String[][] cases={{"tomorrow","quarzlotus"},{"nachricht","amberlark"}};
                        if(mode.equals("seed-accepted")){
                            for(String[] cse:cases){
                                vault.forget(cse[1]);
                                for(long day=Vault.day()-2;day<Vault.day();day++)vault.observe(cse[0],cse[1],day);
                            }
                            vault.forget("silberkord");vault.forget("kiesulpe");
                            vault.saveItem("shortcuts","satzhidden","amberpin");
                        }else{
                            JSONArray entries=vault.list("learn");
                            for(int i=0;i<entries.length();i++){
                                JSONObject row=entries.optJSONObject(i);String ctx=row.optString("ctx"),w=row.optString("text");
                                for(int j=0;j<cases.length;j++)if(ctx.equals(cases[j][0])&&w.equalsIgnoreCase(cases[j][1]))days[j]=row.optInt("days");
                                if(w.equalsIgnoreCase("silberkord"))invalid[0]=true;
                                if(!ctx.isEmpty()&&w.equalsIgnoreCase("kiesulpe"))invalid[1]=true;
                            }
                            JSONArray shortcuts=vault.list("shortcuts");
                            for(int i=shortcuts.length()-1;i>=0;i--)
                                if("satzhidden".equals(shortcuts.optJSONObject(i).optString("key")))vault.remove("shortcuts",i);
                            for(String[] cse:cases)vault.forget(cse[1]);
                            vault.forget("silberkord");vault.forget("kiesulpe");
                        }
                        vault.flush();
                    });
                    // The instrumentation process exits after this call. Wait for its encrypted snapshot.
                    awaitSnapshot(v[0]);
                    if(mode.equals("audit-accepted")){
                        require(!invalid[0]&&!invalid[1],"private input or shortcut expansion supplied learning context");
                        int expected=c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionCode>=10?3:2;
                        require(days[0]==expected&&days[1]==expected,"unexpected cue counts "+Arrays.toString(days));
                    }
                    out.putString("result",new JSONObject().put("mode",mode).put("cue_days",new JSONArray(days)).put("protected_word_excluded",!invalid[0]).put("shortcut_context_excluded",!invalid[1]).toString());finish(Activity.RESULT_OK,out);return;
                }
                if(mode.equals("manual-edits")){
                    boolean[] seen={false,false};
                    runOnMainSync(()->{
                        JSONArray pairs=v[0].list("practice");
                        for(int i=pairs.length()-1;i>=0;i--){
                            JSONObject item=pairs.optJSONObject(i);String key=item.optString("key");
                            if(key.equals("quarzlupix")){seen[0]=item.optString("text").equals("quarzlupit");v[0].remove("practice",i);}
                            if(key.equals("opalnuvix")){seen[1]=true;v[0].remove("practice",i);}
                        }
                        v[0].flush();
                    });
                    require(seen[0]&&!seen[1],"public repair stored and private repair excluded");
                    out.putString("result","{\"manual_repair_remembered\":true,\"protected_field_excluded\":true}");finish(Activity.RESULT_OK,out);return;
                }
                if(mode.equals("horizons")){
                    Throwable[] failure={null};
                    runOnMainSync(()->{try{HorizonChecks.run(v[0]);}catch(Throwable e){failure[0]=e;}});
                    if(failure[0]!=null)throw failure[0];
                    out.putString("result",new JSONObject().put("logical_days",95).put("learned_two_edit_repair_and_ambiguity",true).put("same_day_typo_excluded",true).put("provisional_context_and_expiry",true).put("stable_and_changed_ranks",true).put("edit_and_forget",true).toString());finish(Activity.RESULT_OK,out);return;
                }
                if(mode.endsWith("-phrase")){
                    runOnMainSync(()->{
                        Vault a=v[0];a.forget("Morgenprobe");a.forget("Nordanker");
                        if(mode.equals("seed-phrase"))for(int d=1;d<=4;d++){
                            a.observe("satzzeit","Morgenprobe",d);
                            a.observe("satzzeit morgenprobe","Nordanker",d);
                        }
                        a.flush();
                    });
                    SystemClock.sleep(650);out.putString("result","{\"passed\":true}");finish(Activity.RESULT_OK,out);return;
                }
                if(mode.equals("recall")){
                    String[] words={"Bernsteinprobe","Farnprobe","Felsenprobe","Birkenprobe","Mondprobe","Nordprobe","Sandprobe","Sternprobe","Uferprobe","Waldprobe"};
                    String[] cues={"blue","amber","early","late","neues","altes","dein","mein","first","last"};
                    boolean old=c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionCode==1;
                    int[] count=new int[3];
                    runOnMainSync(()->{
                        Vault a=v[0];for(String w:words)a.forget(w);
                        for(int day=1;day<=4;day++){
                            for(int i=0;i<words.length;i++)a.observe(old?"satzfixture":cues[i]+" satzfixture",words[i],day);
                            if(day==1||day==2||day==4)for(int i=0;i<words.length;i++)
                                if(hit(a.personal(cues[i]+" satzfixture",""),words[i]))count[day==4?2:day-1]++;
                        }
                        for(String w:words)a.forget(w);
                    });
                    result.put("contexts",words.length).put("day_one_hits",count[0]).put("day_two_hits",count[1]).put("day_four_hits",count[2]);
                    out.putString("result",result.toString());finish(Activity.RESULT_OK,out);return;
                }
                if(mode.equals("seed-v1")||mode.equals("upgrade")||mode.equals("adapt")){
                    String version=c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName;
                    Throwable[] failure={null};
                    runOnMainSync(()->{try{
                        Vault a=v[0];
                        if(mode.equals("seed-v1")){
                            require(version.equals("0.1.0"),"baseline version");
                            for(int d=1;d<=3;d++)a.observe("mein","Migrationsanker",d);
                            a.saveItem("shortcuts","satzalt","Preserved shortcut");a.clip("Satz migration clip");
                            JSONArray clips=a.list("clips");if(!clips.optJSONObject(clips.length()-1).optBoolean("pin"))a.flag(clips.length()-1,"pin");a.flush();
                        }else if(mode.equals("upgrade")){
                            require(!version.equals("0.1.0"),"updated version");
                            require(a.personal("mein","").contains("Migrationsanker")&&a.explicit("satzalt").contains("Preserved shortcut"),"legacy learned word and shortcut");
                            boolean pinned=false;JSONArray clips=a.list("clips");for(int i=0;i<clips.length();i++){JSONObject o=clips.optJSONObject(i);pinned|=o.optBoolean("pin")&&o.optString("text").equals("Satz migration clip");}require(pinned,"legacy pin");
                            for(int i=clips.length()-1;i>=0;i--)if(clips.optJSONObject(i).optString("text").equals("Satz migration clip"))a.remove("clips",i);
                        }else{
                            for(String w:new String[]{"Satzanker","Detailprobe","Ausweichwort"})a.forget(w);
                            for(int d=1;d<=3;d++){a.observe("satzkontext","Satzanker",d);a.observe("satzkontext satzanker","Detailprobe",d);}
                            require(!a.personal("satzkontext","").contains("Satzanker Detailprobe"),"phrase promoted early");
                            a.observe("satzkontext","Satzanker",4);a.observe("satzkontext satzanker","Detailprobe",4);
                            require(a.personal("satzkontext","").contains("Satzanker Detailprobe"),"witnessed phrase not offered");
                            require(a.repair("Satzakner",true).equals("Satzanker"),"learned typo repair");
                            require(a.repair("Satzakner",false)==null,"learning disabled exposed repair");
                            a.observe("satzkontext satzanker","Ausweichwort",4);a.observe("satzkontext satzanker","Ausweichwort",5);
                            require(!a.personal("satzkontext","").contains("Satzanker Detailprobe"),"ambiguous phrase");
                            a.renameLearned("Satzanker","SatzankerNeu");
                            require(a.personal("satzkontext satzankerneu","").contains("Detailprobe"),"trigram rename");
                            a.forget("SatzankerNeu");require(!a.list("learn").toString().toLowerCase(Locale.ROOT).contains("satzanker"),"context revocation");
                            for(String w:new String[]{"Detailprobe","Ausweichwort"})a.forget(w);
                        }
                    }catch(Throwable error){failure[0]=error;}});
                    if(failure[0]!=null)throw failure[0];SystemClock.sleep(650);
                    out.putString("result",new JSONObject().put("mode",mode).put("version",version).put("passed",true).toString());finish(Activity.RESULT_OK,out);return;
                }
                if("audit".equals(args.getString("mode"))){
                    boolean[] flags={false,false,false,false};
                    runOnMainSync(()->{
                        JSONArray a=v[0].list("learn");for(int i=0;i<a.length();i++){
                            String word=a.optJSONObject(i).optString("text");if(word.equalsIgnoreCase("hallo"))flags[0]=true;
                            if(word.equalsIgnoreCase("zprivatprobe")||word.equalsIgnoreCase("Satzprobename")||word.equalsIgnoreCase("qwertz"))flags[1]=true;
                        }
                        flags[2]=v[0].explicit("satzqa").contains("See you tomorrow");
                        flags[3]=v[0].list("clips").toString().contains("Satz QA sensitive");
                    });
                    require(flags[0]&&!flags[1]&&flags[2]&&!flags[3],"persisted learning and privacy checks "+Arrays.toString(flags));
                    out.putString("result",new JSONObject().put("manual_word_reloaded",true).put("selected_and_private_words_excluded",true).put("shortcut_reloaded",true).put("sensitive_clip_excluded",true).toString());finish(Activity.RESULT_OK,out);return;
                }
                runOnMainSync(()->{
                    Vault a=v[0];String word="Satzprobenwort";a.forget(word);
                    a.observe("mein",word,1);a.observe("mein",word,1);a.observe("mein",word,2);
                    require(!a.personal("mein","Satzp").contains(word),"early promotion");
                    a.observe("mein",word,3);
                    require(a.personal("mein","").contains(word)&&a.personal("","Satzp").contains(word),"promotion");
                    a.renameLearned(word,word+"a");require(a.personal("mein","").contains(word+"a"),"edit");
                    a.forget(word+"a");require(!a.personal("mein","").contains(word+"a"),"forget");
                    a.saveItem("shortcuts","satzqa","See you tomorrow");
                    a.saveItem("dictionary","Satzprobename","Satzprobename");
                    require(a.explicit("satzqa").contains("See you tomorrow")&&a.explicit("satzpro").contains("Satzprobename"),"explicit vocabulary");
                    a.flush();
                });
                File f=new File(c.getNoBackupFilesDir(),"personal.v1");SystemClock.sleep(700);
                byte[] blob=Files.readAllBytes(f.toPath());require(blob.length>30&&!new String(blob,StandardCharsets.ISO_8859_1).contains("Satzprobename"),"encrypted snapshot");
                result.put("learning_controls",true).put("encrypted_snapshot",true);
            }else{
                boolean lex="lex".equals(args.getString("mode"));
                long load=System.nanoTime();try(Predictor model=new Predictor(c)){
                    if(!lex)model.enableNeural(c);
                    result.put("load_ms",(System.nanoTime()-load)/1e6).put("neural_at_start",model.neural());
                    if(mode.equals("mistaps")){
                        int cases=0,hits=0;List<Long> edits=new ArrayList<>();
                        try(BufferedReader br=new BufferedReader(new InputStreamReader(getContext().getAssets().open("mistaps.tsv"),StandardCharsets.UTF_8))){
                            for(String row;(row=br.readLine())!=null;){
                                String[] p=row.split("\t",-1);
                                model.context(SatzIME.contextOf(p[1]));boolean de=Arrays.asList("de","de-en","chat-de").contains(p[0]);
                                long start=System.nanoTime();List<String> suggestions=model.suggest(p[3],de);edits.add(System.nanoTime()-start);
                                cases++;if(hit(suggestions,p[2]))hits++;
                            }
                        }
                        result.put("cases",cases).put("hits",hits).put("noisy_prefix",times(edits)).put("neural_at_end",model.neural());
                        out.putString("result",result.toString());finish(Activity.RESULT_OK,out);return;
                    }
                    List<Long> refresh=new ArrayList<>(),prefix=new ArrayList<>();Map<String,int[]> counts=new LinkedHashMap<>();
                    long cpuStart=android.os.Process.getElapsedCpuTime(),wallStart=SystemClock.elapsedRealtime();
                    try(BufferedReader br=new BufferedReader(new InputStreamReader(getContext().getAssets().open("probes.tsv"),StandardCharsets.UTF_8))){
                        for(String row;(row=br.readLine())!=null;){
                            String[] parts=row.split("\t",-1);String h=SatzIME.contextOf(parts[1]),w=Predictor.norm(parts[2]);
                            int[] n=counts.computeIfAbsent(parts[0],k->new int[4]);n[0]++;
                            long t=System.nanoTime();model.context(h);
                            List<String> next=h.isEmpty()?Collections.emptyList():model.suggest("",true);
                            refresh.add(System.nanoTime()-t);if(hit(next,w))n[1]++;
                            if(w.length()>2){n[2]++;t=System.nanoTime();List<String> completion=model.suggest(w.substring(0,2),true);prefix.add(System.nanoTime()-t);if(hit(completion,w))n[3]++;}
                        }
                    }
                    JSONObject groups=new JSONObject();
                    result.put("replay_process_cpu_ms",android.os.Process.getElapsedCpuTime()-cpuStart).put("replay_elapsed_ms",SystemClock.elapsedRealtime()-wallStart);
                    for(Map.Entry<String,int[]> e:counts.entrySet()){int[] n=e.getValue();groups.put(e.getKey(),new JSONObject().put("boundaries",n[0]).put("next_hits",n[1]).put("prefix_cases",n[2]).put("prefix_hits",n[3]));}
                    result.put("groups",groups).put("boundary",times(refresh)).put("cached_prefix",times(prefix)).put("neural_at_end",model.neural()).put("process_pss_kib",Debug.getPss());
                }
            }
            out.putString("result",result.toString());finish(Activity.RESULT_OK,out);
        }catch(Throwable t){out.putString("error",android.util.Log.getStackTraceString(t));finish(Activity.RESULT_CANCELED,out);}
    }
}
