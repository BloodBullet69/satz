package ink.satz;

import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Desktop checks of EntryMemory (memory_bench.py entries): stored only from the second use, completion, kinds kept
 *  apart, forgetting, expiry, caps, roundtrip and an encrypted file without the text of entries given once. */
final class EntryChecks {
    static final javax.crypto.SecretKey KEY=new SecretKeySpec(new byte[16],"AES");
    static final class Memory extends EntryMemory {
        Memory(File f){super(new AtomicFile(f));}
        @Override javax.crypto.SecretKey key(){return KEY;}
    }
    static Memory open(File f)throws Exception{Memory m=new Memory(f);m.drain();return m;}
    static final Map<String,Boolean> checks=new LinkedHashMap<>();
    static void check(String name,boolean ok){checks.put(name,ok);if(!ok)System.err.println("FAILED "+name);}
    static String plain(File f)throws Exception{
        byte[] blob=Files.readAllBytes(f.toPath());Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,KEY,new GCMParameterSpec(128,Arrays.copyOf(blob,12)));
        return new String(c.doFinal(blob,12,blob.length-12),StandardCharsets.ISO_8859_1);
    }
    public static void main(String[] args)throws Exception{
        File dir=new File(args[0]);dir.mkdirs();
        EntryMemory.Kind E=EntryMemory.Kind.EMAIL,N=EntryMemory.Kind.NAME,P=EntryMemory.Kind.POSTAL;
        int day=EntryMemory.today();

        File f=new File(dir,"entries.v1");Memory m=open(f);
        m.observe(E,"henrik.beispiel@example.org",day);m.drain();
        check("first_use_not_offered",m.complete(E,"he",3).isEmpty());
        check("first_use_not_in_file",!f.exists()||!plain(f).contains("beispiel"));
        m.observe(E,"Henrik.Beispiel@Example.org ",day+1);m.drain();
        check("second_use_offered",m.complete(E,"h",3).equals(Collections.singletonList("Henrik.Beispiel@Example.org")));
        check("email_ignores_case",m.entries(E).get(0).uses==2);
        check("kinds_apart",m.complete(N,"h",3).isEmpty());
        check("no_offer_for_whole_entry",m.complete(E,"henrik.beispiel@example.org",3).isEmpty());
        check("invalid_email_ignored",EntryMemory.clean(E,"henrik@")==null&&EntryMemory.clean(E,"nur text")==null&&EntryMemory.clean(E,"a@b.de")!=null);
        check("name_without_digits",EntryMemory.clean(N,"Henrik 2")==null&&EntryMemory.clean(N,"  Henrik   Beispiel ").equals("Henrik Beispiel"));

        // Only typed values are learned (EntryMemory.Visit): not what autofill, the app or a web page put in.
        EntryMemory.Visit v=new EntryMemory.Visit();
        v.enter("");for(String t:new String[]{"q","qa","qa@example.org"})v.seen(t,true);
        check("visit_typed_learned","qa@example.org".equals(v.leave()));
        v.enter("");v.seen("qa@example.org",false);
        check("visit_filled_not_learned",v.leave()==null);
        v.enter("");v.seen("q",true);v.seen("qa@example.org",false);v.seen("qa@example.orgx",true);
        check("visit_filled_then_edited_not_learned",v.leave()==null);
        v.enter("");v.seen("qa@example.org",false);v.seen("",true);v.seen("qb@example.org",true);
        check("visit_emptied_then_typed_learned","qb@example.org".equals(v.leave()));
        v.enter("qa@example.org");v.seen("qa@example.org",true);
        check("visit_initial_unchanged_not_learned",v.leave()==null);
        v.enter("qa@example.org");v.seen("qa@example.org",false);v.seen("qa@example.de",true);
        check("visit_prefilled_on_entering_not_learned",v.leave()==null);
        v.enter(null);v.seen("q",true);v.seen("q",false);v.seen("qa@example.org",true);
        check("visit_cursor_move_not_filled","qa@example.org".equals(v.leave()));
        v.enter("");v.seen("qa@example.org",true);v.seen(null,false);
        check("visit_unreadable_not_learned",v.leave()==null);
        v.enter("");v.seen("qa@example.org",false);v.leave();v.enter("");v.seen("qc@example.org",true);
        check("visit_leaving_resets","qc@example.org".equals(v.leave()));

        // Names keep case: "henrik" and "Henrik" are different entries.
        m.observe(N,"Henrik Beispiel",day);m.observe(N,"henrik beispiel",day);m.drain();
        check("name_keeps_case",m.complete(N,"hen",3).isEmpty());
        m.observe(N,"Henrik Beispiel",day+1);m.drain();
        check("name_after_second",m.complete(N,"hen",3).equals(Collections.singletonList("Henrik Beispiel")));

        // Most used first.
        m.observe(P,"Musterstraße 12",day-1);m.observe(P,"Musterstraße 12",day);m.observe(P,"Musterweg 3",day-2);m.observe(P,"Musterweg 3",day-1);m.observe(P,"Musterweg 3",day);m.drain();
        check("most_used_first",m.complete(P,"muster",3).equals(Arrays.asList("Musterweg 3","Musterstraße 12")));

        // Roundtrip through the encrypted file; the text of an entry given once is not in it.
        m.observe(E,"einmal.fremd@example.net",day);m.drain();
        Memory r=open(f);
        check("roundtrip",r.complete(E,"h",3).equals(m.complete(E,"h",3))&&r.complete(P,"m",3).equals(m.complete(P,"m",3)));
        check("file_encrypted",!new String(Files.readAllBytes(f.toPath()),StandardCharsets.ISO_8859_1).contains("Muster"));
        check("once_given_not_in_file",!plain(f).contains("fremd"));
        r.observe(E,"einmal.fremd@example.net",day+1);r.drain();
        check("check_value_survives_restart",r.complete(E,"ein",3).size()==1);

        // Forgetting removes the entry and its check value.
        r.forget("einmal.fremd@example.net");r.observe(E,"einmal.fremd@example.net",day+2);r.drain();
        check("forget",r.complete(E,"ein",3).isEmpty()&&!plain(f).contains("fremd"));

        // Expiry after EXPIRE_DAYS without use, on load.
        File g=new File(dir,"old.v1");Memory o=open(g);
        o.observe(E,"alt@example.org",EntryMemory.today()-EntryMemory.EXPIRE_DAYS-2);o.observe(E,"alt@example.org",EntryMemory.today()-EntryMemory.EXPIRE_DAYS-1);
        o.observe(E,"neu@example.org",EntryMemory.today()-1);o.observe(E,"neu@example.org",EntryMemory.today());o.drain();
        Memory o2=open(g);
        check("expire",o2.complete(E,"alt",3).isEmpty()&&o2.complete(E,"neu",3).size()==1);
        // Also while loaded: an entry past its time is not offered, and a check value past its time is no earlier use.
        check("expire_while_loaded",o.complete(E,"alt",3).isEmpty()&&o.entries(E).stream().noneMatch(x->x.text.startsWith("alt")));
        File g5=new File(dir,"late.v1");Memory la=open(g5);
        la.observe(E,"spaet@example.org",EntryMemory.today()-EntryMemory.EXPIRE_DAYS-1);la.observe(E,"spaet@example.org",EntryMemory.today());la.drain();
        check("expired_check_is_first_use",la.complete(E,"spa",3).isEmpty());

        // Caps: at most MAX_ENTRIES entries and MAX_SEEN check values per kind; the least used makes room.
        File h=new File(dir,"caps.v1");Memory c=open(h);
        for(int i=0;i<EntryMemory.MAX_ENTRIES+10;i++){String a=(i<5?"person"+"abcde".charAt(i)+"zz":Long.toString(new Random(i).nextLong()&0xffffffffffL,36))+"@example.org";c.observe(E,a,day-1);c.observe(E,a,day);if(i<5)c.observe(E,a,day+1);}
        for(int i=0;i<EntryMemory.MAX_SEEN+40;i++)c.observe(E,"once"+i+"@example.org",day);
        c.drain();
        check("caps_entries",c.entries(E).size()==EntryMemory.MAX_ENTRIES&&c.complete(E,"personazz",1).size()==1);
        int seenInFile=0;String text=plain(h);for(int i=0;i<text.length()-32;i++){boolean hex=true;for(int k=0;k<32&&hex;k++)hex=Character.digit(text.charAt(i+k),16)>=0;if(hex){seenInFile++;i+=31;}}
        check("caps_check_values",seenInFile<=EntryMemory.MAX_SEEN*EntryMemory.Kind.values().length);

        // Twice in one sitting (a typo repeated while retrying a form) is not stored; a near copy of a kept entry needs three uses.
        File t=new File(dir,"typo.v1");Memory ty=open(t);
        ty.observe(E,"henrik.beispeil@example.org",day);ty.observe(E,"henrik.beispeil@example.org",day);ty.drain();
        check("same_day_twice_not_kept",ty.complete(E,"hen",3).isEmpty());
        ty.observe(E,"henrik.beispiel@example.org",day-3);ty.observe(E,"henrik.beispiel@example.org",day-2);
        ty.observe(E,"henrik.beispel@example.org",day-1);ty.observe(E,"henrik.beispel@example.org",day);ty.drain();
        boolean twoClose=ty.complete(E,"hen",3).equals(Collections.singletonList("henrik.beispiel@example.org"));
        ty.observe(E,"henrik.beispel@example.org",day);ty.drain();
        boolean sameDay=ty.complete(E,"hen",3).size()==1;
        ty.observe(E,"henrik.beispel@example.org",day+1);ty.drain();
        // On its third day the near form is kept; the earlier form, unused since and given on fewer days, gives way.
        check("close_entry_needs_three",twoClose&&sameDay&&ty.complete(E,"hen",3).equals(Collections.singletonList("henrik.beispel@example.org")));
        // In ordinary text the whole first part before a dot offers the address; part of it, or a part ending at @, does not.
        File fp=new File(dir,"first.v1");Memory fi=open(fp);
        for(int k=2;k>=1;k--){fi.observe(E,"henrik.beispiel@example.org",day-k);fi.observe(E,"info@example.org",day-k);fi.observe(E,"anna-lena_x@example.org",day-k);}fi.drain();
        check("first_part_offers",fi.completeFirstPart("Henrik",1).equals(Collections.singletonList("henrik.beispiel@example.org"))
            &&fi.completeFirstPart("anna",1).size()==1&&fi.completeFirstPart("henr",1).isEmpty()&&fi.completeFirstPart("info",1).isEmpty()
            &&fi.completeFirstPart("henrik.",1).isEmpty());
        // A typo kept first (two days) gives way to the right form once that has three days.
        File g2=new File(dir,"gmial.v1");Memory gm=open(g2);
        gm.observe(E,"henrik@gmial.com",day-4);gm.observe(E,"henrik@gmial.com",day-3);
        gm.observe(E,"henrik@gmail.com",day-2);gm.observe(E,"henrik@gmail.com",day-1);gm.drain();
        boolean typoFirst=gm.complete(E,"hen",3).equals(Collections.singletonList("henrik@gmial.com"));
        gm.observe(E,"henrik@gmail.com",day);gm.drain();
        check("right_form_replaces_earlier_typo",typoFirst&&gm.complete(E,"hen",3).equals(Collections.singletonList("henrik@gmail.com")));
        // Two similar addresses both in use stay: the one used on more days is not replaced.
        File g3=new File(dir,"both.v1");Memory bo=open(g3);
        for(int k=10;k>=6;k--)bo.observe(E,"anna@example.org",day-k);
        bo.observe(E,"anja@example.org",day-3);bo.observe(E,"anja@example.org",day-2);bo.observe(E,"anja@example.org",day-1);bo.drain();
        check("similar_both_used_kept",bo.complete(E,"an",3).size()==2);
        // A real second name: the older form, given on two days but once more after the near form first came, stays.
        File g4=new File(dir,"names.v1");Memory nm=open(g4);
        nm.observe(N,"Jan Weber",day-6);nm.observe(N,"Jana Weber",day-5);nm.observe(N,"Jan Weber",day-4);
        nm.observe(N,"Jana Weber",day-3);nm.observe(N,"Jana Weber",day-2);nm.drain();
        check("similar_names_used_after_kept",nm.complete(N,"Ja",3).size()==2&&nm.complete(N,"Jana",3).size()==1);
        // A kept entry given again on the same day is not one more use.
        int before=ty.entries(E).get(0).uses;ty.observe(E,ty.entries(E).get(0).text,day+1);ty.observe(E,ty.entries(E).get(0).text,day+1);ty.drain();
        check("same_day_counts_once",ty.entries(E).get(0).uses<=before+1);
        check("close_distance",EntryMemory.close("abc@x.de","abd@x.de")&&EntryMemory.close("abc@x.de","ac@x.dee")&&!EntryMemory.close("abc@x.de","xyz@x.de"));

        // A full list still takes a new entry; the entry unused for longest makes room.
        File fl=new File(dir,"full.v1");Memory fu=open(fl);
        for(int i=0;i<EntryMemory.MAX_ENTRIES;i++){String a="full"+Long.toString(new Random(100+i).nextLong()&0xffffffffffL,36)+"@example.org";fu.observe(E,a,day-40+i);fu.observe(E,a,day-39+i);fu.observe(E,a,day-38+i);}
        fu.observe(E,"neu.eintrag@example.org",day-1);fu.observe(E,"neu.eintrag@example.org",day);fu.drain();
        check("full_list_takes_new",fu.entries(E).size()==EntryMemory.MAX_ENTRIES&&fu.complete(E,"neu.",1).size()==1);
        // After a restart the check value unused for longest is the one that goes, not the first in file order.
        File sv=new File(dir,"seen.v1");Memory se=open(sv);
        se.observe(E,"zzz.alt@example.org",day-100);
        for(int i=1;i<EntryMemory.MAX_SEEN;i++)se.observe(E,"seen"+i+"@example.org",day-50);
        se.drain();Memory se2=open(sv);se2.observe(E,"aaa.neu@example.org",day);se2.drain();
        se2.observe(E,"zzz.alt@example.org",day);se2.observe(E,"seen1@example.org",day);se2.drain();
        check("check_values_drop_oldest",se2.complete(E,"zzz",1).isEmpty()&&se2.complete(E,"seen1",1).size()==1);

        // Suggestion for the writer's own details (docs/research/meine-angaben-mehrere.md): an e-mail address given on three
        // days, the most used first, never a name, never one already known or answered with "not mine".
        File sf=new File(dir,"suggest.v1");Memory su=open(sf);
        su.observe(E,"zwei.tage@example.org",day-5);su.observe(E,"zwei.tage@example.org",day-4);su.drain();
        check("suggest_not_before_three_days",su.suggestion(x->false)==null);
        su.observe(E,"zwei.tage@example.org",day-3);
        for(int d=0;d<5;d++)su.observe(E,"oft.getippt@example.org",day-d);
        for(int d=0;d<6;d++)su.observe(N,"Jana Weber",day-d);
        su.drain();
        check("suggest_most_used_email","oft.getippt@example.org".equals(su.suggestion(x->false)));
        check("suggest_skips_known","zwei.tage@example.org".equals(su.suggestion(x->x.equalsIgnoreCase("OFT.getippt@example.org"))));
        check("suggest_never_a_name",su.suggestion(x->x.contains("@"))==null);
        // Until the first answer the file keeps the form 0.9.2 reads (version 2); with an answer it is version 3.
        check("file_version2_without_answer",plain(sf).charAt(7)==2);
        su.decline("Oft.Getippt@example.org");su.drain();
        check("file_version3_with_answer",plain(sf).charAt(7)==3);
        check("declined_not_suggested_again","zwei.tage@example.org".equals(su.suggestion(x->false)));
        check("declined_stays_an_entry",su.complete(E,"oft.",1).size()==1);
        String suPlain=plain(sf);Memory su2=open(sf);
        check("declined_kept_in_file","zwei.tage@example.org".equals(su2.suggestion(x->false)));
        check("declined_kept_without_text",suPlain.indexOf("oft.getippt@example.org")==suPlain.lastIndexOf("oft.getippt@example.org"));
        su2.decline("zwei.tage@example.org");su2.drain();
        check("suggest_none_left",su2.suggestion(x->false)==null);
        // Forgetting the entry forgets the answer: learned anew on three days, the address is asked about again.
        su2.forget("oft.getippt@example.org");su2.drain();
        for(int d=0;d<3;d++)su2.observe(E,"oft.getippt@example.org",day-d);
        su2.drain();
        check("forget_drops_answer","oft.getippt@example.org".equals(su2.suggestion(x->false)));
        // An answer goes when its entry expires.
        File xf=new File(dir,"suggest-expire.v1");Memory sx=open(xf);
        for(int d=0;d<3;d++)sx.observe(E,"alt.adresse@example.org",day-EntryMemory.EXPIRE_DAYS-d);
        sx.decline("alt.adresse@example.org");sx.drain();
        Memory sx2=open(xf);
        for(int d=0;d<3;d++)sx2.observe(E,"alt.adresse@example.org",day-d);
        sx2.drain();
        check("expired_entry_drops_answer","alt.adresse@example.org".equals(sx2.suggestion(x->false)));
        // A file as 0.9.2 wrote it (version 2, no answers) reads as before.
        File of=new File(dir,"old-entries.v1");
        ByteArrayOutputStream ob=new ByteArrayOutputStream();DataOutputStream oo=new DataOutputStream(ob);
        oo.writeInt(0x53454e31);oo.writeInt(2);oo.writeByte(0);oo.writeByte(4);
        oo.writeShort(1);oo.writeUTF("alt.format@example.org");oo.writeInt(4);oo.writeInt(day);oo.writeShort(0);
        for(int k=1;k<4;k++){oo.writeShort(0);oo.writeShort(0);}
        oo.flush();Cipher oc=Cipher.getInstance("AES/GCM/NoPadding");oc.init(Cipher.ENCRYPT_MODE,KEY);byte[] oe=oc.doFinal(ob.toByteArray());
        try(FileOutputStream w=new FileOutputStream(of)){w.write(oc.getIV());w.write(oe);}
        Memory om=open(of);
        check("version2_file_reads_unchanged",om.entries(E).size()==1&&om.entries(E).get(0).uses==4&&"alt.format@example.org".equals(om.suggestion(x->false)));

        // Clear deletes the file.
        c.clear();c.drain();
        check("clear",!h.exists()&&c.complete(E,"person",3).isEmpty());

        StringBuilder out=new StringBuilder("{\"checks\":{");
        int i=0;for(Map.Entry<String,Boolean> e:checks.entrySet())out.append(i++==0?"":",").append('"').append(e.getKey()).append("\":").append(e.getValue());
        System.out.println(out.append("},\"passed\":").append(!checks.containsValue(false)).append('}'));
        System.exit(0);
    }
}
