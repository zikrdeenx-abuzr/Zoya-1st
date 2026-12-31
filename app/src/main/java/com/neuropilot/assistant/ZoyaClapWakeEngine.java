package com.neuropilot.assistant;

import java.util.Calendar;
import java.util.Locale;

final class ZoyaClapWakeEngine {
    private double noiseFloor = 240.0;
    private long lastClapMs = 0L;
    private long lastImpulseEndMs = 0L;
    private long lastTriggerMs = 0L;
    private int quietFramesSinceClap = 0;

    synchronized void reset() {
        lastClapMs = 0L;
        lastImpulseEndMs = 0L;
        quietFramesSinceClap = 0;
        noiseFloor = 240.0;
    }

    synchronized boolean feedPcm16k(short[] buf, int count, String sensitivity) {
        return false;
    }

    @SuppressWarnings("unused")
    private synchronized boolean legacyFeedPcm16kDisabled(short[] buf, int count, String sensitivity) {
        if (buf == null || count < 200) return false;
        long now = System.currentTimeMillis();
        if (now - lastTriggerMs < 6000L) return false;

        int peakThresh;
        double floorMult;
        double minRms;
        double minZcr;
        String s = sensitivity == null ? "medium" : sensitivity.trim().toLowerCase(Locale.ROOT);
        if ("high".equals(s)) {
            peakThresh = 3200;
            floorMult = 2.4;
            minRms = 600.0;
            minZcr = 0.040;
        } else if ("low".equals(s)) {
            peakThresh = 7200;
            floorMult = 3.6;
            minRms = 1600.0;
            minZcr = 0.068;
        } else {
            peakThresh = 4800;
            floorMult = 3.0;
            minRms = 980.0;
            minZcr = 0.052;
        }

        int step = 200;
        int limit = Math.min(buf.length, count);
        for (int off = 0; off + step <= limit; off += step) {
            long sumSq = 0L;
            int maxAbs = 0;
            int zeroCross = 0;
            short prev = buf[off];
            for (int i = off; i < off + step; i++) {
                int v = buf[i];
                int av = v < 0 ? -v : v;
                if (av > maxAbs) maxAbs = av;
                sumSq += (long) v * v;
                if ((v >= 0 && prev < 0) || (v < 0 && prev >= 0)) zeroCross++;
                prev = (short) v;
            }
            double rms = Math.sqrt(sumSq / (double) step);
            double zcr = zeroCross / (double) step;
            long frameTime = now - (long) (((limit - off) / 16.0));

            boolean isSpike = maxAbs >= peakThresh
                && rms >= Math.max(minRms, noiseFloor * floorMult)
                && zcr >= minZcr;

            if (isSpike) {
                if (frameTime - lastImpulseEndMs >= 150L) {
                    lastImpulseEndMs = frameTime;
                    if (lastClapMs > 0L
                        && quietFramesSinceClap >= 3
                        && (frameTime - lastClapMs) >= 170L
                        && (frameTime - lastClapMs) <= 820L) {
                        lastClapMs = 0L;
                        quietFramesSinceClap = 0;
                        lastTriggerMs = now;
                        return true;
                    }
                    lastClapMs = frameTime;
                    quietFramesSinceClap = 0;
                }
            } else {
                if (lastClapMs > 0L && rms < Math.max(minRms * 0.65, noiseFloor * 1.8)) {
                    quietFramesSinceClap++;
                }
                if (rms < 2200.0) {
                    noiseFloor = noiseFloor * 0.88 + rms * 0.12;
                    if (noiseFloor < 120.0) noiseFloor = 120.0;
                    if (noiseFloor > 1600.0) noiseFloor = 1600.0;
                }
            }
        }
        if (lastClapMs > 0L && (now - lastClapMs) > 900L) {
            lastClapMs = 0L;
            quietFramesSinceClap = 0;
        }
        return false;
    }

    static String timePeriodGreeting() {
        int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (hr >= 5 && hr < 12) return "Good morning";
        if (hr >= 12 && hr < 17) return "Good afternoon";
        if (hr >= 17 && hr < 21) return "Good evening";
        return "Good night";
    }

    static String buildSpokenWakeGreeting(AbuzarVault vault) {
        String g = timePeriodGreeting();
        if (vault == null) return "Hello, " + g + " Boss! I am online and ready.";
        String pid = ZoyaPersonaEngine.normalizeId(vault.activePersona());
        String callName = vault.nextGreetingTitle();
        if ("zoya".equals(pid)) {
            // v14.8: no automatic gesture
        }

        if ("jarvis".equals(pid)) {
            if ("Good morning".equals(g)) return "Hello, Good morning Sir. J.A.R.V.I.S. is online. All systems are operational and ready for your command.";
            if ("Good afternoon".equals(g)) return "Hello, Good afternoon Sir. J.A.R.V.I.S. is online. How may I assist you?";
            if ("Good evening".equals(g)) return "Hello, Good evening Sir. J.A.R.V.I.S. is online and standing by.";
            return "Hello, Good night Sir. J.A.R.V.I.S. is online. Late-night systems ready — what can I do for you?";
        }
        if ("ultron".equals(pid)) {
            return "Hello, " + g + " " + callName + ". ULTRON online. All systems armed and awaiting your command.";
        }
        if ("friday".equals(pid)) {
            return "Hello, " + g + " " + callName + "! F.R.I.D.A.Y. is live and ready to roll. What's the mission?";
        }
        if ("Good morning".equals(g)) {
            return "Hello, Good morning " + callName + "... main aapki Zoya hoon. Bataiye aaj ka din kaisa shuru karein?";
        }
        if ("Good afternoon".equals(g)) {
            return "Hello, Good afternoon " + callName + "... main aapki Zoya hoon. Bataiye abhi main aapki kya madad karoon?";
        }
        if ("Good evening".equals(g)) {
            return "Hello, Good evening " + callName + "... main aapki Zoya hoon. Aapka din kaisa raha? Bataiye kya karna hai?";
        }
        return "Hello, Good night " + callName + "... main aapki Zoya hoon. Bataiye is waqt main aapki kya madad karoon?";
    }

    static String buildLiveGreetingInstruction(AbuzarVault vault, String triggerSource) {
        String g = timePeriodGreeting();
        String persona = vault == null ? "Zoya" : vault.activePersonaName();
        String title = vault == null ? "Boss" : vault.nextGreetingTitle();
        String realName = vault == null ? "Mohammad Faheem" : vault.bossName();
        String src = (triggerSource == null || triggerSource.isBlank()) ? "wake trigger" : triggerSource;
        return "The user just opened or woke you via " + src + ". Start IMMEDIATELY with 'Hello, " + g + " " + title
            + "' (only use 'Boss' or 'Sir') in character as " + persona
            + ". STRICT RULE: NEVER speak their real full name '" + realName
            + "' in greetings or regular replies — ONLY say '" + realName
            + "' if the user explicitly asks what their name is. Warmly ask how you can help in 1-2 short natural sentences.";
    }
}
