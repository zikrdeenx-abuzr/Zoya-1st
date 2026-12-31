package com.neuropilot.assistant;

import android.content.Context;
import android.net.Uri;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

final class ZoyaBackupEngine {
    private ZoyaBackupEngine() {}

    static String exportEncryptedBackup(Context ctx, AbuzarVault vault, Uri destUri, String password) {
        if (destUri == null) return "Backup cancel ho gaya.";
        if (password == null || password.trim().length() < 4) {
            return "Backup ke liye kam se kam 4 characters ka password daalein.";
        }
        try {
            JSONObject payload = new JSONObject();
            payload.put("format", "zoyabak_v1");
            payload.put("exported_at", System.currentTimeMillis());
            payload.put("vault", vault.exportBackupJson());

            List<ZoyaInfiniteMemoryDb.MemRow> mems = ZoyaInfiniteMemoryDb.get(ctx).recent(true, 1000);
            JSONArray memArr = new JSONArray();
            for (ZoyaInfiniteMemoryDb.MemRow m : mems) {
                memArr.put(new JSONObject()
                    .put("category", m.category())
                    .put("content", m.content())
                    .put("importance", m.importance())
                    .put("owner_only", m.ownerOnly()));
            }
            payload.put("infinite_memories", memArr);

            byte[] salt = new byte[16];
            byte[] iv = new byte[12];
            SecureRandom rng = new SecureRandom();
            rng.nextBytes(salt);
            rng.nextBytes(iv);

            SecretKeySpec key = deriveKey(password.trim(), salt);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] enc = cipher.doFinal(payload.toString().getBytes(StandardCharsets.UTF_8));

            JSONObject wrapper = new JSONObject()
                .put("magic", "NEUROPILOT_ZOYA_BAK_V1")
                .put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                .put("data", Base64.encodeToString(enc, Base64.NO_WRAP));

            try (OutputStream out = ctx.getContentResolver().openOutputStream(destUri)) {
                if (out == null) return "Backup file write nahi ho paayi.";
                out.write(wrapper.toString().getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
            return "✅ AES-256 Encrypted Backup (.zoyabak) save ho gaya! (" + mems.size() + " Infinite Memories + saari Settings & API Keys safe hain)";
        } catch (Exception e) {
            return "Backup error: " + e.getMessage();
        }
    }

    static String restoreEncryptedBackup(Context ctx, AbuzarVault vault, Uri srcUri, String password) {
        if (srcUri == null) return "Restore cancel ho gaya.";
        if (password == null || password.trim().isEmpty()) {
            return "Restore ke liye wahi Backup Password daalein.";
        }
        try {
            ByteArrayOutputStream raw = new ByteArrayOutputStream();
            try (InputStream in = ctx.getContentResolver().openInputStream(srcUri)) {
                if (in == null) return "Backup file open nahi ho paayi.";
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    raw.write(buf, 0, n);
                    if (raw.size() > 8_000_000) return "Backup file bahut badi hai.";
                }
            }
            JSONObject wrapper = new JSONObject(raw.toString(StandardCharsets.UTF_8.name()));
            if (!"NEUROPILOT_ZOYA_BAK_V1".equals(wrapper.optString("magic", ""))) {
                return "Ye valid NeuroPilot Zoya (.zoyabak) backup file nahi hai.";
            }
            byte[] salt = Base64.decode(wrapper.getString("salt"), Base64.NO_WRAP);
            byte[] iv = Base64.decode(wrapper.getString("iv"), Base64.NO_WRAP);
            byte[] enc = Base64.decode(wrapper.getString("data"), Base64.NO_WRAP);

            SecretKeySpec key = deriveKey(password.trim(), salt);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
            String plain = new String(cipher.doFinal(enc), StandardCharsets.UTF_8);

            JSONObject payload = new JSONObject(plain);
            JSONObject vaultObj = payload.optJSONObject("vault");
            if (vaultObj != null) vault.importBackupJson(vaultObj);

            JSONArray memArr = payload.optJSONArray("infinite_memories");
            int restoredMems = 0;
            if (memArr != null) {
                ZoyaInfiniteMemoryDb db = ZoyaInfiniteMemoryDb.get(ctx);
                for (int i = 0; i < memArr.length(); i++) {
                    JSONObject m = memArr.optJSONObject(i);
                    if (m == null) continue;
                    String content = m.optString("content", "");
                    if (!content.isEmpty()) {
                        db.saveMemory(
                            m.optString("category", "Restored"),
                            content,
                            m.optInt("importance", 3),
                            m.optBoolean("owner_only", true)
                        );
                        restoredMems++;
                    }
                }
            }
            return "✅ Backup Restore Complete! Saari API Keys, Voices, Owner Profile, Security Questions aur " + restoredMems + " Infinite Memories wapas aa gayi hain.";
        } catch (javax.crypto.AEADBadTagException badPw) {
            return "🔒 Galat Backup Password! Sahi password daal kar dobara try karein.";
        } catch (Exception e) {
            return "Restore error: " + e.getMessage();
        }
    }

    private static SecretKeySpec deriveKey(String password, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 65536, 256);
        SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        byte[] keyBytes = skf.generateSecret(spec).getEncoded();
        return new SecretKeySpec(keyBytes, "AES");
    }
}
