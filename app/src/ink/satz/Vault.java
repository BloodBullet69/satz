package ink.satz;

import android.content.Context;
import android.os.*;
import android.security.keystore.*;
import android.util.AtomicFile;
import java.io.*;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.*;

/** Main-thread state with a serial encrypted, atomic snapshot writer. */
final class Vault {
    static Vault instance;
    static Vault get(Context c){if(instance==null)instance=new Vault(c.getApplicationContext());return instance;}
    private final AtomicFile file;
    static final String ALIAS="ink.satz.private.v1";
    private static final String TOUCH_HISTOGRAM="touchHistogram";
    private static final Pattern TOUCH_PROFILE=Pattern.compile("(?:DE[+]?|EN)/[LTS]?[0-9]{1,5}(?:/[0-9]{1,5}){2}"); // height "L35", "T46" or "S46" in landscape (SatzIME.profileHeight)
    private static final String TOUCH_LETTERS="abcdefghijklmnopqrstuvwxyzäöüß";
    private static final int MAX_TOUCH_PROFILES=24,MAX_TOUCH_SAMPLES=512,TOUCH_MODEL_STEP=20;
    private long touchGeneration,touchRevision;private int touchRecorded;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private JSONObject data=new JSONObject();boolean ready,failed;private boolean dirty;
    private final Map<String,TreeMap<String,JSONObject>> promoted=new HashMap<>();
    private boolean refreshIndex=true;
    private String phraseCue,phraseFirst,cachedPhrase;
    final List<Runnable> listeners=new ArrayList<>();
    private final Runnable flush=this::flush;
    private final android.content.SharedPreferences prefs;
    /** Counts of the personal engine (stage 0). Every way to forget learned words here forgets them there too. */
    final WordMemory memory;
    /** Whole entries (e-mail addresses, names, addresses), forgotten with the learned words like the counts above. */
    final EntryMemory entries;
    private Vault(Context c){
        prefs=c.getSharedPreferences("preferences",Context.MODE_PRIVATE);memory=new WordMemory(c);entries=new EntryMemory(c);
        file=new AtomicFile(new File(c.getNoBackupFilesDir(),"personal.v1"));
        io.execute(()->{
            try{
                JSONObject initial=new JSONObject();
                if(file.getBaseFile().exists()||new File(file.getBaseFile()+".bak").exists()){
                    byte[] blob=file.readFully();
                    Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                    cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Arrays.copyOf(blob,12)));
                    initial=new JSONObject(new String(cipher.doFinal(blob,12,blob.length-12),java.nio.charset.StandardCharsets.UTF_8));
                }
                JSONObject result=initial;main.post(()->{data=result;ready=true;touchRevision++;invalidateCorrections();expire();memory.adopt(learnedRows());keepTools();signal();});
            }catch(Exception e){main.post(()->{failed=true;signal();});}
        });
    }
    private static javax.crypto.SecretKey key()throws Exception{return key(ALIAS);}
    static synchronized javax.crypto.SecretKey key(String alias)throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(alias))return (javax.crypto.SecretKey)ks.getKey(alias,null);
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }
    /**
     * Snippets and Layout went out of the default strip on 2026-12-11 (maintainer). Whoever kept the default keeps what they use,
     * written once as their own strip when the vault first opens after the update: Snippets with at least one snippet, Layout
     * after the layout was ever switched (pref "layout" exists only then). A strip the writer arranged is theirs already.
     */
    private void keepTools(){
        if(prefs.getBoolean(Board.TOOLS_CHECKED,false))return;
        android.content.SharedPreferences.Editor e=prefs.edit();
        if(!prefs.contains("tools")){
            List<String> kept=new ArrayList<>(Arrays.asList(Board.TOOLS_BEFORE.split(",")));
            if(list("shortcuts").length()==0)kept.remove("Snippets");
            if(!prefs.contains("layout"))kept.remove("Layout");
            String own=String.join(",",kept);if(!own.equals(Board.TOOLS))e.putString("tools",own);
        }
        e.putBoolean(Board.TOOLS_CHECKED,true).apply();
    }
    private void signal(){for(Runnable r:new ArrayList<>(listeners))r.run();}
    JSONArray list(String name){
        JSONArray a=data.optJSONArray(name);if(a==null){a=new JSONArray();put(data,name,a);}return a;
    }
    static void put(JSONObject obj,String k,Object v){try{obj.put(k,v);}catch(JSONException e){throw new IllegalArgumentException(e);}}
    static JSONObject entry(String... fields){JSONObject o=new JSONObject();for(int i=0;i<fields.length;i+=2)put(o,fields[i],fields[i+1]);return o;}
    private void queueFlush(){dirty=true;main.removeCallbacks(flush);main.postDelayed(flush,150);}
    private void changed(){queueFlush();signal();}
    void confirmTouches(Map<String,double[]> totals,int prompt){
        if(!ready||totals.isEmpty())return;
        JSONObject keys=data.optJSONObject("touch");
        if(keys==null){keys=new JSONObject();put(data,"touch",keys);}
        for(Map.Entry<String,double[]> entry:totals.entrySet()){
            JSONObject key=keys.optJSONObject(entry.getKey());
            if(key==null){key=new JSONObject();put(keys,entry.getKey(),key);}
            double[] sample=entry.getValue();
            int previous=key.optInt("count");
            double retained=Math.min(previous,512);
            double count=Math.min(8,sample[0]);
            double sum=retained*key.optDouble("mean",0)+count*sample[1]/sample[0];
            put(key,"mean",sum/(retained+count));
            put(key,"count",(int)(retained+count));
            JSONArray prompts=key.optJSONArray("prompts");
            if(prompts==null){prompts=new JSONArray();put(key,"prompts",prompts);}
            boolean newPrompt=true;
            for(int i=0;i<prompts.length();i++)if(prompts.optInt(i)==prompt)newPrompt=false;
            if(newPrompt&&prompts.length()<3)prompts.put(prompt);
        }
        changed();
    }
    double touchBias(String profile,String letter){
        JSONObject keys=data.optJSONObject("touch");
        JSONObject key=keys==null?null:keys.optJSONObject(profile+"/"+letter);
        if(!ready||key==null||key.optInt("count")<12||key.optJSONArray("prompts")==null||
                key.optJSONArray("prompts").length()<3)return 0;
        int count=key.optInt("count");
        return Math.max(-.18,Math.min(.18,key.optDouble("mean",0)*count/(count+32.)));
    }
    /** Read-only snapshot of one calibrated key for the settings visualisation (design layer, no side effects). */
    static final class TouchKey {
        final String profile,letter;final int count,prompts;final double mean,bias;
        TouchKey(String profile,String letter,int count,int prompts,double mean,double bias){this.profile=profile;this.letter=letter;this.count=count;this.prompts=prompts;this.mean=mean;this.bias=bias;}
    }
    /** All calibrated keys: profile ("DE/46/1/9"), letter, tap count, distinct practice sentences, raw mean offset and
     *  the offset the keyboard currently applies (touchBias, 0 until count ≥ 12 and 3 sentences). */
    List<TouchKey> touchKeys(){
        List<TouchKey> out=new ArrayList<>();
        JSONObject keys=data.optJSONObject("touch");if(!ready||keys==null)return out;
        Iterator<String> names=keys.keys();
        while(names.hasNext()){
            String name=names.next();int separator=name.lastIndexOf('/');JSONObject key=keys.optJSONObject(name);
            if(separator<0||key==null)continue;
            String profile=name.substring(0,separator),letter=name.substring(separator+1);JSONArray prompts=key.optJSONArray("prompts");
            out.add(new TouchKey(profile,letter,key.optInt("count"),prompts==null?0:prompts.length(),key.optDouble("mean",0),touchBias(profile,letter)));
        }
        return out;
    }
    /** One confirmed tap updates its bin. No raw coordinates or tap times enter the Vault. */
    void recordTouchBin(String profile,String letter,int bin){
        int size=Insights.KeyStats.COLS*Insights.KeyStats.ROWS;
        if(!ready||profile==null||!TOUCH_PROFILE.matcher(profile).matches()||
                letter==null||letter.length()!=1||TOUCH_LETTERS.indexOf(letter.charAt(0))<0||bin<0||bin>=size)return;
        JSONObject profiles=data.optJSONObject(TOUCH_HISTOGRAM);
        if(profiles==null){profiles=new JSONObject();put(data,TOUCH_HISTOGRAM,profiles);}
        JSONObject keys=profiles.optJSONObject(profile);
        if(keys==null){
            if(profiles.length()>=MAX_TOUCH_PROFILES){
                String least=null;int support=Integer.MAX_VALUE;
                for(Iterator<String> names=profiles.keys();names.hasNext();){
                    String name=names.next();int samples=histogramSamples(profiles.optJSONObject(name));
                    if(samples<support||samples==support&&name.compareTo(least)<0){least=name;support=samples;}
                }
                profiles.remove(least);
            }
            keys=new JSONObject();put(profiles,profile,keys);
        }
        JSONObject key=keys.optJSONObject(letter);
        JSONArray bins=key==null?null:key.optJSONArray("bins");
        if(bins==null||bins.length()!=size){
            key=new JSONObject();bins=new JSONArray();
            for(int i=0;i<size;i++)bins.put(0);
            put(key,"bins",bins);put(keys,letter,key);
        }
        int count=key.optInt("count");
        try{
            if(count>=MAX_TOUCH_SAMPLES){
                count=0;
                // Keep the distribution responsive and the effective sample count bounded.
                for(int i=0;i<size;i++){
                    int retained=bins.optInt(i)/2;
                    bins.put(i,retained);count+=retained;
                }
            }
            bins.put(bin,bins.optInt(bin)+1);
        }catch(JSONException e){throw new IllegalStateException(e);}
        put(key,"count",count+1);
        countActivity(ActivityCount.TOUCH);if(++touchRecorded%TOUCH_MODEL_STEP==0)touchRevision++;
        // The histogram is read on demand. The touch decoder weighs its strip suggestions with it (touchModel).
        queueFlush();
    }
    long touchGeneration(){return touchGeneration;}
    /** Counts clears of what practice aims at (slips, touch data, learned words), so a day's practice focus is read anew (#298). In memory only. */
    private long focusGeneration;long focusGeneration(){return focusGeneration;}
    /** Changes after every TOUCH_MODEL_STEP recorded taps, a reset and the load, so a reader rebuilds its key model only then. */
    long touchRevision(){return touchRevision;}
    /**
     * Personal key centres of one keyboard for the touch decoder, or null without enough confirmed taps.
     * A profile carries the width step of the tapped key, and the rows of one keyboard differ in key width (by a
     * ninth with umlaut keys). So every width step a keyboard with a key of this profile's width can have is read.
     */
    TouchModel touchModel(String profile){
        JSONObject profiles=data.optJSONObject(TOUCH_HISTOGRAM);
        if(!ready||profiles==null||profile==null||!TOUCH_PROFILE.matcher(profile).matches())return null;
        int cut=profile.lastIndexOf('/')+1,width=Integer.parseInt(profile.substring(cut)),size=Insights.KeyStats.COLS*Insights.KeyStats.ROWS;
        boolean german=profile.startsWith("DE"),umlautKeys=profile.startsWith("DE+");
        LetterGeometry g=LetterGeometry.of(german,umlautKeys);
        float most=Math.max(g.top.totalWeight(),Math.max(g.middle.totalWeight(),g.bottom.totalWeight()));
        float ratio=most/Math.min(g.top.totalWeight(),Math.min(g.middle.totalWeight(),g.bottom.totalWeight()));
        // Half a step for the rounding of this profile's own width, a quarter more for keys rounded to whole pixels.
        int low=Math.min(width-1,Math.round((width-.75f)/ratio)),high=Math.max(width+1,Math.round((width+.75f)*ratio));
        Map<String,float[]> histograms=new HashMap<>();
        for(Iterator<String> names=profiles.keys();names.hasNext();){
            String name=names.next();
            if(!name.regionMatches(0,profile,0,cut)||!TOUCH_PROFILE.matcher(name).matches())continue;
            int step=Integer.parseInt(name.substring(cut));
            if(step<low||step>high)continue;
            JSONObject keys=profiles.optJSONObject(name);
            if(keys==null)continue;
            for(Iterator<String> letters=keys.keys();letters.hasNext();){
                String letter=letters.next();JSONObject key=keys.optJSONObject(letter);
                JSONArray bins=key==null?null:key.optJSONArray("bins");
                if(bins==null||bins.length()!=size)continue;
                float[] sum=histograms.computeIfAbsent(letter,k->new float[size]);
                for(int i=0;i<size;i++)sum[i]+=Math.max(0,bins.optInt(i));
            }
        }
        return TouchModel.of(histograms,Insights.KeyStats.COLS,Insights.KeyStats.ROWS,Insights.KeyStats.EXTENT,german,umlautKeys);
    }
    List<String> touchProfiles(){
        JSONObject profiles=data.optJSONObject(TOUCH_HISTOGRAM);
        if(!ready||profiles==null)return Collections.emptyList();
        Map<String,Integer> samplesByProfile=new HashMap<>();
        for(Iterator<String> names=profiles.keys();names.hasNext();){
            String profile=names.next();int samples=histogramSamples(profiles.optJSONObject(profile));
            if(samples>0)samplesByProfile.put(profile,samples);
        }
        List<String> ordered=new ArrayList<>(samplesByProfile.keySet());
        ordered.sort(Comparator.comparingInt((String profile)->-samplesByProfile.get(profile)).thenComparing(profile->profile));
        return ordered;
    }
    private static int histogramSamples(JSONObject keys){
        if(keys==null)return 0;
        int samples=0;
        for(Iterator<String> names=keys.keys();names.hasNext();){
            JSONObject key=keys.optJSONObject(names.next());
            if(key!=null)samples+=key.optInt("count");
        }
        return samples;
    }
    Insights.TouchStats touchStats(String profile){
        JSONObject profiles=data.optJSONObject(TOUCH_HISTOGRAM);
        JSONObject keys=profiles==null||profile==null?null:profiles.optJSONObject(profile);
        if(!ready||keys==null)return null;
        Map<String,Insights.KeyStats> snapshot=new TreeMap<>();
        for(Iterator<String> names=keys.keys();names.hasNext();){
            String letter=names.next();JSONObject key=keys.optJSONObject(letter);
            Insights.KeyStats stats=histogramStats(key==null?null:key.optJSONArray("bins"));
            if(stats!=null)snapshot.put(letter,stats);
        }
        return snapshot.isEmpty()?null:new Insights.TouchStats(profile,Collections.unmodifiableMap(snapshot));
    }
    private static Insights.KeyStats histogramStats(JSONArray histogram){
        int cols=Insights.KeyStats.COLS,rows=Insights.KeyStats.ROWS;
        if(histogram==null||histogram.length()!=cols*rows)return null;
        double extent=Insights.KeyStats.EXTENT;
        float[] bins=new float[cols*rows];
        int n=0;double sumX=0,sumY=0,squareX=0,squareY=0;
        for(int i=0;i<bins.length;i++){
            int count=histogram.optInt(i);
            if(count<=0)continue;
            double x=(i%cols+.5)*(2*extent/cols)-extent;
            double y=(i/cols+.5)*(2*extent/rows)-extent;
            bins[i]=count;n+=count;sumX+=count*x;sumY+=count*y;
            squareX+=count*x*x;squareY+=count*y*y;
        }
        if(n==0)return null;
        double meanX=sumX/n,meanY=sumY/n;
        return new Insights.KeyStats(n,(float)meanX,(float)meanY,(float)Math.max(0,squareX/n-meanX*meanX),
                (float)Math.max(0,squareY/n-meanY*meanY),bins);
    }
    List<String> touchSummary(){
        List<String> rows=new ArrayList<>();
        JSONObject keys=data.optJSONObject("touch");if(!ready||keys==null)return rows;
        Iterator<String> names=keys.keys();
        while(names.hasNext()){
            String name=names.next();int separator=name.lastIndexOf('/');
            if(separator<0)continue;
            double bias=touchBias(name.substring(0,separator),name.substring(separator+1));
            rows.add(String.format(Locale.ROOT,"%s   ·   %d taps   ·   %+.0f%%",name,keys.optJSONObject(name).optInt("count"),bias*100));
        }
        Collections.sort(rows);return rows;
    }
    void flush(){
        main.removeCallbacks(flush);if(!dirty||!ready)return;dirty=false;
        byte[] bytes=data.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        io.execute(()->{
            FileOutputStream out=null;
            try{
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());
                byte[] encrypted=cipher.doFinal(bytes);
                out=file.startWrite();out.write(cipher.getIV());out.write(encrypted);file.finishWrite(out);
            }catch(Exception e){if(out!=null)file.failWrite(out);main.post(()->{failed=true;dirty=true;});}
            finally{Arrays.fill(bytes,(byte)0);}
        });
    }
    private Set<String> patternCache;
    private Map<String,String> correctedWords;
    private SpaceCorrection spelling;
    void setSpelling(SpaceCorrection model){spelling=model;refreshIndex=true;}
    private boolean learnedMistake(String word){
        return spelling!=null&&!spelling.known(word)&&(practiced(word)!=null||pausedMistake(word));
    }
    boolean selectableRepair(String wrong,String right){
        if(!PracticeSet.signature(wrong,right).isEmpty())return true;
        String typed=Predictor.norm(wrong),target=Predictor.norm(right);
        return spelling!=null&&!spelling.known(typed)&&spelling.known(target)
            &&FuzzyRepair.plausiblePersonalPair(typed,target);
    }
    void practiceError(String wrong,String right,long day){
        recordRepair(wrong,right,day,null);
    }
    void confirmExercise(String wrong,String right,long day,int promptId){
        recordRepair(wrong,right,day,promptId);
    }
    private void recordRepair(String wrong,String right,long day,Integer promptId){
        // Plan F3 here too: a form shaped like a secret is never kept as a repair, checked before norm() loses its case (#577).
        if(SecretShape.word(wrong)||SecretShape.word(right))return;
        String a=Predictor.norm(wrong),b=Predictor.norm(right);
        if(!ready)return;
        if(promptId==null?!selectableRepair(a,b):PracticeSet.signature(a,b).isEmpty())return;
        JSONArray pairs=list("practice");JSONObject found=null;
        for(int i=0;i<pairs.length();i++){
            JSONObject row=pairs.optJSONObject(i);
            if(a.equals(row.optString("key"))&&b.equals(row.optString("text"))){found=row;pairs.remove(i);break;}
        }
        if(found==null)found=entry("key",a,"text",b);
        JSONArray days=found.optJSONArray("seen");
        if(days==null){days=new JSONArray();put(found,"seen",days);}
        if(days.length()==0||day>days.optLong(days.length()-1)){days.put(day);if(days.length()>12)days.remove(0);}
        if(promptId!=null){
            JSONArray prompts=found.optJSONArray("prompts");
            if(prompts==null){prompts=new JSONArray();put(found,"prompts",prompts);}
            boolean distinct=true;
            for(int i=0;i<prompts.length();i++)if(prompts.optInt(i)==promptId)distinct=false;
            if(distinct&&prompts.length()<3)prompts.put(promptId.intValue());
        }
        pairs.put(found);while(pairs.length()>192)pairs.remove(0);invalidateCorrections();changed();
    }
    String practiced(String word){
        if(correctedWords!=null)return correctedWords.get(Predictor.norm(word));
        correctedWords=new HashMap<>();pausedKeys=new HashSet<>();Set<String> seen=new HashSet<>();
        JSONArray pairs=list("practice");
        for(int i=0;i<pairs.length();i++){
            JSONObject row=pairs.optJSONObject(i);String key=row.optString("key");
            if(!seen.add(key)){correctedWords.remove(key);continue;}
            JSONArray prompts=row.optJSONArray("prompts");
            if(undoPending(row)){if(activeBeforeUndo(row,prompts))pausedKeys.add(key);continue;}
            if(row.optJSONArray("seen").length()>=3||prompts!=null&&prompts.length()>=3)correctedWords.put(key,row.optString("text"));
        }
        return correctedWords.get(Predictor.norm(word));
    }
    // An undone personal correction stays off until the pair is confirmed again on three later days.
    // Only the day of the Undo is stored on the existing row; no text is added.
    private static boolean undoPending(JSONObject row){
        if(!row.has("rejected"))return false;
        long rejected=row.optLong("rejected");JSONArray seen=row.optJSONArray("seen");int later=0;
        if(seen!=null)for(int i=0;i<seen.length();i++)if(seen.optLong(i)>rejected)later++;
        return later<3;
    }
    // A pair that was already correcting stays a known mistake while paused, so the typo is not learned
    // or protected as a word meanwhile. A pair that never corrected keeps the old behaviour.
    private Set<String> pausedKeys;
    private boolean pausedMistake(String word){
        if(pausedKeys==null)practiced(word);
        return pausedKeys!=null&&pausedKeys.contains(Predictor.norm(word));
    }
    private static boolean activeBeforeUndo(JSONObject row,JSONArray prompts){
        if(prompts!=null&&prompts.length()>=3)return true;
        long rejected=row.optLong("rejected");JSONArray seen=row.optJSONArray("seen");int before=0;
        if(seen!=null)for(int i=0;i<seen.length();i++)if(seen.optLong(i)<=rejected)before++;
        return before>=3;
    }
    void rejectRepair(String wrong,String right,long today){
        if(!ready)return;
        String a=Predictor.norm(wrong),b=Predictor.norm(right);JSONArray pairs=list("practice");
        for(int i=0;i<pairs.length();i++){
            JSONObject row=pairs.optJSONObject(i);
            if(row==null||!a.equals(row.optString("key"))||!b.equals(row.optString("text")))continue;
            JSONArray seen=row.optJSONArray("seen");
            // A later clock rollback must not turn days recorded before this Undo into fresh support.
            long cutoff=Math.max(today,seen==null||seen.length()==0?today:seen.optLong(seen.length()-1));
            if(row.has("rejected")&&row.optLong("rejected")>=cutoff)return;
            put(row,"rejected",cutoff);invalidateCorrections();changed();return;
        }
    }
    // A correction the writer took back: the same replacement rests for DECLINE_DAYS, and after a second Undo the
    // spelling stays for good. One row per typed word: the replacement last taken back, its day and the number of Undos.
    private static final int DECLINE_DAYS=7,DECLINE_ROWS=256;
    void declineCorrection(String typed,String written,long today){
        if(ready&&decline(list("declined"),Predictor.norm(typed),Predictor.norm(written),today))changed();
    }
    boolean declined(String typed,String fixed,long today){return ready&&declined(list("declined"),Predictor.norm(typed),Predictor.norm(fixed),today);}
    static boolean decline(JSONArray rows,String a,String b,long today){
        if(a.isEmpty()||b.isEmpty())return false;
        JSONObject found=null;
        for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row!=null&&a.equals(row.optString("key"))){found=row;rows.remove(i);break;}}
        if(found==null)found=entry("key",a);
        put(found,"text",b);put(found,"day",today);put(found,"count",found.optInt("count")+1);rows.put(found);
        while(rows.length()>DECLINE_ROWS){
            // Spellings kept for good outlive single Undos.
            int oldest=0;for(int i=0;i<rows.length();i++)if(rows.optJSONObject(i).optInt("count")<2){oldest=i;break;}
            rows.remove(oldest);
        }
        return true;
    }
    static boolean declined(JSONArray rows,String a,String b,long today){
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row!=null&&a.equals(row.optString("key")))return row.optInt("count")>=2||b.equals(row.optString("text"))&&Math.abs(today-row.optLong("day"))<DECLINE_DAYS;
        }
        return false;
    }
    private void invalidateCorrections(){patternCache=null;correctedWords=null;pausedKeys=null;mistakeKeys=null;refreshIndex=true;}
    private Set<String> mistakeKeys;
    /** The writer's own typos (every corrected pair from its first day, and paused personal corrections), normalized:
     *  never shown as the writer's own words outside the lexicon. The same set until the corrections change, so the predictor can cache on it. */
    Set<String> mistakes(){
        if(mistakeKeys==null){
            // The strip drops a typo as soon as it was corrected once (a repair chosen, retyped or changed in the word);
            // only the Space correction waits for three days. A pair whose correction was taken back is not a mistake.
            practiced("");Set<String> keys=new HashSet<>();
            if(pausedKeys!=null)keys.addAll(pausedKeys);
            JSONArray pairs=list("practice");
            for(int i=0;i<pairs.length();i++){JSONObject row=pairs.optJSONObject(i);if(row!=null&&!undoPending(row))keys.add(row.optString("key"));}
            mistakeKeys=Collections.unmodifiableSet(keys);
        }
        return mistakeKeys;
    }
    Set<String> practicePatterns(){
        if(patternCache!=null)return patternCache;
        Map<String,Set<String>> examples=new HashMap<>();Map<String,Set<Long>> dates=new HashMap<>();
        JSONArray pairs=list("practice");
        for(int i=0;i<pairs.length();i++){
            JSONObject row=pairs.optJSONObject(i);String target=row.optString("text"),sig=PracticeSet.signature(row.optString("key"),target);
            if(sig.isEmpty()||undoPending(row))continue; // Multi-error pairs are evidence for this exact word only.
            examples.computeIfAbsent(sig,k->new HashSet<>()).add(target);
            Set<Long> days=dates.computeIfAbsent(sig,k->new HashSet<>());JSONArray seen=row.optJSONArray("seen");
            for(int j=0;j<seen.length();j++)days.add(seen.optLong(j));
        }
        Set<String> result=new HashSet<>();for(String sig:examples.keySet())if(examples.get(sig).size()>=2&&dates.get(sig).size()>=3)result.add(sig);
        patternCache=Collections.unmodifiableSet(result);return patternCache;
    }
    /**
     * Weak spots for today's practice (PracticeSet.focus), read from what the Vault keeps anyway: the days each slip was
     * fixed before today (in practice and while typing; corrections taken back do not count) and the touch histogram of
     * the keyboard profile with the most taps. Nothing is stored for it.
     */
    PracticeSet.Focus practiceFocus(long today){return practiceFocus(today,false);}
    /** As above, among the English sentences only when english (Lang). */
    PracticeSet.Focus practiceFocus(long today,boolean english){
        if(!ready)return PracticeSet.Focus.none(english);
        Map<String,Set<Long>> days=new HashMap<>();
        JSONArray pairs=list("practice");
        for(int i=0;i<pairs.length();i++){
            JSONObject row=pairs.optJSONObject(i);if(row==null||undoPending(row))continue;
            String sig=PracticeSet.signature(row.optString("key"),row.optString("text"));JSONArray seen=row.optJSONArray("seen");
            if(sig.isEmpty()||seen==null)continue;
            for(int j=0;j<seen.length();j++){long day=seen.optLong(j,today);if(day<today)days.computeIfAbsent(sig,k->new HashSet<>()).add(day);}
        }
        Map<String,Integer> mistakes=new HashMap<>();for(Map.Entry<String,Set<Long>> e:days.entrySet())mistakes.put(e.getKey(),e.getValue().size());
        Map<String,double[]> keys=new HashMap<>();List<String> profiles=touchProfiles();
        Insights.TouchStats stats=profiles.isEmpty()?null:touchStats(profiles.get(0));
        if(stats!=null)for(Map.Entry<String,Insights.KeyStats> e:stats.keys.entrySet()){
            Insights.KeyStats k=e.getValue();keys.put(e.getKey(),new double[]{k.n,k.meanX,k.meanY,k.varX,k.varY});
        }
        return PracticeSet.focus(mistakes,keys,english);
    }
    boolean keepsSpelling(String word,boolean useLearning){
        String key=Predictor.norm(word);
        for(String group:new String[]{"dictionary","shortcuts"}){
            JSONArray entries=list(group);for(int i=0;i<entries.length();i++)if(key.equals(Predictor.norm(entries.optJSONObject(i).optString("key"))))return true;
        }
        if(!useLearning||learnedMistake(word))return false;
        JSONArray learned=list("learn");for(int i=0;i<learned.length();i++){
            JSONObject row=learned.optJSONObject(i);
            if(row.optString("ctx").isEmpty()&&row.optInt("days")>=3&&word.equalsIgnoreCase(row.optString("text")))return true;
        }
        return false;
    }
    void saveItem(String group,String trigger,String text){
        if(!ready||text.trim().isEmpty())return;
        JSONArray a=list(group);for(int i=a.length()-1;i>=0;i--)if(a.optJSONObject(i).optString("key").equalsIgnoreCase(trigger))a.remove(i);
        a.put(entry("key",trigger,"text",text));changed();
    }
    /** Daily sums of the learning activity (switch activityCounts, 30 days). The last three count the Satz-Check: sentences
     *  offered, taken and taken back by Undo (counts only, no text or time);
     *  numbers only, no text, no time of day. */
    enum ActivityCount { ACCEPTED, APPLIED, UNDONE, LEARNED, TOUCH, CHECK_OFFERED, CHECK_TAKEN, CHECK_UNDONE }
    private static final int ACTIVITY_DAYS=30;
    private boolean trimActivity(long today){
        JSONArray rows=data.optJSONArray("activityDays");
        if(rows==null)return false;
        int original=rows.length();
        for(int i=rows.length()-1;i>=0;i--){
            JSONObject row=rows.optJSONObject(i);
            if(row==null||row.optLong("day")<=today-ACTIVITY_DAYS||row.optLong("day")>today)rows.remove(i);
        }
        return rows.length()!=original;
    }
    JSONObject countActivity(ActivityCount kind){
        if(!ready||!prefs.getBoolean("activityCounts",false)||!prefs.getBoolean("learn",true)||prefs.getBoolean("private",false))return null;
        long today=day();
        trimActivity(today);
        JSONArray rows=list("activityDays");
        JSONObject row=rows.optJSONObject(rows.length()-1);
        if(row==null||row.optLong("day")!=today){row=new JSONObject();put(row,"day",today);rows.put(row);}
        int count=row.optInt(kind.name());
        if(count<Integer.MAX_VALUE)put(row,kind.name(),count+1);
        queueFlush();
        return row;
    }
    /** An applied correction the keyboard took back itself (a full stop inside a token, SatzIME.unmarks): not applied after all, and no Undo of the writer's. */
    void uncountApplied(JSONObject appliedDay){
        JSONArray rows=appliedDay==null?null:data.optJSONArray("activityDays");
        if(rows==null)return;
        for(int i=0;i<rows.length();i++)if(rows.optJSONObject(i)==appliedDay){
            put(appliedDay,ActivityCount.APPLIED.name(),Math.max(0,appliedDay.optInt(ActivityCount.APPLIED.name())-1));queueFlush();return;
        }
    }
    void countImmediateUndo(JSONObject appliedDay){
        if(appliedDay==null)return;
        JSONArray rows=data.optJSONArray("activityDays");
        if(rows==null)return;
        for(int i=0;i<rows.length();i++)if(rows.optJSONObject(i)==appliedDay){
            if(countActivity(ActivityCount.UNDONE)!=null){
                int previous=appliedDay.optInt(ActivityCount.APPLIED.name());
                put(appliedDay,ActivityCount.APPLIED.name(),Math.max(0,previous-1));
            }
            return;
        }
    }
    Insights.LearningDailyLog dailyLog(int requested){
        if(!ready||requested<=0)return null;
        long today=day();
        if(trimActivity(today))queueFlush();
        JSONArray rows=data.optJSONArray("activityDays");
        if(rows==null||rows.length()==0)return null;
        int days=Math.min(requested,ACTIVITY_DAYS);
        long first=today-days+1;
        int[][] counts=new int[ActivityCount.values().length][days];
        boolean found=false;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            int index=(int)(row.optLong("day")-first);
            if(index<0||index>=days)continue;
            found=true;
            for(ActivityCount kind:ActivityCount.values())counts[kind.ordinal()][index]=row.optInt(kind.name());
        }
        return found?new Insights.LearningDailyLog(first,counts[0],counts[1],counts[2],counts[3],counts[4]):null;
    }
    static long day(){return java.time.LocalDate.now().toEpochDay();}
    /** A slip the Satz-Check repaired after it was counted today: today's count of it goes again (maintainer's choice of
     *  2026-12-18), with and without its cue; a row that held only today goes. Earlier days stay as they were. */
    void unobserveToday(String word,long day){
        if(!ready||word==null||word.isEmpty())return;
        JSONArray a=list("learn");boolean any=false;
        for(int i=a.length()-1;i>=0;i--){JSONObject o=a.optJSONObject(i);
            if(o==null||o.optLong("day")!=day||!word.equalsIgnoreCase(o.optString("text")))continue;
            int days=o.optInt("days")-1;if(days<=0)a.remove(i);else put(o,"days",days);any=true;
        }
        if(any){refreshIndex=true;phraseCue=null;changed();}
    }
    void observe(String ctx,String word,long day){
        if(!ready||!word.matches("[\\p{L}][\\p{L}’'\\-]{1,39}")||SecretShape.word(word))return;
        if(learnedMistake(word))return;
        // Second guard only (plan F3): SatzIME.appendLearningCue already starts the context afresh after a secret, before norm(); here the cue is lower case, so only shapes that survive norm() (cards, hex) are caught.
        for(String part:ctx.split(" "))if(SecretShape.word(part)){ctx="";break;}
        JSONArray a=list("learn");record(a,"",word,day);
        if(!ctx.isEmpty()){
            String previous=last(ctx);record(a,previous,word,day);
            if(ctx.indexOf(' ')>=0)record(a,ctx,word,day);
        }
        while(a.length()>3000){
            int victim=0;long lowest=Long.MAX_VALUE;
            for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);long priority=o.optLong("day")+Math.min(20,o.optInt("days"))*30L;
                if(priority<lowest){lowest=priority;victim=i;}}
            a.remove(victim);refreshIndex=true;
        }
        changed();
    }
    private void record(JSONArray a,String ctx,String w,long day){
        for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);
            if(o.optString("ctx").equals(ctx)&&o.optString("text").equals(w)){
                if(day>o.optLong("day")){
                    if(ctx.isEmpty()&&o.optInt("days")==2&&!keepsSpelling(w,true))countActivity(ActivityCount.LEARNED);
                    long elapsed=day-o.optLong("day");
                    put(o,"recent",1+o.optDouble("recent",1)*Math.pow(.5,elapsed/10.0));
                    put(o,"day",day);put(o,"days",Math.min(365,o.optInt("days")+1));refreshIndex=true;
                }
                return;
            }}
        JSONObject o=entry("ctx",ctx,"text",w);put(o,"day",day);put(o,"days",1);a.put(o);
        phraseCue=null; // A new alternative counts even before it qualifies for promotion.
    }
    boolean isShortcutExpansion(String trigger,String value){
        if(trigger.isEmpty())return false;
        String key=Predictor.norm(trigger);
        JSONArray shortcuts=list("shortcuts");
        for(int i=0;i<shortcuts.length();i++){
            JSONObject row=shortcuts.optJSONObject(i);
            if(key.equals(Predictor.norm(row.optString("key")))&&value.equalsIgnoreCase(row.optString("text")))return true;
        }
        return false;
    }
    List<String> explicit(String prefix){
        String p=Predictor.norm(prefix);
        LinkedHashSet<String> out=new LinkedHashSet<>();
        if(!p.isEmpty()){
            for(String group:new String[]{"shortcuts","dictionary"}){
                JSONArray items=list(group);for(int i=items.length()-1;i>=0 && out.size()<3;i--){JSONObject o=items.optJSONObject(i);
                    String k=Predictor.norm(o.optString("key"));
                    if(group.equals("shortcuts")?p.equals(k):k.startsWith(p))out.add(o.optString("text"));
                }
            }
        }
        return new ArrayList<>(out);
    }
    List<String> personal(String history,String prefix){return personal(history,prefix,day());}
    List<String> personal(String history,String prefix,long today){
        String p=Predictor.norm(prefix),last=last(history);
        LinkedHashSet<String> out=new LinkedHashSet<>(explicit(prefix));
        Map<String,Integer> rank=new HashMap<>();
        if(refreshIndex){
            phraseCue=null;
            promoted.clear();JSONArray learned=list("learn");
            for(int i=0;i<learned.length();i++){JSONObject o=learned.optJSONObject(i);if(o.optInt("days")<2||learnedMistake(o.optString("text")))continue;
                TreeMap<String,JSONObject> byWord=promoted.computeIfAbsent(o.optString("ctx"),k->new TreeMap<>());
                String key=Predictor.norm(o.optString("text"));JSONObject prior=byWord.get(key);
                if(prior==null||o.optInt("days")>prior.optInt("days"))byWord.put(key,o);
            }
            refreshIndex=false;
        }
        int end=history.lastIndexOf(' '),before=end<0?-1:history.lastIndexOf(' ',end-1);
        String pair=end<0?"":Predictor.norm(history.substring(before+1));
        for(String ctx:new LinkedHashSet<>(Arrays.asList(pair,last,""))){
            TreeMap<String,JSONObject> words=promoted.get(ctx);if(words==null||(ctx.isEmpty()&&p.isEmpty()))continue;
            for(Map.Entry<String,JSONObject> item:words.tailMap(p,true).entrySet()){
                if(!item.getKey().startsWith(p))break;JSONObject o=item.getValue();
                long age=Math.max(0,today-o.optLong("day"));int days=o.optInt("days");
                if(days<3&&(ctx.isEmpty()||p.length()<2||age>10))continue;
                int specificity=ctx.isEmpty()?0:ctx.indexOf(' ')>=0?40:20;
                int stability=(int)Math.round(4*Math.log1p(Math.min(days,90)));
                int recent=(int)Math.round(2.5*o.optDouble("recent",1)*Math.pow(.5,age/10.0));
                rank.merge(o.optString("text"),stability+recent+specificity,Math::max);
            }
        }
        List<String> ranked=new ArrayList<>(rank.keySet());ranked.sort(Comparator.comparingInt((String w)->-rank.get(w)).thenComparing(w->w));
        String phrase=null;
        if(p.isEmpty()&&!last.isEmpty()&&!ranked.isEmpty())phrase=continuation(last,ranked.get(0));
        int limit=phrase!=null?2:(!p.isEmpty()&&p.length()<3&&out.isEmpty()?1:3);
        for(String w:ranked)if(out.size()<limit)out.add(w);
        if(phrase!=null)out.add(phrase);
        return new ArrayList<>(out);
    }
    /** The learned rows (context, word, distinct days) for the memory's one-time adoption. */
    private List<String[]> learnedRows(){
        List<String[]> rows=new ArrayList<>();JSONArray learned=list("learn");
        for(int i=0;i<learned.length();i++){JSONObject o=learned.optJSONObject(i);
            if(o!=null&&!learnedMistake(o.optString("text")))rows.add(new String[]{o.optString("ctx"),o.optString("text"),String.valueOf(o.optInt("days"))});}
        return rows;
    }
    /** A word the writer has corrected often enough that it is not learned as a word. */
    boolean knownMistake(String word){return learnedMistake(word);}
    static String last(String h){int i=h.lastIndexOf(' ');return Predictor.norm(h.substring(i+1));}
    // Called after personal() has refreshed the index, on the same IME thread.
    String prefixedPhrase(String history,String prefix,List<String> personal){
        if(prefix.length()<2||personal.isEmpty()||personal.size()>2||history.isEmpty()||!explicit(prefix).isEmpty())return null;
        return continuation(last(history),personal.get(0));
    }
    private String continuation(String cue,String first){
        if(cue.equals(phraseCue)&&first.equals(phraseFirst))return cachedPhrase;
        phraseCue=cue;phraseFirst=first;cachedPhrase=null;
        String normalized=Predictor.norm(first),next=cue+" "+normalized;
        TreeMap<String,JSONObject> firsts=promoted.get(cue),follows=promoted.get(next);
        if(firsts==null||follows==null||follows.size()!=1)return null;
        JSONObject support=firsts.get(normalized),end=follows.firstEntry().getValue();
        if(support!=null&&support.optInt("days")>=4&&end.optInt("days")>=4
            &&reliableContinuation(cue,first,support.optInt("days"))
            &&reliableContinuation(next,end.optString("text"),end.optInt("days")))
            cachedPhrase=first+" "+end.optString("text");
        return cachedPhrase;
    }
    String repair(String prefix,boolean useLearning){
        String p=Predictor.norm(prefix);if(p.length()<4||p.length()>40)return null;
        LinkedHashSet<String> matches=new LinkedHashSet<>(),twoEdits=new LinkedHashSet<>();
        JSONArray dict=list("dictionary");
        for(int i=0;i<dict.length()&&matches.size()<2;i++){String w=dict.optJSONObject(i).optString("text");
            addSpellingMatch(p,Predictor.norm(w),w,matches,twoEdits);}
        TreeMap<String,JSONObject> known=promoted.get("");
        if(useLearning&&known!=null){
            for(Map.Entry<String,JSONObject> e:known.tailMap(p.substring(0,1),true).entrySet()){
                if(matches.size()>1||e.getKey().charAt(0)!=p.charAt(0))break;
                  if(e.getValue().optInt("days")>=3)addSpellingMatch(p,e.getKey(),e.getValue().optString("text"),matches,twoEdits);
            }
        }
        Set<String> best=matches.isEmpty()?twoEdits:matches;
        return best.size()==1?best.iterator().next():null;
    }
    private static void addSpellingMatch(String p,String key,String display,Set<String> matches,Set<String> twoEdits){
        if(oneEditPrefix(p,key))matches.add(display);
        else if(matches.isEmpty()&&twoEdits.size()<2&&Predictor.personalTwoEdits(p,key))twoEdits.add(display);
    }
    private static boolean oneEditPrefix(String p,String w){
        if(w.isEmpty()||p.charAt(0)!=w.charAt(0)||w.startsWith(p))return false;
        int i=0;while(i<p.length()&&i<w.length()&&p.charAt(i)==w.charAt(i))i++;
        if(i==p.length())return false;
        if(w.startsWith(p.substring(i+1),i)||w.startsWith(p.substring(i),i+1)||w.startsWith(p.substring(i+1),i+1))return true;
        return i+1<p.length()&&i+1<w.length()&&p.charAt(i)==w.charAt(i+1)&&p.charAt(i+1)==w.charAt(i)&&w.startsWith(p.substring(i+2),i+2);
    }
    private boolean reliableContinuation(String ctx,String word,int support){
        int other=0;JSONArray learned=list("learn");
        for(int i=0;i<learned.length();i++){JSONObject o=learned.optJSONObject(i);
            if(ctx.equals(o.optString("ctx"))&&!word.equalsIgnoreCase(o.optString("text")))other+=o.optInt("days");
        }
        return support>=4*other;
    }
    void remove(String group,int index){if(ready){if(group.equals("clips")){JSONObject o=list(group).optJSONObject(index);if(o!=null)clipsGoneTo(o.optLong("time"));}list(group).remove(index);if(group.equals("practice"))invalidateCorrections();if(group.equals("learn"))refreshIndex=true;changed();}}
    void forget(String word){
        if(!ready)return;refreshIndex=true;JSONArray a=list("learn");for(int i=a.length()-1;i>=0;i--){JSONObject o=a.optJSONObject(i);
            if(o.optString("text").equalsIgnoreCase(word)||Arrays.asList(o.optString("ctx").split(" ")).contains(Predictor.norm(word)))a.remove(i);}
        JSONArray kept=list("declined");for(int i=kept.length()-1;i>=0;i--)if(Predictor.norm(word).equals(kept.optJSONObject(i).optString("key")))kept.remove(i);
        memory.forget(word);entries.forget(word);changed();
    }
    void forgetContext(String ctx,String word){
        if(!ready||ctx.isEmpty())return;
        JSONArray a=list("learn");
        for(int i=a.length()-1;i>=0;i--){
            JSONObject o=a.optJSONObject(i);
            if(ctx.equals(o.optString("ctx"))&&word.equalsIgnoreCase(o.optString("text")))a.remove(i);
        }
        memory.forgetPair(ctx,word);refreshIndex=true;changed();
    }
    void renameLearned(String from,String to){
        if(!ready||from.equals(to))return;refreshIndex=true;
        JSONArray a=list("learn");Map<String,JSONObject> renamed=new HashMap<>();
        for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);
            if(o.optString("text").equalsIgnoreCase(from))put(o,"text",to);
            String[] ctx=o.optString("ctx").split(" ");boolean edited=false;
            for(int j=0;j<ctx.length;j++)if(ctx[j].equals(Predictor.norm(from))){ctx[j]=Predictor.norm(to);edited=true;}
            if(edited)put(o,"ctx",String.join(" ",ctx));
            String key=o.optString("ctx")+"\n"+o.optString("text");
            JSONObject first=renamed.putIfAbsent(key,o);
            if(first!=null){
                // Only aggregates survive in older vaults. Their distinct days can overlap.
                long day=Math.max(first.optLong("day"),o.optLong("day"));
                double previous=first.optDouble("recent",1)*Math.pow(.5,(day-first.optLong("day"))/10.0);
                double other=o.optDouble("recent",1)*Math.pow(.5,(day-o.optLong("day"))/10.0);
                put(first,"recent",Math.max(previous,other));put(first,"day",day);
                put(first,"days",Math.max(first.optInt("days"),o.optInt("days")));a.remove(i--);
            }
        }
        memory.rename(from,to);changed();
    }
    void clear(String group){
        if(!ready)return;
        data.remove(group);
        if(group.equals("clips"))clipsGoneTo(System.currentTimeMillis());
        if(group.equals("touch")){data.remove(TOUCH_HISTOGRAM);touchGeneration++;touchRevision++;}
        if(group.equals("practice"))invalidateCorrections();
        if(group.equals("learn"))refreshIndex=true;
        if(group.equals("practice")||group.equals("learn"))data.remove("declined");
        if(group.equals("practice")||group.equals("learn")||group.equals("touch"))focusGeneration++;
        if(group.equals("learn")){memory.clear();entries.clear();}
        if(group.equals("activityDays"))memory.clearShadow();
        changed();flush();
    }
    /** Copy time up to which clips were removed from the history (one number, no text, #296): a clip copied up to then is not taken
     * in again, also when the keyboard restarts while the system clipboard still holds it. Kept until the store is erased. */
    static final String CLIPS_GONE="clipsGone";
    long clipsGone(){return ready?data.optLong(CLIPS_GONE):0;}
    private void clipsGoneTo(long time){if(time>clipsGone())put(data,CLIPS_GONE,time);}
    void clip(String text){clip(text,System.currentTimeMillis());}
    /** Keeps a clip; time is when it was copied (the system's time stamp), so a clip read late does not show as new. */
    void clip(String text,long time){
        if(!ready||text.trim().isEmpty()||text.length()>2048||time<=clipsGone())return;
        expire();JSONArray a=list("clips");JSONObject found=null;
        for(int i=a.length()-1;i>=0;i--)if(a.optJSONObject(i).optString("text").equals(text)){found=a.optJSONObject(i);a.remove(i);break;}
        if(found==null)found=entry("text",text);
        put(found,"time",time);a.put(found);
        while(a.length()>40){
            int i=0;while(i<a.length()-1&&kept(a.optJSONObject(i)))i++;
            a.remove(i);
        }
        changed();
    }
    /**
     * Charakter milestones (maintainer's approval of 2026-12-04): the longest run of words without deleting
     * ("streak") and the best words per minute over thirty seconds ("tempo"). One number each, no time, no text;
     * written only outside protected fields and not in Classic (SatzIME decides), erased with clear("charakter").
     */
    static final String BEST="charakter";
    int best(String kind){if(!ready)return 0;JSONObject o=data.optJSONObject(BEST);return o==null?0:Math.max(0,o.optInt(kind));}
    /** Keeps value if it beats the stored best; true when it did. */
    boolean recordBest(String kind,int value){
        if(!ready||value<=best(kind))return false;
        JSONObject o=data.optJSONObject(BEST);if(o==null){o=new JSONObject();put(data,BEST,o);}
        put(o,kind,Math.min(100_000,value));changed();return true;
    }
    void usedEmoji(String glyph){
        if(!ready)return;JSONArray history=list("emoji");int count=0;
        for(int i=history.length()-1;i>=0;i--){
            JSONObject o=history.optJSONObject(i);
            if(glyph.equals(o.optString("glyph"))){count=o.optInt("count");history.remove(i);break;}
        }
        JSONObject o=entry("glyph",glyph);put(o,"count",Math.min(10000,count+1));history.put(o);
        while(history.length()>96)history.remove(0);changed();
    }
    private static boolean kept(JSONObject item){return item.optBoolean("pin")||item.optBoolean("favorite");}
    void expire(){if(!ready)return;JSONArray a=list("clips");boolean removed=trimActivity(day());
        for(int i=a.length()-1;i>=0;i--){JSONObject o=a.optJSONObject(i);if(!kept(o)&&System.currentTimeMillis()-o.optLong("time")>86400000L){a.remove(i);removed=true;}}
        if(removed)changed();
    }
    /** Keeps a clip as a favorite or lets it expire again; a pin from before counts as a favorite and goes with it. */
    /** Toggles a clip's flag; the keyboard uses keep, the migration check still seeds a pin from before with it. */
    void flag(int i,String key){if(ready){JSONObject o=list("clips").optJSONObject(i);if(o!=null){put(o,key,!o.optBoolean(key));changed();}}}
    void keep(int i,boolean on){if(ready){JSONObject o=list("clips").optJSONObject(i);if(o!=null){put(o,"favorite",on);o.remove("pin");changed();}}}
}

