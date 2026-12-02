package ink.satz;

import android.content.Context;
import java.io.*;
import java.nio.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** One private, retryable recording. Each two-second frame authenticates independently. */
final class VoiceDraft {
    static final int RATE=16000, FRAME=2*RATE;
    private static final String ALIAS="ink.satz.voice.draft.v1";
    static File file(Context context){return new File(context.getNoBackupFilesDir(),"voice-draft.v1");}
    private static byte[] aad(int sequence){return ByteBuffer.allocate(4).putInt(sequence).array();}
    static final class Writer implements AutoCloseable {
        private final FileOutputStream stream;
        private final DataOutputStream output;
        private final byte[] frame=new byte[FRAME*2];
        private int size,sequence;
        private javax.crypto.SecretKey key;
        Writer(File file)throws IOException{
            if(!file.createNewFile())throw new IOException("A draft already exists");
            stream=new FileOutputStream(file);output=new DataOutputStream(stream);
        }
        void prepare()throws Exception{key=Vault.key(ALIAS);}
        void append(short[] samples,int count)throws Exception{
            for(int i=0;i<count;i++){
                short s=samples[i];frame[size++]=(byte)s;frame[size++]=(byte)(s>>>8);
                if(size==frame.length)checkpoint();
            }
        }
        private void checkpoint()throws Exception{
            if(size==0)return;
            if(key==null)key=Vault.key(ALIAS);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,key);cipher.updateAAD(aad(sequence));
            byte[] encrypted=cipher.doFinal(frame,0,size);
            // A failed append can leave a partial trailing frame. Never append past it.
            int previous=size;size=0;
            try{
                ByteArrayOutputStream bytes=new ByteArrayOutputStream(encrypted.length+16);
                DataOutputStream record=new DataOutputStream(bytes);
                record.writeInt(encrypted.length);record.write(cipher.getIV());record.write(encrypted);
                bytes.writeTo(output);stream.getFD().sync();sequence++;
            }finally{Arrays.fill(frame,0,previous,(byte)0);}
        }
        public void close()throws IOException{
            try{checkpoint();}catch(Exception e){throw new IOException("Saving dictation",e);}
            finally{try{output.close();}finally{Arrays.fill(frame,(byte)0);}}
        }
    }

    static final class Reader implements AutoCloseable {
        private final DataInputStream input;
        private final javax.crypto.SecretKey key;
        private final short[] window=new short[16*RATE];
        private int sequence,buffered,position;
        private short[] frame=new short[0];
        private boolean eof;
        boolean incompleteTail;
        Reader(File file)throws Exception{
            key=Vault.key(ALIAS);input=new DataInputStream(new BufferedInputStream(new FileInputStream(file)));
        }
        private boolean readFrame()throws Exception{
            int first=input.read();if(first<0)return false;
            try{
                int length=(first<<24)|(input.readUnsignedByte()<<16)|(input.readUnsignedByte()<<8)|input.readUnsignedByte();
                if(length<18||length>FRAME*2+16||(length&1)!=0)throw new IOException("Invalid voice frame");
                byte[] iv=new byte[12],encrypted=new byte[length];input.readFully(iv);input.readFully(encrypted);
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,iv));cipher.updateAAD(aad(sequence++));
                byte[] bytes=cipher.doFinal(encrypted);frame=new short[bytes.length/2];
                ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(frame);
                Arrays.fill(bytes,(byte)0);position=0;return true;
            }catch(EOFException interrupted){incompleteTail=true;return false;}
        }
        short[] next()throws Exception{
            while(buffered<window.length&&!eof){
                if(position==frame.length&&!readFrame()){eof=true;break;}
                int n=Math.min(frame.length-position,window.length-buffered);
                System.arraycopy(frame,position,window,buffered,n);position+=n;buffered+=n;
            }
            if(buffered==0)return null;
            int n=buffered;
            if(n==window.length){
                long lowest=Long.MAX_VALUE;
                for(int i=12*RATE;i+320<=buffered;i+=320){
                    long energy=0;for(int j=i;j<i+320;j++)energy+=Math.abs((int)window[j]);
                    if(energy<=lowest){lowest=energy;n=i+160;}
                }
            }
            short[] segment=Arrays.copyOf(window,n);
            System.arraycopy(window,n,window,0,buffered-n);buffered-=n;return segment;
        }
        public void close()throws IOException{Arrays.fill(window,(short)0);Arrays.fill(frame,(short)0);input.close();}
    }
}
