package com.neuropilot.core;

import java.util.ArrayList;
import java.util.List;

/** Pure, deterministic diagnostics. No raw device identifiers or user content. */
public final class HealthPolicy {
    private HealthPolicy() {}
    public enum State { READY, ATTENTION, BLOCKED, UNKNOWN }
    public enum Signal { YES, NO, UNKNOWN }
    public enum Check { GUARD, DEVICE_LOCK, SECURE_CREDENTIAL, CAMERA_PERMISSION, MICROPHONE_PERMISSION,
        CAMERA_MODEL_HAND, CAMERA_MODEL_FACE, SPEECH_SERVICE, CALL_ROLE, NOTIFICATION_LISTENER, STORAGE, MEMORY, CLOUD, REMOTE }
    public record Snapshot(Signal paused, Signal unlocked, Signal credential, Signal camera, Signal microphone,
        Signal handModel, Signal faceModel, Signal speech, Signal callRole, Signal notificationListener,
        long freeBytes, Signal lowMemory) {}
    public record Result(Check check, State state, String advice) {}
    private static Result check(Check c, Signal s, State no, String yes, String remedy) {
        return s == Signal.YES ? new Result(c, State.READY, yes) : s == Signal.NO
            ? new Result(c, no, remedy) : new Result(c, State.UNKNOWN, "Could not inspect; verify manually.");
    }
    public static boolean actionAllowed(boolean paused, boolean unlocked) { return !paused && unlocked; }
    public static List<Result> evaluate(Snapshot s) {
        if (s == null) throw new IllegalArgumentException("Missing snapshot");
        var r = new ArrayList<Result>();
        r.add(check(Check.GUARD, s.paused()==Signal.YES?Signal.NO:s.paused()==Signal.NO?Signal.YES:Signal.UNKNOWN, State.BLOCKED,"Guard not paused.","Open Security Center; resume only if intended."));
        r.add(check(Check.DEVICE_LOCK,s.unlocked(),State.BLOCKED,"Device unlocked.","Unlock the device before approving actions."));
        r.add(check(Check.SECURE_CREDENTIAL,s.credential(),State.ATTENTION,"Secure credential configured.","Configure a device PIN, pattern or password."));
        r.add(check(Check.CAMERA_PERMISSION,s.camera(),State.ATTENTION,"Camera permission granted.","Grant camera access only if using gesture or eye controls."));
        r.add(check(Check.MICROPHONE_PERMISSION,s.microphone(),State.ATTENTION,"Microphone permission granted.","Grant microphone access only if using voice controls."));
        r.add(check(Check.CAMERA_MODEL_HAND,s.handModel(),State.BLOCKED,"Hand model asset present; inference unverified.","Fetch the official hand model and rebuild."));
        r.add(check(Check.CAMERA_MODEL_FACE,s.faceModel(),State.BLOCKED,"Face model asset present; inference unverified.","Fetch the official face model and rebuild."));
        r.add(check(Check.SPEECH_SERVICE,s.speech(),State.ATTENTION,"Speech recognition service detected; accuracy unverified.","Install or enable a compatible speech service."));
        r.add(check(Check.CALL_ROLE,s.callRole(),State.ATTENTION,"Call screening role held.","Opt in to call screening only if needed."));
        r.add(check(Check.NOTIFICATION_LISTENER,s.notificationListener(),State.ATTENTION,"Listener currently connected.","Check notification access only if needed."));
        r.add(new Result(Check.STORAGE,s.freeBytes()<0?State.UNKNOWN:s.freeBytes()<64L*1024*1024?State.ATTENTION:State.READY,s.freeBytes()<0?"Storage not inspected.":s.freeBytes()<64L*1024*1024?"Less than 64 MiB available; free space manually.":"At least 64 MiB available; not a performance guarantee."));
        r.add(check(Check.MEMORY,s.lowMemory()==Signal.YES?Signal.NO:s.lowMemory()==Signal.NO?Signal.YES:Signal.UNKNOWN,State.ATTENTION,"No current low-memory signal.","Close other apps manually or stop camera processing."));
        r.add(new Result(Check.CLOUD,State.UNKNOWN,"No live API probe. Test with an authorized gateway separately."));
        r.add(new Result(Check.REMOTE,State.UNKNOWN,"No network or pairing probe. Test with your own relay separately."));
        return List.copyOf(r);
    }
    public static String report(Snapshot snapshot) {
        StringBuilder out = new StringBuilder("NeuroPilot local diagnostics (not an end-to-end test)\n");
        for(Result r:evaluate(snapshot)) out.append(r.check()).append(": ").append(r.state()).append(" — ").append(r.advice()).append('\n');
        return out.toString();
    }
}
