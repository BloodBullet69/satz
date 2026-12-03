package ink.satz;

import android.app.Service;
import android.content.Intent;
import android.os.*;
import com.k2fsa.sherpa.onnx.*;
import java.nio.*;
import java.util.Arrays;

/** The native model lives only in the private :dictation process. Input is anonymous shared memory. */
public final class SpeechService extends Service {
    private HandlerThread thread;
    private OfflineRecognizer recognizer;
    private OfflineRecognizer createRecognizer(){
        OfflineRecognizerConfig config=new OfflineRecognizerConfig();
        OfflineModelConfig model=config.getModelConfig();
        OfflineTransducerModelConfig net=model.getTransducer();
        // An APK that still carries the model reads it from its assets; otherwise the verified import in private storage.
        boolean assets=VoiceModel.bundled(this);
        if(!assets&&!VoiceModel.installed(this))throw new IllegalStateException("no dictation model");
        String at=assets?"voice/":VoiceModel.dir(this).getPath()+"/";
        net.setEncoder(at+"encoder.int8.onnx");net.setDecoder(at+"decoder.int8.onnx");
        net.setJoiner(at+"joiner.int8.onnx");model.setTokens(at+"tokens.txt");
        model.setModelType("nemo_transducer");model.setNumThreads(2);
        return new OfflineRecognizer(assets?getAssets():null,config);
    }
    private String recognize(short[] pcm){
        if(recognizer==null)recognizer=createRecognizer();
        float[] audio=new float[pcm.length];
        for(int i=0;i<pcm.length;i++)audio[i]=pcm[i]/32768f;
        OfflineStream stream=null;
        try{
            stream=recognizer.createStream();
            stream.acceptWaveform(audio,16000);recognizer.decode(stream);
            return recognizer.getResult(stream).getText().trim();
        }finally{try{if(stream!=null)stream.release();}finally{Arrays.fill(audio,0f);}}
    }
    /** Exact digital silence contains no speech. Do not initialize the model
     * or invent text for a silent segment; even one nonzero sample must still
     * follow the original recognition path. This is not a VAD or level gate. */
    private static boolean digitalSilence(short[] pcm){
        for(short sample:pcm)if(sample!=0)return false;
        return true;
    }
    @Override public void onCreate(){super.onCreate();thread=new HandlerThread("Local speech");thread.start();}
    @Override public IBinder onBind(Intent intent){
        return new Messenger(new Handler(thread.getLooper(),this::handleSegment)).getBinder();
    }
    private boolean handleSegment(Message msg){
        SharedMemory memory=null;short[] pcm=null;String text=null;boolean failed=false;
        try{
            memory=msg.getData().getParcelable("audio");
            int bytes=memory==null?0:memory.getSize();
            if(bytes<2||bytes>2*16000*16||(bytes&1)!=0)throw new IllegalArgumentException();
            ByteBuffer buffer=memory.mapReadOnly();
            try{
                if(buffer.capacity()!=bytes)throw new IllegalArgumentException();
                pcm=new short[bytes/2];buffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
            }finally{SharedMemory.unmap(buffer);}
            text=digitalSilence(pcm)?"":recognize(pcm);
            if(text==null)failed=true;
        }catch(RuntimeException|LinkageError|android.system.ErrnoException e){failed=true;}
        finally{
            try{if(memory!=null)memory.close();}catch(RuntimeException e){failed=true;}
            finally{if(pcm!=null)Arrays.fill(pcm,(short)0);}
        }
        Message reply=Message.obtain();reply.arg1=msg.arg1;
        if(failed)reply.getData().putString("error","Offline recognition failed. Your recording is saved.");
        else reply.getData().putString("text",text);
        try{if(msg.replyTo!=null)msg.replyTo.send(reply);}catch(RemoteException|RuntimeException ignored){/* Controller timeout or disconnect retains the draft. */}
        return true;
    }
    @Override public void onDestroy(){
        super.onDestroy();
        // This service has its own process. Unbinding must also abort a native decode already in progress.
        android.os.Process.killProcess(android.os.Process.myPid());
    }
}
