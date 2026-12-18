package ink.satz;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Whole entries the writer gives again and again: e-mail addresses, names, postal addresses and web addresses
 * (docs/research/eintraege-lernen.md). A use is a day with the entry. An entry is kept as text only from its second
 * use, that is on a second day; until then a check value stands for it (SHA-256 over a random salt kept inside the
 * encrypted file, the kind and the entry) with the days of its first and last use and the number of uses, so an address typed once,
 * or again in the same sitting (a typo repeated while retrying a form), is never stored. An entry close to one already
 * kept (at most two letters apart, a likely typo of it) needs three uses. Per kind at most MAX_ENTRIES entries and MAX_SEEN check
 * values; an entry not used for EXPIRE_DAYS days is dropped. An e-mail address given on SUGGEST_DAYS days is suggested for
 * the writer's own details (Profile) until they take it or say it is not theirs; that answer is kept as a check value with
 * the entry (docs/research/meine-angaben-mehrere.md). Written whole, encrypted with the Vault key, on its own
 * thread like WordMemory; the keyboard reads an immutable snapshot.
 */
class EntryMemory {
    enum Kind { EMAIL, NAME, POSTAL, WEB }
    static final int MAX_ENTRIES=32,MAX_SEEN=64,EXPIRE_DAYS=180,MAX_LENGTH=120,SUGGEST_DAYS=3;
    private static final int MAGIC=0x53454e31,VERSION=3,HASH=16;
    static final Pattern EMAIL=Pattern.compile("[\\p{L}\\p{N}._%+\\-]{1,64}@[\\p{L}\\p{N}\\-]+(\\.[\\p{L}\\p{N}\\-]+)*\\.[\\p{L}]{2,24}");
    private static final Pattern WEB=Pattern.compile("(https?://)?[\\p{L}\\p{N}\\-]+(\\.[\\p{L}\\p{N}\\-]+)+(/\\S*)?");

    /** One remembered entry: the text as last given, how often it was given, the day (since 1970) it was last given. */
    static final class Entry {
        final String text;final int uses,day;
        Entry(String text,int uses,int day){this.text=text;this.uses=uses;this.day=day;}
    }

    private final AtomicFile file;
    private final ScheduledExecutorService io=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"Satz entries");t.setPriority(Thread.MIN_PRIORITY);t.setDaemon(true);return t;});
    private boolean ready,failed,dirty;
    private byte[] salt;
    private final List<List<Entry>> entries=new ArrayList<>();
    /** Per kind: check value → {day of the last use, days with a use}. */
    private final List<LinkedHashMap<String,int[]>> seen=new ArrayList<>();
    /** Check values of the remembered e-mail addresses the writer said are not their own. */
    private final Set<String> declined=new HashSet<>();
    /** Immutable per kind, most used first; read by the keyboard without a lock. */
    private volatile List<List<Entry>> snapshot=Collections.emptyList();
    /** Called on the storage thread after each new snapshot (the settings page redraws its list). */
    volatile Runnable changed;

    EntryMemory(Context c){this(new AtomicFile(new File(c.getNoBackupFilesDir(),"entries.v1")));}
    EntryMemory(AtomicFile file){this.file=file;reset();io.execute(this::load);}
    javax.crypto.SecretKey key()throws Exception{return Vault.key(Vault.ALIAS);}
    static int today(){return (int)(System.currentTimeMillis()/86400000L);}

    private void reset(){
        entries.clear();seen.clear();
        for(int k=0;k<Kind.values().length;k++){entries.add(new ArrayList<>());seen.add(new LinkedHashMap<>());}
        declined.clear();salt=null;dirty=false;
    }
    private void load(){
        try{
            byte[] plain=null;
            if(file.getBaseFile().exists()||new File(file.getBaseFile()+".bak").exists()){
                byte[] blob=file.readFully();
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Arrays.copyOf(blob,12)));
                plain=cipher.doFinal(blob,12,blob.length-12);
            }
            synchronized(this){reset();if(plain!=null)read(plain);ready=true;failed=false;expire(today());}
        }catch(Exception e){synchronized(this){reset();ready=false;failed=true;}}
        publish();
    }

    /** The writer gave this entry in a field of this kind (or, for EMAIL, as one token in ordinary text). */
    void observe(Kind kind,String given){observe(kind,given,today());}
    void observe(Kind kind,String given,int day){
        String text=clean(kind,given);if(text==null)return;
        // An e-mail address is no secret; any other entry that holds an IBAN, a card number or a key is never kept (plan F3).
        // Only here, where entries are learned: clean() also finds kept entries to forget, and those must stay findable.
        if(kind!=Kind.EMAIL&&SecretShape.entry(text))return;
        io.execute(()->{synchronized(this){if(!ready)return;observeNow(kind,text,day);}publish();saveSoon();});
    }
    private void observeNow(Kind kind,String text,int day){
        expire(day); // also while loaded for long: a check value past its time is no earlier use
        List<Entry> list=entries.get(kind.ordinal());String key=key(kind,text);
        // A use is a day with the entry: giving it again on the same day (a form sent twice, a field reopened) adds nothing.
        for(int i=0;i<list.size();i++)if(key(kind,list.get(i).text).equals(key)){
            Entry e=list.get(i);list.set(i,new Entry(text,e.day==day?e.uses:Math.min(e.uses+1,1000),Math.max(e.day,day)));dirty=true;return;
        }
        String check=check(kind,key);LinkedHashMap<String,int[]> first=seen.get(kind.ordinal());
        int[] before=first.get(check);int uses=before==null?1:before[0]==day?before[1]:before[1]+1;
        int need=2;for(Entry e:list)if(close(key,key(kind,e.text)))need=3;
        if(before!=null&&uses>=need){
            first.remove(check);
            // A near form now kept replaces a close entry given on at most two days and not since the near form first
            // came: the earlier form was the typo (gmial before gmail). Two similar names both still in use both stay.
            int since=before[2];list.removeIf(e->e.uses<=2&&e.uses<uses&&e.day<since&&close(key,key(kind,e.text)));
            Entry added=new Entry(text,uses,day);list.add(added);
            if(list.size()>MAX_ENTRIES){
                // The entry unused for longest, then the least used, makes room; never the one just kept.
                int drop=-1;for(int i=0;i<list.size();i++){Entry e=list.get(i);if(e==added)continue;
                    if(drop<0||e.day<list.get(drop).day||e.day==list.get(drop).day&&e.uses<list.get(drop).uses)drop=i;}
                list.remove(drop);
            }
        }else if(before!=null){before[0]=Math.max(before[0],day);before[1]=uses;before[2]=Math.min(before[2],day);}
        else{
            first.put(check,new int[]{day,1,day});
            if(first.size()>MAX_SEEN){
                // The check value unused for longest goes (the map's order is not the age after a restart).
                String oldest=null;int at=Integer.MAX_VALUE;for(Map.Entry<String,int[]> c:first.entrySet())if(!c.getKey().equals(check)&&c.getValue()[0]<at){at=c.getValue()[0];oldest=c.getKey();}
                first.remove(oldest);
            }
        }
        dirty=true;
    }

    /** Entries of a kind that begin with the prefix, most used first. Case does not matter for the match. */
    List<String> complete(Kind kind,String prefix,int max){
        List<List<Entry>> all=snapshot;if(all.isEmpty()||max<=0)return Collections.emptyList();
        String p=prefix.toLowerCase(Locale.ROOT);List<String> out=new ArrayList<>();int day=today();
        for(Entry e:all.get(kind.ordinal())){
            if(out.size()>=max)break;
            if(day-e.day>EXPIRE_DAYS)continue;
            if(e.text.length()>p.length()&&e.text.toLowerCase(Locale.ROOT).startsWith(p))out.add(e.text);
        }
        return out;
    }
    /** E-mail addresses whose first run of letters is the whole word and goes on with a dot, hyphen or underscore,
     *  most used first. In ordinary text that sign ends the word, so vorname.nachname@ never reaches six typed letters. */
    List<String> completeFirstPart(String word,int max){
        List<List<Entry>> all=snapshot;if(all.isEmpty()||max<=0||word.isEmpty())return Collections.emptyList();
        String w=word.toLowerCase(Locale.ROOT);List<String> out=new ArrayList<>();
        for(int i=0;i<w.length();i++)if(!Character.isLetter(w.charAt(i)))return out;
        int day=today();
        for(Entry e:all.get(Kind.EMAIL.ordinal())){
            if(out.size()>=max)break;
            if(day-e.day>EXPIRE_DAYS)continue;
            String t=e.text.toLowerCase(Locale.ROOT);
            if(t.length()>w.length()&&t.startsWith(w)&&".-_".indexOf(t.charAt(w.length()))>=0)out.add(e.text);
        }
        return out;
    }
    /** Every remembered entry of a kind, most used first; for the settings and the checks. */
    List<Entry> entries(Kind kind){
        List<List<Entry>> all=snapshot;if(all.isEmpty())return Collections.emptyList();
        int day=today();List<Entry> out=new ArrayList<>();for(Entry e:all.get(kind.ordinal()))if(day-e.day<=EXPIRE_DAYS)out.add(e);return out;
    }

    /**
     * The remembered e-mail address to ask about, or null: the most used one given on at least SUGGEST_DAYS days that is not
     * known (already one of the details) and that the writer has not said is someone else's. Names are never suggested: the
     * name typed most often is rarely one's own.
     */
    synchronized String suggestion(java.util.function.Predicate<String> known){
        if(!ready)return null;
        List<Entry> list=new ArrayList<>(entries.get(Kind.EMAIL.ordinal()));int day=today();
        list.sort((a,b)->a.uses!=b.uses?b.uses-a.uses:a.day!=b.day?b.day-a.day:a.text.compareTo(b.text));
        for(Entry e:list){
            if(e.uses<SUGGEST_DAYS||day-e.day>EXPIRE_DAYS||known.test(e.text))continue;
            if(!declined.contains(check(Kind.EMAIL,key(Kind.EMAIL,e.text))))return e.text;
        }
        return null;
    }
    /** The writer said this remembered e-mail address is not their own: it stays an entry and is not suggested again. */
    void decline(String given){
        String text=clean(Kind.EMAIL,given);if(text==null)return;
        io.execute(()->{
            synchronized(this){if(!ready)return;if(declined.add(check(Kind.EMAIL,key(Kind.EMAIL,text))))dirty=true;prune();}
            publish();saveSoon();
        });
    }
    /** An answer goes with its entry: check values of addresses no longer remembered are dropped. */
    private void prune(){
        if(declined.isEmpty())return;
        Set<String> kept=new HashSet<>();for(Entry e:entries.get(Kind.EMAIL.ordinal()))kept.add(check(Kind.EMAIL,key(Kind.EMAIL,e.text)));
        if(declined.retainAll(kept))dirty=true;
    }
    /** Forgets one entry in every kind, also its check value. */
    void forget(String given){
        io.execute(()->{
            synchronized(this){
                if(!ready&&!retry())return;
                for(Kind kind:Kind.values()){
                    String text=clean(kind,given);if(text==null)continue;String key=key(kind,text);
                    if(entries.get(kind.ordinal()).removeIf(e->key(kind,e.text).equals(key)))dirty=true;
                    if(seen.get(kind.ordinal()).remove(check(kind,key))!=null)dirty=true;
                    if(kind==Kind.EMAIL&&declined.remove(check(kind,key)))dirty=true;
                }
            }
            publish();saveSoon();
        });
    }
    /** Forgets everything and deletes the file. */
    void clear(){io.execute(()->{synchronized(this){reset();ready=true;failed=false;file.delete();}publish();});}
    /** A forget on an unreadable file loads once more; if that fails too, the file goes, so nothing forgotten comes back. */
    private boolean retry(){
        if(!failed)return false;
        load();if(ready)return true;
        reset();file.delete();ready=true;failed=false;return true;
    }

    private void expire(int day){
        for(List<Entry> list:entries)if(list.removeIf(e->day-e.day>EXPIRE_DAYS))dirty=true;
        for(LinkedHashMap<String,int[]> first:seen)if(first.values().removeIf(v->day-v[0]>EXPIRE_DAYS))dirty=true;
        prune();
    }
    /** At most two letters apart (left out, added or changed): Levenshtein distance up to 2. */
    static boolean close(String a,String b){
        if(a.equals(b)||Math.abs(a.length()-b.length())>2)return false;
        int[] prev=new int[b.length()+1],cur=new int[b.length()+1];
        for(int j=0;j<=b.length();j++)prev[j]=j;
        for(int i=1;i<=a.length();i++){
            cur[0]=i;int best=cur[0];
            for(int j=1;j<=b.length();j++){cur[j]=Math.min(Math.min(cur[j-1],prev[j])+1,prev[j-1]+(a.charAt(i-1)==b.charAt(j-1)?0:1));best=Math.min(best,cur[j]);}
            if(best>2)return false;
            int[] t=prev;prev=cur;cur=t;
        }
        return prev[b.length()]<=2;
    }
    private void publish(){
        List<List<Entry>> next=new ArrayList<>();
        synchronized(this){
            if(ready)for(List<Entry> list:entries){
                List<Entry> sorted=new ArrayList<>(list);
                sorted.sort((a,b)->a.uses!=b.uses?b.uses-a.uses:a.day!=b.day?b.day-a.day:a.text.compareTo(b.text));
                next.add(Collections.unmodifiableList(sorted));
            }
        }
        snapshot=next.isEmpty()?Collections.emptyList():Collections.unmodifiableList(next);
        Runnable r=changed;if(r!=null)r.run();
    }

    /** The entry as it is kept, or null if it is not one of this kind. */
    static String clean(Kind kind,String given){
        if(given==null)return null;
        String t=given.trim().replaceAll("\\s+"," ");
        if(t.length()<3||t.length()>MAX_LENGTH)return null;
        switch(kind){
            case EMAIL:return EMAIL.matcher(t).matches()?t:null;
            case WEB:return WEB.matcher(t).matches()?t:null;
            case NAME:return t.codePoints().anyMatch(Character::isLetter)&&t.codePoints().noneMatch(Character::isDigit)&&t.indexOf('@')<0?t:null;
            default:return t.codePoints().anyMatch(Character::isLetter)&&t.indexOf('@')<0?t:null;
        }
    }
    /** What two entries share when they are the same: e-mail and web addresses ignore case, names and postal addresses keep it. */
    private static String key(Kind kind,String text){return kind==Kind.EMAIL||kind==Kind.WEB?text.toLowerCase(Locale.ROOT):text;}
    private String check(Kind kind,String key){
        try{
            if(salt==null){salt=new byte[32];new SecureRandom().nextBytes(salt);dirty=true;}
            MessageDigest d=MessageDigest.getInstance("SHA-256");d.update(salt);d.update((byte)kind.ordinal());
            byte[] h=d.digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder b=new StringBuilder();for(int i=0;i<HASH;i++)b.append(String.format("%02x",h[i]));return b.toString();
        }catch(Exception e){throw new IllegalStateException(e);}
    }

    private boolean saveQueued;
    private void saveSoon(){
        synchronized(this){if(!dirty||!ready||saveQueued)return;saveQueued=true;}
        io.schedule(this::write,2,TimeUnit.SECONDS);
    }
    /** Saves now if anything changed; when a field is left. */
    void save(){io.execute(this::write);}
    private void write(){
        byte[] bytes;
        synchronized(this){saveQueued=false;if(!dirty||!ready)return;bytes=bytes();dirty=false;}
        FileOutputStream out=null;
        try{
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());
            byte[] encrypted=cipher.doFinal(bytes);
            out=file.startWrite();out.write(cipher.getIV());out.write(encrypted);file.finishWrite(out);
        }catch(Exception e){if(out!=null)file.failWrite(out);synchronized(this){dirty=true;}}
        finally{Arrays.fill(bytes,(byte)0);}
    }
    /** Entries sorted by text and check values sorted, so the file keeps no order of use beyond the days of first and last use. */
    private byte[] bytes(){
        try{
            ByteArrayOutputStream buffer=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(buffer);
            // Without an answer "not mine" the file stays in the form version 0.9.2 reads, so going back loses nothing.
            out.writeInt(MAGIC);out.writeInt(declined.isEmpty()?2:VERSION);
            byte[] s=salt==null?new byte[0]:salt;out.writeByte(s.length);out.write(s);
            out.writeByte(Kind.values().length);
            for(int k=0;k<Kind.values().length;k++){
                List<Entry> list=new ArrayList<>(entries.get(k));list.sort(Comparator.comparing(e->e.text));
                out.writeShort(list.size());for(Entry e:list){out.writeUTF(e.text);out.writeInt(e.uses);out.writeInt(e.day);}
                TreeMap<String,int[]> checks=new TreeMap<>(seen.get(k));
                out.writeShort(checks.size());for(Map.Entry<String,int[]> c:checks.entrySet()){out.writeUTF(c.getKey());out.writeInt(c.getValue()[0]);out.writeShort(c.getValue()[1]);out.writeInt(c.getValue()[2]);}
            }
            // Since version 3: the answers "not mine", sorted like the check values.
            if(!declined.isEmpty()){out.writeShort(declined.size());for(String c:new TreeSet<>(declined))out.writeUTF(c);}
            out.flush();return buffer.toByteArray();
        }catch(IOException e){throw new IllegalStateException(e);}
    }
    private void read(byte[] plain)throws IOException{
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(plain));
        int version;if(in.readInt()!=MAGIC||(version=in.readInt())<1||version>VERSION)throw new IOException("format");
        int n=in.readUnsignedByte();if(n>0){salt=new byte[n];in.readFully(salt);}
        int kinds=in.readUnsignedByte();
        for(int k=0;k<kinds;k++){
            List<Entry> list=k<entries.size()?entries.get(k):new ArrayList<>();
            int m=in.readUnsignedShort();for(int i=0;i<m;i++)list.add(new Entry(in.readUTF(),in.readInt(),in.readInt()));
            LinkedHashMap<String,int[]> checks=k<seen.size()?seen.get(k):new LinkedHashMap<>();
            m=in.readUnsignedShort();for(int i=0;i<m;i++){String c=in.readUTF();int last=in.readInt(),days=in.readUnsignedShort();checks.put(c,new int[]{last,days,version>1?in.readInt():last});}
        }
        if(version>2)for(int m=in.readUnsignedShort();m>0;m--)declined.add(in.readUTF());
    }
    /**
     * One stay in an entry field, kept in memory only: the field's text as last seen, whether something other than the writer's
     * typing changed it (autofill, the app, a web page; docs/research/eintraege-lernen.md) and the text it held on entering. Only
     * a value typed here is learned; a filled field counts again once it has been emptied.
     */
    static final class Visit {
        private String text="",initial;private boolean filled;
        /** Entering a field that already holds initial (null if the editor does not say). */
        void enter(String initial){text="";filled=false;this.initial=initial;}
        /** The field as just read: null if it is too long or could not be read; own if Satz itself has just edited it. */
        void seen(String now,boolean own){
            if(now==null){text="";return;}
            if(now.isEmpty()){text="";filled=false;return;}
            if(!own&&!now.equals(text))filled=true;
            text=now;
        }
        void forget(){text="";}
        /** Satz pasted copied text into the field: like autofill, the value is not one the user typed. */
        void pasted(){filled=true;}
        boolean filled(){return filled;}
        /** Leaving: the value to learn, or null. */
        String leave(){String t=filled||text.isEmpty()||text.equals(initial)?null:text;text="";filled=false;return t;}
    }
    /** Waits until every queued change and write has finished; for the checks. */
    void drain()throws Exception{io.submit(()->{}).get();io.submit(()->{}).get();io.submit(this::write).get();}
}
