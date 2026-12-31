package com.neuropilot.core;

import java.util.List;

/** Local-first routing, never executes an action or grants permission to a provider. */
public final class HybridPolicy {
    private HybridPolicy() {}
    public enum Mode {
        AUTO_GEMINI("Auto · local first / Gemini only", true, List.of("gemini")),
        AUTO_GPT("Auto · local first / Gemini → GPT (may cost)", true, List.of("gemini", "openai")),
        AUTO_CLAUDE("Auto · local first / Gemini → Claude (may cost)", true, List.of("gemini", "claude")),
        GEMINI("Gemini only", false, List.of("gemini")),
        GPT("GPT only (may cost)", false, List.of("openai")),
        CLAUDE("Claude only (may cost)", false, List.of("claude")),
        GEMINI_GPT("Gemini → GPT (may cost)", false, List.of("gemini", "openai")),
        GEMINI_CLAUDE("Gemini → Claude (may cost)", false, List.of("gemini", "claude")),
        GPT_GEMINI("GPT → Gemini (may cost)", false, List.of("openai", "gemini")),
        GPT_CLAUDE("GPT → Claude (may cost)", false, List.of("openai", "claude")),
        CLAUDE_GEMINI("Claude → Gemini (may cost)", false, List.of("claude", "gemini")),
        CLAUDE_GPT("Claude → GPT (may cost)", false, List.of("claude", "openai"));
        public final String label;
        private final boolean auto;
        private final List<String> providers;
        Mode(String label, boolean auto, List<String> providers) {
            this.label=label; this.auto=auto; this.providers=providers;
        }
        public List<String> providers(){return providers;}
    }
    public enum Destination { LOCAL, CLOUD_REVIEW, BLOCKED }
    public record Decision(Destination destination,List<String> steps,List<String> providers) {
        public Decision { steps=List.copyOf(steps); providers=List.copyOf(providers); }
    }
    private static Decision blocked(){return new Decision(Destination.BLOCKED,List.of(),List.of());}
    public static String[] labels(){return java.util.Arrays.stream(Mode.values()).map(m->m.label).toArray(String[]::new);}
    public static String[] chatLabels(){
        String[] labels=labels();
        labels[0]="Auto chat · Gemini only";
        labels[1]="Auto chat · Gemini → GPT (may cost)";
        labels[2]="Auto chat · Gemini → Claude (may cost)";
        return labels;
    }
    public static Mode modeAt(int index){return index>=0&&index<Mode.values().length?Mode.values()[index]:null;}
    public static Decision plan(String text, Mode mode){
        if(mode==null||!BrainPolicy.validInput(text))return blocked();
        if(mode.auto){
            List<String> steps=BrainPolicy.localPlan(text);
            if(!AgentPolicy.route(steps).isEmpty())return new Decision(Destination.LOCAL,steps,List.of());
            // A parsed but unroutable local plan must not leak to cloud.
            if(!steps.isEmpty())return blocked();
        }
        if(!BrainPolicy.cloudAllowed(text))return blocked();
        return new Decision(Destination.CLOUD_REVIEW,List.of(),mode.providers());
    }
    /** Chat is not a device command. Never implicitly dispatch a local plan from a question. */
    public static Decision chat(String text,Mode mode){
        if(mode==null||!ConversationPolicy.allowed(text))return blocked();
        return new Decision(Destination.CLOUD_REVIEW,List.of(),mode.providers());
    }
}
