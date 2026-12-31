package com.neuropilot.core;

/** One foreground attempt, using a single monotonic clock in milliseconds. */
public final class FusionWindow {
    public enum Source { VOICE, HAND, EYE, VISION }
    public enum Result { WAITING, MATCH, REJECTED, IGNORED }
    public record Event(Source source, int tile, long at, double confidence) {}
    public static final long ATTEMPT_MS = 15000, ALIGN_MS = 3000;
    private final Source camera;
    private final long start;
    private Event voice, selection;
    private boolean closed;

    public FusionWindow(Source camera, long start) {
        if ((camera != Source.HAND && camera != Source.EYE) || start < 0)
            throw new IllegalArgumentException("Invalid camera or clock");
        this.camera = camera;
        this.start = start;
    }

    public void cancel() {
        closed = true;
        voice = selection = null;
    }

    public Result accept(Event event, long now) {
        if (closed) return Result.IGNORED;
        if (now < start || now - start > ATTEMPT_MS) return reject();
        // Vision context is never command evidence.
        if (event != null && event.source == Source.VISION) return Result.IGNORED;
        if (event == null || (event.source != Source.VOICE && event.source != camera)
                || event.at < start || event.at > now || now - event.at > ALIGN_MS
                || event.tile < 0 || event.tile >= FusionPolicy.TILES.size()) return reject();
        // -1 means the recognizer supplied no score or camera upstream gates already passed.
        double score = event.confidence;
        if (score != -1 && (!Double.isFinite(score) || score < 0.65 || score > 1)) return reject();
        Event previous = event.source == Source.VOICE ? voice : selection;
        if (previous != null) return previous.tile == event.tile ? Result.IGNORED : reject();
        if (event.source == Source.VOICE) voice = event;
        else selection = event;
        if (voice == null || selection == null) return Result.WAITING;
        if (voice.tile != selection.tile || Math.abs(voice.at - selection.at) > ALIGN_MS)
            return reject();
        cancel();
        return Result.MATCH;
    }

    private Result reject() {
        cancel();
        return Result.REJECTED;
    }
}
