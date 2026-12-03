package ink.satz;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.*;
import android.os.*;
import android.system.OsConstants;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.*;
import java.io.*;
import java.nio.*;
import java.util.Arrays;
import java.util.concurrent.*;
import static ink.satz.Style.*;
import ink.satz.keyboard.R;

final class Dictation {
    private enum State { IDLE, RECORDING, SAVING, PROCESSING, VERIFYING, RECOVERY }
    private final SatzIME ime;
    private final Handler main=new Handler(Looper.getMainLooper());
    // Serial access lets a new editor retry only after the previous writer has flushed its tail.
    private static final ExecutorService audio=Executors.newSingleThreadExecutor(r->new Thread(r,"Satz private audio"));
    private State state=State.IDLE;
    private volatile int generation;
    private volatile boolean stop;
    private InputConnection editor;
    private DictationTarget target;
    private ServiceConnection connection;
    private Messenger backend;
    private final StringBuilder recognized=new StringBuilder();
    private ReadSession session;
    private VoiceTrace trace;
    private long started;
    private boolean discardArmed,retryArmed;
    private final VoiceTrace.Tape tape=new VoiceTrace.Tape();
    private final Runnable timeout=()->recover(str(R.string.kb_voice_timeout));
    private static final class ReadSession {
        VoiceDraft.Reader reader; // Accessed only by the serial audio worker.
        void close(){if(reader!=null){try{reader.close();}catch(IOException ignored){}reader=null;}}
    }
    Dictation(SatzIME ime){this.ime=ime;}
    // Written before text reaches the editor and removed only with the draft. A marker that survives a
    // failed check, a refused commit or a process death means the text may already be in the field.
    private File attempted(){return new File(ime.getNoBackupFilesDir(),"voice-draft.v1.inserting");}
    private boolean mayBeInserted(){return attempted().exists();}
    boolean showing(){return state!=State.IDLE;}
    boolean verifying(){return state==State.VERIFYING;}
    private void render(){if(ime.active&&ime.board!=null)ime.board.render();}
    private String str(int id){return ime.getString(id);}
    private void notice(String text){Toast.makeText(ime,text,Toast.LENGTH_LONG).show();}
    private boolean anchor(){
        editor=ime.getCurrentInputConnection();
        if(editor==null||!ime.active||!ime.dictationAllowed())return false;
        ime.prepareDictation(editor);target=DictationTarget.read(editor);
        if(target!=null)return true;
        notice(str(R.string.kb_voice_no_target));return false;
    }
    void start(){
        if(showing()||!ime.active||!ime.dictationAllowed())return;
        if(VoiceDraft.file(ime).exists()){
            state=State.RECOVERY;discardArmed=false;retryArmed=false;render();return;
        }
        File stale=attempted();if(stale.exists()&&!stale.delete())notice(str(R.string.kb_voice_check_stuck));
        if(missingModel())return;
        if(ime.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            ime.startActivity(new Intent(ime,MicrophonePermission.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));return;
        }
        if(!anchor())return;
        VoiceDraft.Writer writer;
        try{writer=new VoiceDraft.Writer(VoiceDraft.file(ime));}
        catch(IOException e){notice(str(R.string.kb_voice_no_storage));return;}
        stop=false;int id=++generation;started=SystemClock.elapsedRealtime();
        state=State.RECORDING;discardArmed=false;tape.clear();render();
        audio.execute(()->capture(id,writer));
    }
    private void capture(int id,VoiceDraft.Writer writer){
        short[] block=new short[640];AudioRecord mic=null;String error=null;boolean captured=false;
        float floor=-66,envelope=0;
        try(VoiceDraft.Writer sink=writer){
            if(id!=generation)return;
            sink.prepare();
            if(id!=generation)return;
            int min=AudioRecord.getMinBufferSize(VoiceDraft.RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IllegalStateException();
            mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,VoiceDraft.RATE,AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,Math.max(min*2,2*VoiceDraft.RATE));
            mic.startRecording();
            if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
            while(id==generation&&!stop){
                int got=mic.read(block,0,block.length);
                if(got<0)throw new IllegalStateException();
                if(got==0)continue;
                sink.append(block,got);captured=true;
                double power=0;for(int i=0;i<got;i++)power+=(double)block[i]*block[i];
                float db=(float)(10*Math.log10(Math.max(1,power/got)/(32768d*32768d)));
                if(db<floor+5)floor=Math.max(-74,Math.min(-46,floor+.035f*(db-floor)));
                float desired=(float)Math.sqrt(Math.max(0,Math.min(1,(db-floor-3)/46)));
                envelope+=(desired-envelope)*(desired>envelope?.63f:.20f);
                final float level=envelope;
                main.post(()->{if(id==generation&&state==State.RECORDING){
                    tape.push(level);
                    if(trace!=null)trace.invalidate();
                }});
            }
        }catch(Exception e){error=captured?str(R.string.kb_voice_interrupted):str(R.string.kb_voice_no_start);}
        finally{
            if(mic!=null){try{mic.stop();}catch(IllegalStateException ignored){}mic.release();}
            Arrays.fill(block,(short)0);
        }
        final String failure=error;
        main.post(()->{
            if(id!=generation)return;
            if(failure!=null){
                if(VoiceDraft.file(ime).length()==0){discard();notice(failure);}else recover(failure);
            }else beginDecode();
        });
    }
    /** Without the model there is nothing to recognize with: say so and open the page that loads it. */
    private boolean missingModel(){
        if(VoiceModel.available(ime))return false;
        notice(str(R.string.kb_voice_no_model));
        EditorInfo field=ime.getCurrentInputEditorInfo();
        if(field==null||!ime.getPackageName().equals(field.packageName))
            ime.startActivity(new Intent(ime,Settings.class).putExtra("page","Dictation")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));
        return true;
    }
    /** Recognize the saved recording again, here; it stays saved when the model is missing. */
    private void retrySaved(){if(missingModel()){render();return;}if(anchor())beginDecode();else render();}
    private void finishRecording(){
        if(state!=State.RECORDING)return;
        ime.feedback(ime.board.root);stop=true;state=State.SAVING;discardArmed=false;render();
    }
    private void beginDecode(){
        int id=++generation;state=State.PROCESSING;discardArmed=false;recognized.setLength(0);
        session=new ReadSession();render();
        connection=new ServiceConnection(){
            public void onServiceConnected(ComponentName name,IBinder service){
                if(id!=generation)return;backend=new Messenger(service);next(id,session);
            }
            public void onServiceDisconnected(ComponentName name){if(id==generation)recognizerFailure(str(R.string.kb_voice_stopped));}
            public void onBindingDied(ComponentName name){if(id==generation)recognizerFailure(str(R.string.kb_voice_disconnected));}
            public void onNullBinding(ComponentName name){if(id==generation)recognizerFailure(str(R.string.kb_voice_unavailable));}
        };
        if(!ime.bindService(new Intent(ime,SpeechService.class),connection,Context.BIND_AUTO_CREATE)){
            connection=null;recognizerFailure(str(R.string.kb_voice_offline_unavailable));return;
        }
        deadline();
    }
    private void deadline(){main.removeCallbacks(timeout);main.postDelayed(timeout,120000);}
    private void next(int id,ReadSession current){
        deadline();
        File file=VoiceDraft.file(ime);
        audio.execute(()->{
            if(id!=generation)return;
            try{
                if(current.reader==null)current.reader=new VoiceDraft.Reader(file);
                short[] pcm=current.reader.next();
                if(pcm==null){boolean incomplete=current.reader.incompleteTail;current.close();
                    main.post(()->{if(id==generation)insert(incomplete);});return;}
                SharedMemory memory=SharedMemory.create("satz-dictation",2*pcm.length);
                try{
                    ByteBuffer b=memory.mapReadWrite();
                    try{b.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm);}finally{SharedMemory.unmap(b);}
                    memory.setProtect(OsConstants.PROT_READ);
                    main.post(()->send(id,current,memory));
                }catch(Exception e){memory.close();throw e;}finally{Arrays.fill(pcm,(short)0);}
            }catch(Exception e){main.post(()->{if(id==generation)recover(str(R.string.kb_voice_unreadable));});}
        });
    }
    private void send(int id,ReadSession current,SharedMemory memory){
        try{
            if(id!=generation||backend==null)return;
            Message request=Message.obtain();request.arg1=id;
            request.replyTo=new Messenger(new Handler(Looper.getMainLooper(),m->{
                if(id!=generation||m.arg1!=id)return true;
                if(m.getData().getString("error")!=null){recognizerFailure(str(R.string.kb_voice_failed));return true;}
                ime.health.recognitionFailed=false;
                String part=m.getData().getString("text","").trim();
                if(!part.isEmpty()){if(recognized.length()>0)recognized.append(' ');recognized.append(part);}
                next(id,current);return true;
            }));
            request.getData().putParcelable("audio",memory);deadline();backend.send(request);
        }catch(RemoteException e){recognizerFailure(str(R.string.kb_voice_unavailable));}
        finally{memory.close();}
    }
    private void insert(boolean incomplete){
        if(recognized.length()==0){recover(str(R.string.kb_voice_no_speech));return;}
        if(!ime.active||!ime.dictationAllowed()||editor!=ime.getCurrentInputConnection()||!target.matches(DictationTarget.read(editor))){
            recover(str(R.string.kb_voice_moved));return;
        }
        String text=target.spaced(recognized.toString());
        state=State.VERIFYING;
        // Fail open: an unwritable marker must not block dictation, it only loses the retry warning.
        try{attempted().createNewFile();}catch(IOException|SecurityException ignored){}
        if(!ime.commitDictation(text)){recover(str(R.string.kb_voice_refused));return;}
        verifyInsertion(generation,text,incomplete,0);
    }
    private void verifyInsertion(int id,String text,boolean incomplete,int attempt){
        if(id!=generation)return;
        boolean atEnd=ime.active&&editor==ime.getCurrentInputConnection()&&ime.dictationAllowed()
            &&target.containsInsertion(DictationTarget.read(editor),text);
        CharSequence inserted=atEnd&&text.length()<=64000?editor.getTextBeforeCursor(text.length(),0):null;
        if(inserted!=null&&text.contentEquals(inserted)){
            discard();
            if(incomplete)notice(str(R.string.kb_voice_recovered_incomplete));
        }else if(attempt<4)main.postDelayed(()->verifyInsertion(id,text,incomplete,attempt+1),90);
        else recover(str(R.string.kb_voice_unverified));
    }
    private void recognizerFailure(String error){ime.health.recognitionFailed=true;recover(error);}
    private void recover(String error){
        reset();state=State.RECOVERY;render();notice(error);
    }
    private void reset(){
        generation++;stop=true;state=State.IDLE;main.removeCallbacks(timeout);
        if(connection!=null){ime.unbindService(connection);connection=null;}
        if(session!=null){ReadSession prior=session;audio.execute(prior::close);session=null;}
        editor=null;target=null;backend=null;trace=null;discardArmed=false;retryArmed=false;recognized.setLength(0);
    }
    // Focus changes preserve the recording and never authorize insertion into the next field.
    void leave(boolean redraw){
        if(!showing())return;
        reset();if(redraw){render();ime.predict();notice(str(R.string.kb_voice_saved_toast));}
    }
    private void discard(){
        reset();tape.clear();File saved=VoiceDraft.file(ime),marker=attempted();
        if(saved.exists()&&!saved.delete())notice(str(R.string.kb_voice_remove_failed));
        else if(marker.exists()&&!marker.delete())notice(str(R.string.kb_voice_check_stuck));
        render();if(ime.active)ime.predict();
    }
    private void requestDiscard(){
        if(state==State.RECOVERY||state==State.PROCESSING||SystemClock.elapsedRealtime()-started>15000){
            discardArmed=true;render();
        }else discard();
    }
    void draw(LinearLayout strip){
        trace=null;strip.setBackgroundColor(BLACK);
        strip.setGravity(Gravity.CENTER_VERTICAL);strip.setPadding(dp(ime,7),0,dp(ime,6),0); // 5 and 4 dp inside the keys' 2 dp side margin, which the strip now spans
        if(discardArmed){
            message(strip,str(R.string.kb_voice_discard_ask));control(strip,"Keep audio",str(R.string.kb_voice_keep),false,()->{discardArmed=false;render();});
            control(strip,"Discard recording",str(R.string.kb_voice_discard),true,this::discard);return;
        }
        if(retryArmed){
            message(strip,str(R.string.kb_voice_insert_ask));
            control(strip,"Cancel retry",str(R.string.kb_voice_back),false,()->{retryArmed=false;render();});
            control(strip,"Confirm retry",str(R.string.kb_voice_insert_again),false,()->{retryArmed=false;retrySaved();});return;
        }
        if(state==State.RECOVERY){
            boolean uncertain=mayBeInserted();
            message(strip,str(uncertain?R.string.kb_voice_check_field:R.string.kb_voice_saved));
            control(strip,"Cancel dictation","×",false,this::requestDiscard);
            control(strip,"Retry dictation here",str(R.string.kb_voice_retry),false,()->{
                if(mayBeInserted()){retryArmed=true;render();}else retrySaved();
            });return;
        }
        trace=new VoiceTrace(ime,tape,state==State.RECORDING,started);
        strip.addView(trace,new LinearLayout.LayoutParams(0,dp(ime,36),1));
        control(strip,"Cancel dictation","×",false,this::requestDiscard);
        if(state==State.RECORDING)control(strip,"Finish recording","■",true,this::finishRecording);
    }
    private void message(LinearLayout strip,String text){strip.addView(label(ime,text,14,INK),new LinearLayout.LayoutParams(0,-1,1));}
    private void control(LinearLayout bar,String name,String text,boolean primary,Runnable run){
        control(bar,name,text,primary).setOnClickListener(clicked->run.run());
    }
    /** A control of the dictation strip, black and white like its display: quiet ones dark, the one that ends or confirms light. */
    static View control(LinearLayout bar,String name,String text,boolean primary){
        Context c=bar.getContext();View v;
        if(name.equals("Finish recording")){
            v=new View(c){
                final android.graphics.Paint ink=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                protected void onDraw(android.graphics.Canvas canvas){
                    float x=getWidth()*.5f,y=getHeight()*.5f,r=dp(c,5),corner=dp(c,2.5f);
                    ink.setColor(VoiceTrace.FIELD);canvas.drawRoundRect(x-r,y-r,x+r,y+r,corner,corner,ink);
                }
                public CharSequence getAccessibilityClassName(){return android.widget.Button.class.getName();}
            };
        }else{
            v=label(c,text,text.length()>1?14:22,primary?VoiceTrace.FIELD:text.length()>1?INK:0xffc4c4ca);
            // A word stays on one line and shrinks instead (large system font, longer German words).
            if(text.length()>1){((TextView)v).setSingleLine(true);Board.fitText((TextView)v,14,10);}
        }
        KeyNames.name(v,name);
        v.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(primary?0x33000000:0x33ffffff),bg(primary?0xffe2e2e7:0xff222226,18,c),null));
        v.setClickable(true);v.setFocusable(true);
        // The cancel circle looks 36 dp wide and is touched on 48 dp: its side insets are the gap to its neighbours.
        boolean circle=!primary&&text.length()==1;
        v.setBackground(new android.graphics.drawable.InsetDrawable(v.getBackground(),circle?dp(c,6):0,dp(c,3),circle?dp(c,6):0,dp(c,3)));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(c,text.length()>2?78:48),-1);
        lp.leftMargin=circle?0:dp(c,6);bar.addView(v,lp);return v;
    }
}
