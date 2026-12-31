package com.neuropilot.core;

import java.util.HashSet;
import java.util.Set;

/** Local deterministic policy. Missing or invalid caller identity always rings. */
public final class CallPolicy {
    private CallPolicy() {}
    public enum Mode { OFF, PERSONAL, STUDY, MEETING, SLEEP }
    public enum Action { RING, SILENCE, REJECT }
    public static String number(String value) {
        if (value == null) return "";
        String clean = value.trim().replaceAll("[ ()-]", "");
        return clean.matches("\\+?[0-9]{7,15}") ? clean : "";
    }
    public static Set<String> numbers(String input) {
        Set<String> result = new HashSet<>();
        if (input == null || input.isBlank()) return result;
        for (String part : input.split("[,;\\n]", -1)) {
            if (part.isBlank()) continue;
            String n = number(part);
            if (n.isEmpty()) throw new IllegalArgumentException("Invalid phone number");
            result.add(n);
        }
        return result;
    }
    public static Action decide(Mode mode, String caller, Set<String> priority,
                                Set<String> blocked, boolean rejectEnabled) {
        String n = number(caller);
        if (mode == null || mode == Mode.OFF || n.isEmpty() || priority == null || blocked == null) return Action.RING;
        if (priority.contains(n)) return Action.RING;
        if (rejectEnabled && blocked.contains(n)) return Action.REJECT;
        return mode == Mode.PERSONAL ? Action.RING : Action.SILENCE;
    }
}
