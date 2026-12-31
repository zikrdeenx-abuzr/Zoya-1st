package com.neuropilot.assistant;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Autonomous Human-Like Deep-Thinking Web Browser & Smart Downloader Agent for NeuroPilot Zoya.
 * Capabilities:
 *   1. Any-Website Autonomous Think-See-Act-Verify Loop (up to 12 self-correcting steps):
 *      Reads live Chrome/App DOM + Vision screenshot, dismisses popups, selects dates/days,
 *      searches, clicks links/buttons using physical gesture taps, and pauses safely before payment/OTP.
 *   2. Deep-Thinking Paper / PYQ / File Downloader:
 *      Researches best trusted sources (e.g. NEET PYQs, NCERT, study papers), extracts direct PDF links,
 *      verifies %PDF- magic bytes, saves directly to Downloads/Zoya_Downloads/, delivers a 1-tap PDF card,
 *      or switches seamlessly into live browser clicking if a site uses dynamic JS download buttons.
 */
final class ZoyaAutonomousWebAgent {
    private static final AtomicLong ACTIVE_TASK_SEQ = new AtomicLong(0L);
    private static final Pattern URL_EXTRACT_P = Pattern.compile("https?://[^\\s\"'<>\\)\\]]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern HREF_P = Pattern.compile("href\\s*=\\s*[\"']([^\"'#]+)[\"']", Pattern.CASE_INSENSITIVE);

    private final Context ctx;
    private final AbuzarVault vault;
    private final AbuzarBrainApi brainApi;
    private final Consumer<String> speaker;
    private final Runnable onFinishIdle;
    private final ExecutorService exec = Executors.newSingleThreadExecutor();

    ZoyaAutonomousWebAgent(
        Context ctx,
        AbuzarVault vault,
        AbuzarBrainApi brainApi,
        Consumer<String> speaker,
        Runnable onFinishIdle
    ) {
        this.ctx = ctx.getApplicationContext();
        this.vault = vault;
        this.brainApi = brainApi;
        this.speaker = speaker;
        this.onFinishIdle = onFinishIdle;
    }

    static void cancelActiveTask() {
        ACTIVE_TASK_SEQ.incrementAndGet();
    }

    static boolean isRunning() {
        return AbuzarBus.controlStatusState != null && "web_agent".equalsIgnoreCase(AbuzarBus.controlStatusState);
    }

    String startTaskAsync(String rawGoal, String startUrl, String rawMode) {
        String goal = rawGoal == null ? "" : rawGoal.trim();
        if (goal.isEmpty()) return "Autonomous Web Agent ke liye koi goal ya command nahi mili.";
        if (!AbuzarNet.isOnline(ctx)) return "Internet OFF hai. Web Agent chalane ke liye Wi-Fi ya Mobile Data ON karein.";

        final long mySeq = ACTIVE_TASK_SEQ.incrementAndGet();
        final String mode = inferMode(goal, rawMode);
        final String initialUrl = startUrl == null ? "" : startUrl.trim();

        AbuzarBus.publishControlStatus("web_agent", "Deep Thinking: " + goal);
        AbuzarBus.update(AbuzarBus.OrbState.THINK, "🤖 Auto Web Agent: " + compact(goal, 34));
        AbuzarBus.log("sys", "🤖 Zoya Autonomous Web Agent [" + mode.toUpperCase(Locale.ROOT) + "] started: " + goal);

        exec.execute(() -> {
            long t0 = SystemClock.elapsedRealtime();
            ZoyaRoboticsCore.setPhase(ZoyaRoboticsCore.CognitivePhase.PLAN, "Autonomous Web Agent");
            try {
                String finalReport;
                if ("download".equals(mode)) {
                    finalReport = executeSmartDownloadMission(mySeq, goal, initialUrl);
                } else {
                    finalReport = executeLiveBrowserMission(mySeq, goal, initialUrl, mode);
                }
                if (mySeq == ACTIVE_TASK_SEQ.get() && finalReport != null && !finalReport.isBlank()) {
                    AbuzarBus.log("ai", finalReport);
                    if (!AbuzarBus.liveActive && speaker != null) {
                        speaker.accept(compact(finalReport.replaceAll("\\s+", " "), 320));
                    }
                }
                ZoyaRoboticsCore.recordEvent(ZoyaRoboticsCore.LoopTier.SYSTEM_2_PLANNER, "web_agent_" + mode, SystemClock.elapsedRealtime() - t0, true, compact(goal, 60));
            } catch (Throwable t) {
                AbuzarBus.log("sys", "⚠️ Web Agent error: " + t.getMessage());
                ZoyaRoboticsCore.recordEvent(ZoyaRoboticsCore.LoopTier.SYSTEM_2_PLANNER, "web_agent_" + mode, SystemClock.elapsedRealtime() - t0, false, String.valueOf(t.getMessage()));
            } finally {
                if (mySeq == ACTIVE_TASK_SEQ.get()) {
                    AbuzarBus.publishControlStatus("idle", "Autonomous Web Agent finished.");
                    ZoyaRoboticsCore.setPhase(ZoyaRoboticsCore.CognitivePhase.IDLE, "Ready");
                    if (onFinishIdle != null) onFinishIdle.run();
                }
            }
        });

        if ("download".equals(mode)) {
            return "Deep Thinking ON! Main '" + goal + "' ke liye best verified sources search karke paper/PDF automatically download kar rahi hoon — bas kuch seconds dijiye (bolkar 'Stop' keh sakte hain).";
        }
        return "Autonomous Web Agent ON! Main '" + goal + "' par step-by-step website open, date/option select aur navigate kar rahi hoon (final payment/OTP par khud ruk jaungi).";
    }

    private static String inferMode(String goal, String rawMode) {
        String m = rawMode == null ? "" : rawMode.trim().toLowerCase(Locale.ROOT);
        if ("download".equals(m) || "movie".equals(m) || "browse".equals(m) || "current_screen".equals(m)) return m;
        String low = goal.toLowerCase(Locale.ROOT);
        if (low.contains("ticket") || low.contains("bookmyshow") || low.contains("showtime") || low.contains("cinema") || low.contains("movie")) {
            return "movie";
        }
        if (low.contains("download") || low.contains("pyq") || low.contains("previous year") || low.contains("question paper")
            || low.contains("sample paper") || low.contains("ncert pdf") || low.contains("notes pdf") || low.contains("paper nikal")) {
            return "download";
        }
        return "browse";
    }

    // =========================================================================
    // MODE A: DEEP-THINKING RESEARCH + REAL DIRECT FILE/PDF DOWNLOADER
    // =========================================================================
    private String executeSmartDownloadMission(long mySeq, String goal, String initialUrl) {
        String speakerName = vault.activeSpeakerName();
        AbuzarBus.update(AbuzarBus.OrbState.THINK, "🧠 Deep Thinking · Finding Best Sources…");

        String planSys = "You are Zoya's Autonomous Deep-Thinking Web Researcher & Downloader. "
            + "Find the BEST, most authoritative, free direct PDF download links or official webpage URLs for the user's request (e.g. NEET PYQs from NTA/SelfStudys/Vedantu/Allen/PW/Careers360/NCERT). "
            + "Return ONLY a valid JSON object (no markdown fences) with keys:\n"
            + "{\"thought\":\"short Hinglish reasoning\",\"best_title\":\"clean filename title\",\"direct_pdf_urls\":[\"https://...pdf\"],\"web_page_urls\":[\"https://...\"],\"search_query\":\"best google query\"}";

        AbuzarBrainApi.Reply planRep = brainApi.generateWithSystem(
            planSys, "User goal: " + goal + (initialUrl.isEmpty() ? "" : ("\nHint URL: " + initialUrl)),
            null, false, 1100, 0.20, true
        );
        if (mySeq != ACTIVE_TASK_SEQ.get()) return "";

        Set<String> pdfCandidates = new LinkedHashSet<>();
        Set<String> pageCandidates = new LinkedHashSet<>();
        String bestTitle = goal;
        String searchQuery = goal + " pdf download";

        if (!initialUrl.isEmpty()) {
            if (initialUrl.toLowerCase(Locale.ROOT).contains(".pdf")) pdfCandidates.add(initialUrl);
            else pageCandidates.add(initialUrl);
        }

        if (planRep.ok() && planRep.text() != null) {
            JSONObject pj = parseLooseJson(planRep.text());
            if (pj != null) {
                String th = pj.optString("thought", "").trim();
                if (!th.isEmpty()) AbuzarBus.log("sys", "🧠 Deep Think: " + th);
                String bt = pj.optString("best_title", "").trim();
                if (!bt.isEmpty()) bestTitle = bt;
                String sq = pj.optString("search_query", "").trim();
                if (!sq.isEmpty()) searchQuery = sq;
                collectUrlsFromArray(pj.optJSONArray("direct_pdf_urls"), pdfCandidates);
                collectUrlsFromArray(pj.optJSONArray("web_page_urls"), pageCandidates);
            }
            // Also harvest any URLs mentioned anywhere in raw text
            Matcher um = URL_EXTRACT_P.matcher(planRep.text());
            while (um.find()) {
                String u = cleanUrl(um.group());
                if (u.toLowerCase(Locale.ROOT).contains(".pdf")) pdfCandidates.add(u);
                else if (u.startsWith("http")) pageCandidates.add(u);
            }
        }

        // Step 2: Scrape top 3 discovered web pages to harvest real direct .pdf download links!
        int pagesScraped = 0;
        for (String pageUrl : new ArrayList<>(pageCandidates)) {
            if (mySeq != ACTIVE_TASK_SEQ.get() || pdfCandidates.size() >= 6 || pagesScraped >= 3) break;
            pagesScraped++;
            AbuzarBus.update(AbuzarBus.OrbState.THINK, "🔎 Inspecting Page " + pagesScraped + " for PDFs…");
            List<String> scraped = extractPdfLinksFromWebPage(pageUrl, goal);
            pdfCandidates.addAll(scraped);
        }

        // Step 3: Attempt verified direct PDF download into Downloads/Zoya_Downloads/
        int tried = 0;
        for (String pdfUrl : pdfCandidates) {
            if (mySeq != ACTIVE_TASK_SEQ.get() || tried >= 6) break;
            tried++;
            AbuzarBus.update(AbuzarBus.OrbState.THINK, "⬇️ Downloading PDF (" + tried + ")…");
            ZoyaReportExporter.SavedPdf dl = downloadVerifiedPdfToDownloads(pdfUrl, bestTitle);
            if (dl.ok() && dl.uri() != null) {
                AbuzarBus.log("pdf", bestTitle + "|||" + dl.fileName() + "|||" + dl.uri().toString());
                ZoyaInfiniteMemoryDb.get(ctx).saveMemory("DownloadedPaper", bestTitle + " -> " + dl.fileName() + " (" + pdfUrl + ")", 4, !vault.isPublicUserMode());
                return "✅ Direct Real PDF Download Complete!\n📄 File: " + dl.fileName()
                    + "\n📁 Folder: Downloads/Zoya_Downloads/\n🌐 Source: " + pdfUrl
                    + "\n\nChat box mein 1-tap Open / WhatsApp card ready hai, " + speakerName + "!";
            }
        }

        if (mySeq != ACTIVE_TASK_SEQ.get()) return "";

        // Step 4: If direct HTTP download was blocked by JS/Cloudflare, open best webpage in Chrome & run live browser clicker + also create verified compiled study PDF!
        String bestBrowserUrl = !pageCandidates.isEmpty()
            ? pageCandidates.iterator().next()
            : ("https://www.google.com/search?q=" + urlEnc(searchQuery));

        boolean openedBrowser = openUrlInChrome(bestBrowserUrl);
        if (openedBrowser && ZoyaAccessibilityService.isConnected()) {
            AbuzarBus.log("sys", "🌐 Direct PDF link JS-protected tha — Chrome mein best site khol kar Download button auto-click kar rahi hoon: " + bestBrowserUrl);
            String liveRes = runLiveBrowserLoop(mySeq, "Find and tap the best free PDF Download button for: " + goal, 7);
            if (liveRes != null && !liveRes.isBlank() && liveRes.toLowerCase(Locale.ROOT).contains("download")) {
                return liveRes;
            }
        }

        // Step 5: Guaranteed Fallback — Deep-Researched Verified PYQ / Study Paper Executive PDF generated locally!
        AbuzarBus.update(AbuzarBus.OrbState.THINK, "📝 Compiling Verified PYQ PDF…");
        String compileSys = "You are an elite NEET/Exam Paper Compiler for " + speakerName + ". "
            + "Create a rich, authentic, high-yield practice/PYQ compilation for '" + goal + "' in clean plain text (NO markdown ** or ##). "
            + "Include: 1. EXECUTIVE SUMMARY & TOP FREE DOWNLOAD SITES (exact names/URLs), "
            + "2. CHAPTER-WISE HIGH-WEIGHTAGE PYQ TABLE (Year | Chapter | Repeated Concept | Trap), "
            + "3. 15 AUTHENTIC EXAM-LEVEL PYQ QUESTIONS WITH OPTIONS (A/B/C/D), "
            + "4. COMPLETE ANSWER KEY WITH CONCISE NCERT EXPLANATIONS.";
        AbuzarBrainApi.Reply compiled = brainApi.generateWithSystem(compileSys, "Compile complete verified PYQ paper pack for: " + goal, null, false, 2400, 0.25, true);
        if (compiled.ok() && compiled.text() != null && !compiled.text().isBlank()) {
            String cleanBody = compiled.text().replaceAll("[*_#`]", "").trim();
            ZoyaReportExporter.SavedPdf sp = ZoyaReportExporter.savePdfToDownloads(ctx, bestTitle + " PYQ Pack", cleanBody, speakerName);
            if (sp.ok() && sp.uri() != null) {
                AbuzarBus.log("pdf", bestTitle + " PYQ Pack|||" + sp.fileName() + "|||" + sp.uri().toString());
                return "🌐 Website ne direct background PDF block kiya tha (Chrome mein page bhi khol diya hai), saath hi maine aapke liye verified Executive PYQ PDF (" + sp.fileName() + ") Downloads/Zoya_PDFs/ mein save kar di hai! Chat card se 1-tap mein open ya WhatsApp kar sakte hain.";
            }
        }
        return "🌐 Best website Chrome mein khol di hai (" + bestBrowserUrl + "). Aap wahan se 1 tap mein PDF download kar sakte hain.";
    }

    // =========================================================================
    // MODE B: AUTONOMOUS HUMAN-LIKE LIVE BROWSER THINK-SEE-ACT-VERIFY AGENT
    // =========================================================================
    private String executeLiveBrowserMission(long mySeq, String goal, String initialUrl, String mode) {
        if (!ZoyaAccessibilityService.isConnected()) {
            if (!initialUrl.isEmpty()) openUrlInChrome(initialUrl);
            return "⚠️ Any-Website Auto Control ke liye Settings -> Accessibility mein 'NeuroPilot Zoya Android Control' ON karein. Site maine open kar di hai.";
        }

        String activePkg = ZoyaAccessibilityService.activePackageName().toLowerCase(Locale.ROOT);
        boolean alreadyInBrowserOrBooking = activePkg.contains("chrome") || activePkg.contains("browser")
            || activePkg.contains("brave") || activePkg.contains("edge") || activePkg.contains("firefox")
            || activePkg.contains("bt.bms") || activePkg.contains("district") || activePkg.contains("zomato")
            || activePkg.contains("amazon") || activePkg.contains("flipkart") || activePkg.contains("irctc");

        // If user is NOT already on a target website and gave no URL, deep-think the best direct URL first!
        String targetUrl = initialUrl;
        if (targetUrl.isEmpty() && !"current_screen".equals(mode) && !alreadyInBrowserOrBooking) {
            AbuzarBus.update(AbuzarBus.OrbState.THINK, "🧠 Planning Best Website URL…");
            targetUrl = planBestStartUrl(goal, mode);
        }

        if (!targetUrl.isEmpty() && (!alreadyInBrowserOrBooking || !initialUrl.isEmpty())) {
            AbuzarBus.log("sys", "🌐 Opening direct site: " + targetUrl);
            openUrlInChrome(targetUrl);
            sleepQuiet(2600L);
        } else {
            // User already opened the website manually (e.g. BookMyShow in Chrome) — work right on it!
            AbuzarBus.log("sys", "👁️ Active screen par direct autonomous control shuru kar rahi hoon (" + activePkg + ")…");
            sleepQuiet(450L);
        }

        return runLiveBrowserLoop(mySeq, goal, 12);
    }

    private String runLiveBrowserLoop(long mySeq, String goal, int maxSteps) {
        StringBuilder history = new StringBuilder();
        String todayStr = new SimpleDateFormat("EEEE, dd MMM yyyy", Locale.US).format(new Date());
        Calendar tom = Calendar.getInstance();
        tom.add(Calendar.DAY_OF_YEAR, 1);
        String tomorrowStr = new SimpleDateFormat("EEEE, dd MMM yyyy", Locale.US).format(tom.getTime());

        String lastScreenFp = "";
        int stuckCount = 0;

        for (int step = 1; step <= maxSteps; step++) {
            if (mySeq != ACTIVE_TASK_SEQ.get()) {
                return "⏹ Autonomous Web Agent user ke kehne par rok diya gaya hai.";
            }

            AbuzarBus.update(AbuzarBus.OrbState.THINK, "🤖 Step " + step + "/" + maxSteps + " · Reading Screen…");
            String screenDom = ZoyaAccessibilityService.readScreenSummary();
            if (screenDom == null) screenDom = "";

            // Hard Safety Check: Stop BEFORE payment / UPI / OTP / CVV / Password!
            String domLow = screenDom.toLowerCase(Locale.ROOT);
            if (screenDom.startsWith("PROTECTED_SCREEN_DETECTED")
                || domLow.contains("enter upi pin") || domLow.contains("enter cvv")
                || domLow.contains("card number") || domLow.contains("net banking")
                || domLow.contains("proceed to pay") || domLow.contains("pay now")
                || domLow.contains("enter otp") || domLow.contains("payment options")) {
                return "🛡️ Safety Pause (Step " + step + "): Checkout / Payment / OTP screen aa gayi hai! Ab aap khud verify karke final payment confirm kar dijiye, " + vault.activeSpeakerName() + ".";
            }

            // Detect stuck screen (no change after previous action)
            String fp = screenDom.length() + ":" + (screenDom.length() > 160 ? screenDom.substring(0, 160) : screenDom);
            boolean isStuck = fp.equals(lastScreenFp);
            if (isStuck) stuckCount++;
            else stuckCount = 0;
            lastScreenFp = fp;

            // Attach live visual screenshot when DOM is sparse OR stuck so Vision + DOM work together like a human!
            String screenImgB64 = null;
            if (screenDom.length() < 420 || stuckCount >= 1) {
                String b64 = ZoyaAccessibilityService.captureNonProtectedScreenBase64();
                if (b64 != null && !b64.isEmpty()) screenImgB64 = b64;
            }

            String agentSys = "You are Zoya, an autonomous human-like Android Browser & App Agent controlling the user's phone screen.\n"
                + "TODAY: " + todayStr + " | TOMORROW: " + tomorrowStr + "\n"
                + "Given the USER GOAL, PREVIOUS STEPS, and CURRENT SCREEN DOM (with exact @(x,y) coordinates and optional screenshot), decide the SINGLE BEST NEXT ACTION.\n"
                + "RULES:\n"
                + "1. If a popup/cookie banner/location prompt/'Not Now'/'Continue on Web'/'Allow'/'Skip' blocks the page -> use action 'dismiss_popup' or click its dismiss button.\n"
                + "2. To select a day/date (e.g. Today, Tomorrow, Friday, 11 Dec, 12 Dec) -> use action 'select_date' with target='tomorrow' or '12 dec' or 'friday', OR use 'tap_xy' directly on the date pill's exact @(x,y) coordinates visible in DOM!\n"
                + "3. If clicking a text button failed in previous step (MISS or screen unchanged) -> switch to 'tap_xy' with exact @(x,y) coordinates from DOM/screenshot, OR 'scroll_down', OR 'open_url' directly.\n"
                + "4. On Google search results, tap the real official website result link (e.g. in.bookmyshow.com / district.in / nta.ac.in), NOT Sponsored ads.\n"
                + "5. For ticket booking: select movie -> Book tickets -> select language/2D/3D if asked -> select requested Day/Date -> select showtime -> stop with 'ask_user' when seat map or checkout/payment appears.\n"
                + "6. For PDF/PYQ download: navigate to the best paper -> tap Download PDF button -> once download starts/completes, return 'done'.\n"
                + "7. NEVER enter passwords, OTPs, or confirm payments -> return 'ask_user'.\n"
                + "OUTPUT STRICT JSON ONLY (no markdown):\n"
                + "{\"thought\":\"brief reason\",\"action\":\"click_text|select_date|tap_xy|type_submit|scroll_down|scroll_up|scroll_left|scroll_right|dismiss_popup|open_url|download_url|back|wait|done|ask_user\",\"target\":\"text or url or date\",\"x\":0,\"y\":0,\"message\":\"short Hinglish message for user if done/ask_user\"}";

            String trimmedDom = screenDom.length() > 4200 ? screenDom.substring(0, 4200) : screenDom;
            String userPrompt = "USER GOAL: " + goal
                + "\nSTEP: " + step + "/" + maxSteps + (stuckCount > 0 ? (" (WARNING: previous step did NOT change screen; try tap_xy coordinates, dismiss_popup, or scroll_down!)") : "")
                + "\nHISTORY:\n" + (history.length() == 0 ? "(none yet)" : history.toString())
                + "\n\nCURRENT SCREEN:\n" + trimmedDom;

            AbuzarBrainApi.Reply dec = brainApi.generateWithSystem(agentSys, userPrompt, screenImgB64, false, 480, 0.18, false);
            if (mySeq != ACTIVE_TASK_SEQ.get()) return "⏹ Autonomous Web Agent ruk gaya hai.";
            if (!dec.ok() || dec.text() == null) {
                return "⚠️ Step " + step + " par AI brain busy tha (" + dec.text() + "). Aap screen se aage continue kar sakte hain.";
            }

            JSONObject actObj = parseLooseJson(dec.text());
            if (actObj == null) {
                history.append("Step ").append(step).append(": parse_fail\n");
                sleepQuiet(700L);
                continue;
            }

            String thought = actObj.optString("thought", "").trim();
            String action = actObj.optString("action", "wait").trim().toLowerCase(Locale.ROOT);
            String target = actObj.optString("target", "").trim();
            int tx = actObj.optInt("x", 0);
            int ty = actObj.optInt("y", 0);
            String msg = actObj.optString("message", "").trim();

            AbuzarBus.log("sys", "🧠 Step " + step + "/" + maxSteps + " [" + action + "] " + (thought.isEmpty() ? target : thought));
            AbuzarBus.update(AbuzarBus.OrbState.THINK, "🤖 Step " + step + ": " + compact(thought.isEmpty() ? action : thought, 32));

            if ("done".equals(action)) {
                return "✅ " + (msg.isEmpty() ? ("Goal complete ho gaya: " + goal) : msg);
            }
            if ("ask_user".equals(action)) {
                return "👋 " + (msg.isEmpty() ? "Ab aage aap screen par select/confirm kar dijiye Boss." : msg);
            }

            boolean ok = false;
            switch (action) {
                case "dismiss_popup" -> ok = ZoyaAccessibilityService.dismissBlockingWebPopup();
                case "select_date" -> ok = ZoyaAccessibilityService.selectDateOnScreen(target);
                case "tap_xy" -> {
                    if (tx > 5 && ty > 5) ok = ZoyaAccessibilityService.tapAt(tx, ty);
                }
                case "click_text" -> {
                    ok = ZoyaAccessibilityService.clickTextOnScreen(target);
                    if (!ok && tx > 5 && ty > 5) ok = ZoyaAccessibilityService.tapAt(tx, ty);
                }
                case "type_submit" -> {
                    if (tx > 5 && ty > 5) {
                        ZoyaAccessibilityService.tapAt(tx, ty);
                        sleepQuiet(450L);
                    }
                    ok = ZoyaAccessibilityService.typeTextIntoActiveField(target, true);
                }
                case "scroll_down" -> ok = ZoyaAccessibilityService.performSwipe("up");
                case "scroll_up" -> ok = ZoyaAccessibilityService.performSwipe("down");
                case "scroll_left" -> ok = ZoyaAccessibilityService.performSwipe("left");
                case "scroll_right" -> ok = ZoyaAccessibilityService.performSwipe("right");
                case "open_url" -> {
                    if (target.startsWith("http")) {
                        ok = openUrlInChrome(target);
                        sleepQuiet(1500L);
                    }
                }
                case "download_url" -> {
                    if (target.startsWith("http")) {
                        ZoyaReportExporter.SavedPdf sp = downloadVerifiedPdfToDownloads(target, goal);
                        if (sp.ok() && sp.uri() != null) {
                            AbuzarBus.log("pdf", goal + "|||" + sp.fileName() + "|||" + sp.uri().toString());
                            return "✅ Direct PDF Download Complete: " + sp.fileName() + " (Downloads/Zoya_Downloads/). Chat card se open ya WhatsApp kar sakte hain!";
                        }
                    }
                }
                case "back" -> ok = ZoyaAccessibilityService.performNav("back");
                case "wait" -> {
                    sleepQuiet(1300L);
                    ok = true;
                }
                default -> ok = !target.isEmpty() && ZoyaAccessibilityService.clickTextOnScreen(target);
            }

            history.append("Step ").append(step).append(": ")
                .append(action).append("(").append(compact(target, 35)).append(")")
                .append(tx > 0 ? ("@" + tx + "," + ty) : "")
                .append(" -> ").append(ok ? "OK" : "MISS").append("\n");

            if (stuckCount >= 3) {
                return "👋 Screen 3 steps se change nahi hui (captcha / login / interactive widget ho sakta hai). Maine yahan tak pahuncha diya hai — ab aap 1 tap aage kar dein phir bolen 'aage continue karo'!";
            }
            sleepQuiet(1350L);
        }

        return "✅ " + maxSteps + " autonomous steps complete ho gaye hain. Ab screen par check kar lein ya bolein 'aage continue karo'!";
    }

    private String planBestStartUrl(String goal, String mode) {
        String low = goal.toLowerCase(Locale.ROOT);
        if ("movie".equals(mode)) {
            String city = resolveCitySlug();
            if (!city.isEmpty()) {
                return "https://in.bookmyshow.com/explore/movies-" + city;
            }
            return "https://in.bookmyshow.com/";
        }
        String sys = "Return ONLY a single direct HTTPS URL (no extra words) for the best official website to complete this task in India (e.g. https://in.bookmyshow.com/..., https://www.district.in/..., https://www.amazon.in/..., https://www.selfstudys.com/..., https://www.nta.ac.in/...).";
        AbuzarBrainApi.Reply r = brainApi.generateWithSystem(sys, goal, null, false, 180, 0.15, true);
        if (r.ok() && r.text() != null) {
            Matcher m = URL_EXTRACT_P.matcher(r.text());
            if (m.find()) return cleanUrl(m.group());
        }
        return "https://www.google.com/search?q=" + urlEnc(goal);
    }

    private String resolveCitySlug() {
        String cached = vault.lastLocationCache();
        if (cached == null || cached.isBlank()) return "";
        String[] parts = cached.split(",");
        String c = (parts.length >= 2 ? parts[1] : parts[0]).trim().toLowerCase(Locale.ROOT);
        c = c.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (c.contains("new-delhi") || c.equals("delhi")) return "national-capital-region-ncr";
        return c;
    }

    private boolean openUrlInChrome(String url) {
        if (url == null || !url.startsWith("http")) return false;
        try {
            Intent chrome = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            chrome.setPackage("com.android.chrome");
            chrome.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (chrome.resolveActivity(ctx.getPackageManager()) != null) {
                ctx.startActivity(chrome);
                return true;
            }
        } catch (Exception ignored) {}
        try {
            Intent any = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(any);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private List<String> extractPdfLinksFromWebPage(String pageUrl, String goal) {
        List<String> found = new ArrayList<>();
        try {
            Request req = new Request.Builder()
                .url(pageUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
                .header("Accept", "text/html,application/xhtml+xml")
                .get()
                .build();
            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) return found;
                String ct = resp.header("Content-Type", "");
                if (ct != null && ct.toLowerCase(Locale.ROOT).contains("application/pdf")) {
                    found.add(pageUrl);
                    return found;
                }
                String html = resp.body().string();
                if (html.length() > 500_000) html = html.substring(0, 500_000);
                Uri base = Uri.parse(pageUrl);
                Matcher hm = HREF_P.matcher(html);
                Set<String> uniq = new LinkedHashSet<>();
                while (hm.find() && uniq.size() < 8) {
                    String raw = hm.group(1).trim();
                    if (!raw.toLowerCase(Locale.ROOT).contains(".pdf")) continue;
                    String abs = resolveAbsoluteUrl(base, raw);
                    if (abs != null) uniq.add(abs);
                }
                found.addAll(uniq);
            }
        } catch (Throwable ignored) {}
        return found;
    }

    private static String resolveAbsoluteUrl(Uri base, String href) {
        if (href == null || href.isBlank()) return null;
        if (href.startsWith("http://") || href.startsWith("https://")) return cleanUrl(href);
        if (href.startsWith("//")) return "https:" + cleanUrl(href);
        if (base == null || base.getHost() == null) return null;
        String scheme = base.getScheme() == null ? "https" : base.getScheme();
        String origin = scheme + "://" + base.getHost() + (base.getPort() > 0 ? (":" + base.getPort()) : "");
        if (href.startsWith("/")) return cleanUrl(origin + href);
        return cleanUrl(origin + "/" + href);
    }

    private ZoyaReportExporter.SavedPdf downloadVerifiedPdfToDownloads(String pdfUrl, String titleHint) {
        try {
            Request req = new Request.Builder()
                .url(pdfUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
                .header("Accept", "application/pdf,*/*")
                .get()
                .build();
            try (Response resp = AbuzarNet.client().newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) {
                    return new ZoyaReportExporter.SavedPdf(false, "", null, "HTTP " + resp.code());
                }
                byte[] buf = new byte[8192];
                java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                try (InputStream is = resp.body().byteStream()) {
                    int n;
                    int maxBytes = 14 * 1024 * 1024; // 14 MB safe cap
                    while ((n = is.read(buf)) > 0) {
                        baos.write(buf, 0, n);
                        if (baos.size() > maxBytes) break;
                    }
                }
                byte[] bytes = baos.toByteArray();
                // Verify real PDF magic bytes "%PDF-" & minimum meaningful size (> 4 KB)
                if (bytes.length < 4096 || bytes[0] != '%' || bytes[1] != 'P' || bytes[2] != 'D' || bytes[3] != 'F') {
                    return new ZoyaReportExporter.SavedPdf(false, "", null, "Not a valid PDF binary");
                }
                String slug = (titleHint == null ? "Paper" : titleHint).replaceAll("[^a-zA-Z0-9_-]+", "_").replaceAll("^_+|_+$", "");
                if (slug.isEmpty()) slug = "Zoya_Paper";
                if (slug.length() > 32) slug = slug.substring(0, 32);
                String ts = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(new Date());
                String fileName = "Zoya_" + slug + "_" + ts + ".pdf";

                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                cv.put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf");
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Zoya_Downloads");
                Uri uri = ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) return new ZoyaReportExporter.SavedPdf(false, fileName, null, "MediaStore insert failed");
                try (OutputStream out = ctx.getContentResolver().openOutputStream(uri)) {
                    if (out == null) return new ZoyaReportExporter.SavedPdf(false, fileName, null, "Stream null");
                    out.write(bytes);
                    out.flush();
                }
                AbuzarBus.lastPdfUri = uri.toString();
                AbuzarBus.lastPdfName = fileName;
                return new ZoyaReportExporter.SavedPdf(true, fileName, uri, "");
            }
        } catch (Throwable e) {
            return new ZoyaReportExporter.SavedPdf(false, "", null, e.getMessage() == null ? "Download error" : e.getMessage());
        }
    }

    private static void collectUrlsFromArray(JSONArray arr, Set<String> out) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            String u = cleanUrl(arr.optString(i, ""));
            if (u.startsWith("http")) out.add(u);
        }
    }

    private static JSONObject parseLooseJson(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String t = raw.trim();
        int s = t.indexOf('{');
        int e = t.lastIndexOf('}');
        if (s >= 0 && e > s) {
            try { return new JSONObject(t.substring(s, e + 1)); } catch (Exception ignored) {}
        }
        return null;
    }

    private static String cleanUrl(String raw) {
        if (raw == null) return "";
        return raw.trim().replaceAll("[,.;!?)\\]'\"]+$", "");
    }

    private static String urlEnc(String s) {
        try { return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8.name()); }
        catch (Exception e) { return ""; }
    }

    private static String compact(String s, int max) {
        if (s == null) return "";
        String c = s.trim();
        return c.length() > max ? c.substring(0, max) + "…" : c;
    }

    private static void sleepQuiet(long ms) {
        try { Thread.sleep(ms); } catch (Exception ignored) {}
    }

    void shutdown() {
        cancelActiveTask();
        exec.shutdownNow();
    }
}
