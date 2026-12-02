package ink.satz;

import java.security.*;
import java.security.cert.Certificate;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.SecretKeySpec;

/** In-memory stand-in for the AndroidKeyStore provider, for desktop renders only. */
public final class FakeKeyStore extends Provider {
    static final Map<String,SecretKey> KEYS=new HashMap<>();
    public FakeKeyStore(){
        super("AndroidKeyStore",1.0,"render-only");
        put("KeyStore.AndroidKeyStore",Store.class.getName());
        put("KeyGenerator.AES",Gen.class.getName());
    }
    static void install(){if(Security.getProvider("AndroidKeyStore")==null)Security.addProvider(new FakeKeyStore());}
    public static final class Gen extends KeyGeneratorSpi {
        String alias="default";
        @Override protected void engineInit(SecureRandom random){}
        @Override protected void engineInit(java.security.spec.AlgorithmParameterSpec params,SecureRandom random){
            if(params instanceof android.security.keystore.KeyGenParameterSpec)alias=((android.security.keystore.KeyGenParameterSpec)params).getKeystoreAlias();
        }
        @Override protected void engineInit(int keysize,SecureRandom random){}
        @Override protected SecretKey engineGenerateKey(){
            byte[] raw=new byte[32];new SecureRandom().nextBytes(raw);SecretKey k=new SecretKeySpec(raw,"AES");KEYS.put(alias,k);return k;
        }
    }
    public static final class Store extends KeyStoreSpi {
        @Override public Key engineGetKey(String alias,char[] password){return KEYS.get(alias);}
        @Override public Certificate[] engineGetCertificateChain(String alias){return null;}
        @Override public Certificate engineGetCertificate(String alias){return null;}
        @Override public Date engineGetCreationDate(String alias){return new Date();}
        @Override public void engineSetKeyEntry(String alias,Key key,char[] password,Certificate[] chain){KEYS.put(alias,(SecretKey)key);}
        @Override public void engineSetKeyEntry(String alias,byte[] key,Certificate[] chain){}
        @Override public void engineSetCertificateEntry(String alias,Certificate cert){}
        @Override public void engineDeleteEntry(String alias){KEYS.remove(alias);}
        @Override public Enumeration<String> engineAliases(){return Collections.enumeration(KEYS.keySet());}
        @Override public boolean engineContainsAlias(String alias){return KEYS.containsKey(alias);}
        @Override public int engineSize(){return KEYS.size();}
        @Override public boolean engineIsKeyEntry(String alias){return KEYS.containsKey(alias);}
        @Override public boolean engineIsCertificateEntry(String alias){return false;}
        @Override public String engineGetCertificateAlias(Certificate cert){return null;}
        @Override public void engineStore(java.io.OutputStream stream,char[] password){}
        @Override public void engineLoad(java.io.InputStream stream,char[] password){}
    }
}
