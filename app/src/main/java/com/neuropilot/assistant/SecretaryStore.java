package com.neuropilot.assistant;
import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import com.neuropilot.core.SecretaryPolicy;
import com.neuropilot.core.MemoryCrypto;
import java.io.*;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** No network access; no plaintext file; key is scoped to this app. */
final class SecretaryStore {
    private static final String ALIAS="neuropilot.secretary.tasks.v1";
    private final AtomicFile file;
    SecretaryStore(Context c){file=new AtomicFile(new File(c.getNoBackupFilesDir(),"secretary-tasks.bin"));}
    private static final Object LOCK=new Object();
    List<SecretaryPolicy.Task> read()throws Exception{synchronized(LOCK){return readLocked();}}
    void write(List<SecretaryPolicy.Task> entries)throws Exception{synchronized(LOCK){writeLocked(entries);}}
    void erase()throws Exception{synchronized(LOCK){eraseLocked();}}
    private List<SecretaryPolicy.Task> readLocked()throws Exception{
        byte[] encrypted;try(FileInputStream in=file.openRead()){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(out.size()+n>MemoryCrypto.MAX_ENVELOPE)throw new IOException("Task file too large");out.write(buf,0,n);}encrypted=out.toByteArray();}catch(FileNotFoundException e){if(file.getBaseFile().exists()||new File(file.getBaseFile()+".bak").exists()||new File(file.getBaseFile()+".new").exists())throw e;return List.of();}
        byte[] plain=MemoryCrypto.decrypt(VaultKey.get(ALIAS,false),encrypted);try{return SecretaryPolicy.decode(plain);}finally{Arrays.fill(plain,(byte)0);}
    }
    private void writeLocked(List<SecretaryPolicy.Task> entries)throws Exception{
        byte[] plain=SecretaryPolicy.encode(entries),encrypted;try{encrypted=MemoryCrypto.encrypt(VaultKey.get(ALIAS,true),plain);}finally{Arrays.fill(plain,(byte)0);}
        FileOutputStream out=file.startWrite();try{out.write(encrypted);out.getFD().sync();file.finishWrite(out);}catch(Exception e){file.failWrite(out);throw e;}
        if(!Arrays.equals(encrypted,file.readFully()))throw new IOException("Write verification failed");
    }
    private void eraseLocked()throws Exception{VaultKey.keys().deleteEntry(ALIAS);file.delete();if(file.getBaseFile().exists()||new File(file.getBaseFile()+".bak").exists()||new File(file.getBaseFile()+".new").exists())throw new IOException("Encrypted file remains");}
}
