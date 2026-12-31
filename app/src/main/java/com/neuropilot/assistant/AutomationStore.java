package com.neuropilot.assistant;
import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import com.neuropilot.core.AutomationPolicy;
import com.neuropilot.core.MemoryCrypto;
import java.io.*;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** No network access; no plaintext file; key is scoped to this app. */
final class AutomationStore {
    private static final String ALIAS="neuropilot.automation.v1";
    private final AtomicFile file;
    AutomationStore(Context c){file=new AtomicFile(new File(c.getNoBackupFilesDir(),"automation.bin"));}
    private KeyStore keys()throws Exception{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);return ks;}
    private SecretKey key(boolean create)throws Exception{
        KeyStore ks=keys();if(ks.containsAlias(ALIAS))return (SecretKey)ks.getKey(ALIAS,null);
        if(!create)throw new IOException("Missing automation key");
        KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).setRandomizedEncryptionRequired(true).build());return gen.generateKey();
    }
    AutomationPolicy.Vault read()throws Exception{
        byte[] encrypted;try(FileInputStream in=file.openRead()){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(out.size()+n>MemoryCrypto.MAX_ENVELOPE)throw new IOException("Automation file too large");out.write(buf,0,n);}encrypted=out.toByteArray();}catch(FileNotFoundException e){if(file.getBaseFile().exists()||new File(file.getBaseFile()+".bak").exists()||new File(file.getBaseFile()+".new").exists())throw e;return AutomationPolicy.Vault.empty();}
        byte[] plain=MemoryCrypto.decrypt(key(false),encrypted);try{return AutomationPolicy.decode(plain);}finally{Arrays.fill(plain,(byte)0);}
    }
    void write(AutomationPolicy.Vault entries)throws Exception{
        byte[] plain=AutomationPolicy.encode(entries),encrypted;try{encrypted=MemoryCrypto.encrypt(key(true),plain);}finally{Arrays.fill(plain,(byte)0);}
        FileOutputStream out=file.startWrite();try{out.write(encrypted);out.getFD().sync();file.finishWrite(out);}catch(Exception e){file.failWrite(out);throw e;}
        if(!Arrays.equals(encrypted,file.readFully()))throw new IOException("Write verification failed");
    }
    void erase()throws Exception{keys().deleteEntry(ALIAS);file.delete();if(file.getBaseFile().exists()||new File(file.getBaseFile()+".bak").exists()||new File(file.getBaseFile()+".new").exists())throw new IOException("Encrypted file remains");}
}
