package com.neuropilot.assistant;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Big-Tech 3-State Conversational Social Awareness Engine (ATTENTIVE <-> FAMILY_FRIEND_SILENT).
 * - Immediately responds when Boss calls her name (Zoya / JARVIS / NeuroPilot) or gives direct commands.
 * - Detects when Boss is talking face-to-face with family or friends and locks into SILENT STANDBY
 *   (ignoring all surrounding talk) until Boss explicitly calls her name again.
 */
final class ZoyaSocialAwarenessEngine {
    enum Decision {
        DIRECT_ADDRESS,
        STAY_QUIET_SOCIAL,
        STAY_QUIET_EXPLICIT
    }

    record Result(Decision decision, String reason) {}

    private static final Pattern DIRECT_NAME_P = Pattern.compile(
        "(?:\\bzoya\\b|\\bjoya\\b|\\bsoya\\b|\\bjarvis\\b|\\bjervis\\b|\\bfriday\\b|\\bultron\\b|\\bneuropilot\\b|\\bbabe\\b|ज़ोया|जोया|زویا|जार्विस|जर्विस|جاروس)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final Pattern EXPLICIT_QUIET_P = Pattern.compile(
        "(?:abhi\\s+chup|chup\\s+karo|chup\\s+raho|chup\\s+ho\\s+jao|quiet\\s+raho|stay\\s+quiet|wait\\s+karo|thodi\\s+der\\s+chup|naam\\s+na\\s+loon|sirf\\s+naam|चुप\\s+करो|चुप\\s+रहो|चुप\\s+हो\\s+जाओ|چپ\\s+کرو|چپ\\s+رہو)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final Pattern DIRECT_COMMAND_P = Pattern.compile(
        "(?:can\\s+you\\s+hear\\s+me|sun\\s+rahi\\s+ho|sun\\s+raha\\s+hai\\s+kya|kya\\s+haal|assalamu|salaam|namaste|"
        + "open\\s+|kholo|khol\\s+do|play\\s+|chalao|laga\\s+do|lagao|search\\s+|download|ticket\\s+book|book\\s+karo|"
        + "flipkart|amazon|myntra|meesho|blinkit|zepto|swiggy|zomato|cart\\s+mein|order\\s+karo|shopping|"
        + "whatsapp|call\\s+karo|call\\s+lagao|alarm|timer|reminder|bluetooth|wi-?fi|hotspot|flight\\s+mode|airplane|brightness|volume|battery|"
        + "dark\\s+mode|folder\\s+banao|report\\s+banao|list\\s+banao|task\\s+list|skill\\s+banao|organize\\s+karo|"
        + "pdf\\s+banao|deep\\s+research|home\\s+tv|haier\\s+tv|youtube|spotify|google\\s+files|screenshot|camera\\s+kholo|"
        + "pc\\s+par|laptop\\s+par|desktop\\s+par|screen\\s+padho|screen\\s+dekho|fingerprint|security)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final Pattern THIRD_PARTY_TALK_P = Pattern.compile(
        "(?:kisi\\s+aur\\s+se\\s+baat|ghar\\s+ke\\s+kisi|friend\\s+ke\\s+saath|apne\\s+dost|family\\s+member|"
        + "chai\\s+le\\s+aao|paani\\s+le\\s+aao|pani\\s+de\\s+do|khana\\s+de\\s+do|khana\\s+kha\\s+lo|darwaza\\s+khol|idhar\\s+aao|udhar\\s+jao|"
        + "chalo\\s+chalte|kahan\\s+ja\\s+rahe|kya\\s+kar\\s+raha\\s+hai|baitho\\s+yaar|"
        + "\\bmummy\\b|\\bammi\\b|\\bpapa\\b|\\babbu\\b|\\bbhai\\b|\\bbhaiya\\b|\\bdidi\\b|\\bbehen\\b|\\bchacha\\b|\\bmama\\b|\\bkhala\\b|\\bbhabhi\\b|\\bdost\\b|\\bguys\\b|"
        + "yaar\\s+sun|bro\\s+sun|abe\\s+|oye\\s+|dekhna\\s+ye\\s+ignore|abhi\\s+ye\\s+ignore|"
        + "मम्मी|अम्मी|पापा|अब्बू|भाई|भैया|दीदी|बहन|चाचा|मामा|दोस्त|चाय\\s+ले\\s+आओ|पानी\\s+दे\\s+दो|खाना\\s+दे\\s+दो|इधर\\s+आओ|किसी\\s+और\\s+के\\s+साथ|امی|ابو|بھائی|دوست)",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final long ACTIVE_WINDOW_MS = 35_000L;
    private static final long SOCIAL_SILENT_LOCK_MS = 180_000L; // 3-minute silent lock during family/friend talk

    private static volatile long lastDirectAddressMs = 0L;
    private static volatile long socialSilentUntilMs = 0L;
    private static volatile int quietSinceLastDirect = 0;

    private ZoyaSocialAwarenessEngine() {}

    static void markDirectTurnNow() {
        lastDirectAddressMs = System.currentTimeMillis();
        socialSilentUntilMs = 0L;
    }

    static boolean isInSocialSilentMode() {
        return System.currentTimeMillis() < socialSilentUntilMs;
    }

    static int consumeQuietCountSinceLastDirect() {
        int c = quietSinceLastDirect;
        quietSinceLastDirect = 0;
        return c;
    }

    static Result evaluate(String rawTranscript, boolean socialAwareEnabled, boolean strictNameGuardOn) {
        if (rawTranscript == null || rawTranscript.isBlank()) {
            return new Result(Decision.DIRECT_ADDRESS, "");
        }
        String t = rawTranscript.trim();
        String low = t.toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();

        // 1. Explicit "Chup karo / Stay quiet" ALWAYS silences and locks until name is called
        if (EXPLICIT_QUIET_P.matcher(low).find()) {
            socialSilentUntilMs = now + SOCIAL_SILENT_LOCK_MS;
            quietSinceLastDirect++;
            return new Result(Decision.STAY_QUIET_EXPLICIT, "paused until you call my name");
        }

        // 2. Calling Zoya / JARVIS / NeuroPilot ALWAYS unlocks social silence & starts attentive dialogue
        if (DIRECT_NAME_P.matcher(low).find()) {
            markDirectTurnNow();
            return new Result(Decision.DIRECT_ADDRESS, "named_direct");
        }

        // 3. If Strict Name-Only Guard is ON, stay silent until name is spoken
        if (strictNameGuardOn) {
            quietSinceLastDirect++;
            return new Result(Decision.STAY_QUIET_SOCIAL, "waiting for your name call");
        }

        // 4. If Social Awareness is OFF, behave as normal open conversation
        if (!socialAwareEnabled) {
            markDirectTurnNow();
            return new Result(Decision.DIRECT_ADDRESS, "awareness_off");
        }

        // 5. Family / Friends / Third-party talk detected -> LOCK into silent standby until Boss calls name!
        if (THIRD_PARTY_TALK_P.matcher(low).find() && !DIRECT_COMMAND_P.matcher(low).find()) {
            socialSilentUntilMs = now + SOCIAL_SILENT_LOCK_MS;
            lastDirectAddressMs = 0L;
            quietSinceLastDirect++;
            return new Result(Decision.STAY_QUIET_SOCIAL, "Boss talking to family/friends (name-only standby)");
        }

        // 6. While locked in family/friend silent standby, IGNORE everything until Boss calls her name!
        if (now < socialSilentUntilMs) {
            socialSilentUntilMs = now + SOCIAL_SILENT_LOCK_MS;
            quietSinceLastDirect++;
            return new Result(Decision.STAY_QUIET_SOCIAL, "family/friends talk active — call 'Zoya' or 'JARVIS'");
        }

        // 7. Direct assistant command -> respond immediately & open 35s attentive window
        if (DIRECT_COMMAND_P.matcher(low).find()) {
            markDirectTurnNow();
            return new Result(Decision.DIRECT_ADDRESS, "direct_command");
        }

        // 8. Active 35-second dialogue window -> stay smoothly engaged on follow-ups
        if (lastDirectAddressMs > 0L && (now - lastDirectAddressMs) <= ACTIVE_WINDOW_MS) {
            markDirectTurnNow();
            return new Result(Decision.DIRECT_ADDRESS, "active_followup");
        }

        // 9. Greetings ("hello", "hi") outside silent lock -> respond naturally
        if (low.matches(".*\\b(hello|hi|hey|hlo|suno|sun|batao|help|madad)\\b.*")) {
            markDirectTurnNow();
            return new Result(Decision.DIRECT_ADDRESS, "direct_greeting");
        }

        // 10. Unaddressed room chatter outside active window -> stay quiet politely
        quietSinceLastDirect++;
        return new Result(Decision.STAY_QUIET_SOCIAL, "waiting for 'Zoya' or 'JARVIS'");
    }
}
