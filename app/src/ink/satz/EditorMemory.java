package ink.satz;

import java.util.*;
import java.util.regex.*;

/** Ephemeral copy candidates derived exclusively from the text still in the active editor. */
final class EditorMemory {
    static final int LIMIT=1024;
    private static final Pattern CHUNK=Pattern.compile("\\S+");
    private static final Pattern SPACE=Pattern.compile("\\s");
    private static final Pattern END=Pattern.compile("[.!?…][\\p{Pe}\\p{Pf}\"']*$");
    private static final Pattern EDGE=Pattern.compile("^[\\p{Ps}\\p{Pi}\"'„“]+|[\\p{Pe}\\p{Pf}\"',:;.!?…]+$");
    private static final Pattern WORD=Pattern.compile("[\\p{L}\\p{M}]{2,36}(?:['’][\\p{L}\\p{M}]+)?");
    static final class Entry {
        String display; double weight; int observations,matching; boolean matchedPair;
        Entry(String text){display=text;}
    }
    static String bounded(String text){
        if(text.length()<LIMIT)return text;
        String suffix=text.substring(text.length()-LIMIT);
        Matcher blanks=SPACE.matcher(suffix);
        return blanks.find()?suffix.substring(blanks.end()):"";
    }
    static Map<String,Entry> read(String text,String history){
        Map<String,Entry> entries=new TreeMap<>();
        String[] ctx=history.split(" ");String last=ctx[ctx.length-1],prev=ctx.length<2?"":ctx[ctx.length-2];
        String a="",b="";int end=0;
        Matcher chunks=CHUNK.matcher(text);
        while(chunks.find()){
            if(text.substring(end,chunks.start()).contains("\n")){a="";b="";}
            end=chunks.end();String raw=chunks.group(),surface=EDGE.matcher(raw).replaceAll("");
            if(surface.equalsIgnoreCase("i")||surface.equalsIgnoreCase("a")){
                a=b;b=Predictor.norm(surface);
                if(END.matcher(raw).find()){a="";b="";}
                continue;
            }
            if(!WORD.matcher(surface).matches()){a="";b="";continue;}
            String key=Predictor.norm(surface);
            boolean anchored=!b.isEmpty()&&b.equals(last);
            boolean pair=anchored&&!a.isEmpty()&&a.equals(prev);
            Entry item=entries.computeIfAbsent(key,k->new Entry(surface));
            item.display=surface;item.observations++;if(anchored)item.matching++;
            if(pair)item.matchedPair=true;
            double recency=1.0/(1+(text.length()-end)/400.0);
            item.weight=Math.min(.48,item.weight+recency*(pair?.23:anchored?.037:.004));
            a=b;b=key;
            if(END.matcher(raw).find()){a="";b="";}
        }
        return entries;
    }
}
