package com.neuropilot.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import com.neuropilot.core.AuditPolicy;
import com.neuropilot.core.MemoryCrypto;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Replaces legacy plaintext and its ciphertext in one preferences transaction. */
final class AuditStore {
    private static final String ALIAS="neuropilot.audit.v2";
    private AuditStore() {}
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("security_history_v1",Context.MODE_PRIVATE);
    }
    private static void save(Context c,List<AuditPolicy.Entry> entries) throws Exception {
        byte[] bytes=AuditPolicy.encode(entries).getBytes(StandardCharsets.UTF_8);
        String encoded=Base64.encodeToString(MemoryCrypto.encrypt(VaultKey.get(ALIAS,true),bytes),Base64.NO_WRAP);
        if(!prefs(c).edit().putString("sealed",encoded).remove("events").commit())
            throw new IllegalStateException("History write failed");
    }
    static synchronized List<AuditPolicy.Entry> read(Context c) {
        try {
            String sealed=prefs(c).getString("sealed",null);
            if(sealed!=null){
                if(sealed.length()>12000)throw new IllegalStateException();
                byte[] plain=MemoryCrypto.decrypt(VaultKey.get(ALIAS,false),Base64.decode(sealed,Base64.NO_WRAP));
                return AuditPolicy.decode(new String(plain,StandardCharsets.UTF_8));
            }
            String raw=prefs(c).getString("events",null);
            if(raw==null)return List.of();
            var entries=AuditPolicy.decode(raw);
            save(c,entries);
            return entries;
        } catch(Exception e){throw new IllegalStateException("History unavailable",e);}
    }
    static synchronized boolean record(Context c,AuditPolicy.Event event) {
        try {save(c,AuditPolicy.append(read(c),new AuditPolicy.Entry(System.currentTimeMillis(),event)));return true;}
        catch(Exception e){return false;}
    }
    static synchronized boolean clear(Context c) {
        try {return prefs(c).edit().remove("sealed").remove("events").commit();}
        catch(RuntimeException e){return false;}
    }
}
