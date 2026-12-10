package ink.satz;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

/** SYNTHETIC render fixtures (never part of the app): an invented writer with a few weeks of use. */
final class Fixtures {
    static final String PROFILE="DE/46/1/10";
    /** Letter frequency of German text in per cent (a–z), so the invented writer uses the keys as a real one would. */
    static final double[] FREQ={6.5,1.9,3.1,5.1,17.4,1.7,3.0,4.8,7.6,.3,1.2,3.4,2.5,9.8,2.5,.8,.1,7.0,7.3,6.2,4.4,.7,1.9,.1,.1,1.1};
    /** The first three sentences with Satz: keyboard chosen, a few dozen touches, no key at the threshold of the portrait yet. */
    static void few(Context app,SharedPreferences prefs)throws Exception{
        android.provider.Settings.Secure.putString(app.getContentResolver(),android.provider.Settings.Secure.DEFAULT_INPUT_METHOD,app.getPackageName()+"/ink.satz.SatzIME");
        Vault vault=Vault.get(app);
        for(int i=0;i<100&&!vault.ready;i++)RenderScreens.idle();
        String keys="qwertzuiopasdfghjklyxcvbnm";Random r=new Random(11);
        for(int i=0;i<keys.length();i++){char k=keys.charAt(i);int n=(int)Math.round(FREQ["abcdefghijklmnopqrstuvwxyz".indexOf(k)]*.95);
            for(int s=0;s<n;s++){int bin=Insights.KeyStats.bin(.08+r.nextGaussian()*.13,.06+r.nextGaussian()*.15);if(bin>=0)vault.recordTouchBin(PROFILE,String.valueOf(k),bin);}
        }
        String[] said={"heute","wird","es","später","ich","melde","mich","gleich","danke","für","die","Rückmeldung","bis","morgen","dann","schönen","Feierabend","und","bis","dann","das","passt","gut"};
        String prev=WordMemory.START;
        for(String w:said){vault.memory.observe(prev,w,WordMemory.Origin.values()[0],WordMemory.Field.values()[0]);prev=w;}
        vault.memory.drain();
    }
    static void fill(Context app,SharedPreferences prefs)throws Exception{
        android.provider.Settings.Secure.putString(app.getContentResolver(),android.provider.Settings.Secure.DEFAULT_INPUT_METHOD,app.getPackageName()+"/ink.satz.SatzIME");
        org.robolectric.Shadows.shadowOf((android.app.Application)app).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        prefs.edit().putBoolean("activityCounts",true).commit();
        Vault vault=Vault.get(app);
        for(int i=0;i<100&&!vault.ready;i++)RenderScreens.idle();
        long today=Vault.day();
        // Learned words (legacy rows the pages list) with a few contexts.
        String[] words={"Satzspiegel","Zwischenstand","Rückmeldung","Wochenplan","Feierabend","Tastaturtest","Kaffeepause","Lavendel","Messreihe","Probedruck","deadline","roadmap","Korrekturlauf","Nachtschicht","Quartalszahlen","Bahnstreik","Umzugskarton"};
        int[] days={21,17,15,12,11,9,8,7,6,5,5,4,3,2,2,1,1};
        JSONArray learn=vault.list("learn");
        for(int i=0;i<words.length;i++){JSONObject o=Vault.entry("ctx","","text",words[i]);Vault.put(o,"day",today-(i%9));Vault.put(o,"days",days[i]);learn.put(o);}
        // -Drender.many=<n>: a long list, to see the sections cut off and the search at work (invented compounds, one or four days each).
        String[] heads={"Abend","Bahn","Dach","Eis","Feld","Garten","Haus","Insel","Jahres","Kirsch","Land","Markt"},tails={"plan","runde","liste","weg","karte","tag","zeit","blick","licht","stück"};
        for(int i=0;i<Integer.getInteger("render.many",0);i++){JSONObject o=Vault.entry("ctx","","text",heads[i%heads.length]+tails[i/heads.length%tails.length]);Vault.put(o,"day",today-i%7);Vault.put(o,"days",i%3==0?4:1);learn.put(o);}
        String[][] ctx={{"der","Satzspiegel"},{"kurzer","Zwischenstand"},{"danke für die","Rückmeldung"},{"im","Wochenplan"},{"schönen","Feierabend"}};
        for(String[] c:ctx){JSONObject o=Vault.entry("ctx",c[0],"text",c[1]);Vault.put(o,"day",today-1);Vault.put(o,"days",4);learn.put(o);}
        // Learned corrections.
        String[][] pairs={{"wochnplan","wochenplan"},{"rückmledung","rückmeldung"},{"feierabned","feierabend"},{"zwischnstand","zwischenstand"},{"villeicht","vielleicht"},{"definitv","definitiv"},{"eigntlich","eigentlich"}};
        JSONArray practice=vault.list("practice");
        for(int i=0;i<pairs.length;i++){JSONObject o=Vault.entry("key",pairs[i][0],"text",pairs[i][1]);JSONArray seen=new JSONArray();for(int d=0;d<2+i%4;d++)seen.put(today-10+d*2);Vault.put(o,"seen",seen);
            if(i%2==0){JSONArray prompts=new JSONArray();prompts.put(900001).put(900002);Vault.put(o,"prompts",prompts);}
            if(i==3)Vault.put(o,"rejected",today-5);   // one pair was taken back: it rests until it is confirmed on three later days
            practice.put(o);}
        // Two typos that were typed on several days before their corrections took hold. The engine tells them from words with its lexicon,
        // which the render does not load: a spelling model of a few words stands in for it.
        for(String[] typo:new String[][]{{"rückmledung","4"},{"zwischnstand","3"}}){JSONObject o=Vault.entry("ctx","","text",typo[0]);Vault.put(o,"day",today-12);Vault.put(o,"days",Integer.parseInt(typo[1]));learn.put(o);}
        java.util.TreeSet<String> lexicon=new java.util.TreeSet<>();for(String w:words)lexicon.add(Predictor.norm(w));for(String[] pair:pairs)lexicon.add(pair[1]);
        vault.setSpelling(new SpaceCorrection(lexicon.toArray(new String[0]),new float[lexicon.size()],new boolean[lexicon.size()],new long[0],new int[1],new int[0],new float[0]));
        // Remembered entries come in through the real path: the same entry on two different days.
        int now=EntryMemory.today();
        for(int day:new int[]{now-6,now-2,now}){vault.entries.observe(EntryMemory.Kind.EMAIL,"mara.beispiel@example.org",day);vault.entries.observe(EntryMemory.Kind.NAME,"Mara Beispiel",day);}
        for(int day:new int[]{now-4,now-1})vault.entries.observe(EntryMemory.Kind.POSTAL,"Musterweg 12",day);
        vault.entries.drain();
        // My details: invented values, two e-mail addresses; the remembered address above is not among them and is suggested.
        Profile profile=Profile.get(app);profile.drain();
        String[][] details={{"GIVEN","Mara"},{"FAMILY","Beispiel"},{"STREET","Musterweg"},{"HOUSE","12"},{"POSTAL","12345"},{"CITY","Beispielstadt"},{"COUNTRY","Deutschland"},{"PHONE","0151 5550100"}};
        for(String[] d:details)profile.set(Profile.Field.valueOf(d[0]),d[1]);
        profile.setAll(Profile.Field.EMAIL,Arrays.asList("mara@beispiel.example","m.beispiel@firma.example"));profile.drain();
        vault.saveItem("dictionary","Satzlabor","Satzlabor");vault.saveItem("dictionary","Lindenallee","Lindenallee");vault.saveItem("dictionary","Parakeet","Parakeet");
        vault.saveItem("shortcuts","mfg","Mit freundlichen Grüßen");vault.saveItem("shortcuts","lg","Liebe Grüße");vault.saveItem("shortcuts","adr","Musterweg 12, 12345 Beispielstadt");
        // Practice calibration per key, as DesignFixtures seeds it.
        String keys="qwertzuiopasdfghjklyxcvbnm";
        for(int prompt=1;prompt<=3;prompt++){
            Map<String,double[]> totals=new HashMap<>();
            for(int i=0;i<keys.length();i++){char k=keys.charAt(i);if(prompt==3&&"pmlb".indexOf(k)>=0)continue;
                double mean=.11-.022*DesignFixtures.position(k)+.01*Math.sin(i*1.7);totals.put(PROFILE+"/"+k,new double[]{8,8*mean});}
            vault.confirmTouches(totals,900001+prompt);
        }
        // Everyday touch histogram, recorded through the real path.
        Random r=new Random(7);
        for(int i=0;i<keys.length();i++){char k=keys.charAt(i);double col=DesignFixtures.position(k);
            int n=(int)Math.round(FREQ["abcdefghijklmnopqrstuvwxyz".indexOf(k)]*52);
            double mx=.10-.02*col,my=.06+.03*Math.cos(i);
            for(int s=0;s<n;s++){int bin=Insights.KeyStats.bin(mx+r.nextGaussian()*.13,my+r.nextGaussian()*.15);if(bin>=0)vault.recordTouchBin(PROFILE,String.valueOf(k),bin);}
        }
        // Daily activity counters of the last 21 days.
        JSONArray activity=vault.list("activityDays");
        for(int d=20;d>=0;d--){JSONObject row=new JSONObject();Vault.put(row,"day",today-d);int i=20-d;
            Vault.put(row,"ACCEPTED",(int)(24+i*2.1+9*Math.sin(i*.9)));Vault.put(row,"APPLIED",(int)(6+3*Math.sin(i*.7)));Vault.put(row,"UNDONE",i%5==0?1:0);
            Vault.put(row,"LEARNED",i%3==0?2:1);Vault.put(row,"TOUCH",(int)(180+90*Math.abs(Math.sin(i*.5))));activity.put(row);}
        // Counting memory: words, pairs and the shadow counters of 14 days.
        String[] common={"ich","du","das","ist","nicht","und","die","der","ein","zu","mit","auf","für","wir","heute","morgen","noch","schon","gut","danke","bitte","kurz","gleich","später","okay","the","and","this","meeting","call"};
        WordMemory.Origin[] origins=WordMemory.Origin.values();WordMemory.Field[] fields=WordMemory.Field.values();
        String prev=WordMemory.START;
        for(int i=0;i<4200;i++){
            String w=r.nextInt(6)==0?words[r.nextInt(words.length)]:common[(int)Math.min(common.length-1,Math.abs(r.nextGaussian())*9)];
            int o=r.nextInt(100);WordMemory.Origin origin=o<58?origins[0]:o<82?origins[1]:o<92?origins[2]:o<98?origins[3]:origins[4];
            int f=r.nextInt(100);WordMemory.Field field=f<55?fields[0]:f<70?fields[1]:f<80?fields[2]:f<92?fields[3]:fields[4];
            vault.memory.observe(prev,w,origin,field);prev=r.nextInt(9)==0?WordMemory.START:w;
        }
        for(int d=13;d>=0;d--){int n=70+r.nextInt(60);
            for(int i=0;i<n;i++){int[] outcome=new int[3];
                double lift=.05+.012*(13-d);   // the personal strip gets a little better over the two weeks
                for(int k=0;k<3;k++){double general=k==0?.10:k==1?.34:.55,personal=general+lift*(k+1)*.6;double x=r.nextDouble();
                    outcome[k]=x<general*.92?WordMemory.BOTH:x<general?WordMemory.GENERAL:x<personal?WordMemory.PERSONAL:WordMemory.NEITHER;}
                vault.memory.countShadow(today-d,outcome);}
        }
        // A swipe-only word chosen twice in the strip (WordMemory.chosenOwn); the memory reads that list itself.
        for(int i=0;i<2;i++)vault.memory.observe(WordMemory.START,"Wochenendausflug",WordMemory.Origin.CHOSEN,WordMemory.Field.CHAT);
        vault.memory.drain();vault.memory.drain();
        LinkedHashMap<String,String> s=new LinkedHashMap<>();s.put("fuzzy","evaluated");s.put("touch","evaluated");s.put("personal-errors","available");s.put("context","not-available");
        Insights.CorrectionDecision decision=new Insights.CorrectionDecision("Zwischnstand",Arrays.asList(new Insights.Candidate("Zwischenstand",.86f),new Insights.Candidate("Zwischenstands",.41f),new Insights.Candidate("Zwischenstück",.19f)),
            true,"applied",6.2,s,System.currentTimeMillis());
        Insights.Source real=Insights.source;
        Insights.source=new Insights.Stub(){
            @Override public Insights.TouchStats touchStats(Context c,String profile){return real.touchStats(c,profile);}
            @Override public List<String> touchProfiles(Context c){return real.touchProfiles(c);}
            @Override public Insights.LearningDailyLog dailyLog(Context c,int d){return real.dailyLog(c,d);}
            @Override public Insights.CorrectionDecision lastDecision(){return decision;}
            @Override public Insights.EngineStats engine(Context c){return real.engine(c);}
        };
    }
}
