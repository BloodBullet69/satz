package ink.satz;

import android.content.Context;
import java.io.*;
import java.nio.*;
import java.nio.file.Files;
import java.security.*;
import java.util.Arrays;
import org.json.JSONObject;
import static ink.satz.AppChecks.require;

final class DraftChecks {
    static JSONObject tenMinutes(Context app)throws Exception{
        File file=File.createTempFile("voice-qa-", ".draft",app.getCacheDir());
        if(!file.delete())throw new IOException("Unable to reserve test path");
        try{
            MessageDigest expected=MessageDigest.getInstance("SHA-256");
            short[] block=new short[1600];byte[] bytes=new byte[3200];
            java.util.Random sequence=new java.util.Random(5004);
            try(VoiceDraft.Writer writer=new VoiceDraft.Writer(file)){
                writer.prepare();
                for(int n=0;n<6000;n++){
                    sequence.nextBytes(bytes);expected.update(bytes);
                    ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(block);
                    writer.append(block,block.length);
                }
            }
            byte[] digest=expected.digest();
            try(VoiceDraft.Writer unused=new VoiceDraft.Writer(file)){throw new AssertionError("Overwrote an existing draft");}
            catch(IOException refused){}
            int segments=0;
            for(int pass=0;pass<2;pass++){
                if(pass==1)try(FileOutputStream interrupted=new FileOutputStream(file,true)){interrupted.write(new byte[]{0,0});}
                MessageDigest actual=MessageDigest.getInstance("SHA-256");int count=0;segments=0;
                try(VoiceDraft.Reader reader=new VoiceDraft.Reader(file)){
                    short[] segment;
                    while((segment=reader.next())!=null){
                        require(segment.length<=16*VoiceDraft.RATE,"segment capacity");
                        ByteBuffer raw=ByteBuffer.allocate(2*segment.length).order(ByteOrder.LITTLE_ENDIAN);
                        raw.asShortBuffer().put(segment);actual.update(raw.array());count+=segment.length;segments++;
                    }
                    require(reader.incompleteTail==(pass==1),"incomplete final frame detection");
                }
                require(count==600*VoiceDraft.RATE&&Arrays.equals(actual.digest(),digest),"ten minutes recovered sample for sample");
            }
            try(RandomAccessFile damage=new RandomAccessFile(file,"rw")){damage.seek(20);int b=damage.read();damage.seek(20);damage.write(b^1);}
            try(VoiceDraft.Reader reader=new VoiceDraft.Reader(file)){reader.next();throw new AssertionError("Modified frame accepted");}
            catch(javax.crypto.AEADBadTagException rejected){}
            return new JSONObject().put("seconds",600).put("decoded_audio_segments",segments).put("two_reads_exact",true)
                .put("interrupted_tail_detected",true).put("existing_draft_protected",true).put("modified_frame_rejected",true);
        }finally{if(!file.delete())throw new IOException("Cannot remove test draft");}
    }
    static JSONObject seed(Context fixture,Context app)throws Exception{
        File file=VoiceDraft.file(app);
        // A marker left by an aborted earlier retry run would turn the first retry into a confirmation.
        File marker=new File(app.getNoBackupFilesDir(),"voice-draft.v1.inserting");
        if(marker.exists()&&!marker.delete())throw new IOException("Cannot remove insertion marker");
        try(VoiceDraft.Writer writer=new VoiceDraft.Writer(file)){
            for(String lang:new String[]{"de","en"}){
                try(InputStream input=fixture.getAssets().open("voice-"+lang+".pcm");ByteArrayOutputStream data=new ByteArrayOutputStream()){
                    byte[] buf=new byte[4096];int read;while((read=input.read(buf))!=-1)data.write(buf,0,read);
                    byte[] pcm=data.toByteArray();short[] samples=new short[pcm.length/2];
                    ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples);writer.append(samples,samples.length);
                    if(lang.equals("de"))writer.append(new short[14*VoiceDraft.RATE],14*VoiceDraft.RATE);
                }
            }
        }
        return new JSONObject().put("public_audio_saved",file.length()>0);
    }
}
