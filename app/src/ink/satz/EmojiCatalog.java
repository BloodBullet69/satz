package ink.satz;

import android.content.Context;
import java.io.*;
import java.util.*;
import java.util.regex.Pattern;
import java.text.Normalizer;
import org.json.*;

final class EmojiCatalog {
    static final String[] GROUPS={"Smileys & Emotion","People & Body","Animals & Nature","Food & Drink","Travel & Places","Activities","Objects","Symbols","Flags"};
    private static final Pattern MARKS=Pattern.compile("\\p{M}+"), PUNCT=Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern TONE=Pattern.compile("[\\x{1F3FB}-\\x{1F3FF}]");
    static final class Item {
        final String glyph,name,german,englishKey,germanKey,terms,base;
        Item(String[] fields){
            glyph=fields[0];name=fields[1];german=fields[4];
            germanKey=key(german);englishKey=key(name);terms=" "+key(fields[2])+" ";
            base=TONE.matcher(glyph).replaceAll("").replace("\ufe0f","");
        }
    }
    final Map<String,List<Item>> categories=new LinkedHashMap<>(),families=new HashMap<>();
    final Map<String,Item> byGlyph=new LinkedHashMap<>();
    static String key(String s){
        String value=Normalizer.normalize(s.toLowerCase(Locale.ROOT),Normalizer.Form.NFD);
        return PUNCT.matcher(MARKS.matcher(value).replaceAll("").replace("ß","ss").replace("ae","a").replace("oe","o").replace("ue","u")).replaceAll(" ").trim();
    }
    EmojiCatalog(Context c)throws IOException{
        try(BufferedReader br=new BufferedReader(new InputStreamReader(c.getAssets().open("emoji.tsv"),"UTF-8"))){
            for(String line;(line=br.readLine())!=null;){
                String[] fields=line.split("\t",-1);Item e=new Item(fields);byGlyph.put(e.glyph,e);
                List<Item> family=families.computeIfAbsent(e.base,k->new ArrayList<>());
                if(family.isEmpty())categories.computeIfAbsent(fields[3],k->new ArrayList<>()).add(e);
                family.add(e);
            }
        }
    }
    List<Item> history(JSONArray saved,boolean frequent){
        List<JSONObject> order=new ArrayList<>();
        for(int i=saved.length()-1;i>=0;i--)order.add(saved.optJSONObject(i));
        if(frequent)order.sort(Comparator.comparingInt((JSONObject j)->j.optInt("count")).reversed());
        List<Item> out=new ArrayList<>();for(JSONObject row:order){
            Item e=byGlyph.get(row.optString("glyph"));if(e!=null&&(!frequent||row.optInt("count")>=2))out.add(e);
        }return out;
    }
    List<Item> search(String query){
        if(byGlyph.containsKey(query))return Collections.singletonList(byGlyph.get(query));
        String q=key(query);if(q.isEmpty())return categories.get(GROUPS[0]).subList(0,12);
        String[] parts=q.split(" ");TreeMap<Integer,List<Item>> buckets=new TreeMap<>(Collections.reverseOrder());
        for(Item e:byGlyph.values()){
            int score=0;boolean match=true;
            for(String part:parts){
                if(!e.terms.contains(" "+part)){match=false;break;}
                score+=e.terms.contains(" "+part+" ")?12:4;
            }
            if(!match)continue;
            if(q.equals(e.englishKey)||q.equals(e.germanKey))score+=200;
            else if(e.englishKey.startsWith(q)||e.germanKey.startsWith(q))score+=60;
            if(!e.base.equals(e.glyph.replace("\ufe0f","")))score-=25;
            List<Item> bucket=buckets.computeIfAbsent(score,k->new ArrayList<>());if(bucket.size()<48)bucket.add(e);
        }
        List<Item> out=new ArrayList<>();for(List<Item> list:buckets.values()){
            out.addAll(list.subList(0,Math.min(list.size(),48-out.size())));if(out.size()==48)break;
        }return out;
    }
}
