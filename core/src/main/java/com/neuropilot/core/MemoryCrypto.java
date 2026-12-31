package com.neuropilot.core;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.nio.charset.StandardCharsets;

/** AES-GCM envelope; provider-generated nonce, authenticated version marker. */
public final class MemoryCrypto {
    private static final byte[] HEADER="NPM1".getBytes(StandardCharsets.US_ASCII);
    public static final int MAX_ENVELOPE=MemoryPolicy.MAX_BYTES+32;
    private MemoryCrypto(){}
    public static byte[] encrypt(SecretKey key,byte[] data)throws GeneralSecurityException{
        if(data==null||data.length>MemoryPolicy.MAX_BYTES)throw new GeneralSecurityException("Invalid memory size");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key);c.updateAAD(HEADER);byte[] iv=c.getIV(), body=c.doFinal(data);
        if(iv.length!=12||body.length!=data.length+16)throw new GeneralSecurityException("Unexpected provider format");
        byte[] out=new byte[16+body.length];System.arraycopy(HEADER,0,out,0,4);System.arraycopy(iv,0,out,4,12);System.arraycopy(body,0,out,16,body.length);return out;
    }
    public static byte[] decrypt(SecretKey key,byte[] data)throws GeneralSecurityException{
        if(data==null||data.length<32||data.length>MAX_ENVELOPE||!Arrays.equals(HEADER,Arrays.copyOf(data,4)))throw new GeneralSecurityException("Invalid envelope");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,data,4,12));c.updateAAD(HEADER);return c.doFinal(data,16,data.length-16);
    }
}
