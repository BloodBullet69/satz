package ink.satz;

import android.content.Context;
import java.io.*;
import java.util.*;
import org.json.*;

final class CorrectionReplay {
    static JSONObject shortContext(Context fixture,Context app)throws Exception{
        JSONObject report=new JSONObject();
        Map<String,int[]> groups=new TreeMap<>();
        List<Long> timings=new ArrayList<>();
        try(Predictor model=new Predictor(app);BufferedReader reader=new BufferedReader(new InputStreamReader(fixture.getAssets().open("short-context.tsv"),"UTF-8"))){
            SpaceCorrection spell=model.spellModel();
            for(String line;(line=reader.readLine())!=null;){
                String[] row=line.split("\t",-1);
                int[] n=groups.computeIfAbsent(row[0],k->new int[5]);
                String clean=spell.correct(row[2],true,false,Collections.emptySet(),row[1]);
                n[0]++;if(clean!=null&&!clean.equals(row[2]))n[1]++;
                if(row[3].isEmpty())continue;
                long start=System.nanoTime();
                String corrected=spell.correct(row[3],true,false,Collections.emptySet(),row[1]);
                timings.add(System.nanoTime()-start);n[2]++;
                if(row[2].equals(corrected))n[3]++;else if(corrected!=null)n[4]++;
            }
        }
        for(Map.Entry<String,int[]> entry:groups.entrySet()){
            int[] n=entry.getValue();
            report.put(entry.getKey(),new JSONObject().put("clean",n[0]).put("clean_changed",n[1])
                    .put("slips",n[2]).put("recovered",n[3]).put("wrong_replacement",n[4]));
        }
        return report.put("scoring",AppChecks.times(timings));
    }
    static JSONObject strip(Context fixture,Context app)throws Exception{
        JSONObject report=new JSONObject();
        try(Predictor model=new Predictor(app)){
            model.enableNeural(app);model.context("");
            for(String file:new String[]{"external-spelling.tsv","reference-spelling.tsv"}){
                Map<String,int[]> groups=new TreeMap<>();List<Long> times=new ArrayList<>();
                try(BufferedReader reader=new BufferedReader(new InputStreamReader(fixture.getAssets().open(file),"UTF-8"))){
                    for(String line;(line=reader.readLine())!=null;){
                        String[] row=line.split("\t");boolean german=row[0].equals("de");
                        String kind=PracticeSet.signature(row[1],row[2]).isEmpty()?"other":"single";
                        int[] n=groups.computeIfAbsent(row[0]+"-"+kind,k->new int[5]);n[0]++;
                        List<String> before=model.suggest(row[1],german,false,false);
                        long start=System.nanoTime();
                        List<String> after=model.suggest(row[1],german,false);
                        times.add(System.nanoTime()-start);
                        if(AppChecks.hit(before,row[2]))n[1]++;
                        if(AppChecks.hit(after,row[2]))n[2]++;
                        if(!after.subList(0,before.size()).equals(before))throw new AssertionError("Replaced previous candidate");
                        if(after.size()>before.size())n[3]++;
                        if(!after.isEmpty()&&row[2].equalsIgnoreCase(after.get(0)))n[4]++;
                    }
                }
                JSONObject groupsJson=new JSONObject();
                for(Map.Entry<String,int[]> e:groups.entrySet())groupsJson.put(e.getKey(),new JSONArray(e.getValue()));
                report.put(file,new JSONObject().put("groups",groupsJson).put("time",AppChecks.times(times)));
            }
        }
        return report.put("columns","pairs,previous_top3,current_top3,strip_expanded,current_top1");
    }
    static JSONObject rare(Context fixture,Context app)throws Exception{
        Map<String,int[]> groups=new TreeMap<>();JSONArray examples=new JSONArray();
        try(Predictor model=new Predictor(app);BufferedReader reader=new BufferedReader(new InputStreamReader(fixture.getAssets().open("rare-spelling.tsv"),"UTF-8"))){
            SpaceCorrection spell=model.spellModel();
            for(String line;(line=reader.readLine())!=null;){
                String[] r=line.split("\t",-1);
                if(spell.known(r[2]))throw new AssertionError("Expected out-of-vocabulary literal");
                String history=SatzIME.contextOf(r[1]);boolean german=r[0].startsWith("de");
                int[] n=groups.computeIfAbsent(r[0],k->new int[3]);n[0]++;
                String changed=spell.correct(r[2],german,false,Collections.emptySet(),history);
                if(changed!=null){n[1]++;if(examples.length()<16)examples.put(r[2]+" → "+changed);}
                if(spell.correct(Predictor.norm(r[2]),german,false,Collections.emptySet(),history)!=null)n[2]++;
            }
        }
        JSONObject scores=new JSONObject();for(Map.Entry<String,int[]> e:groups.entrySet())scores.put(e.getKey(),new JSONArray(e.getValue()));
        return new JSONObject().put("columns","distinct_OOV_forms,changed_original_case,changed_all_lowercase").put("groups",scores).put("examples",examples);
    }
    static JSONObject references(Context fixture,Context app,String file)throws Exception{
        Map<String,int[]> groups=new TreeMap<>();
        try(Predictor model=new Predictor(app);BufferedReader reader=new BufferedReader(new InputStreamReader(fixture.getAssets().open(file),"UTF-8"))){
            SpaceCorrection spell=model.spellModel();
            for(String line;(line=reader.readLine())!=null;){
                String[] r=line.split("\t");String target=r[2];boolean german=r[0].equals("de");
                int[] n=groups.computeIfAbsent(r[0],k->new int[5]);n[0]++;
                String fixed=spell.correct(r[1],german,false,Collections.emptySet());
                if(fixed!=null){if(fixed.equalsIgnoreCase(target))n[1]++;else n[2]++;}
                if(spell.correct(target,german,false,Collections.emptySet())!=null)n[3]++;
                if(!PracticeSet.signature(r[1],target).isEmpty())n[4]++;
            }
        }
        JSONObject g=new JSONObject();for(Map.Entry<String,int[]> row:groups.entrySet())g.put(row.getKey(),new JSONArray(row.getValue()));
        return new JSONObject().put("columns","pairs,correct,wrong,clean_target_changed,single_edit_pairs").put("groups",g);
    }
    static JSONObject run(Context fixture,Context app)throws Exception{
        List<Long> elapsed=new ArrayList<>();Map<String,int[]> groups=new TreeMap<>();
        JSONObject examples=new JSONObject();
        try(Predictor predictor=new Predictor(app);BufferedReader reader=new BufferedReader(new InputStreamReader(fixture.getAssets().open("everyday.tsv"),"UTF-8"))){
            SpaceCorrection spell=predictor.spellModel();
            for(String line;(line=reader.readLine())!=null;){
                String[] r=line.split("\t",-1);String word=r[2];if(word.length()<4||!word.matches("[a-zäöüß]+"))continue;
                int[] n=groups.computeIfAbsent(r[0],k->new int[7]);boolean de=Arrays.asList("de","de-en","repeat-de").contains(r[0]);
                String history=SatzIME.contextOf(r[1]);
                n[0]++;if(spell.correct(word,de,false,Collections.emptySet(),history)!=null)n[1]++;
                int mid=1+Math.floorMod(r[1].hashCode(),word.length()-2),end=word.length()-1;
                String layout=de?"qwertzuiopasdfghjklyxcvbnm":"qwertyuiopasdfghjklzxcvbnm";
                int pos=layout.indexOf(word.charAt(end));
                for(String noise:new LinkedHashSet<>(Arrays.asList(word.substring(0,mid)+word.charAt(mid+1)+word.charAt(mid)+word.substring(mid+2),
                    word.substring(0,mid)+word.substring(mid+1),word.substring(0,mid)+word.charAt(mid)+word.substring(mid),
                    pos<0?word:word.substring(0,end)+layout.charAt(pos==layout.length()-1?pos-1:pos+1)))){
                    if(noise.equals(word))continue;n[2]++;
                    String noContext=spell.correct(noise,de,false,Collections.emptySet());
                    if(noContext!=null)n[word.equalsIgnoreCase(noContext)?5:6]++;
                    long start=System.nanoTime();String answer=spell.correct(noise,de,false,Collections.emptySet(),history);elapsed.add(System.nanoTime()-start);
                    if(answer==null)continue;if(word.equalsIgnoreCase(answer))n[3]++;else n[4]++;
                }
            }
            for(String w:"meetign tomororw antoWrt nachrihct bissschen projeckt thankks reoprt teh qwertz Quarzsonde silbenquarz".split(" ")){
                String answer=spell.correct(w,true,false,Collections.emptySet());examples.put(w,answer==null?JSONObject.NULL:answer);
            }
        }
        JSONObject scores=new JSONObject();for(Map.Entry<String,int[]> e:groups.entrySet())scores.put(e.getKey(),new JSONArray(e.getValue()));
        return new JSONObject().put("columns","clean_cases,clean_changed,damaged_cases,fixed,wrong_replacement,prior_only_fixed,prior_only_wrong").put("groups",scores).put("decision_time",AppChecks.times(elapsed)).put("examples",examples);
    }
}

