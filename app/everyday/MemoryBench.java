package ink.satz;

import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.crypto.spec.SecretKeySpec;
import org.json.*;

/**
 * Desktop checks and replay for WordMemory (personal engine, stage 0). Run by memory_bench.py, which compiles the app
 * sources against the android-all stubs. `checks` exercises counting, persistence, forgetting and the caps;
 * `replay` reads "cue TAB word" lines from stdin (one block per writer, separated by a line "#") and reports time per
 * observation, the size of the memory and of its file. No text is written anywhere.
 */
final class MemoryBench {
    static final javax.crypto.SecretKey KEY=new SecretKeySpec(new byte[16],"AES");
    static final class Memory extends WordMemory {
        Memory(File f){super(new AtomicFile(f));}
        @Override javax.crypto.SecretKey key(){return KEY;}
    }
    static Memory open(File f)throws Exception{Memory m=new Memory(f);m.drain();return m;}
    static byte[] plain(WordMemory m)throws Exception{
        java.lang.reflect.Method bytes=WordMemory.class.getDeclaredMethod("bytes");bytes.setAccessible(true);
        synchronized(m){return (byte[])bytes.invoke(m);}
    }
    static final JSONObject checks=new JSONObject();
    static void check(String name,boolean ok)throws JSONException{checks.put(name,ok);if(!ok)System.err.println("FAILED "+name);}
    static final WordMemory.Origin T=WordMemory.Origin.TYPED;
    static final WordMemory.Field F=WordMemory.Field.CHAT;
    static final String S=WordMemory.START;

    public static void main(String[] args)throws Exception{
        File dir=new File(args[1]);dir.mkdirs();
        if(args[0].equals("checks"))checks(dir);else replay(dir,Integer.parseInt(args[2]));
    }

    static void checks(File dir)throws Exception{
        File f=new File(dir,"a.v1");f.delete();new File(dir,"a.v1.bak").delete();
        Memory m=open(f);
        check("ready_without_file",m.ready()&&!m.failed());
        m.observe(S,"Hallo",T,F);m.observe("hallo","Henrik",T,F);m.observe("henrik","iPhone",WordMemory.Origin.CHOSEN,WordMemory.Field.MAIL);
        m.observe(null,"Hallo",WordMemory.Origin.PREDICTED,F);m.observe("x1","morgen",WordMemory.Origin.CORRECTED,F);
        m.observe(S,"R2D2",T,F);m.observe(S,"",T,F);m.drain();
        check("counts_by_origin",m.count("hallo",T)==1&&m.count("hallo",WordMemory.Origin.PREDICTED)==1&&m.count("Hallo")==2);
        check("counts_by_field",m.count("iphone",WordMemory.Field.MAIL)==1&&m.count("hallo",F)==2);
        check("capital_only_mid_sentence",m.capitalized("hallo")==0&&m.capitalized("henrik")==1);
        check("display_kept_for_inner_capitals","iPhone".equals(m.display("iphone"))&&m.display("henrik")==null);
        check("sentence_start_pair",m.pair(S,"hallo")[0]==1);
        check("pair_manual_and_assisted",m.pair("hallo","henrik")[0]==1&&m.pair("henrik","iphone")[0]==1);
        check("unknown_or_invalid_cue_no_pair",m.pairs()==3&&m.pair("x1","morgen")[0]+m.pair("x1","morgen")[1]==0&&m.count("morgen",WordMemory.Origin.CORRECTED)==1);
        check("digits_and_empty_ignored",m.count("r2d2")==0&&m.total()==5);
        m.countShadow(100,new int[]{WordMemory.BOTH,WordMemory.PERSONAL,-1});m.countShadow(100,new int[]{WordMemory.NEITHER,-1,WordMemory.GENERAL});m.drain();
        int[] row=m.shadow(100);
        check("shadow_counts",row[0]==1&&row[3]==1&&row[4+2]==1&&row[8+1]==1&&Arrays.stream(row).sum()==4);
        m.countShadow(100+WordMemory.SHADOW_DAYS,new int[]{0,0,0});m.drain();
        check("shadow_keeps_thirty_days",Arrays.stream(m.shadow(100)).sum()==0&&m.shadow(100+WordMemory.SHADOW_DAYS)[0]==1);
        m.save();m.drain();
        Memory r=open(f);
        check("roundtrip",Arrays.equals(plain(m),plain(r))&&r.count("hallo")==2&&r.pair(S,"hallo")[0]==1&&"iPhone".equals(r.display("iphone")));
        check("file_is_encrypted",!new String(java.nio.file.Files.readAllBytes(f.toPath()),StandardCharsets.ISO_8859_1).contains("hallo"));

        // The file keeps totals only: the same observations in another order give the same bytes.
        String[][] text={{S,"heute"},{"heute","ist"},{"ist","ein"},{"ein","guter"},{"guter","tag"},{S,"morgen"},{"morgen","ist"},{"ist","ein"},{"ein","neuer"},{"neuer","tag"}};
        Memory a=open(new File(dir,"o1.v1")),b=open(new File(dir,"o2.v1"));
        for(String[] w:text)a.observe(w[0],w[1],T,F);
        List<String[]> shuffled=new ArrayList<>(Arrays.asList(text));Collections.shuffle(shuffled,new Random(7));Collections.reverse(shuffled);
        for(String[] w:shuffled)b.observe(w[0],w[1],T,F);a.drain();b.drain();
        // Since stage 1 the fading recent counts differ with the order (approved short horizon); everything else is equal.
        boolean same=true;for(String[] x:text)same&=a.count(x[1])==b.count(x[1])&&Arrays.equals(a.pair(x[0],x[1]),b.pair(x[0],x[1]));
        check("order_leaves_no_trace_but_recency",same&&a.pairs()==b.pairs()&&a.words()==b.words()&&plain(a).length==plain(b).length);

        r.forget("Henrik");r.drain();
        check("forget_word_and_pairs",r.count("henrik")==0&&r.pair("hallo","henrik")[0]==0&&r.pair("henrik","iphone")[0]==0&&r.count("iphone")==1&&r.total()==4);
        r.forgetPair("hallo henrik","x");r.forgetPair(S,"hallo");r.drain();
        check("forget_pair",r.pair(S,"hallo")[0]==0&&r.count("hallo")==2);
        r.drain();Memory r2=open(f);
        check("forget_persisted",r2.count("henrik")==0&&r2.pair(S,"hallo")[0]==0);
        r2.observe("hallo","welt",T,F);r2.observe("welt","hallo",T,F);r2.rename("welt","Weltall");r2.rename("hallo","Gruß");
        r2.observe(S,"tippfehler",T,F);r2.rename("tippfehler","x9");r2.observe(S,"ebay",T,F);r2.rename("ebay","eBay");r2.drain();
        check("rename_capitals_only","eBay".equals(r2.display("ebay"))&&r2.count("ebay")==1);
        check("rename_to_invalid_forgets",r2.count("tippfehler")==0&&r2.count("x9")==0);
        check("rename_moves_counts_and_pairs",r2.count("gruß")==3&&r2.count("hallo")==0&&r2.pair("gruß","weltall")[0]==1&&r2.pair("weltall","gruß")[0]==1);
        r2.clear();r2.drain();
        check("clear_deletes_file",!f.exists()&&r2.total()==0&&r2.pairs()==0&&Arrays.stream(r2.shadow(100+WordMemory.SHADOW_DAYS)).sum()==0);

        // A clear or a forget while the file is still loading must not bring the old counts back.
        Memory c1=open(new File(dir,"c.v1"));c1.observe(S,"geheim",T,F);c1.save();c1.drain();
        Memory c2=new Memory(new File(dir,"c.v1"));c2.clear();c2.drain();c2.drain();
        check("clear_during_load",c2.count("geheim")==0&&!new File(dir,"c.v1").exists());
        c1=open(new File(dir,"c.v1"));c1.observe(S,"geheim",T,F);c1.observe(S,"offen",T,F);c1.save();c1.drain();
        Memory c3=new Memory(new File(dir,"c.v1"));c3.forget("geheim");c3.drain();Memory c4=open(new File(dir,"c.v1"));
        check("forget_during_load",c3.count("geheim")==0&&c4.count("geheim")==0&&c4.count("offen")==1);
        // Shadow counters go with the daily learning activity.
        c4.countShadow(5,new int[]{0,1,2});c4.clearShadow();c4.drain();
        check("clear_shadow",Arrays.stream(c4.shadow(5)).sum()==0&&c4.count("offen")==1);
        // Old shadow rows go on save and load, also after counting stopped (the switch was turned off).
        long today=Vault.day(),old=today-WordMemory.SHADOW_DAYS-5;c4.countShadow(old,new int[]{0,0,0});c4.countShadow(old+10,new int[]{0,0,0});c4.drain();
        boolean before=c4.shadow(old)[0]==1&&c4.shadow(old+10)[0]==1;c4.save();c4.drain();Memory c5=open(new File(dir,"c.v1"));
        check("old_shadow_trimmed",before&&c4.shadow(old)[0]==0&&c5.shadow(old)[0]==0&&c5.shadow(old+10)[0]==1);

        // An unreadable file is left alone; only clearing starts over.
        File bad=new File(dir,"bad.v1");try(FileOutputStream out=new FileOutputStream(bad)){out.write(new byte[64]);}
        Memory x=open(bad);x.observe(S,"wort",T,F);x.save();x.drain();
        check("unreadable_file_untouched",x.failed()&&!x.ready()&&x.count("wort")==0&&bad.length()==64);
        x.clear();x.drain();x.observe(S,"wort",T,F);x.drain();
        check("clear_recovers",x.ready()&&x.count("wort")==1&&!bad.exists());
        // A forget on a file that still cannot be read deletes it: the forgotten word must not come back.
        try(FileOutputStream out=new FileOutputStream(bad)){out.write(new byte[64]);}
        Memory y=open(bad);y.forget("wort");y.drain();y.observe(S,"neu",T,F);y.drain();
        check("forget_on_unreadable_file_deletes_it",y.ready()&&!y.failed()&&!bad.exists()&&y.count("neu")==1);

        // Adoption of the learned rows happens once, also when asked again after a restart.
        File ad=new File(dir,"ad.v1");ad.delete();
        Memory p=new Memory(ad);
        List<String[]> legacy=Arrays.asList(new String[]{"","Quarzlotus","3"},new String[]{"tomorrow","quarzlotus","2"},new String[]{"a b","quarzlotus","2"},new String[]{"","x9","4"});
        p.adopt(legacy);p.drain();
        check("adopt_rows",p.count("quarzlotus",T)==3&&p.pair("tomorrow","quarzlotus")[0]==2&&p.pairs()==1&&p.count("x9")==0&&"Quarzlotus".equals(p.display("quarzlotus"))==false);
        p.save();p.drain();Memory p2=new Memory(ad);p2.adopt(legacy);p2.drain();
        check("adopt_once",p2.count("quarzlotus",T)==3&&p2.pair("tomorrow","quarzlotus")[0]==2);

        // Stage 1: the view the strip reads. Lexicon words with counts weighted by origin, own words outside the lexicon
        // once typed twice by hand, the spelling of a name, forgetting and clearing.
        String[] lexicon={"der","haus","tag"};
        Memory v=open(new File(dir,"view.v1"));v.observe(S,"Haus",T,F);v.drain();
        check("view_waits_for_lexicon",v.view()==null);
        v.lexicon(w->Arrays.binarySearch(lexicon,w));v.drain();
        v.observe("haus","tag",WordMemory.Origin.PREDICTED,F);v.observe("tag","der",WordMemory.Origin.CORRECTED,F);
        v.observe("der","kjell",WordMemory.Origin.CHOSEN,F);v.observe("x","Kjell",T,F);v.observe("y","quarzlotus",WordMemory.Origin.CORRECTED,F);v.drain();
        WordMemory.View w=v.view();Map<Integer,Float> lex=new HashMap<>();for(int i=0;i<w.lex.length;i++)lex.put(w.lex[i],w.count[i]);
        check("view_weights_by_origin",lex.size()==3&&lex.get(1)==1f&&lex.get(2)==.5f&&lex.get(0)==.25f&&Math.abs(w.total-(1+.5+.25+1+1+.25))<1e-9);
        check("view_own_word_needs_two_typed",Arrays.asList(w.own).contains("kjell")&&w.ownCount[Arrays.asList(w.own).indexOf("kjell")]==0);
        v.observe(S,"Kjell",T,F);v.observe("ist","Kjell",T,F);v.observe("ist","quarzlotus",T,F);v.drain();w=v.view();
        int kj=Arrays.asList(w.own).indexOf("kjell");
        check("view_own_word_after_two_typed",kj>=0&&w.ownCount[kj]==4f);
        check("view_name_keeps_capital",kj>=0&&"Kjell".equals(w.ownDisplay[kj]));
        check("view_recent_word_outside_lexicon",Arrays.asList(w.own).contains("quarzlotus")&&w.ownCount[Arrays.asList(w.own).indexOf("quarzlotus")]==0
            &&w.ownRecent[Arrays.asList(w.own).indexOf("quarzlotus")]>1.2f&&w.recentTotal>w.total*.99&&w.recentTotal<=w.total+1e-6);
        v.save();v.drain();Memory v2=open(new File(dir,"view.v1"));v2.lexicon(k->Arrays.binarySearch(lexicon,k));v2.drain();
        check("recent_survives_restart",Math.abs(v2.view().recentTotal-w.recentTotal)<1e-3);
        // A recent count halves every HALF_LIFE words.
        float q0=v2.view().ownRecent[Arrays.asList(v2.view().own).indexOf("quarzlotus")];
        check("recent_coarse_after_restart",Math.abs(q0/w.ownRecent[Arrays.asList(w.own).indexOf("quarzlotus")]-1)<.095);
        for(int i=0;i<(int)WordMemory.HALF_LIFE;i++)v2.observe(S,"haus",T,F);v2.drain();
        WordMemory.View h=v2.view();float q=h.ownRecent[Arrays.asList(h.own).indexOf("quarzlotus")];
        check("recent_halves",Math.abs(q-q0/2)<.01);
        // The file keeps recent counts in steps of 1,250 words: two words written once, a hundred words apart, look alike.
        Memory co=open(new File(dir,"coarse.v1"));co.lexicon(k->Arrays.binarySearch(lexicon,k));co.drain();
        co.observe(S,"zorbel",T,F);for(int i=0;i<100;i++)co.observe(S,"haus",T,F);co.observe(S,"quimpf",T,F);co.save();co.drain();
        WordMemory.View live=co.view();float zl=live.ownRecent[Arrays.asList(live.own).indexOf("zorbel")],ql=live.ownRecent[Arrays.asList(live.own).indexOf("quimpf")];
        Memory co2=open(new File(dir,"coarse.v1"));co2.lexicon(k->Arrays.binarySearch(lexicon,k));co2.drain();
        WordMemory.View back=co2.view();
        check("recent_order_not_in_file",zl<ql&&back.ownRecent[Arrays.asList(back.own).indexOf("zorbel")]==back.ownRecent[Arrays.asList(back.own).indexOf("quimpf")]);
        // A word one edit away from a lexicon word (a likely typo) shows only once typed again after the correction was
        // taken back, never through hand-typed uses or the short horizon alone; a word that only came lately needs three letters.
        check("recent_word_three_letters",live.ownPrefix[Arrays.asList(live.own).indexOf("zorbel")]==WordMemory.RECENT_PREFIX);
        Memory ty=open(new File(dir,"typo.v1"));ty.lexicon(k->Arrays.binarySearch(lexicon,k));ty.drain();
        ty.observe(S,"hasu",T,F);ty.drain();boolean once=Arrays.asList(ty.view().own).contains("hasu");
        ty.observe(S,"hasu",T,F);ty.drain();boolean twice=Arrays.asList(ty.view().own).contains("hasu");
        for(int i=0;i<20;i++)ty.observe(S,"hasu",T,F);ty.drain();boolean often=Arrays.asList(ty.view().own).contains("hasu");
        ty.observe(S,"hasu",WordMemory.Origin.RESTORED,F);ty.drain();int at=Arrays.asList(ty.view().own).indexOf("hasu");
        check("near_typo_needs_restore",!once&&!twice&&!often&&at>=0&&ty.view().ownPrefix[at]==WordMemory.OWN_PREFIX);
        ty.observe(S,"hhaus",T,F);ty.observe(S,"hhaus",WordMemory.Origin.RESTORED,F);ty.drain();
        check("near_typo_after_restore",Arrays.asList(ty.view().own).contains("hhaus"));
        v.forget("kjell");v.drain();
        check("view_forget_at_once",!Arrays.asList(v.view().own).contains("kjell")&&v.count("kjell")==0);
        v.clear();v.drain();
        check("view_clear",v.view()==null);
        v.observe(S,"Haus",T,F);v.lexicon(null);v.drain();
        check("view_without_lexicon",v.view()==null);

        // A file of stage 0 (format 1, released in 0.7.0) still loads; its words start without recent counts.
        ByteArrayOutputStream raw=new ByteArrayOutputStream();DataOutputStream d1=new DataOutputStream(raw);
        d1.writeInt(0x53574d31);d1.writeInt(1);d1.writeBoolean(true);d1.writeLong(3);for(int k=1;k<5;k++)d1.writeLong(0);
        d1.writeInt(1);d1.writeUTF("altwort");d1.writeByte(3);for(int k=1;k<11;k++)d1.writeByte(k==5+4?3:0);
        d1.writeInt(0);d1.writeInt(0);d1.writeInt(0);d1.flush();
        javax.crypto.Cipher enc=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");enc.init(javax.crypto.Cipher.ENCRYPT_MODE,KEY);
        File old1=new File(dir,"format1.v1");try(FileOutputStream o=new FileOutputStream(old1)){o.write(enc.getIV());o.write(enc.doFinal(raw.toByteArray()));}
        Memory f1=open(old1);f1.lexicon(k->-1);f1.drain();
        check("reads_format_1",f1.ready()&&f1.count("altwort")==3&&f1.view()!=null&&f1.view().own.length==1&&f1.view().ownRecent[0]==0&&f1.view().ownCount[0]==3f);

        // A file of format 3 (before swiping, 0.8.x) still loads: its five counts by origin keep their places, the swiped
        // count starts at zero and the counts by field and of capitals are not shifted by the new column.
        raw=new ByteArrayOutputStream();DataOutputStream d3=new DataOutputStream(raw);
        d3.writeInt(0x53574d31);d3.writeInt(3);d3.writeBoolean(true);d3.writeLong(2);d3.writeLong(1);for(int k=2;k<5;k++)d3.writeLong(0);d3.writeDouble(0);
        d3.writeInt(1);d3.writeUTF("altwort");for(int k=0;k<11;k++)d3.writeByte(k==0?2:k==1?1:k==5+1?3:k==10?1:0);d3.writeByte(0);
        d3.writeInt(0);d3.writeInt(0);d3.writeInt(0);d3.flush();
        enc=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");enc.init(javax.crypto.Cipher.ENCRYPT_MODE,KEY);
        File old3=new File(dir,"format3.v1");try(FileOutputStream o=new FileOutputStream(old3)){o.write(enc.getIV());o.write(enc.doFinal(raw.toByteArray()));}
        Memory f3=open(old3);
        check("reads_format_3",f3.ready()&&f3.count("altwort",T)==2&&f3.count("altwort",WordMemory.Origin.CHOSEN)==1&&f3.count("altwort",WordMemory.Origin.SWIPED)==0
            &&f3.count("altwort",WordMemory.Field.MAIL)==3&&f3.capitalized("altwort")==1&&f3.count("altwort")==3);
        // Swiped words: an own count that survives a restart, half weight in the strip, the pair counted as assisted, and
        // no word outside the lexicon becomes the writer's own word by swiping alone.
        f3.lexicon(k->k.equals("haus")?0:-1);
        f3.observe("das","Haus",WordMemory.Origin.SWIPED,F);f3.observe(S,"wischwort",WordMemory.Origin.SWIPED,F);f3.observe(S,"wischwort",WordMemory.Origin.SWIPED,F);f3.drain();
        WordMemory.View sw=f3.view();
        check("swiped_counts_half",f3.count("haus",WordMemory.Origin.SWIPED)==1&&f3.count("altwort",T)==2&&sw.lex.length==1&&sw.count[0]==.5f);
        check("swiped_pair_assisted",f3.pair("das","haus")[0]==0&&f3.pair("das","haus")[1]==1);
        int ws=Arrays.asList(sw.own).indexOf("wischwort");
        check("swiped_never_own_word",f3.count("wischwort",WordMemory.Origin.SWIPED)==2&&(ws<0||sw.ownCount[ws]==0));
        f3.save();f3.drain();Memory f4=open(old3);
        check("swiped_survives_restart",f4.ready()&&f4.count("haus",WordMemory.Origin.SWIPED)==1&&f4.count("wischwort",WordMemory.Origin.SWIPED)==2&&f4.count("altwort",WordMemory.Field.MAIL)==3
            &&f4.count("haus",F)==1&&f4.capitalized("haus")==1&&f4.pair("das","haus")[1]==1);

        // Caps: past them the least observed pairs and then free words go.
        Memory big=open(new File(dir,"big.v1"));Random random=new Random(1);
        for(int i=0;i<WordMemory.MAX_PAIRS+WordMemory.MAX_PAIRS/8+50;i++)big.observe("w"+"abcdefghij".charAt(i%10)+Integer.toString(i/10,26).replaceAll("[0-9]","x"),"v"+Integer.toString(random.nextInt(40000),26).replaceAll("[0-9]","y"),T,F);
        big.observe("wa","vb",T,F);big.observe("wa","vb",T,F);
        big.drain();
        // Pruning starts an eighth above a cap and goes down to seven eighths of it.
        checks.put("caps_after_stress",new JSONObject().put("words",big.words()).put("pairs",big.pairs()));
        check("caps_hold",big.pairs()<=WordMemory.MAX_PAIRS*9/8&&big.words()<=WordMemory.MAX_WORDS*9/8);
        check("caps_keep_frequent",big.pair("wa","vb")[0]>=2);
        System.out.println(new JSONObject().put("checks",checks).put("passed",!checks.toString().contains("false")).toString(1));
    }

    static void replay(File dir,int samples)throws Exception{
        BufferedReader in=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8));
        List<long[]> perWriter=new ArrayList<>();List<Long> observe=new ArrayList<>(),work=new ArrayList<>(),save=new ArrayList<>();
        File all=new File(dir,"all.v1");all.delete();Memory together=open(all);
        Memory m=null;int writer=0;long words=0,observeMax=0,workMax=0;String line;Runtime rt=Runtime.getRuntime();
        // The keyboard's thread only hands an observation over; the memory's thread does the counting, growing and pruning.
        java.lang.reflect.Method now=WordMemory.class.getDeclaredMethod("observeNow",String.class,String.class,WordMemory.Origin.class,WordMemory.Field.class);now.setAccessible(true);
        JSONArray growth=new JSONArray();
        while(true){
            line=in.readLine();
            if(line==null||line.equals("#")){
                if(m!=null){
                    long start=System.nanoTime();m.save();m.drain();save.add(System.nanoTime()-start);
                    File f=new File(dir,"w"+writer+".v1");
                    perWriter.add(new long[]{m.total(),m.words(),m.pairs(),f.length(),plain(m).length});
                    f.delete();writer++;
                }
                if(line==null)break;
                File f=new File(dir,"w"+writer+".v1");f.delete();m=open(f);continue;
            }
            int tab=line.indexOf('\t');String cue=line.substring(0,tab),word=line.substring(tab+1);
            String c=cue.isEmpty()?null:cue.equals("^")?WordMemory.START:cue;
            long start=System.nanoTime();m.observe(c,word,T,F);long elapsed=System.nanoTime()-start;observeMax=Math.max(observeMax,elapsed);
            if(observe.size()<samples)observe.add(elapsed);else observe.set((int)(words%samples),elapsed);
            start=System.nanoTime();synchronized(together){now.invoke(together,c,word,T,F);}elapsed=System.nanoTime()-start;workMax=Math.max(workMax,elapsed);
            if(work.size()<samples)work.add(elapsed);else work.set((int)(words%samples),elapsed);
            words++;
            if(words%100000==0){together.drain();System.gc();
                growth.put(new JSONObject().put("words",words).put("distinct_words",together.words()).put("pairs",together.pairs())
                    .put("snapshot_bytes",plain(together).length));}
        }
        together.drain();m=null;
        long start=System.nanoTime();together.save();together.drain();long saveAll=System.nanoTime()-start;
        // The part of a save that holds the lock (renumbering, sorting, writing the plain bytes); encryption runs outside it.
        List<Long> locked=new ArrayList<>();for(int i=0;i<9;i++){start=System.nanoTime();plain(together);locked.add(System.nanoTime()-start);}Collections.sort(locked);
        Collections.sort(observe);Collections.sort(work);Collections.sort(save);
        // Stage 1: one view of the full memory (built on the memory's thread whenever words were counted). Without the app's
        // lexicon here, about six in seven words count as lexicon words.
        together.lexicon(w->Math.floorMod(w.hashCode(),7)==0?-1:Math.floorMod(w.hashCode(),236369));together.drain();
        java.lang.reflect.Method publish=WordMemory.class.getDeclaredMethod("publish");publish.setAccessible(true);
        List<Long> views=new ArrayList<>();for(int i=0;i<9;i++){start=System.nanoTime();publish.invoke(together);views.add(System.nanoTime()-start);}Collections.sort(views);
        int viewLexicon=together.view().lex.length,viewOwn=together.view().own.length;
        // Heap of the shared memory: used heap with it minus used heap after dropping it.
        long distinct=together.words(),pairCount=together.pairs(),fileBytes=all.length(),total=together.total();
        System.gc();System.gc();long with=rt.totalMemory()-rt.freeMemory();
        // Where the heap goes: drop the view, the cache of lexicon ids and the pairs one after another (stage 1 reads no pairs).
        java.lang.reflect.Field viewField=WordMemory.class.getDeclaredField("view"),resolvedField=WordMemory.class.getDeclaredField("resolved"),pairsField=WordMemory.class.getDeclaredField("pairs");
        viewField.setAccessible(true);resolvedField.setAccessible(true);pairsField.setAccessible(true);
        viewField.set(together,null);System.gc();System.gc();long noView=rt.totalMemory()-rt.freeMemory();
        resolvedField.set(together,new int[0]);System.gc();System.gc();long noResolved=rt.totalMemory()-rt.freeMemory();
        java.lang.reflect.Constructor<?> fresh=pairsField.getType().getDeclaredConstructor(int.class);fresh.setAccessible(true);
        pairsField.set(together,fresh.newInstance(1024));System.gc();System.gc();long noPairs=rt.totalMemory()-rt.freeMemory();
        together=null;System.gc();System.gc();long without=rt.totalMemory()-rt.freeMemory();long heap=with-without;
        JSONObject heapParts=new JSONObject().put("view",with-noView).put("lexicon_id_cache",noView-noResolved).put("pairs",noResolved-noPairs).put("words_and_rest",noPairs-without);
        JSONObject out=new JSONObject();
        out.put("writers",perWriter.size()).put("words",words);
        out.put("observe_ns_keyboard_thread",new JSONObject().put("p50",observe.get(observe.size()/2)).put("p95",observe.get(observe.size()*95/100)).put("p99",observe.get(observe.size()*99/100)).put("max",observeMax).put("n",observe.size()));
        out.put("observe_ns_memory_thread_all_writers",new JSONObject().put("p50",work.get(work.size()/2)).put("p95",work.get(work.size()*95/100)).put("p99",work.get(work.size()*99/100)).put("max",workMax).put("n",work.size()));
        out.put("save_ms_per_writer",new JSONObject().put("p50",save.get(save.size()/2)/1e6).put("p95",save.get(save.size()*95/100)/1e6));
        long[] mid=perWriter.get(perWriter.size()/2);
        JSONArray rows=new JSONArray();for(long[] w:perWriter)rows.put(new JSONArray(w));
        out.put("per_writer_total_words_pairs_filebytes_plainbytes",rows);
        out.put("all_writers_in_one_memory",new JSONObject().put("words",total).put("distinct_words",distinct).put("pairs",pairCount)
            .put("file_bytes",fileBytes).put("save_ms",saveAll/1e6).put("locked_part_of_save_ms_median_of_9",locked.get(4)/1e6)
            .put("heap_bytes",heap).put("heap_parts_bytes",heapParts).put("growth",growth)
            .put("view_ms_median_of_9",views.get(4)/1e6).put("view_lexicon_words",viewLexicon).put("view_own_words",viewOwn));
        System.out.println(out.toString(1));
    }
}
