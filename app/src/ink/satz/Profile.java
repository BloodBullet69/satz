package ink.satz;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The one profile the writer types in the settings so Satz as autofill service can fill a whole form at once
 * (docs/research/formular-ausfuellen.md, variant B). Nothing comes from forms of other apps, and from typing only an e-mail
 * address the writer confirmed on the page as their own (docs/research/meine-angaben-mehrere.md). E-mail address and phone
 * number may have up to MAX_VALUES values, the first is the one a form gets by default. Kept whole in profile.v1, encrypted
 * with the Vault key, written on its own thread; deleted only on its own page ("Delete my details").
 */
class Profile {
    /** In the order of the file: MIDDLE came later and stands last, so a file written before it reads as it was. */
    enum Field { GIVEN, FAMILY, COMPANY, STREET, HOUSE, EXTRA, POSTAL, CITY, COUNTRY, EMAIL, PHONE, MIDDLE }
    static final int MAX_LENGTH=120,MAX_VALUES=5;
    private static final int MAGIC=0x53505231,VERSION=2;
    /** Everything given, as one reading: the first value of every field and all e-mail addresses and phone numbers, first first. */
    static final class Details {
        final String[] values;final List<String> emails,phones;
        Details(String[] values,List<String> emails,List<String> phones){this.values=values;this.emails=emails;this.phones=phones;}
        List<String> all(Field f){return f==Field.EMAIL?emails:f==Field.PHONE?phones:values[f.ordinal()].isEmpty()?Collections.emptyList():Collections.singletonList(values[f.ordinal()]);}
    }
    /** Whether the field may hold several values. */
    static boolean several(Field f){return f==Field.EMAIL||f==Field.PHONE;}
    private static Profile instance;
    static synchronized Profile get(Context c){if(instance==null)instance=new Profile(c.getApplicationContext());return instance;}

    private final AtomicFile file;
    private final ExecutorService io=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"Satz profile");t.setDaemon(true);return t;});
    private final String[] values=new String[Field.values().length];
    /** The further e-mail addresses and phone numbers, after the first one in values; empty while the first is empty. */
    private final List<String> moreEmails=new ArrayList<>(),morePhones=new ArrayList<>();
    private List<String> more(Field f){return f==Field.EMAIL?moreEmails:morePhones;}
    private volatile boolean ready,failed,unsaved;
    /** Called on the storage thread after each change (the settings page redraws). */
    volatile Runnable changed;

    private Profile(Context c){this(new AtomicFile(new File(c.getNoBackupFilesDir(),"profile.v1")));}
    Profile(AtomicFile file){this.file=file;Arrays.fill(values,"");io.execute(this::load);}
    javax.crypto.SecretKey key()throws Exception{return Vault.key(Vault.ALIAS);}
    boolean ready(){return ready;}
    boolean failed(){return failed;}
    /** The last change could not be written: it shows now but would be gone after a restart. */
    boolean unsaved(){return unsaved;}

    private void load(){
        try{
            if(file.getBaseFile().exists()||new File(file.getBaseFile()+".bak").exists()){
                byte[] blob=file.readFully();
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Arrays.copyOf(blob,12)));
                byte[] plain=cipher.doFinal(blob,12,blob.length-12);
                try{read(plain);}finally{Arrays.fill(plain,(byte)0);}
            }
            ready=true;failed=false;
        }catch(Exception e){synchronized(this){Arrays.fill(values,"");moreEmails.clear();morePhones.clear();}ready=false;failed=true;}
        changed();
    }
    /** A copy of every field (empty where not given), or null while the file is unreadable. */
    synchronized String[] values(){return ready?values.clone():null;}
    /** Every value of a field, the default first; empty while the file is unreadable. */
    synchronized List<String> all(Field f){
        List<String> out=new ArrayList<>();if(!ready||values[f.ordinal()].isEmpty())return out;
        out.add(values[f.ordinal()]);if(several(f))out.addAll(more(f));return out;
    }
    /** Everything given, or null while the file is unreadable. */
    synchronized Details details(){return ready?new Details(values.clone(),all(Field.EMAIL),all(Field.PHONE)):null;}
    /** How many values are given in all; -1 while the file is unreadable. */
    synchronized int count(){if(!ready)return -1;int n=moreEmails.size()+morePhones.size();for(String v:values)if(!v.isEmpty())n++;return n;}
    /** Hands the details to the callback on the storage thread once the file is read (null if it cannot be read). */
    void read(Consumer<Details> callback){io.execute(()->callback.accept(details()));}
    /** Whether one of the details is this value (ignoring case and outer spaces); false while the file is unreadable. */
    synchronized boolean shows(String value){
        if(!ready||value==null)return false;String v=value.trim();
        for(String given:values)if(!given.isEmpty()&&given.trim().equalsIgnoreCase(v))return true;
        for(String given:moreEmails)if(given.equalsIgnoreCase(v))return true;
        for(String given:morePhones)if(given.equalsIgnoreCase(v))return true;
        return false;
    }
    boolean isEmpty(){String[] v=values();if(v==null)return true;for(String s:v)if(!s.isEmpty())return false;return true;}

    /** The value as kept: whitespace collapsed, at most MAX_LENGTH characters. */
    static String clean(String given){
        if(given==null)return "";
        String t=given.trim().replaceAll("\\s+"," ");
        return t.length()>MAX_LENGTH?t.substring(0,MAX_LENGTH).trim():t;
    }
    void set(Field field,String given){
        String text=clean(given);
        io.execute(()->{
            if(!ready&&!retry())return;
            // The same value again still writes when the last write failed, so saving once more is a retry.
            synchronized(this){
                if(values[field.ordinal()].equals(text)&&!unsaved)return;
                // The default of several values changes in its place; emptied, the next one takes it.
                if(several(field)){List<String> list=all(field);if(list.isEmpty())list.add(text);else list.set(0,text);put(field,list);}
                else values[field.ordinal()]=text;
            }
            write();changed();
        });
    }
    /** All values of a field that may hold several, the default first: cleaned, without empty ones and repeats, at most MAX_VALUES. */
    void setAll(Field field,List<String> given){
        List<String> copy=new ArrayList<>(given);
        io.execute(()->{
            if(!ready&&!retry())return;
            synchronized(this){List<String> before=all(field);put(field,copy);if(all(field).equals(before)&&!unsaved)return;}
            write();changed();
        });
    }
    /** One more value at the end (the default if it is the first); nothing if it is there already or the field is full. */
    void add(Field field,String given){
        io.execute(()->{
            if(!ready&&!retry())return;
            synchronized(this){List<String> list=all(field),before=new ArrayList<>(list);list.add(given);put(field,list);if(all(field).equals(before)&&!unsaved)return;}
            write();changed();
        });
    }
    private void put(Field field,List<String> given){
        List<String> kept=new ArrayList<>();
        for(String g:given){
            String text=clean(g);if(text.isEmpty()||kept.size()>=MAX_VALUES)continue;
            boolean twice=false;for(String k:kept)if(k.equalsIgnoreCase(text))twice=true;
            if(!twice)kept.add(text);
        }
        values[field.ordinal()]=kept.isEmpty()?"":kept.get(0);
        List<String> more=more(field);more.clear();if(kept.size()>1)more.addAll(kept.subList(1,kept.size()));
    }
    /** Forgets every field and deletes the file. */
    void clear(){io.execute(()->{synchronized(this){Arrays.fill(values,"");moreEmails.clear();morePhones.clear();}file.delete();ready=true;failed=false;unsaved=false;changed();});}
    /** A change on an unreadable file loads once more; if that fails too, the change waits and the file stays untouched. */
    private boolean retry(){load();return ready;}
    private void changed(){Runnable r=changed;if(r!=null)r.run();}

    private void write(){
        byte[] bytes;synchronized(this){bytes=bytes();}
        boolean empty=true;synchronized(this){for(String s:values)if(!s.isEmpty())empty=false;}
        FileOutputStream out=null;
        try{
            if(empty){file.delete();unsaved=false;return;}
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());
            byte[] encrypted=cipher.doFinal(bytes);
            out=file.startWrite();out.write(cipher.getIV());out.write(encrypted);file.finishWrite(out);unsaved=false;
        }catch(Exception e){if(out!=null)file.failWrite(out);unsaved=true;}
        finally{Arrays.fill(bytes,(byte)0);}
    }
    private byte[] bytes(){
        try{
            ByteArrayOutputStream buffer=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(buffer);
            out.writeInt(MAGIC);out.writeInt(VERSION);out.writeByte(values.length);
            for(String v:values)out.writeUTF(v);
            // Since version 2: the further values of the fields that may hold several.
            Field[] lists={Field.EMAIL,Field.PHONE};out.writeByte(lists.length);
            for(Field f:lists){out.writeByte(f.ordinal());out.writeByte(more(f).size());for(String v:more(f))out.writeUTF(v);}
            out.flush();return buffer.toByteArray();
        }catch(IOException e){throw new IllegalStateException(e);}
    }
    private void read(byte[] plain)throws IOException{
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(plain));
        int version;if(in.readInt()!=MAGIC||(version=in.readInt())<1)throw new IOException("format");
        int n=in.readUnsignedByte();
        synchronized(this){
            Arrays.fill(values,"");moreEmails.clear();morePhones.clear();
            for(int i=0;i<n;i++){String v=clean(in.readUTF());if(i<values.length)values[i]=v;}
            if(version<2)return;
            for(int lists=in.readUnsignedByte();lists>0;lists--){
                int field=in.readUnsignedByte(),m=in.readUnsignedByte();List<String> list=new ArrayList<>();
                for(int i=0;i<m;i++)list.add(in.readUTF());
                if(field>=values.length||!several(Field.values()[field]))continue;
                list.add(0,values[field]);put(Field.values()[field],list);
            }
        }
    }
    /** Waits until every queued change and write has finished; for the checks. */
    void drain()throws Exception{io.submit(()->{}).get();}
}
