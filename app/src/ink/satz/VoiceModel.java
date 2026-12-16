package ink.satz;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;

/**
 * The dictation model outside the APK. Satz has no network permission: the browser downloads one archive, the user picks
 * it in the system file picker, and Satz copies the four model files into its private storage. Every file must match its
 * pinned SHA-256 (the same pins as app/tools/VOICE-ASSETS.ps1, checked by scripts/release/inputs.py); anything else is
 * thrown away and the model stays as it was. After a verified import the picked file is deleted where the provider allows it.
 * An APK that still carries the model in its assets keeps using that copy.
 */
final class VoiceModel {
    static final String URL="https://github.com/BloodBullet69/satz/releases/download/voice-parakeet-v3/satz-voice-parakeet-v3.zip";
    static final String[] FILES={"encoder.int8.onnx","decoder.int8.onnx","joiner.int8.onnx","tokens.txt"};
    static final String[] SHA256={
        "1afbe69c1ffdabee94755f42e4daf1d93549131a3da11356bda84fcef0f2c479","0222a86147299d4dee90edf95b6d13827edb42ad8b7c9cf0b2582f030937c0b5",
        "cbd02f3696e9944970111fb439d9c3fd365a80374565f13f2b9c7007d253fc98","d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d"};
    /** Exact size of each file (checked by scripts/voice/archive.py): an entry may never write more than its pinned size. */
    static final long[] BYTES={652_282_294L,11_845_274L,6_355_277L,93_939L};
    /** The unpacked model (670.6 MB) and the free space an import asks for: the model plus a margin. */
    static final long SIZE=BYTES[0]+BYTES[1]+BYTES[2]+BYTES[3],NEED=SIZE+(64L<<20);
    /** Size of the published archive (scripts/voice/archive.py prints it). */
    static final long DOWNLOAD=478088044L;
    private static final String READY="ready";
    private static Boolean bundled;

    static File dir(Context c){return new File(c.getNoBackupFilesDir(),"voice-model");}
    private static File partial(Context c){return new File(c.getNoBackupFilesDir(),"voice-model.part");}
    /** The previous model while a new one takes its place. */
    private static File previous(Context c){return new File(c.getNoBackupFilesDir(),"voice-model.old");}
    private static boolean complete(File d){
        if(!new File(d,READY).isFile())return false;
        for(String f:FILES)if(!new File(d,f).isFile())return false;
        return true;
    }
    /** True when this APK carries the model in its assets (releases up to 0.7.17). */
    static synchronized boolean bundled(Context c){
        if(bundled==null){try(InputStream in=c.getAssets().open("voice/tokens.txt")){bundled=true;}catch(IOException e){bundled=false;}}
        return bundled;
    }
    /** True when a verified import is in place. The marker is written last and removed first. */
    static boolean installed(Context c){return complete(dir(c));}
    static boolean available(Context c){return bundled(c)||installed(c);}
    /** Bytes the imported model occupies (0 when there is none). */
    static long bytes(Context c){long n=0;if(installed(c))for(String f:FILES)n+=new File(dir(c),f).length();return n;}

    /** Removes the imported model. The marker goes first, so a removal cut short never leaves a model that looks complete. */
    static synchronized boolean remove(Context c){
        if(running!=null)return false;
        new File(dir(c),READY).delete();boolean ok=wipe(dir(c));wipe(partial(c));wipe(previous(c));return ok;
    }
    /**
     * Finishes what an import ended by a killed process left behind (Settings calls it when it opens): a verified model
     * that was about to take the old one's place is put in place, the old one is restored if the new one never arrived,
     * anything unfinished is deleted, and read grants on picked files are given back. Does nothing while an import runs.
     */
    static synchronized void recover(Context context){
        if(running!=null)return;
        Context c=context.getApplicationContext();settle(c);
        try{for(UriPermission p:c.getContentResolver().getPersistedUriPermissions())
            c.getContentResolver().releasePersistableUriPermission(p.getUri(),Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);}
        catch(RuntimeException ignored){}
    }
    /** Puts a complete copy left by an interrupted swap in place; true when nothing intact still waits to be moved. */
    private static synchronized boolean settle(Context c){
        File target=dir(c),part=partial(c),old=previous(c);
        if(!complete(target)){
            if(complete(part)){wipe(target);part.renameTo(target);}
            else if(complete(old)){wipe(target);old.renameTo(target);} // a newer copy that could not move waits for the next start (review)
        }
        // A complete copy is the only way back while the model is not in place: it goes only once the model is (#559). A move
        // that failed (storage busy, no write access for a moment) is tried again at the next start.
        boolean placed=complete(target);
        if(placed||!complete(part))wipe(part);
        if(placed||!complete(old))wipe(old);
        return placed||!complete(part)&&!complete(old);
    }
    private static boolean wipe(File d){
        File[] files=d.listFiles();boolean ok=true;
        if(files!=null)for(File f:files)ok&=f.delete()||!f.exists();
        return (d.delete()||!d.exists())&&ok;
    }

    // ---- import -----------------------------------------------------------------------------------------------------

    enum Result { READY_DELETED, READY_KEPT, NO_SPACE, NOT_MODEL, DAMAGED, UNREADABLE }
    /** One import at a time; it outlives the page that started it. Fields are read on the main thread. */
    static final class Job {
        volatile long done,total;volatile Result result;volatile String name;volatile boolean writing;
        float fraction(){long t=total;return t>0?Math.min(1f,done/(float)t):0f;}
    }
    static volatile Job running;
    /** The last finished import, shown once on the dictation page and then cleared. */
    static volatile Job finished;
    static Runnable changed;
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static void tell(){main.post(()->{Runnable r=changed;if(r!=null)r.run();});}

    /** Starts importing the picked document in the background. Returns false while another import runs. */
    static synchronized boolean begin(Context context,Uri uri){
        if(running!=null)return false;
        Context c=context.getApplicationContext();Job job=new Job();running=job;finished=null;
        new Thread(()->{
            Result r;
            try{r=copy(c,uri,job);}catch(RuntimeException e){r=Result.UNREADABLE;}
            if(r!=Result.READY_DELETED&&r!=Result.READY_KEPT&&job.writing)wipe(partial(c)); // never an intact copy this import did not write
            try{c.getContentResolver().releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);}
            catch(RuntimeException ignored){}
            job.result=r;synchronized(VoiceModel.class){running=null;finished=job;}tell();
        },"Satz model import").start();
        tell();return true;
    }

    /** Counts read bytes and redraws only when the whole percent changes. */
    private static void advance(Job job,int n){
        long before=job.done,after=before+n;job.done=after;long t=job.total;
        if(t>0&&after*100/t!=before*100/t)tell();
    }
    private static Result copy(Context c,Uri uri,Job job){
        ContentResolver resolver=c.getContentResolver();
        try(Cursor q=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){
            if(q!=null&&q.moveToFirst()){job.name=q.isNull(0)?null:q.getString(0);job.total=q.isNull(1)?0:q.getLong(1);}
        }catch(RuntimeException ignored){}
        File base=c.getNoBackupFilesDir();
        // The unpacked model plus a margin; an earlier import being replaced frees its own space only at the end.
        if(new StatFs(base.getPath()).getAvailableBytes()<NEED)return Result.NO_SPACE;
        // An intact copy that could not be moved in place yet is the only way back: a new import starts only once it is (QA of #559).
        if(!settle(c))return Result.UNREADABLE;
        File part=partial(c);job.writing=true;wipe(part);if(!part.mkdirs())return Result.UNREADABLE;
        boolean[] seen=new boolean[FILES.length];byte[] buffer=new byte[1<<16];boolean any=false;
        try(InputStream raw=resolver.openInputStream(uri)){
            if(raw==null)return Result.UNREADABLE;
            InputStream counted=new FilterInputStream(new BufferedInputStream(raw,1<<16)){
                @Override public int read(byte[] b,int off,int len)throws IOException{int n=super.read(b,off,len);if(n>0)advance(job,n);return n;}
                @Override public int read()throws IOException{int n=super.read();if(n>=0)advance(job,1);return n;}
            };
            ZipInputStream zip=new ZipInputStream(counted);ZipEntry entry;
            while((entry=zip.getNextEntry())!=null){
                any=true;if(entry.isDirectory())continue;
                String name=entry.getName();name=name.substring(name.lastIndexOf('/')+1);
                int index=Arrays.asList(FILES).indexOf(name);
                if(index<0)continue; // licence notice and anything else: not copied
                if(seen[index]||entry.getSize()>=0&&entry.getSize()!=BYTES[index])return Result.NOT_MODEL;
                MessageDigest sha=MessageDigest.getInstance("SHA-256");long written=0;
                try(OutputStream out=new FileOutputStream(new File(part,FILES[index]))){
                    int n;while((n=zip.read(buffer))>0){
                        written+=n;if(written>BYTES[index])return Result.NOT_MODEL;
                        sha.update(buffer,0,n);out.write(buffer,0,n);
                    }
                    out.flush();
                }
                if(!hex(sha.digest()).equals(SHA256[index]))return Result.DAMAGED;
                seen[index]=true;
            }
            if(!any)return Result.NOT_MODEL;
        }catch(ZipException|EOFException e){return any?Result.DAMAGED:Result.NOT_MODEL;} // cut off or corrupted inside the archive
        catch(IOException|SecurityException e){return new StatFs(base.getPath()).getAvailableBytes()<(16L<<20)?Result.NO_SPACE:Result.UNREADABLE;}
        catch(NoSuchAlgorithmException e){return Result.UNREADABLE;}
        for(boolean s:seen)if(!s)return Result.NOT_MODEL;
        try{if(!new File(part,READY).createNewFile())return Result.UNREADABLE;}catch(IOException e){return Result.UNREADABLE;}
        synchronized(VoiceModel.class){
            // The old model moves aside first and is deleted only once the new one is in place, so no failure or kill
            // in between leaves neither (recover() finishes an interrupted swap).
            File target=dir(c),old=previous(c);wipe(old);
            if(target.exists()&&!target.renameTo(old))return Result.UNREADABLE;
            if(!part.renameTo(target)){old.renameTo(target);return Result.UNREADABLE;}
            wipe(old);
        }
        return deleteSource(c,uri)?Result.READY_DELETED:Result.READY_KEPT;
    }
    /** Deletes the picked download after a verified import, where its provider supports it. */
    private static boolean deleteSource(Context c,Uri uri){
        try{return DocumentsContract.isDocumentUri(c,uri)&&DocumentsContract.deleteDocument(c.getContentResolver(),uri);}
        catch(Exception e){return false;}
    }
    private static String hex(byte[] b){StringBuilder s=new StringBuilder(b.length*2);for(byte x:b)s.append(String.format(Locale.ROOT,"%02x",x));return s.toString();}
}
