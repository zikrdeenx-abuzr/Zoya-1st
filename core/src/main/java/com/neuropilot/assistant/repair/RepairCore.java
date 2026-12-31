package com.neuropilot.assistant.repair;

import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;

/** Thread-safe primitives. Wire to existing live session; no new network client. */
public final class RepairCore {
    private RepairCore() {}

    public enum Intent { LOCAL_MUSIC, ONLINE_MUSIC, WEB_SEARCH, PDF, CHAT_TEXT, OTHER }

    public static Intent route(String raw) {
        String s = Objects.requireNonNullElse(raw, "").toLowerCase(Locale.ROOT).trim();
        if (s.isEmpty()) return Intent.OTHER;
        if (s.matches("(?s).*(mat\\s+chalao|band\\s+karo|don't\\s+play|dont\\s+play|stop\\s+music|pause\\s+music).*")) {
            return Intent.OTHER;
        }
        boolean music = s.matches("(?s).*(music|song|gana|gaana|audio|mp3|गाना|संगीत|म्यूजिक|گانا|میوزک).*");
        boolean local = s.matches("(?s).*(my files|file manager|local|downloaded|phone me|phone mein|phone ka|mere phone|storage|device|फोन|फ़ोन|माई फाइल्स|offline|فون|مائی فائلز).*");
        if (music && local && s.contains("youtube")) return Intent.OTHER;
        if (music && local) return Intent.LOCAL_MUSIC;
        if (music && (s.contains("youtube") || s.contains("spotify"))) return Intent.ONLINE_MUSIC;
        if (s.contains("pdf") || s.contains("पीडीएफ") || s.contains("پی ڈی ایف")) return Intent.PDF;
        if ((s.contains("prompt") || s.contains("प्रॉम्प्ट") || s.contains("پرومپٹ"))
            && (s.contains("chat") || s.contains("bhej") || s.contains("de ") || s.contains("do") || s.contains("likh") || s.contains("भेज") || s.contains("بھیج"))) {
            return Intent.CHAT_TEXT;
        }
        if (s.contains("google") && (s.contains("search") || s.contains("khoj") || s.contains("सर्च"))) {
            return Intent.WEB_SEARCH;
        }
        return Intent.OTHER;
    }

    public static String extractSongTitle(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String cleaned = raw.trim()
            .replaceAll("(?i)\\b(zoya|jarvis|hey|please|mere|phone|mein|me|ke|ka|ki|andar|my\\s+files|file\\s+manager|se|jakar|jaakar|local|downloaded|offline|storage|music|song|gana|gaana|audio|play|on|karo|kro|chalao|bajao|laga\\s*do|sunao|open|kholo)\\b", " ")
            .replaceAll("[\\s,.;:!?]+", " ")
            .trim();
        return cleaned;
    }

    public enum Status { SUCCESS, FAILED, UNSUPPORTED, NEEDS_PERMISSION, PENDING }

    public static final class Result {
        public final Status status;
        public final String evidence;

        private Result(Status s, String e) {
            status = s;
            evidence = Objects.requireNonNull(e);
        }

        public static Result of(Status s, String evidence) {
            if (evidence == null || evidence.trim().isEmpty()) {
                throw new IllegalArgumentException("evidence required");
            }
            return new Result(Objects.requireNonNull(s), evidence);
        }

        public boolean canConfirm() {
            return status == Status.SUCCESS;
        }
    }

    /** Bounded queue for outbound live PCM. Overflow requires visible recovery, not silent loss. */
    public static final class AudioQueue {
        private final ArrayBlockingQueue<byte[]> queue;
        private long generation;
        private boolean ready;
        private long dropped;

        public AudioQueue(int capacity) {
            queue = new ArrayBlockingQueue<>(capacity);
        }

        public synchronized long reset() {
            ready = false;
            queue.clear();
            return ++generation;
        }

        public synchronized boolean ready(long id) {
            if (id != generation) return false;
            ready = true;
            return true;
        }

        public synchronized long currentGeneration() {
            return generation;
        }

        public synchronized boolean offer(long id, byte[] pcm) {
            if (!ready || id != generation || pcm == null || pcm.length == 0 || pcm.length % 2 != 0) return false;
            if (!queue.offer(pcm.clone())) {
                dropped += queue.size() + 1;
                queue.clear();
                ready = false;
                return false;
            }
            return true;
        }

        public synchronized byte[] poll(long id) {
            return ready && id == generation ? queue.poll() : null;
        }

        public synchronized long dropped() {
            return dropped;
        }
    }

    /** Keep independent transcript IDs per speaker/turn; adapter decides delta vs snapshot. */
    public static final class Transcript {
        private final Map<String, String> partial = new HashMap<>();
        private final Set<String> finished = new HashSet<>();

        public synchronized String update(String id, String value, boolean delta, boolean end) {
            Objects.requireNonNull(id);
            Objects.requireNonNull(value);
            if (finished.contains(id)) return null;
            String next = delta ? partial.getOrDefault(id, "") + value : value;
            if (next.length() > 100_000) throw new IllegalArgumentException("transcript too large");
            if (end) {
                partial.remove(id);
                finished.add(id);
            } else {
                partial.put(id, next);
            }
            return next;
        }

        public synchronized String current(String id) {
            return partial.getOrDefault(id, "");
        }

        public synchronized void reset() {
            partial.clear();
            finished.clear();
        }
    }

    public static boolean freshScreen(String expected, String observed, long ageMs) {
        return expected != null && expected.equals(observed) && ageMs >= 0 && ageMs <= 1500;
    }

    public static Result callCapability(boolean authorizedGateway, boolean consent) {
        if (!consent) return Result.of(Status.PENDING, "User approval required");
        if (!authorizedGateway) {
            return Result.of(
                Status.UNSUPPORTED,
                "Two-way AI calling needs a configured telephony gateway; SIM dial is not AI calling"
            );
        }
        return Result.of(Status.PENDING, "Await actual gateway connection and bidirectional audio verification");
    }
}
