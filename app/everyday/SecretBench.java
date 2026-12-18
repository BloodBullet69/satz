package ink.satz;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Counts what SecretShape flags. Input lines: group TAB mode (word|entry) TAB text. Output: one JSON line per group with n,
 *  flagged and up to ten flagged texts (the script decides whether the texts may be kept). */
public final class SecretBench {
    public static void main(String[] a)throws IOException{
        Map<String,int[]> counts=new LinkedHashMap<>();Map<String,List<String>> shown=new HashMap<>();
        try(BufferedReader in=new BufferedReader(new InputStreamReader(new FileInputStream(a[0]),StandardCharsets.UTF_8))){
            for(String line;(line=in.readLine())!=null;){
                String[] f=line.split("\t",3);if(f.length<3)continue;
                boolean hit=f[1].equals("word")?SecretShape.word(f[2]):SecretShape.entry(f[2]);
                int[] c=counts.computeIfAbsent(f[0],k->new int[2]);c[0]++;
                if(hit){c[1]++;List<String> s=shown.computeIfAbsent(f[0],k->new ArrayList<>());if(s.size()<10)s.add(f[2]);}
            }
        }
        for(Map.Entry<String,int[]> e:counts.entrySet()){
            StringBuilder b=new StringBuilder("{\"group\":").append(q(e.getKey())).append(",\"n\":").append(e.getValue()[0]).append(",\"flagged\":").append(e.getValue()[1]).append(",\"examples\":[");
            List<String> s=shown.getOrDefault(e.getKey(),Collections.emptyList());for(int i=0;i<s.size();i++)b.append(i>0?",":"").append(q(s.get(i)));
            System.out.println(b.append("]}"));
        }
    }
    private static String q(String s){return "\""+s.replace("\\","\\\\").replace("\"","\\\"")+"\"";}
}
