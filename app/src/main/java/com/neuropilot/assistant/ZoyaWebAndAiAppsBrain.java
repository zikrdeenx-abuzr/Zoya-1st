package com.neuropilot.assistant;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Unified AI Apps & Top Websites Smart Command Hub.
 * Supports 14 top AI apps (ChatGPT, Claude, Gemini, Perplexity, DeepSeek, Grok, Copilot,
 * Meta AI, Canva, CapCut, ElevenLabs, NotebookLM, Gamma, Notion) and 32 major websites
 * with direct Android package launch, web fallback, live search URLs, and AI prompt auto-paste.
 */
final class ZoyaWebAndAiAppsBrain {
    record SiteOrApp(
        String id,
        String displayName,
        boolean isAiApp,
        String[] packages,
        String homeUrl,
        String searchUrlTemplate,
        String[] aliases
    ) {}

    private static final List<SiteOrApp> ENTRIES = buildEntries();

    private ZoyaWebAndAiAppsBrain() {}

    static int totalCatalogSize() {
        return ENTRIES.size();
    }

    static SiteOrApp matchEntry(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String low = raw.trim().toLowerCase(Locale.ROOT);
        SiteOrApp best = null;
        int bestScore = 0;
        for (SiteOrApp e : ENTRIES) {
            for (String al : e.aliases()) {
                if (low.equals(al)) return e;
                if (low.contains(al)) {
                    int sc = 20 + al.length() * 4;
                    if (sc > bestScore) {
                        bestScore = sc;
                        best = e;
                    }
                }
            }
        }
        return best;
    }

    static String openOrQuery(
        Context ctx,
        AbuzarVault vault,
        ZoyaAutonomousWebAgent webAgent,
        String siteOrAppName,
        String queryOrPrompt,
        boolean autoInteract
    ) {
        if (ctx == null) return "Context unavailable.";
        SiteOrApp entry = matchEntry(siteOrAppName);
        String q = queryOrPrompt == null ? "" : queryOrPrompt.trim();

        if (entry == null) {
            String rawTarget = siteOrAppName == null ? "" : siteOrAppName.trim();
            if (rawTarget.startsWith("http://") || rawTarget.startsWith("https://")) {
                if (autoInteract && webAgent != null) {
                    return webAgent.startTaskAsync(q.isEmpty() ? ("Open and navigate " + rawTarget) : q, rawTarget, "browse");
                }
                return openUrlSafe(ctx, rawTarget, rawTarget);
            }
            if (rawTarget.matches("^[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}(/.*)?$")) {
                String url = "https://" + rawTarget;
                if (autoInteract && webAgent != null && !q.isEmpty()) {
                    return webAgent.startTaskAsync(q, url, "browse");
                }
                return openUrlSafe(ctx, url, rawTarget);
            }
            return null;
        }

        String speaker = vault == null ? "Boss" : vault.activeSpeakerName();

        // 1. If user gave a search query AND site has a direct search URL template -> open direct search!
        if (!q.isEmpty() && !entry.searchUrlTemplate().isEmpty() && !entry.isAiApp()) {
            String targetUrl = entry.searchUrlTemplate().replace("{Q}", urlEnc(q));
            if (autoInteract && webAgent != null && ZoyaAccessibilityService.isConnected()) {
                return webAgent.startTaskAsync("On " + entry.displayName() + ", " + q, targetUrl, "browse");
            }
            return openUrlSafe(ctx, targetUrl, entry.displayName() + " ('" + q + "')");
        }

        // 2. If it's an AI App and user gave a prompt -> copy prompt + open app (or web) + auto-type & send via Accessibility!
        if (entry.isAiApp() && !q.isEmpty()) {
            try {
                ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Zoya Prompt", q));
            } catch (Exception ignored) {}

            // If Perplexity has direct web search URL, prefer instant URL when app isn't installed
            boolean launchedApp = tryLaunchAnyPackage(ctx, entry.packages());
            if (!launchedApp) {
                String url = !entry.searchUrlTemplate().isEmpty()
                    ? entry.searchUrlTemplate().replace("{Q}", urlEnc(q))
                    : entry.homeUrl();
                openUrlSafe(ctx, url, entry.displayName());
            }
            if (ZoyaAccessibilityService.isConnected()) {
                ZoyaAccessibilityService.armAiPromptPasteAndSend(q, 10_000L);
                return "✨ " + entry.displayName() + " khol kar aapka prompt automatically type & send kar rahi hoon, " + speaker + "!";
            }
            return "✨ " + entry.displayName() + " khol diya hai aur prompt clipboard par copy kar diya hai, " + speaker + ".";
        }

        // 3. Plain launch: try installed native Android app first, else open official website!
        if (tryLaunchAnyPackage(ctx, entry.packages())) {
            return "✅ " + entry.displayName() + " app khol diya hai, " + speaker + ".";
        }
        return openUrlSafe(ctx, entry.homeUrl(), entry.displayName());
    }

    static String tryHandleNaturalCommand(
        Context ctx,
        AbuzarVault vault,
        ZoyaAutonomousWebAgent webAgent,
        String rawCommand
    ) {
        if (ctx == null || rawCommand == null || rawCommand.isBlank()) return null;
        String t = rawCommand.trim();
        String low = t.toLowerCase(Locale.ROOT);

        // Must have an explicit open/search/ask/website intent (do not hijack normal questions about AI!)
        boolean hasIntent = low.contains("open") || low.contains("kholo") || low.contains("khol do") || low.contains("launch")
            || low.contains("search") || low.contains("dhundo") || low.contains("dhoondho") || low.contains("pucho")
            || low.contains("prompt daal") || low.contains("website") || low.contains("site") || low.contains("par dekho")
            || low.contains("par check") || low.contains("order") || low.contains("khareed") || low.contains("buy");
        if (!hasIntent) return null;

        // Avoid hijacking YouTube play_music or WhatsApp messaging (already specialized)
        if (low.contains("youtube") || low.contains("whatsapp") || low.contains("spotify")) return null;

        SiteOrApp entry = matchEntry(low);
        if (entry == null) return null;

        // Extract query/prompt after stripping app name & trigger verbs
        String q = t;
        for (String al : entry.aliases()) {
            q = q.replaceAll("(?i)\\b" + java.util.regex.Pattern.quote(al) + "\\b", " ");
        }
        q = q.replaceAll("(?i)\\b(zoya|jarvis|please|open|kholo|khol\\s+do|launch|app|website|site|par|pe|mein|me|se|ko|ka|ki|ke|search|karo|kro|dhundo|dhoondho|pucho|batao|dekho|check|prompt|daalo|daal\\s+do|likho|jao|jakar|kar|karke)\\b", " ")
            .replaceAll("\\s+", " ")
            .trim();
        boolean autoInteract = low.contains("auto") || low.contains("click") || low.contains("book") || low.contains("download") || low.contains("select");
        return openOrQuery(ctx, vault, webAgent, entry.id(), q.length() >= 2 ? q : "", autoInteract);
    }

    private static boolean tryLaunchAnyPackage(Context ctx, String[] pkgs) {
        if (pkgs == null) return false;
        for (String p : pkgs) {
            if (p == null || p.isBlank()) continue;
            try {
                Intent i = ctx.getPackageManager().getLaunchIntentForPackage(p);
                if (i != null) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(i);
                    return true;
                }
            } catch (Exception ignored) {}
        }
        return false;
    }

    private static String openUrlSafe(Context ctx, String url, String label) {
        try {
            Intent chrome = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            chrome.setPackage("com.android.chrome");
            chrome.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (chrome.resolveActivity(ctx.getPackageManager()) != null) {
                ctx.startActivity(chrome);
                return "🌐 Chrome mein " + label + " khol diya hai.";
            }
        } catch (Exception ignored) {}
        try {
            ctx.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return "🌐 Browser mein " + label + " khol diya hai.";
        } catch (Exception e) {
            return label + " open nahi ho paaya: " + e.getMessage();
        }
    }

    private static String urlEnc(String s) {
        try { return URLEncoder.encode(s, StandardCharsets.UTF_8.name()); }
        catch (Exception e) { return ""; }
    }

    private static List<SiteOrApp> buildEntries() {
        List<SiteOrApp> e = new ArrayList<>();
        // ===== 14 TOP AI APPS =====
        e.add(new SiteOrApp("chatgpt", "ChatGPT", true, new String[]{"com.openai.chatgpt"}, "https://chatgpt.com/", "https://chatgpt.com/?q={Q}", new String[]{"chatgpt", "chat gpt", "openai"}));
        e.add(new SiteOrApp("claude", "Claude AI", true, new String[]{"com.anthropic.claude"}, "https://claude.ai/", "https://claude.ai/new?q={Q}", new String[]{"claude", "claude ai", "anthropic"}));
        e.add(new SiteOrApp("gemini", "Google Gemini", true, new String[]{"com.google.android.apps.bard"}, "https://gemini.google.com/", "", new String[]{"google gemini", "gemini app"}));
        e.add(new SiteOrApp("perplexity", "Perplexity AI", true, new String[]{"ai.perplexity.app.android"}, "https://www.perplexity.ai/", "https://www.perplexity.ai/search?q={Q}", new String[]{"perplexity", "perplexity ai"}));
        e.add(new SiteOrApp("deepseek", "DeepSeek AI", true, new String[]{"com.deepseek.chat"}, "https://chat.deepseek.com/", "", new String[]{"deepseek", "deep seek"}));
        e.add(new SiteOrApp("grok", "Grok AI", true, new String[]{"ai.x.grok"}, "https://grok.com/", "", new String[]{"grok", "grok ai"}));
        e.add(new SiteOrApp("copilot", "Microsoft Copilot", true, new String[]{"com.microsoft.copilot"}, "https://copilot.microsoft.com/", "", new String[]{"copilot", "microsoft copilot"}));
        e.add(new SiteOrApp("meta_ai", "Meta AI", true, new String[]{"com.facebook.stella"}, "https://www.meta.ai/", "", new String[]{"meta ai"}));
        e.add(new SiteOrApp("canva", "Canva", true, new String[]{"com.canva.editor"}, "https://www.canva.com/", "https://www.canva.com/search?q={Q}", new String[]{"canva"}));
        e.add(new SiteOrApp("capcut", "CapCut", true, new String[]{"com.lemon.lvoverseas"}, "https://www.capcut.com/", "", new String[]{"capcut", "cap cut"}));
        e.add(new SiteOrApp("elevenlabs", "ElevenLabs", true, new String[0], "https://elevenlabs.io/", "", new String[]{"elevenlabs", "eleven labs"}));
        e.add(new SiteOrApp("notebooklm", "NotebookLM", true, new String[0], "https://notebooklm.google.com/", "", new String[]{"notebooklm", "notebook lm"}));
        e.add(new SiteOrApp("gamma", "Gamma AI Slides", true, new String[0], "https://gamma.app/", "", new String[]{"gamma app", "gamma ai"}));
        e.add(new SiteOrApp("notion", "Notion", true, new String[]{"notion.id"}, "https://www.notion.so/", "", new String[]{"notion"}));

        // ===== 32 MOST-USED WEBSITES & PLATFORMS =====
        e.add(new SiteOrApp("amazon", "Amazon India", false, new String[]{"in.amazon.mShop.android.shopping"}, "https://www.amazon.in/", "https://www.amazon.in/s?k={Q}", new String[]{"amazon", "amazon.in"}));
        e.add(new SiteOrApp("flipkart", "Flipkart", false, new String[]{"com.flipkart.android"}, "https://www.flipkart.com/", "https://www.flipkart.com/search?q={Q}", new String[]{"flipkart"}));
        e.add(new SiteOrApp("myntra", "Myntra", false, new String[]{"com.myntra.android"}, "https://www.myntra.com/", "https://www.myntra.com/{Q}", new String[]{"myntra"}));
        e.add(new SiteOrApp("meesho", "Meesho", false, new String[]{"com.meesho.supply"}, "https://www.meesho.com/", "https://www.meesho.com/search?q={Q}", new String[]{"meesho"}));
        e.add(new SiteOrApp("zomato", "Zomato", false, new String[]{"com.application.zomato"}, "https://www.zomato.com/", "https://www.zomato.com/search?q={Q}", new String[]{"zomato"}));
        e.add(new SiteOrApp("swiggy", "Swiggy", false, new String[]{"in.swiggy.android"}, "https://www.swiggy.com/", "https://www.swiggy.com/search?query={Q}", new String[]{"swiggy"}));
        e.add(new SiteOrApp("blinkit", "Blinkit", false, new String[]{"com.grofers.customerapp"}, "https://blinkit.com/", "https://blinkit.com/s/?q={Q}", new String[]{"blinkit"}));
        e.add(new SiteOrApp("bookmyshow", "BookMyShow", false, new String[]{"com.bt.bms"}, "https://in.bookmyshow.com/", "https://in.bookmyshow.com/explore/movies", new String[]{"bookmyshow", "book my show"}));
        e.add(new SiteOrApp("district", "District by Zomato", false, new String[]{"com.application.zomato.district"}, "https://www.district.in/", "", new String[]{"district app", "district.in"}));
        e.add(new SiteOrApp("irctc", "IRCTC Rail", false, new String[]{"cris.org.in.prs.ima"}, "https://www.irctc.co.in/", "", new String[]{"irctc", "train ticket"}));
        e.add(new SiteOrApp("makemytrip", "MakeMyTrip", false, new String[]{"com.makemytrip"}, "https://www.makemytrip.com/", "", new String[]{"makemytrip", "make my trip"}));
        e.add(new SiteOrApp("redbus", "redBus", false, new String[]{"in.redbus.android"}, "https://www.redbus.in/", "", new String[]{"redbus", "red bus"}));
        e.add(new SiteOrApp("pw", "Physics Wallah (PW)", false, new String[]{"xyz.penpencil.physicswala"}, "https://www.pw.live/", "https://www.pw.live/search?q={Q}", new String[]{"physics wallah", "pw app", "pw.live"}));
        e.add(new SiteOrApp("unacademy", "Unacademy", false, new String[]{"com.unacademyapp"}, "https://unacademy.com/", "https://unacademy.com/search/{Q}", new String[]{"unacademy"}));
        e.add(new SiteOrApp("nta", "NTA / NEET Official", false, new String[0], "https://exams.nta.ac.in/NEET/", "", new String[]{"nta website", "neet website", "nta.ac.in"}));
        e.add(new SiteOrApp("ncert", "NCERT Textbooks", false, new String[0], "https://ncert.nic.in/textbook.php", "", new String[]{"ncert website", "ncert book"}));
        e.add(new SiteOrApp("selfstudys", "SelfStudys", false, new String[0], "https://www.selfstudys.com/", "https://www.google.com/search?q=site:selfstudys.com+{Q}", new String[]{"selfstudys", "self study"}));
        e.add(new SiteOrApp("github", "GitHub", false, new String[]{"com.github.android"}, "https://github.com/", "https://github.com/search?q={Q}", new String[]{"github", "git hub"}));
        e.add(new SiteOrApp("netlify", "Netlify", false, new String[0], "https://app.netlify.com/", "", new String[]{"netlify"}));
        e.add(new SiteOrApp("wikipedia", "Wikipedia", false, new String[]{"org.wikipedia"}, "https://en.wikipedia.org/", "https://en.wikipedia.org/wiki/Special:Search?search={Q}", new String[]{"wikipedia", "wiki"}));
        e.add(new SiteOrApp("google", "Google Search", false, new String[]{"com.google.android.googlequicksearchbox"}, "https://www.google.com/", "https://www.google.com/search?q={Q}", new String[]{"google search", "google.com"}));
        e.add(new SiteOrApp("gmail", "Gmail", false, new String[]{"com.google.android.gm"}, "https://mail.google.com/", "", new String[]{"gmail"}));
        e.add(new SiteOrApp("gdrive", "Google Drive", false, new String[]{"com.google.android.apps.docs"}, "https://drive.google.com/", "", new String[]{"google drive"}));
        e.add(new SiteOrApp("gdocs", "Google Docs", false, new String[]{"com.google.android.apps.docs.editors.docs"}, "https://docs.google.com/", "", new String[]{"google docs"}));
        e.add(new SiteOrApp("gmaps", "Google Maps", false, new String[]{"com.google.android.apps.maps"}, "https://maps.google.com/", "https://www.google.com/maps/search/{Q}", new String[]{"google maps"}));
        e.add(new SiteOrApp("instagram", "Instagram", false, new String[]{"com.instagram.android"}, "https://www.instagram.com/", "", new String[]{"instagram", "insta"}));
        e.add(new SiteOrApp("twitter", "X (Twitter)", false, new String[]{"com.twitter.android"}, "https://x.com/", "https://x.com/search?q={Q}", new String[]{"twitter", "x.com"}));
        e.add(new SiteOrApp("linkedin", "LinkedIn", false, new String[]{"com.linkedin.android"}, "https://www.linkedin.com/", "https://www.linkedin.com/search/results/all/?keywords={Q}", new String[]{"linkedin"}));
        e.add(new SiteOrApp("reddit", "Reddit", false, new String[]{"com.reddit.frontpage"}, "https://www.reddit.com/", "https://www.reddit.com/search/?q={Q}", new String[]{"reddit"}));
        e.add(new SiteOrApp("netflix", "Netflix", false, new String[]{"com.netflix.mediaclient"}, "https://www.netflix.com/", "", new String[]{"netflix"}));
        e.add(new SiteOrApp("prime", "Amazon Prime Video", false, new String[]{"com.amazon.avod.thirdpartyclient"}, "https://www.primevideo.com/", "", new String[]{"prime video"}));
        e.add(new SiteOrApp("hotstar", "JioHotstar", false, new String[]{"in.startv.hotstar"}, "https://www.hotstar.com/", "", new String[]{"hotstar", "jiohotstar", "jio hotstar"}));
        return e;
    }
}
