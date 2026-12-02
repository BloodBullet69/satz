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
 * (docs/research/formular-ausfuellen.md, variant B). Nothing comes from typing or from forms of other apps. Kept whole in
 * profile.v1, encrypted with the Vault key, written on its own thread; deleted only on its own page ("Delete my details").
 */
class Profile {
    enum Field { GIVEN, FAMILY, COMPANY, STREET, HOUSE, EXTRA, POSTAL, CITY, COUNTRY, EMAIL, PHONE }
    static final int MAX_LENGTH=120;
    private static final int MAGIC=0x53505231,VERSION=1;
    private static Profile instance;
    static synchronized Profile get(Context c){if(instance==null)instance=new Profile(c.getApplicationContext());return instance;}

    private final AtomicFile file;
    private final ExecutorService io=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"Satz profile");t.setDaemon(true);return t;});
    private final String[] values=new String[Field.values().length];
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
        }catch(Exception e){synchronized(this){Arrays.fill(values,"");}ready=false;failed=true;}
        changed();
    }
    /** A copy of every field (empty where not given), or null while the file is unreadable. */
    synchronized String[] values(){return ready?values.clone():null;}
    /** Hands the fields to the callback on the storage thread once the file is read (null if it cannot be read). */
    void read(Consumer<String[]> callback){io.execute(()->callback.accept(values()));}
    /** Whether one of the details is this value (ignoring case and outer spaces); false while the file is unreadable. */
    synchronized boolean shows(String value){
        if(!ready||value==null)return false;String v=value.trim();
        for(String given:values)if(!given.isEmpty()&&given.trim().equalsIgnoreCase(v))return true;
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
            synchronized(this){if(values[field.ordinal()].equals(text)&&!unsaved)return;values[field.ordinal()]=text;}
            write();changed();
        });
    }
    /** Forgets every field and deletes the file. */
    void clear(){io.execute(()->{synchronized(this){Arrays.fill(values,"");}file.delete();ready=true;failed=false;unsaved=false;changed();});}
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
            out.flush();return buffer.toByteArray();
        }catch(IOException e){throw new IllegalStateException(e);}
    }
    private void read(byte[] plain)throws IOException{
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(plain));
        if(in.readInt()!=MAGIC||in.readInt()<1)throw new IOException("format");
        int n=in.readUnsignedByte();
        synchronized(this){for(int i=0;i<n;i++){String v=clean(in.readUTF());if(i<values.length)values[i]=v;}}
    }
    /** Waits until every queued change and write has finished; for the checks. */
    void drain()throws Exception{io.submit(()->{}).get();}
}
