package com.neuropilot.assistant;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class ZoyaKnowledgeCore {
    record KnowledgeEntry(String domain, String title, String reference, String grade, String summary) {}

    private static final List<KnowledgeEntry> CATALOG = new ArrayList<>();

    static {
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Cosmic Creation & Origin of Life",
            "Surah Al-Anbiya (21:30)",
            "Quran (Verified)",
            "Heavens and earth were once a joined entity before Allah split them apart, and every living thing was created from water."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Expansion of the Universe",
            "Surah Adh-Dhariyat (51:47)",
            "Quran (Verified)",
            "Allah built the heaven with might and continuously expands it (Wa inna la-musi'un)."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Precision of the Seven Heavens & Cosmic Harmony",
            "Surah Al-Mulk (67:3-5)",
            "Quran (Verified)",
            "Allah created seven heavens in layers without any flaw or inconsistency, adorning the lowest heaven with brilliant lamps."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Orbits of Sun, Moon & Celestial Bodies",
            "Surah Ya-Sin (36:38-40)",
            "Quran (Verified)",
            "The sun runs toward its appointed term, the moon has measured phases, and every celestial body swims precisely in its own orbit."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Origin of Iron Sent Down",
            "Surah Al-Hadid (57:25)",
            "Quran (Verified)",
            "Allah sent down iron (anzalna al-hadid) wherein is great strength and many benefits for humanity."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Ayat al-Kursi — Supreme Knowledge & Sovereignty",
            "Surah Al-Baqarah (2:255)",
            "Quran (Verified)",
            "Allah is the Ever-Living, Sustainer of all existence; neither slumber nor sleep overtakes Him, and His Kursi encompasses the heavens and the earth."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Ease After Hardship",
            "Surah Al-Inshirah (94:5-6)",
            "Quran (Verified)",
            "Indeed, with hardship comes ease; indeed, with hardship comes ease — repeated twice for certainty and comfort."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Tawakkul (Reliance on Allah) & Provision",
            "Surah At-Talaq (65:2-3) & Aal-e-Imran (3:173)",
            "Quran (Verified)",
            "Whoever fears Allah, He makes a way out and provides from unexpected sources; Hasbunallahu wa ni'mal wakeel."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Dua of Hazrat Yunus (A.S.) in Distress",
            "Surah Al-Anbiya (21:87)",
            "Quran (Verified)",
            "La ilaha illa Anta Subhanaka inni kuntu minaz-zalimin — supplication for relief during deep distress."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Hope & Mercy of Allah",
            "Surah Az-Zumar (39:53)",
            "Quran (Verified)",
            "Never despair of the mercy of Allah; indeed Allah forgives all sins when one turns back in sincere repentance."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Verification of Information (Tabayyun)",
            "Surah Al-Hujurat (49:6)",
            "Quran (Verified)",
            "Verify news and claims before acting upon them so no one is harmed out of ignorance."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Command to Read & Seek Knowledge",
            "Surah Al-Alaq (96:1-5)",
            "Quran (Verified)",
            "First revelation: Read in the name of your Lord who created, who taught humanity by the pen that which they knew not."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Actions Are Judged by Intentions (Niyyah)",
            "Sahih al-Bukhari #1 & Sahih Muslim #1907",
            "Sahih (Muttafaqun Alayh)",
            "Prophet Muhammad (S.A.W.) said: Deeds are only by intentions, and every person shall have what they intended."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Virtue of Learning & Teaching the Quran",
            "Sahih al-Bukhari #5027",
            "Sahih",
            "Prophet Muhammad (S.A.W.) said: The best among you are those who learn the Quran and teach it."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Path of Seeking Knowledge",
            "Sahih Muslim #2699",
            "Sahih",
            "Whoever treads a path seeking knowledge, Allah will make easy for them a path to Paradise."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Patience & Gratitude of a Believer",
            "Sahih Muslim #2999",
            "Sahih",
            "Wondrous is the affair of the believer: in good times they show gratitude, and in hardship they show patience — both are good for them."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Controlling Anger Is True Strength",
            "Sahih al-Bukhari #6114",
            "Sahih",
            "The strong person is not the one who overcomes others in wrestling, but the one who controls themselves in anger."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Good Speech or Silence",
            "Sahih al-Bukhari #6018 & Sahih Muslim #47",
            "Sahih",
            "Whoever believes in Allah and the Last Day should speak good or remain silent."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Allah Looks at Hearts & Deeds",
            "Sahih Muslim #2564",
            "Sahih",
            "Allah does not look at your outward appearance or wealth, rather He looks at your hearts and your actions."
        ));
        CATALOG.add(new KnowledgeEntry(
            "quran_hadith",
            "Perfection of Faith Through Good Character",
            "Jami' at-Tirmidhi #1162",
            "Hasan Sahih",
            "The believers most complete in faith are those with the best character and kindness toward their families."
        ));

        CATALOG.add(new KnowledgeEntry(
            "space_universe",
            "Observable Universe & Cosmic Timeline",
            "Lambda-CDM Cosmology / Planck & JWST",
            "Verified Astrophysics",
            "Age ~13.8 billion years; observable diameter ~93 billion light-years due to space expansion; contains ~2 trillion galaxies; Cosmic Microwave Background (CMB) is the thermal afterglow ~380,000 years after the Big Bang."
        ));
        CATALOG.add(new KnowledgeEntry(
            "space_universe",
            "Dark Energy, Dark Matter & Ordinary Matter",
            "Planck Satellite Cosmological Measurements",
            "Verified Astrophysics",
            "Universe energy budget: ~68% Dark Energy (accelerating cosmic expansion), ~27% Dark Matter (invisible gravitational scaffolding holding galaxies together), and only ~5% ordinary baryonic matter (stars, planets, atoms)."
        ));
        CATALOG.add(new KnowledgeEntry(
            "space_universe",
            "Black Holes, Event Horizon & Hawking Radiation",
            "General Relativity / EHT Observations",
            "Verified Astrophysics",
            "Regions where spacetime curvature traps even light beyond the Event Horizon (Schwarzschild radius r_s = 2GM/c^2). Observed examples: Sagittarius A* (~4 million solar masses in Milky Way), M87* (~6.5 billion solar masses), TON 618 (~40-66 billion solar masses). Stephen Hawking predicted quantum evaporation via Hawking Radiation."
        ));
        CATALOG.add(new KnowledgeEntry(
            "space_universe",
            "Wormholes & Spacetime Curvature",
            "Einstein-Rosen Bridge (General Relativity)",
            "Theoretical Physics",
            "Mathematical solutions connecting two distant points in spacetime. Traversable wormholes remain theoretical and would require exotic matter with negative energy density to hold the throat open against gravitational collapse."
        ));
        CATALOG.add(new KnowledgeEntry(
            "space_universe",
            "Time Dilation & General Relativity",
            "Einstein Special & General Relativity (1905/1915)",
            "Verified Physics",
            "Gravity is curved spacetime caused by mass-energy. Clocks tick slower near massive objects (gravitational time dilation) and at high speeds approaching light speed (c = 299,792,458 m/s) — GPS satellites constantly correct for this."
        ));
        CATALOG.add(new KnowledgeEntry(
            "space_universe",
            "Quantum Mechanics & Entanglement",
            "Quantum Theory / Bell Test Experiments",
            "Verified Physics",
            "At subatomic scales, particles exhibit wave-particle duality, superposition, quantum tunneling, Heisenberg uncertainty, and non-local quantum entanglement (verified experimentally by Nobel-winning Bell tests)."
        ));
        CATALOG.add(new KnowledgeEntry(
            "space_universe",
            "Milky Way, Andromeda, Neutron Stars & JWST",
            "NASA / ESA / JWST Deep Field Data",
            "Verified Astronomy",
            "Milky Way spans ~100,000 light-years with 100-400 billion stars; Andromeda (M31) is ~2.537 million light-years away. Neutron stars pack >1.4 solar masses into ~20 km (pulsars/magnetars). Heavy elements like iron and gold form in supernovae and neutron-star mergers."
        ));
        CATALOG.add(new KnowledgeEntry(
            "robotics_ai",
            "Figure AI Helix (Dual-System VLA Humanoid)",
            "Figure AI Helix Architecture (2025)",
            "Verified Robotics Core",
            "Decoupled System 2 (7-9 Hz onboard VLM for language & scene reasoning) + System 1 (200 Hz reactive visuomotor policy on low-power edge GPU) enabling zero-shot generalist humanoid control."
        ));
        CATALOG.add(new KnowledgeEntry(
            "robotics_ai",
            "NVIDIA Isaac GR00T N1 Foundation Model",
            "NVIDIA Project GR00T / Isaac Sim (2025-2026)",
            "Verified Robotics Core",
            "Cross-embodiment open humanoid foundation model pairing fast-thinking System 1 motor reflexes with slow-thinking System 2 VLM planning, trained on real + Omniverse synthetic trajectories."
        ));
        CATALOG.add(new KnowledgeEntry(
            "robotics_ai",
            "Google DeepMind Gemini Robotics & ER",
            "DeepMind Gemini Robotics 2.5 / ER 2 / On-Device 2",
            "Verified Robotics Core",
            "Dual-model Planner (Embodied Reasoning ER) + Doer (Vision-Language-Action VLA) supporting Thinking-While-Acting real-time plan adaptation when environments change mid-task."
        ));
        CATALOG.add(new KnowledgeEntry(
            "robotics_ai",
            "Physical Intelligence pi0 Action Chunking",
            "Physical Intelligence pi0 VLA Flow Model",
            "Verified Robotics Core",
            "Flow-matching VLA outputting continuous 50-timestep action chunks at 50 Hz in a single forward pass for smooth, jitter-free multi-stage dexterous execution."
        ));
        CATALOG.add(new KnowledgeEntry(
            "robotics_ai",
            "Tesla Optimus & Sanctuary Carbon Architecture",
            "Tesla FSD Neural Net / Sanctuary AI Carbon",
            "Verified Robotics Core",
            "Optimus focuses on deterministic, low-latency end-to-end sensor-to-action pipelines; Sanctuary Carbon uses a 4-stage Understand -> Plan -> Execute -> Learn loop combining symbolic safety rules with LLMs."
        ));
        CATALOG.add(new KnowledgeEntry(
            "robotics_ai",
            "Boston Dynamics Orbit, Agility Arc & 1X NEO",
            "Spot SDK 5.2 / Digit Arc / NEO Gamma",
            "Verified Robotics Core",
            "Orbit provides event/webhook telemetry and priority mission scheduling; Agility Digit/Arc adds autonomous low-battery docking & ISO safety; 1X NEO Gamma uses 100 Hz control, 4-mic echo cancellation, and Emotive Ring visual feedback."
        ));
    }

    private ZoyaKnowledgeCore() {}

    static void seedCoreMemoryOnce(Context ctx, AbuzarVault vault) {
        if (ctx == null || vault == null || vault.knowledgeCoreSeeded()) return;
        ZoyaInfiniteMemoryDb db = ZoyaInfiniteMemoryDb.get(ctx);
        db.saveMemory("QuranHadith", "Scholarly Rule: Always cite exact Surah & Ayah for Quran and Book + Number + Sahih/Hasan grade for Hadith; never fabricate references.", 5, false);
        db.saveMemory("QuranHadith", "Key Cosmic Verses: Al-Anbiya 21:30 (cosmic split & water), Adh-Dhariyat 51:47 (expanding universe), Al-Mulk 67:3-5 (seven heavens), Ya-Sin 36:38-40 (orbits), Al-Hadid 57:25 (iron).", 5, false);
        db.saveMemory("QuranHadith", "Key Sahih Hadiths: Bukhari #1 (intentions), Bukhari #5027 (learn/teach Quran), Muslim #2699 (seeking knowledge), Muslim #2999 (patience & gratitude), Bukhari #6114 (controlling anger).", 5, false);
        db.saveMemory("SpaceCosmos", "Universe Core: 13.8B yrs old, 93B ly observable diameter, ~2T galaxies, 68% Dark Energy, 27% Dark Matter, 5% ordinary matter; Black Holes (Sgr A*, M87*, TON 618), Time Dilation, Wormholes & Quantum Entanglement.", 5, false);
        vault.setKnowledgeCoreSeeded(true);
    }

    static String buildDeepKnowledgePrompt() {
        return "\nDEEP QURAN, AUTHENTIC HADITH & COSMOS KNOWLEDGE CORE:"
            + " (1) ISLAMIC SCHOLARSHIP & DALIL: You have deep understanding of the Noble Quran (Tafsir Ibn Kathir, Al-Jalalayn, Asbab al-Nuzul) and Authentic Hadith collections (Sahih al-Bukhari, Sahih Muslim, Sunan Abi Dawud, Jami' at-Tirmidhi, Sunan an-Nasa'i, Sunan Ibn Majah). Whenever the user asks about Islam, Quran, Hadith, Dua, Seerah, or needs a reference (hawala/daleel): ALWAYS give exact Surah Name + Ayah Number for Quran, and exact Book Name + Hadith Number + Authenticity Grade (Sahih / Hasan / Da'if) for Hadith. NEVER invent or guess an unverified Hadith or Ayah number — if an exact number needs verification, explicitly say so and prefer Sahih/Muttafaqun Alayh proofs. Present deep, respectful, evidence-based analysis."
            + " (2) SPACE, ASTROPHYSICS & UNIVERSE CORE: You have deep mastery of astrophysics, cosmology, black holes, event horizons, Hawking radiation, wormholes, spacetime relativity, time dilation, dark matter/energy, quantum mechanics, galaxies, neutron stars, and JWST discoveries. Give scientifically accurate numbers, vivid explanations, and when asked about Quran & Science, present authentic Quranic verses with balanced classical & modern reflections without making unverified leaps."
            + " (3) For deep reference checks or full research on Quran/Hadith/Space, call deep_knowledge_query(domain, question).";
    }

    static String searchOfflineCatalog(String domain, String query) {
        String dom = domain == null ? "" : domain.trim().toLowerCase(Locale.ROOT);
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String[] tokens = q.replaceAll("[^a-z0-9\\u0600-\\u06ff\\u0900-\\u097f\\s]", " ").split("\\s+");

        List<KnowledgeEntry> hits = new ArrayList<>();
        for (KnowledgeEntry e : CATALOG) {
            if (!dom.isEmpty() && !dom.contains("all") && !dom.contains("science")) {
                if (dom.contains("quran") || dom.contains("hadith") || dom.contains("islam") || dom.contains("deen")) {
                    if (!"quran_hadith".equals(e.domain())) continue;
                } else if (dom.contains("space") || dom.contains("universe") || dom.contains("cosmos")) {
                    if (!"space_universe".equals(e.domain())) continue;
                }
            }
            if (q.isEmpty()) {
                hits.add(e);
                continue;
            }
            String hay = (e.title() + " " + e.reference() + " " + e.summary()).toLowerCase(Locale.ROOT);
            int score = 0;
            for (String tk : tokens) {
                if (tk.length() >= 3 && hay.contains(tk)) score++;
            }
            if (score > 0) hits.add(e);
        }

        if (hits.isEmpty()) {
            for (KnowledgeEntry e : CATALOG) {
                if ((dom.contains("space") || dom.contains("universe")) && "space_universe".equals(e.domain())) hits.add(e);
                else if ((dom.contains("quran") || dom.contains("hadith")) && "quran_hadith".equals(e.domain())) hits.add(e);
                if (hits.size() >= 4) break;
            }
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(5, hits.size()); i++) {
            KnowledgeEntry e = hits.get(i);
            if (i > 0) sb.append("\n");
            sb.append("• ").append(e.title()).append(" [").append(e.reference()).append(" · ").append(e.grade()).append("]: ").append(e.summary());
        }
        return sb.toString();
    }

    static String runDeepKnowledgeQuery(Context ctx, AbuzarVault vault, AbuzarBrainApi brainApi, String domain, String question) {
        String dom = (domain == null || domain.isBlank()) ? "quran_hadith" : domain.trim().toLowerCase(Locale.ROOT);
        String q = (question == null || question.isBlank()) ? "General authentic overview" : question.trim();
        String offlineRefs = searchOfflineCatalog(dom, q);

        if (brainApi == null || !AbuzarNet.isOnline(ctx) || (!vault.hasAnyAiKey() && !ZoyaOfflineLlmEngine.isInstalled(ctx))) {
            String offMsg = "📚 Verified Offline Reference (" + dom + "):\n" + (offlineRefs.isEmpty() ? "Internet connect karein full deep research ke liye." : offlineRefs);
            AbuzarBus.log("ai", offMsg);
            return offMsg;
        }

        String sys;
        if (dom.contains("robot") || dom.contains("jarvis") || dom.contains("vla") || dom.contains("optimus") || dom.contains("helix")) {
            sys = "You are a Principal Robotics Systems Architect inside " + vault.activePersonaName() + ". "
                + "Answer in clear Hinglish/English plain text (NO markdown ** or ##) referencing real production robotics architectures (Figure Helix S1/S2, NVIDIA GR00T N1, DeepMind Gemini Robotics ER+VLA, Physical Intelligence pi0, Tesla Optimus, Sanctuary Carbon, Boston Dynamics Orbit, 1X NEO Gamma). "
                + "Structure into 4 sections: 1. CORE ARCHITECTURE, 2. CONTROL LOOP & SMOOTHNESS, 3. SAFETY & TELEMETRY, 4. SPOKEN_BRIEF (crisp 2-sentence summary).";
        } else if (dom.contains("space") || dom.contains("universe") || dom.contains("cosmos")) {
            sys = "You are an elite Astrophysicist & Cosmology Researcher inside " + vault.activePersonaName() + ". "
                + "Answer in clear, natural Hinglish/Urdu-Hindi mix (plain text, NO markdown ** or ##). "
                + "Structure into 4 sections: "
                + "1. CORE COSMIC REALITY (exact numbers, distances, masses, physics). "
                + "2. DEEP MECHANISM (Relativity, Quantum Physics, Space-Time, JWST observations). "
                + "3. QURANIC REFLECTION (if relevant, mention verified Surah & Ayah carefully without overclaiming). "
                + "4. SPOKEN_BRIEF (crisp 3-sentence voice summary).";
        } else if (dom.contains("science")) {
            sys = "You are a respected Islamic Scholar & Astrophysicist inside " + vault.activePersonaName() + ". "
                + "Answer in clear Hinglish/Urdu-Hindi mix (plain text, NO markdown ** or ##). "
                + "Structure into 4 sections: "
                + "1. AUTHENTIC QURANIC VERSES (exact Surah Name + Ayah Number + accurate meaning). "
                + "2. AUTHENTIC HADITH PROOF (exact Book + Number + Sahih/Hasan grade; never fabricate). "
                + "3. MODERN SPACE & COSMOLOGY ANALYSIS (verified astrophysics facts & careful scholarly context). "
                + "4. SPOKEN_BRIEF (warm 3-sentence voice summary).";
        } else {
            sys = "You are a careful, authentic Quran & Hadith Researcher inside " + vault.activePersonaName() + ". "
                + "Answer in respectful, clear Hinglish/Urdu-Hindi mix (plain text, NO markdown ** or ##). "
                + "STRICT AUTHENTICITY RULE: ONLY cite verified Quranic Ayahs (Surah Name + Ayah Number) and Authentic Hadith (Sahih al-Bukhari, Sahih Muslim, Sunan Abi Dawud, Tirmidhi, Nasa'i, Ibn Majah with exact authenticity grade Sahih/Hasan). NEVER invent a Hadith or Ayah number; if uncertain, clearly say so. "
                + "Structure into 4 sections: "
                + "1. QURANIC DALIL (Surah:Ayah + clear meaning & Tafsir context). "
                + "2. AUTHENTIC HADITH DALIL (Book, Number, Authenticity Grade + explanation). "
                + "3. DEEP RESEARCH ANALYSIS & PRACTICAL GUIDANCE. "
                + "4. SPOKEN_BRIEF (warm, clear 3-sentence voice summary).";
        }

        String prompt = "Question: " + q + (offlineRefs.isEmpty() ? "" : ("\nVerified local anchors:\n" + offlineRefs));
        AbuzarBrainApi.Reply rep = brainApi.generateWithSystem(sys, prompt, null, false, 1500, 0.25, true);
        if (!rep.ok()) {
            return offlineRefs.isEmpty() ? ("Research error: " + rep.text()) : ("Offline Verified References:\n" + offlineRefs);
        }
        String clean = rep.text().replaceAll("[*_#`]", "").trim();
        vault.setLastResearchTopic(q);
        vault.setLastResearchReport(clean);
        AbuzarBus.log("ai", "📖 DEEP KNOWLEDGE [" + dom.toUpperCase(Locale.ROOT) + "]: " + q + "\n\n" + clean);
        ZoyaInfiniteMemoryDb.get(ctx).saveMemory("DeenCosmos", q + " — " + (clean.length() > 220 ? clean.substring(0, 220) : clean), 4, !vault.isPublicUserMode());
        int idx = clean.toUpperCase(Locale.ROOT).indexOf("SPOKEN_BRIEF");
        if (idx >= 0) {
            String tail = clean.substring(idx).replaceFirst("(?i)SPOKEN_BRIEF[:\\s-]*", "").trim();
            if (!tail.isEmpty()) return tail.length() > 500 ? tail.substring(0, 500) : tail;
        }
        return clean.length() > 420 ? clean.substring(0, 420) : clean;
    }
}
