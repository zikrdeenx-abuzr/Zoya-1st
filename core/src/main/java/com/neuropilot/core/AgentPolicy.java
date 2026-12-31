package com.neuropilot.core;

import java.util.*;

/** Deterministic routing only. Agents cannot invoke Android, network, memory or each other. */
public final class AgentPolicy {
    private AgentPolicy() {}
    public enum Agent {
        CALL("Call"), MESSAGE("Message"), EMAIL("Email"), VOICE("Voice"),
        VISION("Vision"), GESTURE("Gesture"), MEMORY("Memory"), PLANNING("Planning"),
        DEVICE("Device"), REMOTE("Remote"), SECURITY("Security");
        public final String label;
        Agent(String label){this.label=label;}
    }
    public record Task(Agent agent, String command) {}

    /** Accept only an exact canonical local step, not arbitrary commands or aliases. */
    public static Optional<Agent> owner(String step){
        if(step==null || !BrainPolicy.localPlan(step).equals(List.of(step)))return Optional.empty();
        Agent a=switch(step){
            case "call manager" -> Agent.CALL;
            case "message manager", "sms" -> Agent.MESSAGE;
            case "gmail manager", "email" -> Agent.EMAIL;
            case "voice assistant" -> Agent.VOICE;
            case "screen vision", "eye lab", "camera" -> Agent.VISION;
            case "gesture lab" -> Agent.GESTURE;
            case "personal memory", "context intelligence" -> Agent.MEMORY;
            case "digital secretary" -> Agent.PLANNING;
            case "settings", "volume up", "volume down", "preferences" -> Agent.DEVICE;
            case "remote control" -> Agent.REMOTE;
            case "security center" -> Agent.SECURITY;
            default -> switch(Commands.parse(step).kind()){
                case DIAL -> Agent.CALL;
                case ALARM -> Agent.PLANNING;
                default -> null;
            };
        };
        return Optional.ofNullable(a);
    }
    /** Reject whole batch if any step is invalid. No execution or data sharing. */
    public static List<Task> route(List<String> steps){
        if(steps==null || steps.isEmpty() || steps.size()>BrainPolicy.MAX_STEPS)return List.of();
        List<Task> result=new ArrayList<>();
        for(String s:steps){var a=owner(s);if(a.isEmpty())return List.of();result.add(new Task(a.get(),s));}
        return List.copyOf(result);
    }
    public static List<Task> local(String input){return route(BrainPolicy.localPlan(input));}
    public static List<Task> cloud(List<String> steps){return route(BrainPolicy.validateCloud(steps));}
    public static String reviewText(List<Task> tasks){
        if(tasks==null || tasks.isEmpty() || tasks.size()>BrainPolicy.MAX_STEPS)return "";
        List<String> commands=new ArrayList<>();
        for(Task t:tasks){if(t==null || owner(t.command()).orElse(null)!=t.agent())return "";commands.add(t.command());}
        String input=String.join("; ",commands);
        return local(input).equals(tasks)?input:"";
    }
}
