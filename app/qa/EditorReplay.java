package ink.satz;

import android.content.Context;
import android.os.SystemClock;
import org.json.*;
import java.util.*;
import java.io.*;

final class EditorReplay {
    static JSONObject run(Context fixture,Context app)throws Exception{
        List<Long> elapsed=new ArrayList<>();
        Map<String,int[][]> groups=new LinkedHashMap<>();
        try(Predictor model=new Predictor(app);BufferedReader reader=new BufferedReader(new InputStreamReader(fixture.getAssets().open("everyday.tsv"),"UTF-8"))){
            model.enableNeural(app);
            for(String line;(line=reader.readLine())!=null;){
                String[] r=line.split("\t",-1);String w=r[2],history=SatzIME.contextOf(r[1]);boolean german=Arrays.asList("de","repeat-de","de-en").contains(r[0]);
                int[][] stats=groups.computeIfAbsent(r[0],k->new int[2][8]);
                for(int policy=0;policy<2;policy++){
                    int[] s=stats[policy];s[0]++;
                    long start=System.nanoTime();model.context(history,policy==0?"":r[1]);List<String> next=model.suggest("",german);
                    if(policy==1)elapsed.add(System.nanoTime()-start);
                    boolean displayed=!history.isEmpty()&&AppChecks.hit(next,w);
                    if(displayed)s[1]++;int saved=displayed?w.length()-1:0;
                    for(int p=1;p<w.length();p++){
                        if(!AppChecks.hit(model.suggest(w.substring(0,p),german,policy==0),w))continue;
                        if(p==2)s[2]++;if(p==3)s[3]++;
                        saved=Math.max(saved,w.length()-p-1);
                    }
                    if(!r[3].equals("-")&&!r[3].equals(w.substring(0,4))){s[4]++;if(AppChecks.hit(model.suggest(r[3],german,policy==0),w))s[5]++;}
                    s[6]+=saved;s[7]+=w.length();
                }
            }
            JSONObject out=new JSONObject();for(Map.Entry<String,int[][]> g:groups.entrySet())out.put(g.getKey(),new JSONArray(g.getValue()));
            return new JSONObject().put("groups",out).put("columns","cases,next,p2,p3,noisy_cases,noisy_hits,potential_saved,letters").put("boundary",AppChecks.times(elapsed)).put("neural_at_end",model.neural());
        }
    }
}
