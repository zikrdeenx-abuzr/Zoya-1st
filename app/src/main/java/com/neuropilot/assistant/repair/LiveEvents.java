package com.neuropilot.assistant.repair;

import org.json.JSONObject;
import java.util.Objects;

/** Adapter for Gemini serverContent; existing transport owns connection and audio decoding. */
public final class LiveEvents {
    public interface Sink {
        void transcript(String role, String text, boolean finished);
        void interruptPlayback();
        void turnComplete();
        void setupComplete();
    }

    private final Sink sink;

    public LiveEvents(Sink sink) {
        this.sink = Objects.requireNonNull(sink);
    }

    public void accept(JSONObject message) {
        if (message == null) return;
        if (message.has("setupComplete")) sink.setupComplete();
        JSONObject c = message.optJSONObject("serverContent");
        if (c == null) return;
        if (c.optBoolean("interrupted", false)) sink.interruptPlayback();
        emit(c.optJSONObject("inputTranscription"), "user");
        emit(c.optJSONObject("outputTranscription"), "assistant");
        if (c.optBoolean("turnComplete", false)) sink.turnComplete();
    }

    private void emit(JSONObject part, String role) {
        if (part != null && part.has("text")) {
            String t = part.optString("text", "");
            if (!t.isEmpty()) {
                sink.transcript(role, t, part.optBoolean("finished", false));
            }
        }
    }
}
