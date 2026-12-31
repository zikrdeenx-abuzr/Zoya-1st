package com.neuropilot.assistant;
import android.security.keystore.*;
import java.io.IOException;
import java.security.KeyStore;
import javax.crypto.*;

final class VaultKey {
    private VaultKey() {}
    static KeyStore keys()throws Exception{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);return ks;}
    static synchronized SecretKey get(String alias,boolean create)throws Exception{
        KeyStore ks=keys();if(ks.containsAlias(alias))return (SecretKey)ks.getKey(alias,null);
        if(!create)throw new IOException("Missing task key");
        KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).setRandomizedEncryptionRequired(true).build());return gen.generateKey();
    }
}
