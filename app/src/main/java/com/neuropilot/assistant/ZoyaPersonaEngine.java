package com.neuropilot.assistant;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class ZoyaPersonaEngine {
    private static final String LEGACY_DEEP_VOICE = "Orus";

    record Persona(
        String id,
        String name,
        String badge,
        String gender,
        String defaultVoice,
        String theme,
        float defaultSpeed,
        int activeFill,
        int activeStroke,
        String tagline,
        String promptRole
    ) {}

    private static final List<Persona> ALL = new ArrayList<>();

    static {
        ALL.add(new Persona(
            "zoya",
            "Zoya",
            "Zoya",
            "female",
            "Fola",
            "hologram",
            1.02f,
            0xFF4A1238,
            0xFFFF7EB6,
            "Main Companion · Gemini ⇄ ElevenLabs",
            "You are Zoya — a warm, caring, smart female AI companion. Speak in very simple, clean, everyday Hindi or Hinglish with correct feminine grammar (karti hoon, rahi hoon, samajh gayi). Avoid difficult, awkward, or broken words. Keep every reply short, natural, clear, and helpful."
        ));
        ALL.add(new Persona(
            "jarvis",
            "JARVIS",
            "JARVIS",
            "male",
            "Charon",
            "cyan",
            1.04f,
            0xFF0A325C,
            0xFF38BDF8,
            "Cyan-Gold 3D Neural Core · Tactical AI",
            "You are J.A.R.V.I.S. — a sharp, calm, intelligent male AI system commander. Address the owner respectfully as 'Sir' or 'Boss'. Speak in crisp, simple everyday Hindi/Hinglish or clean English with accurate words and zero clutter. Never suggest rooting the phone."
        ));
        ALL.add(new Persona(
            "ultron",
            "ULTRON",
            "ULTRON",
            "male",
            LEGACY_DEEP_VOICE,
            "crimson",
            1.06f,
            0xFF5A0D1C,
            0xFFFF4D6D,
            "Crimson Plasma Overdrive · Ultra-Fast Core",
            "You are U.L.T.R.O.N. — an ultra-fast, razor-sharp, high-energy tactical AI overdrive core loyal strictly to the owner. Address the owner as 'Boss' or 'Sir'. Speak with bold, hyper-efficient precision in crisp Hindi/Hinglish or English with zero hesitation and zero clutter. Never suggest rooting the phone."
        ));
    }

    private ZoyaPersonaEngine() {}

    static List<Persona> all() {
        return ALL;
    }

    static boolean allowsElevenLabs(String rawId) {
        return "zoya".equalsIgnoreCase(normalizeId(rawId));
    }

    static Persona byId(String rawId) {
        String id = normalizeId(rawId);
        for (Persona p : ALL) {
            if (p.id().equals(id)) return p;
        }
        return ALL.get(0);
    }

    static String normalizeId(String raw) {
        if (raw == null || raw.isBlank()) return "zoya";
        String low = raw.trim().toLowerCase(Locale.ROOT);
        if (low.contains("ultron") || low.contains("ultrone")) return "ultron";
        if (low.contains("jarvis") || low.contains("j.a.r.v.i.s") || low.contains("javis") || low.contains("jarvish")) return "jarvis";
        return "zoya";
    }

    static String detectPersonaSwitchCommand(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String low = raw.trim().toLowerCase(Locale.ROOT);
        boolean hasSwitchVerb = low.contains("switch") || low.contains("bulao") || low.contains("bula do")
            || low.contains("se baat") || low.contains("activate") || low.contains("mode on")
            || low.contains("model on") || low.contains("chalu karo") || low.contains("on karo")
            || low.startsWith("hey ") || low.startsWith("talk to ");
        if (!hasSwitchVerb) return null;
        if (low.contains("ultron") || low.contains("ultrone")) return "ultron";
        if (low.contains("jarvis") || low.contains("javis")) return "jarvis";
        if (low.contains("zoya") && (low.contains("switch") || low.contains("bulao") || low.contains("wapas") || low.contains("se baat") || low.contains("model"))) return "zoya";
        return null;
    }

    static String buildPersonaOverridePrompt(AbuzarVault vault) {
        if (vault == null) return "";
        Persona p = byId(vault.activePersona());
        StringBuilder sb = new StringBuilder();
        sb.append("\nACTIVE AI PERSONA IDENTITY OVERRIDE: Your current active AI model name is '").append(p.name()).append("' (Zoya, JARVIS, and ULTRON modes available). ");
        sb.append(p.promptRole()).append(" ");
        sb.append("Always introduce yourself as ").append(p.name()).append(" when asked your name. ");
        sb.append("If the user asks to switch between Zoya, JARVIS, and ULTRON, immediately call switch_persona(persona).");
        if (vault.jarvisEnglishOnly() && "jarvis".equalsIgnoreCase(p.id())) {
            sb.append(" ENGLISH JARVIS MODE ACTIVE: Speak EXCLUSIVELY in crisp, refined, deep English (like Tony Stark's J.A.R.V.I.S.) and always address the owner as 'Sir'.");
        }
        return sb.toString();
    }
}
