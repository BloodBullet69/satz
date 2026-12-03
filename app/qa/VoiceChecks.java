package ink.satz;

import android.content.*;
import android.os.*;
import java.nio.*;
import java.io.*;
import java.util.concurrent.*;
import org.json.*;

/** Public speech fixtures only. Uses the same private Messenger service as the keyboard. */
final class VoiceChecks {
    /** Pushed by VERIFY.ps1 (built with scripts/voice/archive.py from the pinned files). */
    static final File ARCHIVE=new File("/data/local/tmp/satz-voice-parakeet-v3.zip");
    /**
     * Imports the published archive the way the dictation page does, after a copy of it with one byte flipped in the
     * middle, which must be refused without leaving a model behind. Afterwards the speech checks use the imported model.
     */
    static JSONObject importModel(Context app)throws Exception{
        if(!ARCHIVE.canRead())throw new AssertionError("archive missing: "+ARCHIVE);
        if(VoiceModel.bundled(app))throw new AssertionError("this APK still carries the model");
        if(!VoiceModel.remove(app)||VoiceModel.installed(app))throw new AssertionError("could not start without a model");
        File broken=new File(app.getCacheDir(),"broken-voice.zip");
        try(InputStream in=new FileInputStream(ARCHIVE);OutputStream out=new FileOutputStream(broken)){
            long flip=ARCHIVE.length()/2,at=0;byte[] buf=new byte[1<<16];int n;
            while((n=in.read(buf))>0){if(flip>=at&&flip<at+n)buf[(int)(flip-at)]^=0x5a;at+=n;out.write(buf,0,n);}
        }
        VoiceModel.Result bad=importFrom(app,android.net.Uri.fromFile(broken));broken.delete();
        if(bad!=VoiceModel.Result.DAMAGED||VoiceModel.installed(app))throw new AssertionError("damaged archive: "+bad);
        long start=SystemClock.elapsedRealtime();
        VoiceModel.Result ok=importFrom(app,android.net.Uri.fromFile(ARCHIVE));long ms=SystemClock.elapsedRealtime()-start;
        // A file:// source has no document provider, so the archive itself stays.
        if(ok!=VoiceModel.Result.READY_KEPT||!VoiceModel.installed(app)||!VoiceModel.available(app)||!ARCHIVE.exists())throw new AssertionError("import: "+ok);
        return new JSONObject().put("damaged",bad.name()).put("import",ok.name()).put("import_ms",ms).put("model_bytes",VoiceModel.bytes(app));
    }
    private static VoiceModel.Result importFrom(Context app,android.net.Uri uri)throws InterruptedException{
        VoiceModel.finished=null;
        if(!VoiceModel.begin(app,uri))throw new AssertionError("another import runs");
        for(int i=0;i<6000&&VoiceModel.finished==null;i++)Thread.sleep(100);
        VoiceModel.Job job=VoiceModel.finished;if(job==null)throw new AssertionError("import timed out");
        return job.result;
    }
    static JSONObject run(Context fixture,Context app)throws Exception{
        ArrayBlockingQueue<Messenger> connected=new ArrayBlockingQueue<>(1);
        ArrayBlockingQueue<Message> responses=new ArrayBlockingQueue<>(1);
        ServiceConnection link=new ServiceConnection(){
            public void onServiceConnected(ComponentName name,IBinder binder){connected.offer(new Messenger(binder));}
            public void onServiceDisconnected(ComponentName name){}
        };
        Messenger receiver=new Messenger(new Handler(Looper.getMainLooper(),m->{responses.offer(Message.obtain(m));return true;}));
        if(!app.bindService(new Intent(app,SpeechService.class),link,Context.BIND_AUTO_CREATE))throw new AssertionError("bind failed");
        try{
            Messenger remote=connected.poll(20,TimeUnit.SECONDS);
            if(remote==null)throw new AssertionError("no service");
            JSONArray rows=new JSONArray();
            long samples=0;
            for(int i=0;i<12;i++){
                String file=i%2==0?"de":"en";
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                try(InputStream in=fixture.getAssets().open("voice-"+file+".pcm")){
                    byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
                }
                byte[] audio=out.toByteArray();
                if(i>=3)audio=java.util.Arrays.copyOf(audio,2*16000*14);
                samples+=audio.length/2;long start=SystemClock.elapsedRealtime();
                try(SharedMemory memory=SharedMemory.create("public-test",audio.length)){
                    ByteBuffer b=memory.mapReadWrite();b.put(audio);SharedMemory.unmap(b);
                    Message req=Message.obtain();req.arg1=rows.length()+1;req.replyTo=receiver;req.getData().putParcelable("audio",memory);remote.send(req);
                }
                Message reply=responses.poll(90,TimeUnit.SECONDS);
                if(reply==null||reply.arg1!=rows.length()+1)throw new AssertionError("missing ordered response");
                String text=reply.getData().getString("text","");
                if(!text.toLowerCase(java.util.Locale.ROOT).contains(file.equals("de")?"wurst":"country"))throw new AssertionError("unexpected public sample transcript: "+text);
                rows.put(new JSONObject().put("language",file).put("text",text).put("wall_ms",SystemClock.elapsedRealtime()-start));
            }
            return new JSONObject().put("segments",rows).put("pcm_seconds",samples/16000.0);
        }finally{app.unbindService(link);}
    }
}
