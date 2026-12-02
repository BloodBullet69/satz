package ink.satz;

import android.content.*;
import android.os.*;
import java.nio.*;
import java.io.*;
import java.util.concurrent.*;
import org.json.*;

/** Public speech fixtures only. Uses the same private Messenger service as the keyboard. */
final class VoiceChecks {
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
