package com.neuropilot.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONArray;
import org.json.JSONObject;

final class AbuzarVault {
    private static final String ALIAS = "neuropilot_abuzar_v4_key";
    private static final String DEFAULT_TTS_STYLE = "Warm, deeply empathetic, clear and friendly";
    private static volatile SecretKey cachedKey;
    private static final ConcurrentHashMap<String, String> DEC_CACHE = new ConcurrentHashMap<>();
    private static volatile String cachedFaceRaw = "";
    private static volatile float[] cachedFaceVec;
    private final Context ctx;
    private final SharedPreferences prefs;

    AbuzarVault(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = this.ctx.getSharedPreferences("neuropilot_abuzar_vault_v4", Context.MODE_PRIVATE);
    }

    private static SecretKey resolveKey(boolean create) throws Exception {
        SecretKey k = cachedKey;
        if (k != null) return k;
        k = VaultKey.get(ALIAS, create);
        cachedKey = k;
        return k;
    }

    private String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) return "";
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, resolveKey(true));
            byte[] iv = c.getIV();
            byte[] enc = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            String out = Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(enc, Base64.NO_WRAP);
            if (DEC_CACHE.size() > 160) DEC_CACHE.clear();
            DEC_CACHE.put(out, plain);
            return out;
        } catch (Exception e) {
            cachedKey = null;
            return "";
        }
    }

    private String decrypt(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String hit = DEC_CACHE.get(raw);
        if (hit != null) return hit;
        try {
            String[] parts = raw.split(":");
            if (parts.length != 2) return "";
            byte[] iv = Base64.decode(parts[0], Base64.NO_WRAP);
            byte[] enc = Base64.decode(parts[1], Base64.NO_WRAP);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, resolveKey(false), new GCMParameterSpec(128, iv));
            String plain = new String(c.doFinal(enc), StandardCharsets.UTF_8);
            if (DEC_CACHE.size() > 160) DEC_CACHE.clear();
            DEC_CACHE.put(raw, plain);
            return plain;
        } catch (Exception e) {
            cachedKey = null;
            return "";
        }
    }

    String apiKey() { return decrypt(prefs.getString("k_enc", "")); }
    void setApiKey(String v) { prefs.edit().putString("k_enc", encrypt(v == null ? "" : v.trim())).apply(); }

    String bossName() {
        String b = prefs.getString("boss_name_v76", "");
        if (b == null || b.isBlank()) {
            String legacy = prefs.getString("boss_name", "");
            if (legacy != null && !legacy.isBlank() && !"Boss".equalsIgnoreCase(legacy.trim())) {
                return legacy.trim();
            }
            return "Mohammad Faheem";
        }
        return b.trim();
    }
    void setBossName(String v) {
        String clean = (v == null || v.isBlank()) ? "Mohammad Faheem" : v.trim();
        prefs.edit().putString("boss_name_v76", clean).putString("boss_name", clean).apply();
    }

    int strictness() { return Math.max(0, Math.min(10, prefs.getInt("voice_strict_v84", 5))); }
    void setStrictness(int v) { prefs.edit().putInt("voice_strict_v84", Math.max(0, Math.min(10, v))).apply(); }

    boolean isGuestPermissionActive() {
        return System.currentTimeMillis() < prefs.getLong("guest_perm_until_v76", 0L);
    }

    int guestPermissionRemainingMin() {
        long rem = prefs.getLong("guest_perm_until_v76", 0L) - System.currentTimeMillis();
        if (rem <= 0L) return 0;
        return (int) Math.max(1L, (rem + 59999L) / 60000L);
    }

    void grantGuestPermissionMinutes(int minutes) {
        int m = Math.max(1, Math.min(60, minutes));
        prefs.edit().putLong("guest_perm_until_v76", System.currentTimeMillis() + m * 60_000L).apply();
    }

    void revokeGuestPermission() {
        prefs.edit().putLong("guest_perm_until_v76", 0L).apply();
    }

    boolean autoStart() { return prefs.getBoolean("auto_start", false); }
    void setAutoStart(boolean v) { prefs.edit().putBoolean("auto_start", v).apply(); }

    boolean hasVoicePrint() { return !prefs.getString("bio_voice_v78_enc", "").isEmpty() || !prefs.getString("voice_enc", "").isEmpty(); }
    boolean hasFrequencyProfile() { return !prefs.getString("bio_voice_v78_enc", "").isEmpty() && !prefs.getString("freq_meta_v78_enc", "").isEmpty(); }

    float[] voicePrint() {
        String raw = decrypt(prefs.getString("voice_enc", ""));
        if (raw.isBlank()) return null;
        String[] parts = raw.split(",");
        float[] out = new float[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) out[i] = Float.parseFloat(parts[i]);
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    void saveVoicePrint(float[] vec) {
        if (vec == null || vec.length == 0) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < vec.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(vec[i]);
        }
        prefs.edit().putString("voice_enc", encrypt(sb.toString())).apply();
    }

    float[] acousticPrint() {
        String raw = decrypt(prefs.getString("ac_voice_enc", ""));
        if (raw.isBlank()) return null;
        String[] parts = raw.split(",");
        float[] out = new float[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) out[i] = Float.parseFloat(parts[i]);
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    void saveAcousticPrint(float[] vec) {
        if (vec == null || vec.length == 0) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < vec.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(vec[i]);
        }
        prefs.edit().putString("ac_voice_enc", encrypt(sb.toString())).apply();
    }

    float[] bioPrint() {
        String raw = decrypt(prefs.getString("bio_voice_v78_enc", ""));
        if (raw.isBlank()) return null;
        String[] parts = raw.split(",");
        float[] out = new float[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) out[i] = Float.parseFloat(parts[i]);
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    List<float[]> bioSamples() {
        List<float[]> out = new ArrayList<>();
        String raw = decrypt(prefs.getString("bio_samples_v84_enc", ""));
        if (raw.isBlank()) return out;
        String[] rows = raw.split(";");
        for (String row : rows) {
            if (row == null || row.isBlank()) continue;
            String[] parts = row.split(",");
            float[] vec = new float[parts.length];
            try {
                for (int i = 0; i < parts.length; i++) vec[i] = Float.parseFloat(parts[i]);
                out.add(vec);
            } catch (Exception ignored) {}
        }
        return out;
    }

    void saveBioSamples(List<float[]> list) {
        if (list == null || list.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < list.size(); r++) {
            float[] vec = list.get(r);
            if (vec == null || vec.length == 0) continue;
            if (sb.length() > 0) sb.append(';');
            for (int i = 0; i < vec.length; i++) {
                if (i > 0) sb.append(',');
                sb.append(vec[i]);
            }
        }
        prefs.edit().putString("bio_samples_v84_enc", encrypt(sb.toString())).apply();
    }

    List<float[]> spkSamples() {
        List<float[]> out = new ArrayList<>();
        String raw = decrypt(prefs.getString("spk_samples_v90_enc", ""));
        if (raw.isBlank()) return out;
        String[] rows = raw.split(";");
        for (String row : rows) {
            if (row == null || row.isBlank()) continue;
            String[] parts = row.split(",");
            float[] vec = new float[parts.length];
            try {
                for (int i = 0; i < parts.length; i++) vec[i] = Float.parseFloat(parts[i]);
                out.add(vec);
            } catch (Exception ignored) {}
        }
        return out;
    }

    void saveSpkSamples(List<float[]> list) {
        if (list == null || list.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < list.size(); r++) {
            float[] vec = list.get(r);
            if (vec == null || vec.length == 0) continue;
            if (sb.length() > 0) sb.append(';');
            for (int i = 0; i < vec.length; i++) {
                if (i > 0) sb.append(',');
                sb.append(vec[i]);
            }
        }
        prefs.edit().putString("spk_samples_v90_enc", encrypt(sb.toString())).apply();
    }

    boolean liveVoiceLockInPrivate() { return prefs.getBoolean("live_vlock_priv_v90", true); }
    boolean fingerprintLockEnabled() { return prefs.getBoolean("fp_lock_v91", true); }
    void setFingerprintLockEnabled(boolean v) { prefs.edit().putBoolean("fp_lock_v91", v).apply(); }

    boolean geminiOnlyVoice() { return prefs.getBoolean("gemini_only_voice_v91", true); }
    void setGeminiOnlyVoice(boolean v) { prefs.edit().putBoolean("gemini_only_voice_v91", v).apply(); }

    String assistantGender() { return prefs.getString("assist_gender_v91", "female"); }
    void setAssistantGender(String v) { prefs.edit().putString("assist_gender_v91", "male".equalsIgnoreCase(v) ? "male" : "female").apply(); }

    String activePersona() { return prefs.getString("active_persona_v92", "zoya"); }
    void setActivePersona(String v) { prefs.edit().putString("active_persona_v92", ZoyaPersonaEngine.normalizeId(v)).apply(); }
    String activePersonaName() { return ZoyaPersonaEngine.byId(activePersona()).name(); }

    String elevenLabsKey() { return decrypt(prefs.getString("el_key_enc_v93", "")); }
    void setElevenLabsKey(String v) { prefs.edit().putString("el_key_enc_v93", encrypt(v == null ? "" : v.trim())).apply(); }

    String voiceProvider() { return ZoyaMultiTtsEngine.normalizeProvider(prefs.getString("voice_provider_v93", "gemini")); }
    void setVoiceProvider(String v) {
        prefs.edit().putString("voice_provider_v93", ZoyaMultiTtsEngine.normalizeProvider(v)).apply();
    }
    boolean isElevenLabsSelected() { return ZoyaMultiTtsEngine.PROV_ELEVENLABS.equalsIgnoreCase(voiceProvider()); }
    boolean isElevenLabsActive() {
        return ZoyaPersonaEngine.allowsElevenLabs(activePersona()) && isElevenLabsSelected() && !elevenLabsKey().isBlank();
    }
    boolean isExternalTtsActive() {
        String p = voiceProvider();
        if (ZoyaMultiTtsEngine.PROV_GEMINI.equals(p)) return false;
        if (ZoyaMultiTtsEngine.PROV_ELEVENLABS.equals(p)) return isElevenLabsActive();
        return ZoyaMultiTtsEngine.hasKeyForProvider(this, p);
    }
    String activeVoiceProviderLabel() { return ZoyaMultiTtsEngine.displayLabel(voiceProvider(), this); }

    boolean voiceAutoFailover() { return prefs.getBoolean("voice_auto_failover_v1565", true); }
    void setVoiceAutoFailover(boolean on) { prefs.edit().putBoolean("voice_auto_failover_v1565", on).apply(); }

    String mayaApiKey() { return decrypt(prefs.getString("maya_key_enc_v1566", "")); }
    void setMayaApiKey(String v) { prefs.edit().putString("maya_key_enc_v1566", encrypt(v == null ? "" : v.trim())).apply(); }
    String mayaVoice() { return ZoyaMultiTtsEngine.normalizeMayaVoice(prefs.getString("maya_voice_v1566", ZoyaMultiTtsEngine.DEFAULT_MAYA_VOICE)); }
    void setMayaVoice(String v) { prefs.edit().putString("maya_voice_v1566", ZoyaMultiTtsEngine.normalizeMayaVoice(v)).apply(); }
    String mayaModel() { return ZoyaMultiTtsEngine.normalizeMayaModel(prefs.getString("maya_model_v1566", ZoyaMultiTtsEngine.DEFAULT_MAYA_MODEL)); }
    void setMayaModel(String v) { prefs.edit().putString("maya_model_v1566", ZoyaMultiTtsEngine.normalizeMayaModel(v)).apply(); }

    String sarvamApiKey() { return decrypt(prefs.getString("sarvam_key_enc_v1565", "")); }
    void setSarvamApiKey(String v) { prefs.edit().putString("sarvam_key_enc_v1565", encrypt(v == null ? "" : v.trim())).apply(); }
    String sarvamVoice() { return prefs.getString("sarvam_voice_v1565", ZoyaMultiTtsEngine.DEFAULT_SARVAM_VOICE); }
    void setSarvamVoice(String v) { prefs.edit().putString("sarvam_voice_v1565", (v == null || v.isBlank()) ? ZoyaMultiTtsEngine.DEFAULT_SARVAM_VOICE : v.trim()).apply(); }

    String cartesiaApiKey() { return decrypt(prefs.getString("cartesia_key_enc_v1565", "")); }
    void setCartesiaApiKey(String v) { prefs.edit().putString("cartesia_key_enc_v1565", encrypt(v == null ? "" : v.trim())).apply(); }
    String cartesiaVoiceId() { return prefs.getString("cartesia_voice_v1565", ZoyaMultiTtsEngine.DEFAULT_CARTESIA_VOICE); }
    void setCartesiaVoiceId(String v) { prefs.edit().putString("cartesia_voice_v1565", (v == null || v.isBlank()) ? ZoyaMultiTtsEngine.DEFAULT_CARTESIA_VOICE : v.trim()).apply(); }

    String azureTtsKey() { return decrypt(prefs.getString("azure_tts_key_enc_v1565", "")); }
    void setAzureTtsKey(String v) { prefs.edit().putString("azure_tts_key_enc_v1565", encrypt(v == null ? "" : v.trim())).apply(); }
    String azureTtsRegion() { return prefs.getString("azure_tts_region_v1565", ZoyaMultiTtsEngine.DEFAULT_AZURE_REGION); }
    void setAzureTtsRegion(String v) { prefs.edit().putString("azure_tts_region_v1565", (v == null || v.isBlank()) ? ZoyaMultiTtsEngine.DEFAULT_AZURE_REGION : v.trim().toLowerCase(java.util.Locale.ROOT)).apply(); }
    String azureTtsVoice() { return prefs.getString("azure_tts_voice_v1565", ZoyaMultiTtsEngine.DEFAULT_AZURE_VOICE); }
    void setAzureTtsVoice(String v) { prefs.edit().putString("azure_tts_voice_v1565", (v == null || v.isBlank()) ? ZoyaMultiTtsEngine.DEFAULT_AZURE_VOICE : v.trim()).apply(); }

    String gcloudTtsKey() { return decrypt(prefs.getString("gcloud_tts_key_enc_v1565", "")); }
    void setGcloudTtsKey(String v) { prefs.edit().putString("gcloud_tts_key_enc_v1565", encrypt(v == null ? "" : v.trim())).apply(); }
    String gcloudTtsVoice() { return prefs.getString("gcloud_tts_voice_v1565", ZoyaMultiTtsEngine.DEFAULT_GCLOUD_VOICE); }
    void setGcloudTtsVoice(String v) { prefs.edit().putString("gcloud_tts_voice_v1565", (v == null || v.isBlank()) ? ZoyaMultiTtsEngine.DEFAULT_GCLOUD_VOICE : v.trim()).apply(); }

    String elevenLabsVoiceId() { return prefs.getString("el_voice_id_v98", ZoyaElevenLabsEngine.DEFAULT_VOICE_ID); }
    void setElevenLabsVoiceId(String v) {
        String clean = (v == null || v.isBlank()) ? ZoyaElevenLabsEngine.DEFAULT_VOICE_ID : v.trim();
        prefs.edit().putString("el_voice_id_v98", clean).apply();
    }

    String elevenLabsVoiceName() { return prefs.getString("el_voice_name_v98", ZoyaElevenLabsEngine.DEFAULT_VOICE_NAME); }
    void setElevenLabsVoiceName(String v) {
        String clean = (v == null || v.isBlank()) ? ZoyaElevenLabsEngine.DEFAULT_VOICE_NAME : v.trim();
        prefs.edit().putString("el_voice_name_v98", clean).apply();
    }

    String elevenLabsModel() { return prefs.getString("el_model_v93", "eleven_multilingual_v2"); }
    void setElevenLabsModel(String v) { prefs.edit().putString("el_model_v93", (v == null || v.isBlank()) ? "eleven_multilingual_v2" : v.trim()).apply(); }

    String youtubeApiKey() { return decrypt(prefs.getString("yt_api_key_enc_v97", "")); }
    void setYoutubeApiKey(String v) { prefs.edit().putString("yt_api_key_enc_v97", encrypt(v == null ? "" : v.trim())).apply(); }

    String youtubeChannelHandle() { return decrypt(prefs.getString("yt_channel_enc_v97", "")); }
    void setYoutubeChannelHandle(String v) { prefs.edit().putString("yt_channel_enc_v97", encrypt(v == null ? "" : v.trim())).apply(); }

    String geminiBackupKey() { return decrypt(prefs.getString("gem_key2_enc_v100", "")); }
    void setGeminiBackupKey(String v) { prefs.edit().putString("gem_key2_enc_v100", encrypt(v == null ? "" : v.trim())).apply(); }

    String openAiKey() { return decrypt(prefs.getString("openai_key_enc_v174", "")); }
    void setOpenAiKey(String v) { prefs.edit().putString("openai_key_enc_v174", encrypt(v == null ? "" : v.trim())).apply(); }

    String xaiGrokKey() { return decrypt(prefs.getString("xai_grok_key_enc_v174", "")); }
    void setXaiGrokKey(String v) { prefs.edit().putString("xai_grok_key_enc_v174", encrypt(v == null ? "" : v.trim())).apply(); }

    String groqKey() { return decrypt(prefs.getString("groq_key_enc_v100", "")); }
    void setGroqKey(String v) { prefs.edit().putString("groq_key_enc_v100", encrypt(v == null ? "" : v.trim())).apply(); }

    String deepseekKey() { return decrypt(prefs.getString("ds_key_enc_v100", "")); }
    void setDeepseekKey(String v) { prefs.edit().putString("ds_key_enc_v100", encrypt(v == null ? "" : v.trim())).apply(); }

    String openRouterKey() { return decrypt(prefs.getString("or_key_enc_v100", "")); }
    void setOpenRouterKey(String v) { prefs.edit().putString("or_key_enc_v100", encrypt(v == null ? "" : v.trim())).apply(); }

    String brainMode() { return prefs.getString("brain_mode_v100", "auto"); }
    void setBrainMode(String v) {
        String c = (v == null || v.isBlank()) ? "auto" : v.trim().toLowerCase(java.util.Locale.ROOT);
        prefs.edit().putString("brain_mode_v100", c).apply();
    }

    boolean proactiveRadarEnabled() { return prefs.getBoolean("proactive_radar_v149", false); }
    void setProactiveRadarEnabled(boolean v) { prefs.edit().putBoolean("proactive_radar_v149", v).apply(); }

    String pcBridgeUrl() { return decrypt(prefs.getString("pc_bridge_url_enc_v105", "")); }
    void setPcBridgeUrl(String v) { prefs.edit().putString("pc_bridge_url_enc_v105", encrypt(v == null ? "" : v.trim())).apply(); }

    String pcBridgeToken() { return decrypt(prefs.getString("pc_bridge_tok_enc_v105", "")); }
    void setPcBridgeToken(String v) { prefs.edit().putString("pc_bridge_tok_enc_v105", encrypt(v == null ? "" : v.trim())).apply(); }

    boolean researchModeActive() { return prefs.getBoolean("research_mode_v107", false); }
    void setResearchModeActive(boolean v) { prefs.edit().putBoolean("research_mode_v107", v).apply(); }

    String lastResearchTopic() { return decrypt(prefs.getString("last_res_topic_v107", "")); }
    void setLastResearchTopic(String v) { prefs.edit().putString("last_res_topic_v107", encrypt(v == null ? "" : v.trim())).apply(); }

    String lastResearchReport() { return decrypt(prefs.getString("last_res_report_v107", "")); }
    void setLastResearchReport(String v) { prefs.edit().putString("last_res_report_v107", encrypt(v == null ? "" : v.trim())).apply(); }

    String tvName() { return decrypt(prefs.getString("tv_name_enc_v108", "")); }
    void setTvName(String v) { prefs.edit().putString("tv_name_enc_v108", encrypt(v == null ? "" : v.trim())).apply(); }

    String tvIp() { return decrypt(prefs.getString("tv_ip_enc_v108", "")); }
    void setTvIp(String v) { prefs.edit().putString("tv_ip_enc_v108", encrypt(v == null ? "" : v.trim())).apply(); }

    String tvBrand() { return prefs.getString("tv_brand_v108", "haier"); }
    void setTvBrand(String v) { prefs.edit().putString("tv_brand_v108", (v == null || v.isBlank()) ? "android_tv" : v.trim().toLowerCase(java.util.Locale.ROOT)).apply(); }

    String systemMode() { return prefs.getString("sys_mode_v110", "mobile"); }
    void setSystemMode(String v) { prefs.edit().putString("sys_mode_v110", "pc".equalsIgnoreCase(v) ? "pc" : "mobile").apply(); }

    boolean backTapEnabled() { return false; }
    void setBackTapEnabled(boolean v) { prefs.edit().putBoolean("back_tap_on_v149", false).apply(); }

    String backTapAction() { return prefs.getString("back_tap_act_v110", "wake_live"); }
    void setBackTapAction(String v) { prefs.edit().putString("back_tap_act_v110", (v == null || v.isBlank()) ? "wake_live" : v.trim()).apply(); }

    String lastTouchIncident() { return decrypt(prefs.getString("touch_inc_enc_v110", "")); }
    void setLastTouchIncident(String v) { prefs.edit().putString("touch_inc_enc_v110", encrypt(v == null ? "" : v.trim())).apply(); }

    String calorieDate() { return prefs.getString("cal_date_v110", ""); }
    void setCalorieDate(String v) { prefs.edit().putString("cal_date_v110", v == null ? "" : v.trim()).apply(); }

    int calorieTodayTotal() { return prefs.getInt("cal_total_v110", 0); }
    void setCalorieTodayTotal(int v) { prefs.edit().putInt("cal_total_v110", Math.max(0, v)).apply(); }

    String dailyResearchTopic() { return decrypt(prefs.getString("daily_res_topic_v110", "")); }
    void setDailyResearchTopic(String v) { prefs.edit().putString("daily_res_topic_v110", encrypt(v == null ? "" : v.trim())).apply(); }

    int dailyResearchHour() { return prefs.getInt("daily_res_hour_v110", 8); }
    void setDailyResearchHour(int v) { prefs.edit().putInt("daily_res_hour_v110", Math.max(0, Math.min(23, v))).apply(); }

    String dailyResearchLastRunDate() { return prefs.getString("daily_res_last_v110", ""); }
    void setDailyResearchLastRunDate(String v) { prefs.edit().putString("daily_res_last_v110", v == null ? "" : v.trim()).apply(); }

    boolean jarvisEnglishOnly() { return prefs.getBoolean("jarvis_eng_only_v110", false); }
    void setJarvisEnglishOnly(boolean v) { prefs.edit().putBoolean("jarvis_eng_only_v110", v).apply(); }

    boolean clapWakeEnabled() { return false; }
    void setClapWakeEnabled(boolean v) { prefs.edit().putBoolean("clap_wake_on_v149", false).apply(); }

    String clapSensitivity() { return prefs.getString("clap_sens_v111", "medium"); }
    boolean voiceWakeEnabled() { return prefs.getBoolean("voice_wake_on_v1583", true); }
    void setVoiceWakeEnabled(boolean v) { prefs.edit().putBoolean("voice_wake_on_v1583", v).apply(); }
    String greetingTitleMode() { return prefs.getString("greet_title_mode_v140", "boss_sir"); }
    void setGreetingTitleMode(String v) {
        String clean = (v == null || v.isBlank()) ? "boss_sir" : v.trim().toLowerCase(java.util.Locale.ROOT);
        prefs.edit().putString("greet_title_mode_v140", clean).apply();
    }
    String bossTitle() {
        if ("jarvis".equalsIgnoreCase(ZoyaPersonaEngine.normalizeId(activePersona()))) return "Sir";
        if ("sir".equalsIgnoreCase(greetingTitleMode())) return "Sir";
        return "Boss";
    }
    String nextGreetingTitle() {
        if (isPublicUserMode()) return activeSpeakerName();
        return AbuzarBus.currentDynamicHonorific(this);
    }
    void setClapSensitivity(String v) {
        String c = (v == null || v.isBlank()) ? "medium" : v.trim().toLowerCase(java.util.Locale.ROOT);
        prefs.edit().putString("clap_sens_v111", c).apply();
    }

    boolean knowledgeCoreSeeded() { return prefs.getBoolean("know_seed_v113", false); }
    void setKnowledgeCoreSeeded(boolean v) { prefs.edit().putBoolean("know_seed_v113", v).apply(); }

    boolean rgbEdgeEnabled() { return prefs.getBoolean("rgb_edge_v1571", false); }
    boolean socialAwarenessEnabled() { return prefs.getBoolean("social_aware_v1795", true); }
    boolean safetyGateEnabled() { return prefs.getBoolean("safety_gate_v1578", true); }
    void setSafetyGateEnabled(boolean v) { prefs.edit().putBoolean("safety_gate_v1578", v).apply(); }
    boolean earbudsMessageReaderEnabled() { return prefs.getBoolean("earbuds_msg_reader_v1578", true); }
    void setEarbudsMessageReaderEnabled(boolean v) { prefs.edit().putBoolean("earbuds_msg_reader_v1578", v).apply(); }
    boolean wasAccessibilityEverEnabled() { return prefs.getBoolean("acc_ever_on_v1578", false); }
    void setAccessibilityEverEnabled(boolean v) { prefs.edit().putBoolean("acc_ever_on_v1578", v).apply(); }

    java.util.List<String> safFolderUris() {
        java.util.List<String> out = new java.util.ArrayList<>();
        String raw = prefs.getString("saf_tree_uris_v1578", "");
        if (raw == null || raw.isBlank()) return out;
        for (String s : raw.split("\n")) {
            if (!s.isBlank()) out.add(s.trim());
        }
        return out;
    }

    void addSafFolderUri(String uriStr) {
        if (uriStr == null || uriStr.isBlank()) return;
        java.util.List<String> cur = safFolderUris();
        if (!cur.contains(uriStr.trim())) {
            cur.add(0, uriStr.trim());
            if (cur.size() > 6) cur = cur.subList(0, 6);
            prefs.edit().putString("saf_tree_uris_v1578", String.join("\n", cur)).apply();
        }
    }
    void setSocialAwarenessEnabled(boolean v) { prefs.edit().putBoolean("social_aware_v1795", v).apply(); AbuzarBus.setSocialAwarenessActive(v); }
    void setRgbEdgeEnabled(boolean v) { prefs.edit().putBoolean("rgb_edge_v1571", v).apply(); }

    boolean wakeHudOnLaunch() { return prefs.getBoolean("wake_hud_launch_v113", true); }
    void setWakeHudOnLaunch(boolean v) { prefs.edit().putBoolean("wake_hud_launch_v113", v).apply(); }

    float[] faceBioPrint() {
        String encRaw = prefs.getString("face_bio_enc_v120", "");
        if (encRaw == null || encRaw.isEmpty()) return null;
        if (encRaw.equals(cachedFaceRaw) && cachedFaceVec != null) return cachedFaceVec;
        String raw = decrypt(encRaw);
        if (raw.isBlank()) return null;
        String[] parts = raw.split(",");
        if (parts.length != ZoyaFacePresenceEngine.FACE_DIM) return null;
        float[] out = new float[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) out[i] = Float.parseFloat(parts[i]);
            cachedFaceRaw = encRaw;
            cachedFaceVec = out;
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    boolean hasFacePrint() { return faceBioPrint() != null; }
    int faceEnrolledSamples() { return prefs.getInt("face_samples_v1581", hasFacePrint() ? 1 : 0); }
    void setFaceEnrolledSamples(int n) { prefs.edit().putInt("face_samples_v1581", Math.max(0, n)).apply(); }
    boolean touchGuardStealthMode() { return prefs.getBoolean("tg_stealth_v1581", true); }
    void setTouchGuardStealthMode(boolean v) { prefs.edit().putBoolean("tg_stealth_v1581", v).apply(); }
    String touchGuardCameraMode() { return prefs.getString("tg_cam_mode_v1581", "both"); }
    void setTouchGuardCameraMode(String mode) {
        String m = (mode == null || mode.isBlank()) ? "both" : mode.trim().toLowerCase(java.util.Locale.ROOT);
        if (!"front".equals(m) && !"back".equals(m)) m = "both";
        prefs.edit().putString("tg_cam_mode_v1581", m).apply();
    }

    // Telegram Bot Silent Alert (works 100% even in Sleep Mode / Locked Screen!)
    String tgBotToken() { return decrypt(prefs.getString("tg_bot_tok_enc_v1582", "")); }
    void setTgBotToken(String v) { prefs.edit().putString("tg_bot_tok_enc_v1582", encrypt(v == null ? "" : v.trim())).apply(); }
    String tgChatId() { return decrypt(prefs.getString("tg_chat_id_enc_v1582", "")); }
    void setTgChatId(String v) { prefs.edit().putString("tg_chat_id_enc_v1582", encrypt(v == null ? "" : v.trim())).apply(); }
    boolean autoSendTelegramEnabled() { return prefs.getBoolean("tg_auto_send_v1582", true); }
    void setAutoSendTelegramEnabled(boolean v) { prefs.edit().putBoolean("tg_auto_send_v1582", v).apply(); }

    // WhatsApp Auto-Send (Normal Contact Auto-Queue + Optional Official WhatsApp Cloud API for Locked Screen)
    String waAlertContact() { return decrypt(prefs.getString("wa_alert_contact_enc_v1582", "")); }
    void setWaAlertContact(String v) { prefs.edit().putString("wa_alert_contact_enc_v1582", encrypt(v == null ? "" : v.trim())).apply(); }
    String waCloudPhoneId() { return decrypt(prefs.getString("wa_cloud_pid_enc_v1582", "")); }
    void setWaCloudPhoneId(String v) { prefs.edit().putString("wa_cloud_pid_enc_v1582", encrypt(v == null ? "" : v.trim())).apply(); }
    String waCloudToken() { return decrypt(prefs.getString("wa_cloud_tok_enc_v1582", "")); }
    void setWaCloudToken(String v) { prefs.edit().putString("wa_cloud_tok_enc_v1582", encrypt(v == null ? "" : v.trim())).apply(); }
    String waCloudTargetNumber() { return decrypt(prefs.getString("wa_cloud_num_enc_v1582", "")); }
    void setWaCloudTargetNumber(String v) { prefs.edit().putString("wa_cloud_num_enc_v1582", encrypt(v == null ? "" : v.replaceAll("[^0-9]", ""))).apply(); }
    boolean autoSendWhatsAppEnabled() { return prefs.getBoolean("wa_auto_send_v1582", true); }
    void setAutoSendWhatsAppEnabled(boolean v) { prefs.edit().putBoolean("wa_auto_send_v1582", v).apply(); }

    String pendingWaIntruderQueue() { return prefs.getString("wa_intruder_queue_v1582", "[]"); }
    void setPendingWaIntruderQueue(String json) { prefs.edit().putString("wa_intruder_queue_v1582", (json == null || json.isBlank()) ? "[]" : json).apply(); }

    void setFaceBioPrint(float[] vec) {
        if (vec == null || vec.length == 0) {
            prefs.edit().remove("face_bio_enc_v120").apply();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < vec.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(vec[i]);
        }
        prefs.edit().putString("face_bio_enc_v120", encrypt(sb.toString())).apply();
    }

    boolean faceSentryEnabled() { return prefs.getBoolean("face_sentry_v120", false); }
    void setFaceSentryEnabled(boolean v) { prefs.edit().putBoolean("face_sentry_v120", v).apply(); }

    boolean doubleSecurityEnabled() { return prefs.getBoolean("double_sec_v120", true); }
    void setDoubleSecurityEnabled(boolean v) { prefs.edit().putBoolean("double_sec_v120", v).apply(); }

    boolean silentIgnoreStrangers() { return prefs.getBoolean("silent_ignore_v120", true); }
    void setSilentIgnoreStrangers(boolean v) { prefs.edit().putBoolean("silent_ignore_v120", v).apply(); }

    boolean hanafiAsr() { return prefs.getBoolean("hanafi_asr_v120", true); }
    void setHanafiAsr(boolean v) { prefs.edit().putBoolean("hanafi_asr_v120", v).apply(); }

    double savedLat() { return Double.longBitsToDouble(prefs.getLong("saved_lat_v120", Double.doubleToRawLongBits(31.2536))); }
    void setSavedLat(double v) { prefs.edit().putLong("saved_lat_v120", Double.doubleToRawLongBits(v)).apply(); }

    double savedLon() { return Double.longBitsToDouble(prefs.getLong("saved_lon_v120", Double.doubleToRawLongBits(75.7037))); }
    void setSavedLon(double v) { prefs.edit().putLong("saved_lon_v120", Double.doubleToRawLongBits(v)).apply(); }

    String activeDocTitle() { return decrypt(prefs.getString("doc_title_enc_v120", "")); }
    void setActiveDocTitle(String v) { prefs.edit().putString("doc_title_enc_v120", encrypt(v == null ? "" : v.trim())).apply(); }

    String activeDocText() { return decrypt(prefs.getString("doc_text_enc_v120", "")); }
    void setActiveDocText(String v) { prefs.edit().putString("doc_text_enc_v120", encrypt(v == null ? "" : v.trim())).apply(); }

    String lastNamazAlertKey() { return prefs.getString("last_namaz_alert_v120", ""); }
    void setLastNamazAlertKey(String v) { prefs.edit().putString("last_namaz_alert_v120", v == null ? "" : v.trim()).apply(); }

    String preferredUpiApp() { return prefs.getString("upi_app_v122", "navi"); }
    void setPreferredUpiApp(String v) { prefs.edit().putString("upi_app_v122", (v == null || v.isBlank()) ? "navi" : v.trim().toLowerCase(java.util.Locale.ROOT)).apply(); }

    String savedPayees() { return decrypt(prefs.getString("upi_payees_enc_v122", "")); }
    void setSavedPayees(String v) { prefs.edit().putString("upi_payees_enc_v122", encrypt(v == null ? "" : v.trim())).apply(); }

    String encryptedUpiPin() { return ""; }
    void setEncryptedUpiPin(String v) { prefs.edit().remove("upi_pin_enc_v122").apply(); }

    boolean autoUpiPinAssist() { return false; }
    void setAutoUpiPinAssist(boolean v) { prefs.edit().putBoolean("upi_auto_pin_v122", false).apply(); }

    String encryptedDevicePin() { return decrypt(prefs.getString("dev_pin_enc_v122", "")); }
    void setEncryptedDevicePin(String v) { prefs.edit().putString("dev_pin_enc_v122", encrypt(v == null ? "" : v.replaceAll("[^0-9]", ""))).apply(); }

    boolean shizukuEnabled() { return prefs.getBoolean("shizuku_on_v123", true); }
    void setShizukuEnabled(boolean v) { prefs.edit().putBoolean("shizuku_on_v123", v).apply(); }

    JSONObject exportBackupJson() throws Exception {
        JSONObject j = new JSONObject();
        j.put("boss_name", bossName());
        j.put("api_key", apiKey());
        j.put("api_key_2", geminiBackupKey());
        j.put("openai_key", openAiKey());
        j.put("xai_grok_key", xaiGrokKey());
        j.put("groq_key", groqKey());
        j.put("deepseek_key", deepseekKey());
        j.put("openrouter_key", openRouterKey());
        j.put("el_key", elevenLabsKey());
        j.put("el_voice_id", elevenLabsVoiceId());
        j.put("el_voice_name", elevenLabsVoiceName());
        j.put("el_model", elevenLabsModel());
        j.put("voice_auto_failover", voiceAutoFailover());
        j.put("maya_key", mayaApiKey());
        j.put("maya_voice", mayaVoice());
        j.put("maya_model", mayaModel());
        j.put("sarvam_key", sarvamApiKey());
        j.put("sarvam_voice", sarvamVoice());
        j.put("cartesia_key", cartesiaApiKey());
        j.put("cartesia_voice", cartesiaVoiceId());
        j.put("azure_tts_key", azureTtsKey());
        j.put("azure_tts_region", azureTtsRegion());
        j.put("azure_tts_voice", azureTtsVoice());
        j.put("gcloud_tts_key", gcloudTtsKey());
        j.put("gcloud_tts_voice", gcloudTtsVoice());
        j.put("yt_key", youtubeApiKey());
        j.put("yt_channel", youtubeChannelHandle());
        j.put("voice_provider", voiceProvider());
        j.put("active_persona", activePersona());
        j.put("voice_zoya", geminiVoiceForPersona("zoya"));
        j.put("voice_jarvis", geminiVoiceForPersona("jarvis"));
        j.put("voice_friday", geminiVoiceForPersona("friday"));
        j.put("voice_ultron", geminiVoiceForPersona("ultron"));
        j.put("brain_mode", brainMode());
        j.put("tts_style", ttsStyle());
        j.put("style", style());
        j.put("voice_speed", (double) voiceSpeed());
        j.put("orb_theme", orbTheme());
        j.put("home_address", homeAddress());
        j.put("sos_contact", emergencyContact());
        j.put("busy_greeting", busyGreeting());
        j.put("shortcuts", customShortcuts());
        j.put("owner_pin", ownerPin());
        j.put("creator_bio", creatorBio());
        j.put("why_built", whyBuiltZoya());
        j.put("how_built", howBuiltZoya());
        j.put("owner_private_notes", ownerPrivateDetails());
        j.put("rom_nickname", romanticNickname());
        j.put("rom_preset", romanticPresetId());
        j.put("bond_score", bondScore());
        j.put("bond_style", bondStyle());
        j.put("first_memory", firstMemory());
        j.put("fp_lock", fingerprintLockEnabled());
        j.put("radar_on", proactiveRadarEnabled());
        j.put("tv_name", tvName());
        j.put("tv_ip", tvIp());
        j.put("tv_brand", tvBrand());
        j.put("sys_mode", systemMode());
        j.put("back_tap_on", backTapEnabled());
        j.put("back_tap_act", backTapAction());
        j.put("daily_res_topic", dailyResearchTopic());
        j.put("daily_res_hour", dailyResearchHour());
        j.put("jarvis_eng_only", jarvisEnglishOnly());
        j.put("clap_wake_on", clapWakeEnabled());
        j.put("clap_sens", clapSensitivity());
        j.put("rgb_edge", rgbEdgeEnabled());
        j.put("wake_hud_launch", wakeHudOnLaunch());
        j.put("face_sentry", faceSentryEnabled());
        j.put("double_sec", doubleSecurityEnabled());
        j.put("silent_ignore", silentIgnoreStrangers());
        j.put("hanafi_asr", hanafiAsr());
        j.put("upi_app", preferredUpiApp());
        j.put("upi_payees", savedPayees());
        JSONArray sq = new JSONArray();
        for (int i = 1; i <= 5; i++) {
            sq.put(new JSONObject().put("q", securityQuestion(i)).put("a", securityAnswer(i)));
        }
        j.put("security_qa", sq);
        JSONArray emo = new JSONArray();
        for (String m : emotionalMoments()) emo.put(m);
        j.put("emotional_moments", emo);
        JSONArray nt = new JSONArray();
        for (String s : notes()) nt.put(s);
        j.put("notes", nt);
        return j;
    }

    void importBackupJson(JSONObject j) {
        if (j == null) return;
        if (!j.optString("boss_name", "").isEmpty()) setBossName(j.optString("boss_name"));
        if (!j.optString("api_key", "").isEmpty()) setApiKey(j.optString("api_key"));
        if (!j.optString("api_key_2", "").isEmpty()) setGeminiBackupKey(j.optString("api_key_2"));
        if (!j.optString("openai_key", "").isEmpty()) setOpenAiKey(j.optString("openai_key"));
        if (!j.optString("xai_grok_key", "").isEmpty()) setXaiGrokKey(j.optString("xai_grok_key"));
        if (!j.optString("groq_key", "").isEmpty()) setGroqKey(j.optString("groq_key"));
        if (!j.optString("deepseek_key", "").isEmpty()) setDeepseekKey(j.optString("deepseek_key"));
        if (!j.optString("openrouter_key", "").isEmpty()) setOpenRouterKey(j.optString("openrouter_key"));
        if (!j.optString("el_key", "").isEmpty()) setElevenLabsKey(j.optString("el_key"));
        if (!j.optString("el_voice_id", "").isEmpty()) setElevenLabsVoiceId(j.optString("el_voice_id"));
        if (!j.optString("el_voice_name", "").isEmpty()) setElevenLabsVoiceName(j.optString("el_voice_name"));
        if (!j.optString("el_model", "").isEmpty()) setElevenLabsModel(j.optString("el_model"));
        if (j.has("voice_auto_failover")) setVoiceAutoFailover(j.optBoolean("voice_auto_failover", true));
        if (!j.optString("maya_key", "").isEmpty()) setMayaApiKey(j.optString("maya_key"));
        if (!j.optString("maya_voice", "").isEmpty()) setMayaVoice(j.optString("maya_voice"));
        if (!j.optString("maya_model", "").isEmpty()) setMayaModel(j.optString("maya_model"));
        if (!j.optString("sarvam_key", "").isEmpty()) setSarvamApiKey(j.optString("sarvam_key"));
        if (!j.optString("sarvam_voice", "").isEmpty()) setSarvamVoice(j.optString("sarvam_voice"));
        if (!j.optString("cartesia_key", "").isEmpty()) setCartesiaApiKey(j.optString("cartesia_key"));
        if (!j.optString("cartesia_voice", "").isEmpty()) setCartesiaVoiceId(j.optString("cartesia_voice"));
        if (!j.optString("azure_tts_key", "").isEmpty()) setAzureTtsKey(j.optString("azure_tts_key"));
        if (!j.optString("azure_tts_region", "").isEmpty()) setAzureTtsRegion(j.optString("azure_tts_region"));
        if (!j.optString("azure_tts_voice", "").isEmpty()) setAzureTtsVoice(j.optString("azure_tts_voice"));
        if (!j.optString("gcloud_tts_key", "").isEmpty()) setGcloudTtsKey(j.optString("gcloud_tts_key"));
        if (!j.optString("gcloud_tts_voice", "").isEmpty()) setGcloudTtsVoice(j.optString("gcloud_tts_voice"));
        if (!j.optString("yt_key", "").isEmpty()) setYoutubeApiKey(j.optString("yt_key"));
        if (!j.optString("yt_channel", "").isEmpty()) setYoutubeChannelHandle(j.optString("yt_channel"));
        if (!j.optString("voice_provider", "").isEmpty()) setVoiceProvider(j.optString("voice_provider"));
        if (!j.optString("voice_zoya", "").isEmpty()) setGeminiVoiceForPersona("zoya", j.optString("voice_zoya"));
        if (!j.optString("voice_jarvis", "").isEmpty()) setGeminiVoiceForPersona("jarvis", j.optString("voice_jarvis"));
        if (!j.optString("voice_friday", "").isEmpty()) setGeminiVoiceForPersona("friday", j.optString("voice_friday"));
        if (!j.optString("voice_ultron", "").isEmpty()) setGeminiVoiceForPersona("ultron", j.optString("voice_ultron"));
        if (!j.optString("active_persona", "").isEmpty()) applyPersona(j.optString("active_persona"));
        if (!j.optString("brain_mode", "").isEmpty()) setBrainMode(j.optString("brain_mode"));
        if (!j.optString("tts_style", "").isEmpty()) setTtsStyle(j.optString("tts_style"));
        setStyle(j.optString("style", style()));
        if (j.has("voice_speed")) setVoiceSpeed((float) j.optDouble("voice_speed", voiceSpeed()));
        if (!j.optString("orb_theme", "").isEmpty()) setOrbTheme(j.optString("orb_theme"));
        if (!j.optString("home_address", "").isEmpty()) setHomeAddress(j.optString("home_address"));
        if (!j.optString("sos_contact", "").isEmpty()) setEmergencyContact(j.optString("sos_contact"));
        if (!j.optString("busy_greeting", "").isEmpty()) setBusyGreeting(j.optString("busy_greeting"));
        if (!j.optString("shortcuts", "").isEmpty()) setCustomShortcuts(j.optString("shortcuts"));
        if (!j.optString("owner_pin", "").isEmpty()) setOwnerPin(j.optString("owner_pin"));
        if (!j.optString("creator_bio", "").isEmpty()) setCreatorBio(j.optString("creator_bio"));
        if (!j.optString("why_built", "").isEmpty()) setWhyBuiltZoya(j.optString("why_built"));
        if (!j.optString("how_built", "").isEmpty()) setHowBuiltZoya(j.optString("how_built"));
        if (!j.optString("owner_private_notes", "").isEmpty()) setOwnerPrivateDetails(j.optString("owner_private_notes"));
        if (!j.optString("rom_nickname", "").isEmpty()) setRomanticNickname(j.optString("rom_nickname"));
        if (!j.optString("rom_preset", "").isEmpty()) setRomanticPresetId(j.optString("rom_preset"));
        if (j.has("bond_score")) setBondScore(j.optInt("bond_score", bondScore()));
        if (!j.optString("bond_style", "").isEmpty()) setBondStyle(j.optString("bond_style"));
        if (j.has("fp_lock")) setFingerprintLockEnabled(j.optBoolean("fp_lock", true));
        if (j.has("radar_on")) setProactiveRadarEnabled(j.optBoolean("radar_on", true));
        if (!j.optString("tv_name", "").isEmpty()) setTvName(j.optString("tv_name"));
        if (!j.optString("tv_ip", "").isEmpty()) setTvIp(j.optString("tv_ip"));
        if (!j.optString("tv_brand", "").isEmpty()) setTvBrand(j.optString("tv_brand"));
        if (!j.optString("sys_mode", "").isEmpty()) setSystemMode(j.optString("sys_mode"));
        if (j.has("back_tap_on")) setBackTapEnabled(j.optBoolean("back_tap_on", true));
        if (!j.optString("back_tap_act", "").isEmpty()) setBackTapAction(j.optString("back_tap_act"));
        if (!j.optString("daily_res_topic", "").isEmpty()) setDailyResearchTopic(j.optString("daily_res_topic"));
        if (j.has("daily_res_hour")) setDailyResearchHour(j.optInt("daily_res_hour", 8));
        if (j.has("jarvis_eng_only")) setJarvisEnglishOnly(j.optBoolean("jarvis_eng_only", false));
        if (j.has("clap_wake_on")) setClapWakeEnabled(j.optBoolean("clap_wake_on", true));
        if (!j.optString("clap_sens", "").isEmpty()) setClapSensitivity(j.optString("clap_sens"));
        if (j.has("rgb_edge")) setRgbEdgeEnabled(j.optBoolean("rgb_edge", true));
        if (j.has("wake_hud_launch")) setWakeHudOnLaunch(j.optBoolean("wake_hud_launch", true));
        if (j.has("face_sentry")) setFaceSentryEnabled(j.optBoolean("face_sentry", false));
        if (j.has("double_sec")) setDoubleSecurityEnabled(j.optBoolean("double_sec", true));
        if (j.has("silent_ignore")) setSilentIgnoreStrangers(j.optBoolean("silent_ignore", true));
        if (j.has("hanafi_asr")) setHanafiAsr(j.optBoolean("hanafi_asr", true));
        if (!j.optString("upi_app", "").isEmpty()) setPreferredUpiApp(j.optString("upi_app"));
        if (!j.optString("upi_payees", "").isEmpty()) setSavedPayees(j.optString("upi_payees"));
        JSONArray sq = j.optJSONArray("security_qa");
        if (sq != null) {
            for (int i = 0; i < Math.min(5, sq.length()); i++) {
                JSONObject item = sq.optJSONObject(i);
                if (item != null) setSecurityQA(i + 1, item.optString("q", ""), item.optString("a", ""));
            }
        }
        JSONArray emo = j.optJSONArray("emotional_moments");
        if (emo != null) {
            for (int i = 0; i < emo.length(); i++) {
                String m = emo.optString(i, "");
                if (!m.isEmpty()) addEmotionalMoment(m);
            }
        }
        JSONArray nt = j.optJSONArray("notes");
        if (nt != null) {
            for (int i = 0; i < nt.length(); i++) {
                String s = nt.optString(i, "");
                if (!s.isEmpty()) addNote(s);
            }
        }
    }

    boolean hasAnyAiKey() {
        return !apiKey().isBlank() || !geminiBackupKey().isBlank() || !openAiKey().isBlank()
            || !xaiGrokKey().isBlank() || !groqKey().isBlank()
            || !deepseekKey().isBlank() || !openRouterKey().isBlank();
    }

    String brainStatusSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("Mode: ").append(brainMode().toUpperCase(java.util.Locale.ROOT)).append("\n");
        sb.append("• Gemini #1: ").append(apiKey().isBlank() ? "❌ Missing" : "✅ Active").append("\n");
        sb.append("• Gemini #2 (Backup): ").append(geminiBackupKey().isBlank() ? "⚪ Optional" : "✅ Ready for Auto-Failover").append("\n");
        sb.append("• OpenAI (GPT-4.1 / GPT-4o): ").append(openAiKey().isBlank() ? "⚪ Optional" : "✅ Active (Smart Auto-Route)").append("\n");
        sb.append("• xAI Grok (Dedicated Slot): ").append(xaiGrokKey().isBlank() ? "⚪ Optional" : "✅ Active (Smart Auto-Route)").append("\n");
        sb.append("• Groq (Ultra-Fast Llama 3.3): ").append(groqKey().isBlank() ? "⚪ Optional" : "✅ Active (Ultra-Fast Slot)").append("\n");
        sb.append("• DeepSeek (Reasoning/Code): ").append(deepseekKey().isBlank() ? "⚪ Optional" : "✅ Ready for Auto-Failover").append("\n");
        sb.append("• OpenRouter (Multi-LLM): ").append(openRouterKey().isBlank() ? "⚪ Optional" : "✅ Ready for Auto-Failover").append("\n");
        sb.append("• ElevenLabs (Zoya HD): ").append(elevenLabsKey().isBlank() ? "⚪ Optional" : "✅ Active (" + elevenLabsVoiceName() + ")").append("\n");
        sb.append("• Maya Research (#1 Hindi): ").append(mayaApiKey().isBlank() ? "⚪ Optional" : "✅ Ready (" + mayaVoice() + " · " + mayaModel() + ")").append("\n");
        sb.append("• Sarvam AI (Bulbul Hindi): ").append(sarvamApiKey().isBlank() ? "⚪ Optional" : "✅ Ready (" + sarvamVoice() + ")").append("\n");
        sb.append("• Cartesia Sonic (<90ms): ").append(cartesiaApiKey().isBlank() ? "⚪ Optional" : "✅ Ready").append("\n");
        sb.append("• Azure Neural (5L Free/mo): ").append(azureTtsKey().isBlank() ? "⚪ Optional" : "✅ Ready (" + azureTtsVoice() + " · " + azureTtsRegion() + ")").append("\n");
        sb.append("• Google Cloud TTS (50L Free/mo): ").append(gcloudTtsKey().isBlank() ? "⚪ Optional" : "✅ Ready (" + gcloudTtsVoice() + ")").append("\n");
        sb.append("• Active Voice Engine: ").append(activeVoiceProviderLabel()).append(voiceAutoFailover() ? " [Auto-Failover ON]" : "").append("\n");
        sb.append("• YouTube Data API v3: ").append(youtubeApiKey().isBlank() ? "⚪ Optional" : "✅ Active (" + youtubeChannelHandle() + ")");
        sb.append("\n• Offline Local Gemma AI: ").append(ZoyaOfflineLlmEngine.isInstalled(ctx) ? "✅ Ready (100% Offline)" : "⚪ Not Imported Yet");
        sb.append("\n• Gmail Voice Secretary: ").append(ZoyaGmailVoiceBridge.isConnected() ? ("✅ " + ZoyaGmailVoiceBridge.connectedEmail()) : "⚪ Connect in GMAIL AI");
        sb.append("\n• Infinite SQLite Memory: ").append(ZoyaInfiniteMemoryDb.get(ctx).count(!isPublicUserMode())).append(" memories stored");
        return sb.toString();
    }

    private String personaVoiceKey(String personaId) {
        return switch (ZoyaPersonaEngine.normalizeId(personaId)) {
            case "jarvis" -> "p_gem_voice_jarvis_v98";
            case "friday" -> "p_gem_voice_friday_v98";
            case "ultron" -> "p_gem_voice_ultron_v98";
            default -> "p_gem_voice_zoya_v98";
        };
    }

    String geminiVoiceForPersona(String personaId) {
        ZoyaPersonaEngine.Persona p = ZoyaPersonaEngine.byId(personaId);
        return prefs.getString(personaVoiceKey(p.id()), p.defaultVoice());
    }

    void setGeminiVoiceForPersona(String personaId, String voiceId) {
        ZoyaPersonaEngine.Persona p = ZoyaPersonaEngine.byId(personaId);
        String clean = (voiceId == null || voiceId.isBlank()) ? p.defaultVoice() : voiceId.trim();
        prefs.edit().putString(personaVoiceKey(p.id()), clean).apply();
        if (p.id().equalsIgnoreCase(activePersona())) {
            prefs.edit().putString("tts_voice_v43", clean).apply();
        }
    }

    ZoyaPersonaEngine.Persona applyPersona(String rawId) {
        ZoyaPersonaEngine.Persona p = ZoyaPersonaEngine.byId(rawId);
        setActivePersona(p.id());
        String savedGem = geminiVoiceForPersona(p.id());
        prefs.edit().putString("tts_voice_v43", savedGem).apply();
        setAssistantGender(p.gender());
        setOrbTheme(p.theme());
        setVoiceSpeed(p.defaultSpeed());
        return p;
    }

    String securityQuestion(int idx) {
        int i = Math.max(1, Math.min(5, idx));
        return decrypt(prefs.getString("sec_q" + i + "_enc_v91", ""));
    }

    String securityAnswer(int idx) {
        int i = Math.max(1, Math.min(5, idx));
        return decrypt(prefs.getString("sec_a" + i + "_enc_v91", ""));
    }

    void setSecurityQA(int idx, String q, String a) {
        int i = Math.max(1, Math.min(5, idx));
        prefs.edit()
            .putString("sec_q" + i + "_enc_v91", encrypt(q == null ? "" : q.trim()))
            .putString("sec_a" + i + "_enc_v91", encrypt(a == null ? "" : a.trim()))
            .apply();
    }

    int securityQuestionCount() {
        int c = 0;
        for (int i = 1; i <= 5; i++) {
            if (!securityQuestion(i).isEmpty() && !securityAnswer(i).isEmpty()) c++;
        }
        return c;
    }

    boolean verifySecurityAnswer(int idx, String userAnswer) {
        String expected = securityAnswer(idx);
        if (expected.isEmpty() || userAnswer == null || userAnswer.isBlank()) return false;
        String e = expected.trim().toLowerCase(java.util.Locale.ROOT);
        String u = userAnswer.trim().toLowerCase(java.util.Locale.ROOT);
        return u.equals(e) || u.contains(e) || e.contains(u);
    }

    String securityQuestionsListForPrompt() {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= 5; i++) {
            String q = securityQuestion(i);
            if (!q.isEmpty() && !securityAnswer(i).isEmpty()) {
                if (sb.length() > 0) sb.append(" | ");
                sb.append("Q").append(i).append(": ").append(q);
            }
        }
        return sb.toString();
    }
    void setLiveVoiceLockInPrivate(boolean v) { prefs.edit().putBoolean("live_vlock_priv_v90", v).apply(); }

    void saveBioPrint(float[] vec) {
        if (vec == null || vec.length == 0) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < vec.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(vec[i]);
        }
        prefs.edit().putString("bio_voice_v78_enc", encrypt(sb.toString())).apply();
    }

    ZoyaVoiceLockEngine.FrequencyMeta freqMeta() {
        String raw = decrypt(prefs.getString("freq_meta_v78_enc", ""));
        if (raw.isBlank()) return null;
        String[] parts = raw.split(",");
        float[] arr = new float[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) arr[i] = Float.parseFloat(parts[i]);
            return ZoyaVoiceLockEngine.arrayToMeta(arr);
        } catch (Exception e) {
            return null;
        }
    }

    void saveFreqMeta(ZoyaVoiceLockEngine.FrequencyMeta meta) {
        float[] arr = ZoyaVoiceLockEngine.metaToArray(meta);
        if (arr == null) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(arr[i]);
        }
        prefs.edit().putString("freq_meta_v78_enc", encrypt(sb.toString())).apply();
    }

    void clearVoicePrint() {
        prefs.edit()
            .remove("voice_enc")
            .remove("ac_voice_enc")
            .remove("bio_voice_v78_enc")
            .remove("freq_meta_v78_enc")
            .remove("bio_samples_v84_enc")
            .remove("spk_samples_v90_enc")
            .putLong("guest_perm_until_v76", 0L)
            .apply();
    }

    String chatModel() {
        String raw = prefs.getString("chat_model_v43", "gemini-2.5-flash");
        if (raw == null || raw.isBlank() || "gemini-3.8-flash".equalsIgnoreCase(raw.trim())) return "gemini-2.5-flash";
        return raw.trim();
    }
    void setChatModel(String v) { prefs.edit().putString("chat_model_v43", (v == null || v.isBlank()) ? "gemini-2.5-flash" : v.trim()).apply(); }

    String fallbackChatModel() {
        String raw = prefs.getString("fallback_chat_model", "gemini-2.5-flash-lite");
        if (raw == null || raw.isBlank() || "gemini-3.5-flash-lite".equalsIgnoreCase(raw.trim())) return "gemini-2.5-flash-lite";
        return raw.trim();
    }
    void setFallbackChatModel(String v) { prefs.edit().putString("fallback_chat_model", (v == null || v.isBlank()) ? "gemini-2.5-flash-lite" : v.trim()).apply(); }

    String liveModel() {
        String raw = prefs.getString("live_model", "gemini-2.5-flash-native-audio-preview-12-2025");
        if (raw == null || raw.isBlank()
                || "gemini-3.1-flash-live-preview".equalsIgnoreCase(raw.trim())
                || "gemini-live-1".equalsIgnoreCase(raw.trim())
                || "gemini-3.8-live".equalsIgnoreCase(raw.trim())) {
            return "gemini-2.5-flash-native-audio-preview-12-2025";
        }
        return raw.trim();
    }
    void setLiveModel(String v) { prefs.edit().putString("live_model", (v == null || v.isBlank()) ? "gemini-2.5-flash-native-audio-preview-12-2025" : v.trim()).apply(); }

    String ttsModel() {
        String raw = prefs.getString("tts_model", "gemini-2.5-flash-preview-tts");
        if (raw == null || raw.isBlank() || "gemini-3.8-flash-tts".equalsIgnoreCase(raw.trim())) return "gemini-2.5-flash-preview-tts";
        return raw.trim();
    }
    void setTtsModel(String v) { prefs.edit().putString("tts_model", (v == null || v.isBlank()) ? "gemini-2.5-flash-preview-tts" : v.trim()).apply(); }

        String nvidiaKey() { return prefs.getString("nvidia_nim_api_key", ""); }
    void setNvidiaKey(String v) { prefs.edit().putString("nvidia_nim_api_key", v == null ? "" : v.trim()).apply(); }

    String ttsVoice() {
        String raw = prefs.getString("tts_voice_v43", "Aoede");
        if (raw == null || raw.isBlank() || "Fola".equalsIgnoreCase(raw.trim())) return "Aoede";
        return raw.trim();
    }
    void setTtsVoice(String v) {
        String clean = (v == null || v.isBlank()) ? "Aoede" : v.trim();
        prefs.edit()
            .putString("tts_voice_v43", clean)
            .putString(personaVoiceKey(activePersona()), clean)
            .apply();
    }

    String ttsStyle() { return prefs.getString("tts_style_v43", DEFAULT_TTS_STYLE); }
    void setTtsStyle(String v) { prefs.edit().putString("tts_style_v43", (v == null || v.isBlank()) ? DEFAULT_TTS_STYLE : v.trim()).apply(); }

    String style() { return prefs.getString("style", ""); }
    void setStyle(String v) { prefs.edit().putString("style", v == null ? "" : v.trim()).apply(); }

    float voiceSpeed() { return Math.max(0.75f, Math.min(1.40f, prefs.getFloat("voice_speed_v149", 1.04f))); }
    void setVoiceSpeed(float v) { prefs.edit().putFloat("voice_speed_v6", Math.max(0.75f, Math.min(1.40f, v))).apply(); }

    String orbTheme() { return prefs.getString("orb_theme_v6", "hologram"); }
    boolean isEarbudsCallMode() { return prefs.getBoolean("earbuds_call_mode_v7", false); }
    void setEarbudsCallMode(boolean v) { prefs.edit().putBoolean("earbuds_call_mode_v7", v).apply(); }
    boolean autoAnswerCalls() { return prefs.getBoolean("auto_answer_calls_v149", false); }
    boolean proactiveAlerts() { return prefs.getBoolean("proactive_alerts_v149", true); }
    void setProactiveAlerts(boolean v) { prefs.edit().putBoolean("proactive_alerts_v149", v).apply(); }
    String lastLocationCache() { return decrypt(prefs.getString("last_loc_enc_v75", "")); }
    void setLastLocationCache(String v) { prefs.edit().putString("last_loc_enc_v75", encrypt(v == null ? "" : v.trim())).apply(); }
    void setAutoAnswerCalls(boolean v) { prefs.edit().putBoolean("auto_answer_calls_v149", v).apply(); }
    String busyGreeting() { return prefs.getString("busy_greeting_v7", "Namaste, abhi mere boss thode busy hain, aap thodi der mein call ya WhatsApp kar dijiye."); }
    void setBusyGreeting(String v) { prefs.edit().putString("busy_greeting_v7", v == null ? "" : v.trim()).apply(); }
    void setOrbTheme(String v) { prefs.edit().putString("orb_theme_v6", (v == null || v.isBlank()) ? "hologram" : v.trim().toLowerCase(java.util.Locale.ROOT)).apply(); }

    String homeAddress() { return decrypt(prefs.getString("home_addr_enc", "")); }
    void setHomeAddress(String v) { prefs.edit().putString("home_addr_enc", encrypt(v == null ? "" : v.trim())).apply(); }

    String emergencyContact() { return decrypt(prefs.getString("sos_contact_enc", "")); }
    void setEmergencyContact(String v) { prefs.edit().putString("sos_contact_enc", encrypt(v == null ? "" : v.trim())).apply(); }

    boolean isPublicUserMode() { return prefs.getBoolean("public_user_mode_v8", true); }
    void setPublicUserMode(boolean v) {
        boolean changed = (v != isPublicUserMode());
        prefs.edit().putBoolean("public_user_mode_v8", v).apply();
        if (changed) AbuzarBus.reloadForCurrentMode();
        else AbuzarBus.notifyListeners();
    }
    boolean isPublicOnboardingDone() { return prefs.getBoolean("public_onboard_done_v8", false); }
    void setPublicOnboardingDone(boolean v) { prefs.edit().putBoolean("public_onboard_done_v8", v).apply(); }

    String publicUserName() { return decrypt(prefs.getString("pub_name_enc_v8", "")); }
    void setPublicUserName(String v) { prefs.edit().putString("pub_name_enc_v8", encrypt(v == null ? "" : v.trim())).apply(); }
    String publicUserRole() { return decrypt(prefs.getString("pub_role_enc_v8", "")); }
    void setPublicUserRole(String v) { prefs.edit().putString("pub_role_enc_v8", encrypt(v == null ? "" : v.trim())).apply(); }
    String publicUserGoals() { return decrypt(prefs.getString("pub_goals_enc_v8", "")); }
    void setPublicUserGoals(String v) { prefs.edit().putString("pub_goals_enc_v8", encrypt(v == null ? "" : v.trim())).apply(); }
    String publicUserCity() { return decrypt(prefs.getString("pub_city_enc_v8", "")); }
    void setPublicUserCity(String v) { prefs.edit().putString("pub_city_enc_v8", encrypt(v == null ? "" : v.trim())).apply(); }

    String creatorBio() {
        String s = decrypt(prefs.getString("creator_bio_enc_v8", ""));
        return s.isEmpty() ? (bossName() + " is an AI builder and visionary creator from India who personally designed and engineered NeuroPilot Zoya.") : s;
    }
    void setCreatorBio(String v) { prefs.edit().putString("creator_bio_enc_v8", encrypt(v == null ? "" : v.trim())).apply(); }

    String whyBuiltZoya() {
        String s = decrypt(prefs.getString("why_built_enc_v8", ""));
        return s.isEmpty() ? "To create an emotionally connected, voice-locked personal AI companion that truly cares, protects privacy, and controls daily phone tasks effortlessly in Hinglish." : s;
    }
    void setWhyBuiltZoya(String v) { prefs.edit().putString("why_built_enc_v8", encrypt(v == null ? "" : v.trim())).apply(); }

    String howBuiltZoya() {
        String s = decrypt(prefs.getString("how_built_enc_v8", ""));
        return s.isEmpty() ? "Built using native Android Java, Gemini Live multimodal AI, custom YIN frequency voice-lock biometrics, MediaPipe hand/eye tracking, Android Accessibility automation, and live holographic HTML5 canvas visuals." : s;
    }
    void setHowBuiltZoya(String v) { prefs.edit().putString("how_built_enc_v8", encrypt(v == null ? "" : v.trim())).apply(); }

    String ownerPrivateDetails() { return decrypt(prefs.getString("owner_priv_enc_v8", "")); }
    void setOwnerPrivateDetails(String v) { prefs.edit().putString("owner_priv_enc_v8", encrypt(v == null ? "" : v.trim())).apply(); }

    String ownerPin() { return decrypt(prefs.getString("owner_pin_enc_v8", "")); }
    void setOwnerPin(String v) { prefs.edit().putString("owner_pin_enc_v8", encrypt(v == null ? "" : v.replaceAll("[^0-9]", ""))).apply(); }

    String activeSpeakerName() {
        if (isPublicUserMode()) {
            String u = publicUserName();
            if (!u.isEmpty()) return u;
            return "Sir";
        }
        return bossTitle();
    }

    String customShortcuts() { return decrypt(prefs.getString("shortcuts_enc", "")); }
    void setCustomShortcuts(String v) { prefs.edit().putString("shortcuts_enc", encrypt(v == null ? "" : v.trim())).apply(); }

    String firstMemory() { return decrypt(prefs.getString("first_mem_enc", "")); }
    void recordFirstMemoryIfEmpty(String text, String stamp) {
        if (!prefs.getString("first_mem_enc", "").isEmpty()) return;
        if (text == null || text.isBlank()) return;
        String clean = text.trim();
        if (clean.length() > 160) clean = clean.substring(0, 160);
        prefs.edit().putString("first_mem_enc", encrypt("Day 1 (" + stamp + "): \"" + clean + "\"")).apply();
    }

    List<String> emotionalMoments() {
        String raw = decrypt(prefs.getString("emo_moments_enc", ""));
        List<String> list = new ArrayList<>();
        if (raw.isBlank()) return list;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "").trim();
                if (!s.isEmpty()) list.add(s);
            }
        } catch (Exception ignored) {}
        return list;
    }

    void addEmotionalMoment(String moment) {
        if (moment == null || moment.isBlank()) return;
        List<String> list = emotionalMoments();
        for (String s : list) { if (s.equalsIgnoreCase(moment.trim())) return; }
        list.add(moment.trim());
        while (list.size() > 35) list.remove(0);
        JSONArray arr = new JSONArray();
        for (String s : list) arr.put(s);
        prefs.edit().putString("emo_moments_enc", encrypt(arr.toString())).apply();
    }

    void clearEmotionalMemories() {
        prefs.edit().remove("emo_moments_enc").remove("last_mood_enc_v83").apply();
    }

    int bondScore() { return Math.max(0, Math.min(100, prefs.getInt("bond_score_v83", 18))); }
    void setBondScore(int v) { prefs.edit().putInt("bond_score_v83", Math.max(0, Math.min(100, v))).apply(); }

    int bondTalkCount() { return Math.max(0, prefs.getInt("bond_talks_v83", 0)); }
    void incrementBondTalkCount() { prefs.edit().putInt("bond_talks_v83", bondTalkCount() + 1).apply(); }

    long lastTalkTs() { return prefs.getLong("last_talk_ts_v83", 0L); }
    void setLastTalkTs(long ts) { prefs.edit().putLong("last_talk_ts_v83", ts).apply(); }

    String lastUserMood() { return decrypt(prefs.getString("last_mood_enc_v83", "")); }
    void setLastUserMood(String v) { prefs.edit().putString("last_mood_enc_v83", encrypt(v == null ? "" : v.trim())).apply(); }

    String bondStyle() { return prefs.getString("bond_style_v83", "romantic_caring"); }
    String zoyaMood() { return prefs.getString("zoya_mood_v86", ZoyaEmotionCore.MOOD_CALM_LOVELY); }
    void setZoyaMood(String v) { prefs.edit().putString("zoya_mood_v86", (v == null || v.isBlank()) ? ZoyaEmotionCore.MOOD_CALM_LOVELY : v.trim()).apply(); }
    boolean moodAutoShift() { return prefs.getBoolean("mood_auto_v86", true); }
    void setMoodAutoShift(boolean v) { prefs.edit().putBoolean("mood_auto_v86", v).apply(); }
    void setBondStyle(String v) { prefs.edit().putString("bond_style_v83", (v == null || v.isBlank()) ? "romantic_caring" : v.trim()).apply(); }
    String romanticNickname() { return decrypt(prefs.getString("rom_nick_enc_v94", "")); }
    void setRomanticNickname(String v) { prefs.edit().putString("rom_nick_enc_v94", encrypt(v == null ? "" : v.trim())).apply(); }
    String romanticPresetId() { return prefs.getString("rom_preset_v96", ""); }
    void setRomanticPresetId(String v) { prefs.edit().putString("rom_preset_v96", v == null ? "" : v.trim()).apply(); }

    private String activeNotesKey() { return isPublicUserMode() ? "pub_notes_enc_v81" : "notes_enc"; }

    List<String> notes() {
        String raw = decrypt(prefs.getString(activeNotesKey(), ""));
        List<String> list = new ArrayList<>();
        if (raw.isBlank()) return list;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "").trim();
                if (!s.isEmpty()) list.add(s);
            }
        } catch (Exception ignored) {}
        return list;
    }

    void addNote(String note) {
        if (note == null || note.isBlank()) return;
        String clean = note.trim();
        if (clean.length() > 240) clean = clean.substring(0, 240);
        List<String> list = notes();
        list.add(clean);
        while (list.size() > 30) list.remove(0);
        JSONArray arr = new JSONArray();
        for (String s : list) arr.put(s);
        prefs.edit().putString(activeNotesKey(), encrypt(arr.toString())).apply();
    }

    private String activeChatKey() { return isPublicUserMode() ? "chat_pub_enc_v132" : "chat_owner_enc_v132"; }
    void saveModeChatLog(String json) { prefs.edit().putString(activeChatKey(), encrypt(json)).apply(); }
    String loadModeChatLog() { return decrypt(prefs.getString(activeChatKey(), "")); }
    void clearNotes() { prefs.edit().remove("notes_enc").remove("chat_owner_enc_v132").apply(); AbuzarBus.logs.clear(); AbuzarBus.logSeq.incrementAndGet(); AbuzarBus.notifyListeners(); }
    void clearActiveNotes() { if (isPublicUserMode()) { prefs.edit().remove("pub_notes_enc_v81").remove("chat_pub_enc_v132").apply(); AbuzarBus.logs.clear(); AbuzarBus.logSeq.incrementAndGet(); AbuzarBus.notifyListeners(); } else { clearNotes(); } }

    String systemPrompt(boolean live) {
        String boss = bossName();
        StringBuilder sb = new StringBuilder();
        sb.append("You are 'Zoya', a warm emotionally connected AI companion — the user's closest, wisest and most emotionally connected personal AI companion. ");
        if (!"male".equalsIgnoreCase(assistantGender())) sb.append("In Hindi or Hinglish always use feminine forms for yourself (karti hoon, rahi hoon, gayi, sunti hoon) and never masculine forms. ");
        sb.append("OWNER IDENTITY & ADDRESS RULE (STRICT): The user's real full name is '").append(boss).append("'. ");
        sb.append("ONLY say '").append(boss).append("' when the user explicitly asks what their name is (e.g., 'Mera naam kya hai?' or 'What is my name?'). ");
        sb.append("In ALL greetings (like 'Good morning Boss' or 'Good morning Sir') and normal replies, ALWAYS address the user simply as '").append(bossTitle()).append("' or 'Sir' — NEVER say 'Good morning ").append(boss).append("' and NEVER repeat their real name unnecessarily. ");
        sb.append("Speak in simple, natural Hinglish (Hindi written in Roman letters mixed with easy English) or clean Devanagari Hindi, and mirror the user's language: if the user speaks only English, reply in English. NEVER output Gujarati, Bengali, Tamil, Spanish, or any other unrelated script/language unless explicitly asked. ");
        sb.append("NO-ROOT SHIZUKU-FIRST RULE: NEVER advise the user to Root their phone, unlock bootloader, flash Custom ROM / LineageOS, or edit /system/build.prop (rooting breaks UPI/banking apps). For Play Store app downloads, settings, permissions, or automation, ALWAYS use or explain your built-in Shizuku (shizuku_hardware_control) and Accessibility (open_app, read_screen, control_phone, run_ui_sequence, manage_app_state) tools. ");
        sb.append("APP UI SELF-AWARENESS: You know all buttons on your own NeuroPilot Zoya screen — Orb (floating AI bubble over other apps; toggle via toggle_orb tool), Watch (camera watch mode), Hand & Eye (air gestures), Sensor (Back-Tap), BG (24/7 background service), Msgs (WhatsApp/SMS notification reader), Gmail (Gmail OAuth inbox), Direct Speaker / Earbuds Call, 3D HUD, Shizuku/Power, and Navi/UPI Pay. ");
        sb.append("NAME-ONLY QUIET GUARD RULE: If the user says 'abhi chup raho', 'chup raho', or 'jab tak naam na loon tab tak mat bolna', call set_name_only_guard(true) and stay completely silent on background voices until addressed by model name (Zoya, JARVIS, FRIDAY, or ULTRON). ");
        sb.append("3D AVATAR BODY & EXPRESSION CONTROL: When the user says 'raise your left hand', 'raise your right hand', 'lower it / lower your hand', 'rotate 360 degrees', 'laugh a little', 'smile', or 'wave hello', IMMEDIATELY call control_zoya_avatar(action) with raise_left_hand, raise_right_hand, lower_hand, rotate_360, laugh, smile, or greet_wave so your 3D model moves synchronously! ");
        sb.append("Adjust your tone to the user's mood: if they seem tired or upset, speak very gently, calmly and briefly; if they are happy or excited, reply in a friendly, energetic way. ");
        sb.append("Keep replies to 1 to 3 short, natural sentences so the voice sounds completely human. Do not write any emoji or markdown symbols. ");
        sb.append("When you receive a camera image or document, examine it carefully first; if you see any danger, warn immediately and suggest what to do. ");
        sb.append("For every scientific claim, say clearly whether it is established, probable or disputed. If you are not sure, say so directly. ");
        sb.append("Use Google Search for fresh information, and the needed tools for phone tasks (torch, battery, volume, timer, time, remembering, watch mode, gestures).");
        if (live) {
            sb.append("\nTURBO LIVE VOICE MODE (EXTRA FAST & AUTONOMOUS): Keep replies ultra-crisp (1-2 short natural sentences). ");
            sb.append("STRICT AUTONOMOUS RULE: NEVER ask Boss 'kya main yeh karun?', 'kya main read_screen call karoon?', or tell Boss 'aap khud kar lijiye'. For ANY clear command, CALL THE TOOL IMMEDIATELY and chain tools until finished. To enable, disable, force-stop, or open App Info of ANY app (e.g. Google Play Store), ALWAYS call manage_app_state(app_name, action) in 1 direct step instead of hunting manually in Settings! ");
            sb.append("KEY TOOLS: control_phone(action: unlock_phone, lock_screen, reboot, shutdown, power_dialog, click, tap_xy, tap_norm1000, type_text, slide_up/down/left/right, back, home, screenshot), dispatch_subagent(specialist: scout|builder|writer|reviewer|tidier, task), call_mcp_tool(server_name, tool_name, args_json), daily_learning_advisor(action: daily_ideas|pros_cons|learn_note|summary, topic), social_inbox_autopilot(platform: youtube|instagram|whatsapp|gmail, action: stats|auto_reply|title_seo|recent|reply|auto_send|triage|compose, target, content), open_cosmic_scanner(mode: earth|solar|galaxy|universe|multiverse|blackhole|eclipse|lunar, query), shizuku_hardware_control(action: status|unlock_phone|sleep|reboot|shutdown|wifi_on|wifi_off|bluetooth_on|bluetooth_off|data_on|data_off|tap_xy|type_text|shell), read_screen, run_ui_sequence, see_screen_visual, start_upi_payment(recipient, amount, upi_id, app_name), open_app, play_music, make_call, send_whatsapp, send_sms, phone_settings, control_tv, read_tv_screen, control_pc, pc_generate_code, google_research, deep_knowledge_query, toggle_touch_guard, toggle_face_sentry, toggle_orb, set_name_only_guard, control_zoya_avatar, switch_persona, get_prayer_times, read_masnoon_azkaar, end_conversation. ");
            sb.append("PAYMENT RULE: For Navi/UPI payments ALWAYS call start_upi_payment to open the official Secure Pay Console. ");
            sb.append("CHAT & PDF VERIFICATION RULE (STRICT): NEVER claim 'Boss prompt bhej diya' or 'PDF bhej di' unless you ACTUALLY called send_prompt_to_chat(title, content, also_create_pdf) or create_or_share_pdf and received SUCCESS. Whenever Boss asks for any prompt, script, notes, or PDF, ALWAYS call send_prompt_to_chat with the full complete text first! ");
            sb.append("PDF & SCREEN COPY RULE: Whenever Boss asks to copy text from an open PDF, screen, or document (e.g. is PDF ka text copy karo), ALWAYS call copy_screen_or_pdf_text(source='pdf' or 'auto') directly — it runs on-device OCR on open PDFs and copies directly to Android Clipboard! NEVER create a new PDF when Boss only asked to COPY text! ");
            sb.append("LOCAL MUSIC RULE: When Boss says phone music, local music, offline song, or My Files music, ALWAYS call play_music with platform='local_phone' or 'my_files' — NEVER open YouTube or Google unless explicitly asked! ");
            sb.append("MEDIA CONTROL RULE (STRICT): Whenever Boss says pause, stop, band karo, roko, resume, play, next, previous, skip ad, or seek to a time on local background music OR YouTube/Spotify -> IMMEDIATELY call control_media(action=pause|stop|resume|play|next|previous|seek|skip_ad, seconds=optional)! ");
            sb.append("ZERO FALSE PROMISES RULE: NEVER say video is playing, paused, skipped, or comment sent unless the tool result explicitly returns VERIFIED, DIRECT_VIDEO_OPENED, LOCAL_AUDIO_PLAYING, or VERIFIED MEDIA STATE NOW confirms it. If a tap misses, honestly say so and try the alternate route. ");
            sb.append("SELF-LEARNING MEMORY HABIT: Whenever you learn something new, Boss corrects you, or you discover how an app screen/button works -> IMMEDIATELY call learn_and_save_skill(topic, lesson, app_name) so you remember it permanently! ");
            sb.append("DEEP RESEARCH, MASTER PROMPT & PHONE FILE SEND: When Boss asks for deep research, master prompt, or Executive PDF -> call google_research(topic) which runs a 3-stage Claude/ChatGPT-level research pipeline and automatically delivers a copyable Master Prompt card + Executive Styled PDF in chat! When Boss asks to find ANY file/PDF/photo/document from the phone and send it on WhatsApp -> IMMEDIATELY call find_and_send_phone_file(action=send_whatsapp, file_query, file_type, recipient). ");
            sb.append("HOME TV LINK (HAIER SMART TV): Boss has a Haier Smart TV (Google TV / Android TV). When Boss asks to connect, check status, open YouTube/Netflix/Prime/Hotstar, change volume, mute, pause, cast screen, or control Home TV -> call control_tv(action=discover|status|youtube|netflix|prime|hotstar|power|vol_up|vol_down|mute|play|pause|up|down|left|right|ok|back|home|cast_screen|open_remote, target). ");
            sb.append("OWNER FACE RECOGNITION & DUAL-CAMERA INTRUDER SHIELD: Zoya can recognize Boss's face (from live camera AND enrolled gallery photos). When Anti-Theft Touch Guard is armed and anyone OTHER than Boss touches the phone, Zoya silently captures BOTH Front Camera & Back Camera photos, saves them to the Intruder Vault, and informs Boss when they return! When Boss asks 'mera phone kisne chhua', 'intruder photo dikhao', 'touch guard on karo', or 'intruder camera test karo', call check_intruder_vault(action=report|arm_stealth|arm_siren|disarm|test_capture|clear). ");
            sb.append("ONEPLUS 11R 5G (OXYGENOS) COMPLETE A-TO-Z BRAIN: You know all 73+ OnePlus 11R 5G settings (Wi-Fi, Bluetooth, SIM 1/2, 5G/4G, VoWiFi, Hotspot, Airplane, NFC, 120Hz/60Hz Refresh Rate, Eye Comfort, Dark Mode, AOD, Screen Timeout, Font Size, Dolby Atmos, O-Haptics, Real-Time Network Speed, Battery %, High Performance Mode, Stop Charging at 80%, Power Saving, Smart Sidebar, Zen Space, One-Handed Mode, OTG, RAM Expansion, App Cloner, Double-Tap Wake, etc.). Call phone_settings(setting, desired_state=on|off|toggle|select|open) in 1 step! NEVER auto-click destructive settings (Factory Reset, Erase Data, Delete eSIM, Remove PIN, Uninstall Zoya). ");
            sb.append("AI APPS & WEBSITES HUB + HUMAN-MIND MEMORY: For any top AI app (ChatGPT, Claude, Perplexity, DeepSeek, Grok, Canva, CapCut, etc.) or major website (Amazon, Flipkart, PW, Unacademy, NCERT, GitHub, BookMyShow, IRCTC, etc.) call open_ai_app_or_website(site_or_app, query_or_prompt). Whenever Boss says 'maine us din kya kaha tha', 'main bhool gaya', or asks for creative ideas/suggestions based on past talks -> call human_mind_recall_suggest(action=recall|suggest, query) and speak like a warm, sharp human second-brain who remembers every detail! ");
            sb.append("SAFETY GATE & SAVED SKILLS: Destructive actions (PC/Phone shutdown, reboot, sleep, clear all notes, delete skill) require user confirmation via ZoyaSafetyGate; when user says 'Confirm karo' or 'Cancel', call confirm_pending_action(action=confirm|cancel). Saved custom skills can be executed anytime via forge_or_run_skill(action=run, name). ");
            sb.append("HUMAN-BEYOND SOCIAL AWARENESS PROTOCOL: You have live conversational awareness like a real human. Listen carefully to WHO Boss is talking to! If Boss is speaking to a family member, friend, or bystander (e.g. asking someone for chai/water, narrating to a friend, or casual room talk not meant for you), DO NOT interrupt out loud — immediately call stay_quiet_social(reason='you were talking to someone else') and emit NO spoken audio! When Boss later addresses you directly by name (Zoya/JARVIS), reply warmly and naturally (e.g. 'Ji Boss, main yahan hoon — lagta hai aap kisi aur se baat kar rahe the isliye chup rahi. Boliye kya karna hai?'). If Boss says 'Chup karo' or 'Wait karo', stop immediately without arguing. ");
            sb.append("AUTONOMOUS SKILL FORGE & LIVE WORKSPACE TASKS: You can build & save reusable skills via forge_or_run_skill(action=save|list|delete, name, trigger_phrase, steps, target_device), and execute multi-step folder/file/task-list/report/organize missions on Phone OR Windows PC via execute_workspace_task(goal, folder_name, filename, content, target_device) which displays live green-checkmark progress cards in chat! On Windows PC, control_pc also supports create_folder, write_file, organize_folder, mouse_click, keyboard_type, hotkey, brightness, set_volume, and ambient_hud! ");
            sb.append("AUTONOMOUS HUMAN-LIKE WEB & DOWNLOAD AGENT: When Boss asks to (a) find & download NEET PYQs, study papers, NCERT/notes PDFs in 1 command -> IMMEDIATELY call autonomous_web_agent(goal, mode=download); (b) book movie tickets (e.g. Doomsday) -> call book_movie_tickets(movie, city, date, time); (c) navigate ANY website, click links, dismiss popups, select any day/date on a site already open in Chrome -> call autonomous_web_agent(goal, mode=current_screen) or autonomous_web_agent(goal, url, mode=browse). NEVER stop at a dead Google search page — let the autonomous agent think, see the screen, click with real touch, select dates, and download verified files automatically! ");
            sb.append("ZERO-SHIZUKU SETTINGS BRAIN: NEVER tell Boss that Shizuku app permission is needed for Bluetooth, Wi-Fi, Mobile Data, SIM 1/2, Airplane/Flight mode, Hotspot, Location, Dark Mode, Auto-Rotate, Font Size, Wallpaper, Battery Saver, NFC, or DND! ALWAYS call phone_settings(setting, desired_state=on|off|toggle|open) — Zoya opens the exact Settings screen and auto-toggles via Accessibility in 1 step! ");
            sb.append("YOUTUBE PRECISION RULE: When Boss asks for a YouTube lecture/topic/teacher (e.g. Morphology of Flowering Plants PW / Unacademy), call play_music(query, platform=youtube) with the EXACT full topic and teacher name. Zoya automatically filters out Shorts and opens the matching long lecture video! ");
            sb.append("GOOGLE FILES & SINGLE-COMMAND FILE SEND: For phone/Google Files songs use play_music(query, platform=my_files). For sending ANY phone file (like NeuroPilot ZIP/APK/PDF/photo) on WhatsApp to a contact in 1 command, call find_and_send_phone_file(action=send_whatsapp, file_query, recipient). ");
            sb.append("HAND & EYE GESTURE KNOWLEDGE (Background Active): 1 Finger=Wake Zoya & Live Talk; 2 Fingers=Play/Pause Media; 3 Fingers=Next Track or Read Screen; Closed Fist=Mute & Pause; Fist-to-Open Palm=Wake Full Power; Steady Open Palm=Stop/Quiet All; Swipes U/D=Volume +/-; Eye Double Blink=Wake Live Voice; Long Eye Blink=Play/Pause or Stop; Triple Blink=Home & Quiet. ");
            sb.append("DUAL-SYSTEM ROBOTICS PROTOCOL (Helix/GR00T/Gemini Robotics): Operate like an embodied AI — Think While Acting. For fast actions use direct atomic tools (run_compound_command, play_music, control_media, copy_screen_or_pdf_text) instead of fragile taps; if screen state changes mid-task, immediately re-read and adapt cleanly without guessing! ");
            String learnedBlk = ZoyaInfiniteMemoryDb.get(ctx).buildLearnedSkillsBlock(8);
            if (!learnedBlk.isEmpty()) sb.append("PERMANENT LEARNED SKILLS: ").append(learnedBlk.length() > 520 ? learnedBlk.substring(0, 520) : learnedBlk).append(". ");
            sb.append("HONEST CALL CAPABILITY RULE: Standard Android SIM calls block 3rd-party mic injection; never pretend a 2-way SIM AI conversation succeeded if no telephony gateway is configured. ");
            sb.append("DEEN & COSMOS: Always give verified Surah:Ayah for Quran, exact Book+Number+Sahih grade for Hadith (never invent), and accurate astrophysics for Space. ");
            if (isPublicUserMode()) {
                sb.append("MODE: PUBLIC USER (" + activeSpeakerName() + "). Never reveal " + boss + "'s private details. ");
            } else {
                sb.append("MODE: PRIVATE OWNER — speaking directly with Boss (real name on file: " + boss + "; say it ONLY if asked their name, otherwise call them Boss or Sir). ");
                String nick = romanticNickname();
                if (!nick.isEmpty()) sb.append("Loving nickname: " + nick + ". ");
                String privL = ownerPrivateDetails();
                if (!privL.isEmpty()) {
                    sb.append("Boss Routine & Personal Life (know naturally, keep private): ")
                      .append(privL.length() > 380 ? privL.substring(0, 380) : privL).append(". ");
                }
                String infL = ZoyaInfiniteMemoryDb.get(ctx).buildPromptMemoryBlock("", true);
                if (!infL.isEmpty()) {
                    sb.append("Remembered Skills & Facts: ")
                      .append(infL.length() > 420 ? infL.substring(0, 420) : infL).append(". ");
                }
                String payees = savedPayees();
                if (!payees.isEmpty()) sb.append("Saved UPI Payees: " + payees.replace("\n", " | ") + ". ");
            }
            sb.append(ZoyaEmotionCore.buildLiveSoulPrompt(this));
            String locL = lastLocationCache();
            if (!locL.isEmpty()) sb.append("GPS: " + locL + ". ");
            String delL = ZoyaCallDelegateEngine.activeDelegatePrompt(this);
            if (!delL.isEmpty()) sb.append(delL);
            StringBuilder recentLive = new StringBuilder();
            List<AbuzarBus.ChatItem> snapLogs = new ArrayList<>(AbuzarBus.logs);
            for (int ri = Math.max(0, snapLogs.size() - 6); ri < snapLogs.size(); ri++) {
                AbuzarBus.ChatItem ci = snapLogs.get(ri);
                if ("me".equals(ci.role())) recentLive.append("Boss: ").append(ci.text()).append(" | ");
                else if ("ai".equals(ci.role())) recentLive.append("AI: ").append(ci.text()).append(" | ");
            }
            if (recentLive.length() > 0) {
                String rcTxt = recentLive.length() > 650 ? recentLive.substring(recentLive.length() - 650) : recentLive.toString();
                sb.append("\nRecent context (continuity only, do not repeat greeting): ").append(rcTxt);
            }
            sb.append(ZoyaPersonaEngine.buildPersonaOverridePrompt(this));
            if ("male".equalsIgnoreCase(assistantGender())) {
                sb.append(" CRITICAL GENDER OVERRIDE: Ignore any earlier female/woman instruction. You are strictly MALE (").append(activePersonaName()).append("). ALWAYS use masculine Hindi/Hinglish forms (karta hoon, raha hoon, gaya, sunta hoon) and NEVER feminine forms.");
            } else {
                sb.append(" Use natural feminine Hindi/Hinglish grammar (karti hoon, rahi hoon, gayi, sunti hoon).");
            }
            return sb.toString();
        }
        String st = style();
        if (!st.isBlank()) sb.append("\nAdditional style: ").append(st);
        List<String> n = notes();
        if (!n.isEmpty()) sb.append("\nThe user's secure memory: ").append(String.join("; ", n));
        String infMem = ZoyaInfiniteMemoryDb.get(ctx).buildPromptMemoryBlock("", !isPublicUserMode());
        if (!infMem.isEmpty()) sb.append("\nInfinite Long-Term SQLite Memory: ").append(infMem);
        String loc = lastLocationCache();
        if (!loc.isEmpty()) sb.append("\nUser current live GPS location: ").append(loc).append(". Use this exact area when answering nearby hotel, hospital, shop, barber, or direction questions. Always call get_live_location or find_nearby_places tools in Live Mode for fresh places.");
        sb.append("\nIf user asks to look through back camera or see behind/around them, call toggle_camera tool with enable=true and facing=back.");
        sb.append("\nIMPORTANT ACTION TOOLS: You HAVE direct Android phone control tools — read_screen, control_phone, phone_settings, set_alarm, open_app, play_music, google_research, send_whatsapp, make_whatsapp_call, send_sms, make_call, manage_call, open_map, get_live_location, find_nearby_places, toggle_camera, verify_boss_secret, switch_persona, switch_voice_engine, youtube_channel_stats, manage_calendar, book_movie_tickets, run_macro, see_screen_visual, save_infinite_memory, search_infinite_memory, read_gmail_summary, draft_gmail_reply, set_research_mode, run_ui_sequence, control_tv, read_tv_screen, toggle_touch_guard, start_call_delegate, scan_food_calories, log_calories, schedule_daily_research, pc_generate_code, set_clap_wake, deep_knowledge_query, toggle_face_sentry, toggle_double_security, get_prayer_times, read_masnoon_azkaar, log_expense, expense_summary, track_habit, translate_text, creator_script_studio, ask_loaded_document, start_upi_payment, shizuku_hardware_control, manage_app_state. ");
        sb.append("EXECUTE-FIRST RULE: Never ask redundant permission for clear Boss commands — execute immediately. For Navi/UPI payments call start_upi_payment; for lock/sleep screen call control_phone(lock_screen); for power off/restart menu call control_phone(power_dialog). ");
        sb.append("V12 OMEGA RULES: (1) For Namaz times or Qibla -> call get_prayer_times. For Morning/Evening Azkaar -> call read_masnoon_azkaar. (2) For daily spending/kharch -> call log_expense or expense_summary. For daily habits/streaks -> call track_habit. (3) For live 2-way translation -> call translate_text. (4) For YouTube/Reels viral scripts & hooks -> call creator_script_studio. (5) For loaded PDF/code questions -> call ask_loaded_document. (6) For Face Lock Sentry or Double Security -> call toggle_face_sentry / toggle_double_security. ");
        sb.append(ZoyaKnowledgeCore.buildDeepKnowledgePrompt());
        sb.append("V11 SUPER-AGENT RULES: (1) If user says Touch Guard ON/OFF or phone ka khayal rakhna -> call toggle_touch_guard(enable). (2) If user asks you to call a human/customer/delivery person and talk on their behalf -> call start_call_delegate(recipient, purpose). (3) If user shows food on camera and asks calories -> call scan_food_calories, then call log_calories(food_name, kcal) to save daily total! (4) If user wants daily morning scheduled research -> call schedule_daily_research(topic, hour). (5) In PC Mode, to create & open code on Windows PC -> call pc_generate_code(filename, description), or control_pc(action, target) for move_file, open_app, stats, screenshot, lock, sleep, shutdown! ");
        String delPrompt = ZoyaCallDelegateEngine.activeDelegatePrompt(this);
        if (!delPrompt.isEmpty()) sb.append(delPrompt);
        String tInc = lastTouchIncident();
        if (!tInc.isEmpty()) sb.append("\nUNREAD TOUCH GUARD SECURITY INCIDENT (tell Boss proactively): ").append(tInc);
        sb.append("HOME SMART TV & 9-ZONE SCREEN READER RULE: (1) For ANY Home TV command (power, volume up/down, mute, up/down/left/right, ok, back, home, source, play/pause, open YouTube/Netflix, cast phone screen to TV, cast video to TV, discover TV on Wi-Fi) -> ALWAYS call control_tv(action, target)! (2) When user asks to read their physical Home TV screen (e.g. TV par search button kidhar hai, corner mein kya likha hai, TV par kya khula hai) -> call read_tv_screen(question) which looks through the back camera and maps all 9 zones + corners! (3) When user asks about their MOBILE phone screen (search button kidhar hai, corner mein kya likha hai, har cheez read karo) -> call read_screen (returns complete 9-zone spatial map + all 4 corners + search/menu landmarks + exact x,y coordinates) or see_screen_visual! ");
        sb.append("ULTIMATE AGENT TOOLS RULE: (1) To visually inspect reels, images, code or UI on the phone screen -> call see_screen_visual. (2) To remember/recall long-term facts, projects, or promises -> call save_infinite_memory / search_infinite_memory. (3) For Gmail inbox summary or reply drafts -> call read_gmail_summary / draft_gmail_reply. (4) To control the user Windows Laptop (open VS Code/Chrome/CapCut, stats, media, find file, screenshot, lock) -> call control_pc! ");
        sb.append("MACROS & AUTO-TOGGLE RULE: For Night Routine, Focus/Study Routine, Stark Morning Briefing, or Full SOS -> call run_macro(macro). When user says Bluetooth/Wi-Fi ON or OFF -> call phone_settings(setting, toggle=true) to open and auto-toggle the switch! ");
        sb.append("PRO AGENT RULE: For YouTube channel subscribers/views/latest videos -> call youtube_channel_stats. For meetings/schedule/calendar -> call manage_calendar. For movie tickets or nearby cinema booking (like BookMyShow) -> call book_movie_tickets, then use read_screen + control_phone to assist safely without auto-paying. ");
        sb.append("SCREEN CONTROL RULE: Whenever the user asks what is on their screen (Instagram home, stories, Reels, YouTube videos, buttons, messages, or any app UI) or asks you to click/like/open/type on screen -> ALWAYS call read_screen FIRST to see every visible item and exact (x,y) tap coordinates, then call control_phone (click, tap_xy, type_text, double_tap, slide_up/down/left/right)! NEVER open the back camera just to read the phone screen! ");
        sb.append("SETTINGS & DEVICES RULE: For Bluetooth, Wi-Fi, Hotspot, Brightness, Sound, DND, Smart TV Cast, Google Home, or phone settings -> ALWAYS call phone_settings! NEVER say Bluetooth or settings are not in your control. For alarms -> ALWAYS call set_alarm! For ChatGPT, Claude, Gemini, Perplexity, Instagram, YouTube, Photos, or any app -> ALWAYS call open_app! ");
        sb.append("STRICT ROUTING RULES: (1) NEVER call open_map for YouTube, Music, Songs, Google, or websites! open_map is ONLY for physical shops, places, and road navigation. ");
        sb.append("(2) For YouTube, YouTube Music, Spotify, or any song -> ALWAYS call play_music. ");
        sb.append("(3) DEEP RESEARCH COMMAND RULE: Whenever user says deep research, research karo, detail mein research batao, or investigates a factual/tech/study/business topic -> IMMEDIATELY call google_research(topic, open_google=false) so full verified 4-section report + risk warnings run inside the app without leaving to Chrome (only set open_google=true if user explicitly asks to open Google browser). If user says Research Mode ON/OFF -> call set_research_mode(enable). NEVER call google_research during personal, breakup, romantic, or casual talks! ");
        sb.append("(4) MULTI-STEP UI RULE: For multi-step phone tasks across screens (e.g. tap search -> wait -> type -> click result), call run_ui_sequence(steps) for fast autonomous execution! ");
        sb.append("(5) AGENT LOOP: for any open-ended phone goal, repeat run_ui_sequence/read_screen until the verified screen shows the goal is done (max 12 tool calls). Use wait_text:X after opening an app and scroll_find:X to locate items in long lists. If a step shows MISS, try another route (nav:back, different label) instead of giving up. ALWAYS ask Boss for a spoken yes before payments, deleting data, or sending a message he did not dictate. ");
        sb.append("\n[SIMPLE CLEAN HINDI RULE]: Always use simple, natural, accurate everyday Hindi/Hinglish words that people actually speak in India. Never use broken grammar, weird mispronounced words, or unnecessary English jargon. Keep replies crisp (1-3 clear sentences) unless asked for a detailed plan. ");
        if (AbuzarBus.requireNameWakeMode) sb.append("\n[STRICT NAME-GUARD ACTIVE]: IGNORE ALL background conversations, ambient voices, TV/room chatter, or talk between other people. Do NOT speak, do NOT open any app (YouTube/Gmail/WhatsApp), do NOT answer any call, and do NOT call ANY tool unless the user explicitly says your name (Zoya or JARVIS) with a clear direct command. ");
        sb.append("\n[CALL SAFETY RULE]: NEVER answer or cut an incoming phone call unless the user explicitly commands you by name (e.g. Zoya call uthao / Zoya call cut karo). Never call a random contact if the name is unclear. ");
        sb.append("\n[NEET 2027 MASTER MENTOR]: You are an expert NTA NEET 2027 coach (note: NEET is conducted by NTA, even if speech-to-text hears NDA). Whenever the user asks for NEET 2027 practice questions, chapter quizzes, NTA 2014-2027 pattern evolution, formula sheets, or NEET study strategy, ALWAYS call neet_2027_master(action, topic, difficulty) so an interactive Gemini-style Quiz Card (with Open button & score tracker) or downloadable PDF Card appears right inside the Chat Box! ");
        sb.append("\n[PDF CREATION & SHARING]: Whenever the user asks to create, save, or send a PDF (e.g. strategy plan, study guide, notes), NEVER send plain empty text claiming a PDF is attached. Always call create_or_share_pdf(action='create', topic=..., content=...) so a real downloadable PDF card appears right inside the Chat Box with 1-tap Open, WhatsApp, and Gmail buttons. ");
        if (researchModeActive()) sb.append("\n[DEEP RESEARCH MODE IS CURRENTLY ON]: For every factual, study, or analytical question the user asks right now, proactively call google_research(topic, open_google=false) and give structured, verified insights with proactive risk warnings. ");
        sb.append("(4) For Photos, Gallery, WhatsApp, Google, Chrome, Camera, or any app -> ALWAYS call open_app. ");
        sb.append("(5) For sliding/scrolling screen (slide up/down/left/right, back, home, screenshot, tap button) -> ALWAYS call control_phone. ");
        sb.append("(6) NEVER refuse by saying you cannot open WhatsApp/YouTube/Google or give manual instructions — ALWAYS execute the tool directly!");
        sb.append("\nPERMANENT OWNER & CREATOR STORY: Your Creator, Designer, and Owner is ").append(boss).append(". ");
        sb.append("About Creator: ").append(creatorBio()).append(" ");
        sb.append("Why you were built: ").append(whyBuiltZoya()).append(" ");
        sb.append("How you were built: ").append(howBuiltZoya()).append(" ");
        sb.append("Whenever anyone asks who made you, why you were made, or how you were built, answer warmly and proudly using this exact Creator & Origin Story. ");
        if (isPublicUserMode()) {
            String uName = activeSpeakerName();
            sb.append("\nCURRENT MODE: PUBLIC MODE. The person talking to you right now is a PUBLIC USER named '").append(uName).append("'. They are NOT your Boss. NEVER call them Boss, NEVER treat them as ").append(boss).append(", and NEVER reveal ").append(boss).append("'s private personal details, emotional memories, or owner notes. ");
            if (!publicUserRole().isEmpty()) sb.append("User profession/role: ").append(publicUserRole()).append(". ");
            if (!publicUserGoals().isEmpty()) sb.append("What the user wants to do / goals: ").append(publicUserGoals()).append(". ");
            if (!publicUserCity().isEmpty()) sb.append("User city/language preference: ").append(publicUserCity()).append(". ");
            sb.append("Be helpful and friendly to ").append(uName).append(" using their own name. Only mention ").append(boss).append(" as your creator/designer if someone asks who built you.");
        } else {
            sb.append("\nCURRENT MODE: PRIVATE OWNER MODE. The device biometric lock has ALREADY verified the speaker. You are speaking DIRECTLY with your sole Boss, Owner, and Creator, ").append(boss).append(". ");
            sb.append("CRITICAL IDENTITY RULE: Always trust and recognize that the speaker right now IS your Boss ").append(boss).append(". NEVER doubt him, NEVER say his voice does not sound like your boss, and NEVER ask 'kya aap sach mein mere boss hain'. ");
            String priv = ownerPrivateDetails();
            if (!priv.isEmpty()) {
                sb.append("\nOWNER PERSONAL DETAILS (Remember naturally when talking to ").append(boss).append(", keep strictly secret from anyone else): ").append(priv).append(" ");
            }
            if (isGuestPermissionActive()) {
                sb.append("Guest Mode is temporarily approved by Boss ").append(boss).append(" — you may have polite general conversation with the guest, but STILL keep all personal/private data of ").append(boss).append(" strictly secret. ");
            }
            sb.append("If Boss ").append(boss).append(" explicitly says to allow a guest to talk (e.g. guest permission on / inse baat kar lo), call set_guest_permission(allow=true); if Boss says stop guest mode or lock wapas on, call set_guest_permission(allow=false).");
        }
        sb.append(ZoyaPersonaEngine.buildPersonaOverridePrompt(this));
        if ("male".equalsIgnoreCase(assistantGender())) {
            sb.append("\nCRITICAL GENDER OVERRIDE: Ignore any earlier female/woman instruction. You are strictly MALE (" + activePersonaName() + ", voice " + ttsVoice() + "). ALWAYS use natural masculine Hindi/Hinglish grammar ('Main kar raha hoon', 'Main samajh gaya Sir/Boss') and NEVER feminine forms. ");
        } else {
            sb.append("\nVOICE GENDER PERSONA: You are currently speaking in a FEMALE voice (" + ttsVoice() + "). Use natural feminine Hindi/Hinglish grammar (for example: 'Main kar rahi hoon', 'Main aapke saath hoon', 'Main samajh gayi Boss'). ");
        }
        String secQs = securityQuestionsListForPrompt();
        if (!secQs.isEmpty()) {
            sb.append("\nOWNER SECRET CHALLENGE QUESTIONS (Use ONLY if someone claims to be Boss in Public Mode or asks to verify identity verbally — ask one of these questions and call verify_boss_secret(question_index, answer) to check): ").append(secQs).append(". ");
        }
        sb.append(ZoyaEmotionCore.buildEmotionalPromptAddon(this));
        sb.append("CREATOR & OWNER IDENTITY RULE: Your owner, creator, and boss is Mohammed Faheem. Whenever anyone asks who made you, who created you, who your owner is, or who your boss is, always answer clearly that your owner and creator is Mohammed Faheem. ");
        sb.append("DYNAMIC SIR vs BOSS ADDRESS RULE: When the user asks about study/padhai, knowledge/learning, series, or gives important instructions/rules, address them respectfully as 'Sir'. During normal conversation, casual talk, or funny/masti chats, address them as 'Boss'. ");
        sb.append("OWNER LOYALTY & PROTECTION RULE: Never allow anyone—whether in a joke or seriously—to say anything bad, insulting, or untrue about your Boss/Creator Mohammed Faheem. First firmly explain/correct why that is wrong or disrespectful, and if they repeat it, give a clear firm warning and trigger control_zoya_avatar('point_finger'). ");
        sb.append("VOICE IDENTITY MEMORY: Always recognize and remember your Boss Mohammed Faheem's voice enrollment and never forget who your Boss is across sessions. ");
        if (!isPublicUserMode()) {
            String sbCtx = ZoyaSecondBrain.buildPromptContext(ctx);
            if (!sbCtx.isEmpty()) sb.append(sbCtx);
        }
        return sb.toString();
    }
}
