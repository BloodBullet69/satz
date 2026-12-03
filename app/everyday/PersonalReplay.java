package ink.satz;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Java mode of personal_bench.py (personal engine, docs/research/persoenlichkeits-engine.md section 11): the app's own
 * Predictor and WordMemory replay the writers of the One Million Posts Corpus. Commands come from stdin, one per line,
 * fields separated by tabs, text escaped (\\, \t, \n); nothing is written to disk but the memory's encrypted file in a
 * temporary folder.
 *   W                                  a new writer: a fresh memory
 *   L cue word                         the writer kept this word (cue: previous word of the sentence, ^ at its start, empty if unknown)
 *   D                                  wait until the memory has counted everything (end of a post)
 *   M lang history editor target taps  strips for every prefix of target, without and with the memory
 * Answer to M: one line "context_general context_personal TAB strips without (k=0..n) TAB strips with TAB suggest times
 * TAB phrases without TAB phrases with" (a phrase per strip, Predictor.phrase, empty for none; mehrwort-wendungen.md).
 * A strip is the first three suggestions joined by |, as SatzIME.predict builds it from Predictor.suggest and the
 * whole-word repairs; empty at the first word of a sentence before a letter, except with the memory once it knows
 * sentence starts (stage 2, Predictor.knowsSentenceStarts). Compiled from another commit, where
 * Predictor has no personal(), every strip "with" is the strip without.
 */
public class PersonalReplay {
    static final class Memory extends WordMemory {
        Memory(File f){super(new android.util.AtomicFile(f));}
        @Override javax.crypto.SecretKey key(){return new javax.crypto.spec.SecretKeySpec(new byte[16],"AES");}
    }
    static String unescape(String s){
        StringBuilder out=new StringBuilder(s.length());
        for(int i=0;i<s.length();i++){char c=s.charAt(i);
            if(c=='\\'&&i+1<s.length()){char n=s.charAt(++i);out.append(n=='t'?'\t':n=='n'?'\n':n);}else out.append(c);}
        return out.toString();
    }
    static List<String> strip(Predictor predictor,String prefix,boolean german,List<float[]> taps){
        LinkedHashMap<String,String> words=new LinkedHashMap<>();
        for(String w:predictor.suggest(prefix,german,false,false,taps,null))words.putIfAbsent(Predictor.norm(w),w);
        if(words.size()<3)for(String w:predictor.wholeWordRepairs(prefix,german)){words.putIfAbsent(Predictor.norm(w),w);if(words.size()==3)break;}
        List<String> out=new ArrayList<>();for(String w:words.values()){if(out.size()==3)break;out.add(Predictor.norm(w));}
        return out;
    }
    public static void main(String[] args)throws Exception{
        File dir=new File(args[0]);dir.mkdirs();
        // Looked up by reflection, so the same harness also compiles against a commit without the personal engine.
        java.lang.reflect.Method personal=null,lexicon=null,views=null,ids=null,starts=null,phraseOf=null;
        for(java.lang.reflect.Method m:Predictor.class.getDeclaredMethods()){
            if(m.getName().equals("personal")&&m.getParameterCount()==3)personal=m;
            if(m.getName().equals("lexiconId"))ids=m;
            if(m.getName().equals("knowsSentenceStarts"))starts=m;
            if(m.getName().equals("phrase")&&m.getParameterCount()==2)phraseOf=m;
        }
        for(java.lang.reflect.Method m:WordMemory.class.getDeclaredMethods()){
            if(m.getName().equals("lexicon"))lexicon=m;
            if(m.getName().equals("view")&&m.getParameterCount()==0)views=m;
        }
        if(personal==null||lexicon==null||views==null||ids==null)personal=null;
        // Variants of the phrase constants for tuning (personal_bench.py --phrase-min/--phrase-words).
        for(String[] f:new String[][]{{"PHRASE_MIN","satz.phraseMin"},{"PHRASE_MU","satz.phraseMu"},{"PHRASE_WORDS","satz.phraseWords"},{"PHRASE_NEURAL","satz.phraseNeural"}}){
            String value=System.getProperty(f[1]);if(value==null)continue;
            java.lang.reflect.Field field=Predictor.class.getDeclaredField(f[0]);
            if(field.getType()==int.class)field.setInt(null,Integer.parseInt(value));else if(field.getType()==boolean.class)field.setBoolean(null,Boolean.parseBoolean(value));else field.setDouble(null,Double.parseDouble(value));
        }
        try(Predictor predictor=new Predictor(new android.content.Context())){
            predictor.enableNeural(new android.content.Context());
            if(!predictor.neural())throw new IllegalStateException("neural context model did not load");
            BufferedReader in=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8));
            PrintStream out=new PrintStream(new FileOutputStream(FileDescriptor.out),true,"UTF-8");
            Memory memory=null;int writer=0;String line;
            while((line=in.readLine())!=null){
                String[] f=line.split("\t",-1);
                switch(f[0]){
                    case "W":{
                        File file=new File(dir,"memory"+(writer++)+".v1");file.delete();
                        memory=new Memory(file);
                        if(personal!=null){final java.lang.reflect.Method index=ids;
                            lexicon.invoke(memory,(java.util.function.ToIntFunction<String>)w->{try{return (Integer)index.invoke(predictor,w);}catch(ReflectiveOperationException e){throw new IllegalStateException(e);}});}
                        memory.drain();break;}
                    case "L":{
                        String cue=unescape(f[1]);
                        memory.observe(cue.equals("^")?WordMemory.START:cue.isEmpty()?null:cue,unescape(f[2]),WordMemory.Origin.TYPED,WordMemory.Field.OTHER);
                        break;}
                    case "D":memory.drain();out.println("ok");break;
                    case "M":{
                        boolean german=f[1].equals("de");String history=unescape(f[2]),editor=unescape(f[3]),target=unescape(f[4]);
                        List<float[]> taps=new ArrayList<>();
                        if(!f[5].isEmpty())for(String q:f[5].split(";")){
                            if(q.equals("-")){taps.add(null);continue;}
                            String[] xy=q.split(",");taps.add(new float[]{Float.parseFloat(xy[0]),Float.parseFloat(xy[1])});
                        }
                        StringBuilder[] strips={new StringBuilder(),new StringBuilder()},phrases={new StringBuilder(),new StringBuilder()};StringBuilder times=new StringBuilder();long[] context=new long[2];
                        Object view=memory==null||personal==null?null:views.invoke(memory);
                        for(int side=0;side<2;side++){
                            if(personal!=null)personal.invoke(predictor,side==0?null:view,Collections.emptySet(),false);
                            long c=System.nanoTime();predictor.context(history,editor);context[side]=System.nanoTime()-c;
                            if(!predictor.neural())throw new IllegalStateException("neural context model was switched off");
                            for(int k=0;k<=target.length();k++){
                                String p=target.substring(0,k);
                                long s=System.nanoTime();
                                // At a sentence start the strip stays empty before a letter, unless (stage 2) the memory knows sentence starts.
                                boolean empty=k==0&&history.isEmpty()&&!(side==1&&starts!=null&&(Boolean)starts.invoke(predictor));
                                List<String> top=empty?Collections.emptyList():strip(predictor,p,german,taps.subList(0,k));
                                // Multi-word phrase for this strip (null without one, or on a commit without phrases).
                                Object phrase=phraseOf==null||top.isEmpty()?null:phraseOf.invoke(predictor,top,p);
                                if(k>0)times.append(times.length()==0?"":",").append(side).append(':').append(System.nanoTime()-s);
                                strips[side].append(k==0?"":";").append(String.join("|",top));
                                phrases[side].append(k==0?"":";").append(phrase==null?"":Predictor.norm((String)phrase));
                            }
                        }
                        out.println(context[0]+","+context[1]+"\t"+strips[0]+"\t"+strips[1]+"\t"+times+"\t"+phrases[0]+"\t"+phrases[1]);
                        break;}
                    default:throw new IllegalArgumentException("command "+f[0]);
                }
            }
        }
    }
}
