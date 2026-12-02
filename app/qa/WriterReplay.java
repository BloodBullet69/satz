package ink.satz;

import android.content.Context;
import android.content.ContextWrapper;
import android.os.SystemClock;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Test-only chronological replay, isolated from the installed keyboard's personal store. */
final class WriterReplay {
    private static boolean hit(List<String> first,List<String> second,String target,int firstLimit){
        Set<String> seen=new LinkedHashSet<>();
        for(String word:first){if(seen.size()>=firstLimit)break;seen.add(Predictor.norm(word));}
        for(String word:second){if(seen.size()>=3)break;seen.add(Predictor.norm(word));}
        return seen.contains(Predictor.norm(target));
    }
    static JSONObject run(AppChecks test,String split)throws Exception{
        Context app=test.getTargetContext();
        Map<String,List<String[]>> writers=new LinkedHashMap<>();
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(test.getContext().getAssets().open("writers.tsv"),StandardCharsets.UTF_8))){
            for(String line;(line=reader.readLine())!=null;){
                String[] row=line.split("\t",-1);
                boolean development=Integer.parseInt(row[0].substring(2))%2==0;
                if(development==split.equals("dev"))writers.computeIfAbsent(row[0],k->new ArrayList<>()).add(row);
            }
        }
        Map<String,int[]> groups=new TreeMap<>();
        try(Predictor model=new Predictor(app)){
            model.enableNeural(app);
            SpaceCorrection spelling=model.spellModel();
            for(Map.Entry<String,List<String[]>> writer:writers.entrySet()){
                File dir=Files.createTempDirectory(app.getCacheDir().toPath(),"writer-qa").toFile();
                Vault[] store={null};Context isolated=new ContextWrapper(app){@Override public File getNoBackupFilesDir(){return dir;}};
                java.lang.reflect.Constructor<Vault> constructor=Vault.class.getDeclaredConstructor(Context.class);
                constructor.setAccessible(true);
                test.runOnMainSync(()->{try{store[0]=constructor.newInstance(isolated);}catch(Exception e){throw new IllegalStateException(e);}});
                Vault vault=store[0];boolean[] ready={false};
                for(int i=0;i<100&&!ready[0];i++){test.runOnMainSync(()->ready[0]=vault.ready);SystemClock.sleep(10);}
                if(!ready[0])throw new IOException("Cannot initialize isolated writer fixture");
                try{
                    test.runOnMainSync(()->vault.setSpelling(spelling));
                    List<String[]> rows=writer.getValue();
                    for(int offset=0;offset<rows.size();offset+=64){
                        int begin=offset,end=Math.min(rows.size(),begin+64);
                        test.runOnMainSync(()->{
                            for(int i=begin;i<end;i++){
                                String[] r=rows.get(i);
                                if(r[1].equals("train"))vault.observe(r[3],r[4],Long.parseLong(r[2]));
                            }
                        });
                    }
                    String lang=writer.getKey().substring(0,2);
                    for(boolean guarded:new boolean[]{false,true}){
                        // The second pass removes global rows only in this isolated store.
                        // Both tested prefix lengths are under three characters. Global rows
                        // are ineligible at zero letters even with the original ranking.
                        if(guarded)test.runOnMainSync(()->{
                            JSONArray entries=vault.list("learn");
                            for(int i=entries.length()-1;i>=0;i--){
                                JSONObject record=entries.optJSONObject(i);
                                if(record.optString("ctx").isEmpty()&&record.optInt("days")<7&&spelling.known(record.optString("text")))vault.remove("learn",i);
                            }
                        });
                        for(String[] r:rows){
                            if(!r[1].equals("test"))continue;
                            model.context(r[3],r[3]+" ");
                            for(int length:new int[]{0,2}){
                                String prefix=Predictor.norm(r[4]).substring(0,length);
                                List<String> base=model.suggest(prefix,lang.equals("de"));
                                List<String> personal=new ArrayList<>();
                                test.runOnMainSync(()->personal.addAll(vault.personal(r[3],prefix,Long.parseLong(r[2]))));
                                int[] g=groups.computeIfAbsent(lang+length,k->new int[8]);
                                boolean general=hit(base,Collections.emptyList(),r[4],3), current=hit(personal,base,r[4],3);
                                if(guarded){if(current)g[7]++;continue;}
                                g[0]++;if(general)g[1]++;if(current)g[2]++;
                                if(hit(personal,base,r[4],1))g[3]++;
                                if(!personal.isEmpty())g[4]++;if(!general&&current)g[5]++;if(general&&!current)g[6]++;
                            }
                        }
                    }
                }finally{
                    test.runOnMainSync(vault::flush);
                    java.lang.reflect.Field field=Vault.class.getDeclaredField("io");field.setAccessible(true);
                    ExecutorService io=(ExecutorService)field.get(vault);io.shutdown();
                    if(!io.awaitTermination(30,TimeUnit.SECONDS))throw new IOException("Test writer did not finish");
                    File[] files=dir.listFiles();if(files!=null)for(File file:files)Files.delete(file.toPath());
                    Files.delete(dir.toPath());
                }
            }
        }
        JSONObject scores=new JSONObject();for(Map.Entry<String,int[]> g:groups.entrySet())scores.put(g.getKey(),new JSONArray(g.getValue()));
        return new JSONObject().put("writers",writers.size()).put("split",split).put("columns","cases,general_top3,personal_first_top3,one_personal_slot_top3,personal_offered,gains,losses,guarded_top3").put("groups",scores);
    }
}
