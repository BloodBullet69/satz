package ink.satz;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * Harness of ort_bench.py: times Predictor.context() and the strip after every tap with the app's own classes, the
 * neural context model and a warm personal memory, and hashes what they return so variants of the ONNX Runtime
 * session can be compared on identical input. Reads one file (argument 1), lines separated by \n, fields by tabs:
 *   L cue word                    the memory counts this word (cue: previous word, ^ at the start of a sentence)
 *   M lang history target taps    one word: context(history) once, then the strip for every prefix of target
 * Argument 2 is the pause in milliseconds before every tap and before every word (typing cadence, 0 for none), argument
 * 3 the number of M lines that only warm up the JIT. Prints one line of JSON. Nothing is written to disk but the
 * memory's encrypted file in the folder of argument 4.
 */
public class OrtLatency {
    static final class Memory extends WordMemory {
        Memory(File f){super(new android.util.AtomicFile(f));}
        @Override javax.crypto.SecretKey key(){return new javax.crypto.spec.SecretKeySpec(new byte[16],"AES");}
    }
    static List<String> strip(Predictor predictor,String prefix,boolean german,List<float[]> taps){
        LinkedHashMap<String,String> words=new LinkedHashMap<>();
        for(String w:predictor.suggest(prefix,german,false,false,taps,null))words.putIfAbsent(Predictor.norm(w),w);
        if(words.size()<3)for(String w:predictor.wholeWordRepairs(prefix,german)){words.putIfAbsent(Predictor.norm(w),w);if(words.size()==3)break;}
        List<String> out=new ArrayList<>();for(String w:words.values()){if(out.size()==3)break;out.add(Predictor.norm(w));}
        return out;
    }
    static void pause(long ms)throws InterruptedException{if(ms>0)Thread.sleep(ms);}
    static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format("%02x",x));return s.toString();}
    static String join(long[] values,int n){StringBuilder s=new StringBuilder("[");for(int i=0;i<n;i++)s.append(i==0?"":",").append(values[i]);return s.append(']').toString();}
    public static void main(String[] args)throws Exception{
        List<String[]> lines=new ArrayList<>();
        try(BufferedReader in=new BufferedReader(new InputStreamReader(new FileInputStream(args[0]),StandardCharsets.UTF_8))){
            String line;while((line=in.readLine())!=null)lines.add(line.split("\t",-1));
        }
        long gap=Long.parseLong(args[1]);int warm=Integer.parseInt(args[2]);
        File dir=new File(args[3]);dir.mkdirs();File file=new File(dir,"memory.v1");file.delete();
        java.lang.reflect.Field scoresField=Predictor.class.getDeclaredField("scores");scoresField.setAccessible(true);
        com.sun.management.OperatingSystemMXBean os=(com.sun.management.OperatingSystemMXBean)java.lang.management.ManagementFactory.getOperatingSystemMXBean();
        try(Predictor predictor=new Predictor(new android.content.Context())){
            predictor.enableNeural(new android.content.Context());
            if(!predictor.neural())throw new IllegalStateException("neural context model did not load");
            Memory memory=new Memory(file);
            memory.lexicon(predictor::lexiconId);
            for(String[] f:lines)if(f[0].equals("L"))memory.observe(f[1].equals("^")?WordMemory.START:f[1],f[2],WordMemory.Origin.TYPED,WordMemory.Field.OTHER);
            memory.drain();
            WordMemory.View view=memory.view();
            if(view==null||view.total<=0)throw new IllegalStateException("personal memory is empty");
            predictor.personal(view,Collections.emptySet(),false);
            MessageDigest scoreHash=MessageDigest.getInstance("SHA-256"),stripHash=MessageDigest.getInstance("SHA-256");
            int words=0;for(String[] f:lines)if(f[0].equals("M"))words++;
            long[] context=new long[words],suggest=new long[words*24];int nc=0,ns=0,seen=0;
            long cpu0=0,wall0=0;
            for(String[] f:lines){
                if(!f[0].equals("M"))continue;
                boolean measure=seen++>=warm;
                if(measure&&cpu0==0){cpu0=os.getProcessCpuTime();wall0=System.nanoTime();}
                boolean german=f[1].equals("de");String history=f[2],target=f[3];
                List<float[]> taps=new ArrayList<>();
                if(!f[4].isEmpty())for(String q:f[4].split(";")){
                    if(q.equals("-")){taps.add(null);continue;}
                    String[] xy=q.split(",");taps.add(new float[]{Float.parseFloat(xy[0]),Float.parseFloat(xy[1])});
                }
                pause(gap);
                long c=System.nanoTime();predictor.context(history,"");long t=System.nanoTime()-c;
                if(!predictor.neural())throw new IllegalStateException("neural context model was switched off");
                if(measure){
                    context[nc++]=t;
                    float[] scores=(float[])scoresField.get(predictor);
                    java.nio.ByteBuffer bytes=java.nio.ByteBuffer.allocate(scores.length*4);
                    for(float v:scores)bytes.putInt(Float.floatToRawIntBits(v));
                    scoreHash.update(bytes.array());
                }
                for(int k=1;k<=target.length()&&k<=taps.size();k++){
                    pause(gap);
                    long s=System.nanoTime();
                    List<String> top=strip(predictor,target.substring(0,k),german,taps.subList(0,k));
                    long e=System.nanoTime()-s;
                    if(measure){if(ns==suggest.length)suggest=Arrays.copyOf(suggest,2*ns);suggest[ns++]=e;stripHash.update((String.join("|",top)+"\n").getBytes(StandardCharsets.UTF_8));}
                }
            }
            long cpu=os.getProcessCpuTime()-cpu0,wall=System.nanoTime()-wall0;
            System.out.println("{\"words\":"+nc+",\"taps\":"+ns+",\"cpu_ns\":"+cpu+",\"wall_ns\":"+wall
                +",\"scores_sha256\":\""+hex(scoreHash.digest())+"\",\"strips_sha256\":\""+hex(stripHash.digest())+"\""
                +",\"context_ns\":"+join(context,nc)+",\"suggest_ns\":"+join(suggest,ns)+"}");
        }
        System.exit(0);
    }
}
