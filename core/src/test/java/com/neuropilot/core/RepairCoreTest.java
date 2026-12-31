package com.neuropilot.core;

import com.neuropilot.assistant.repair.RepairCore;
import static com.neuropilot.assistant.repair.RepairCore.*;

public final class RepairCoreTest {
    static int checks = 0;
    static void check(boolean b, String msg) {
        checks++;
        if (!b) throw new AssertionError("check " + checks + " failed: " + msg);
    }

    public static void main(String[] args) {
        check(route("My Files se music chalao") == Intent.LOCAL_MUSIC, "my files music");
        check(route("phone mein downloaded gana") == Intent.LOCAL_MUSIC, "phone downloaded gana");
        check(route("YouTube par song") == Intent.ONLINE_MUSIC, "youtube song");
        check(route("my files youtube music") == Intent.OTHER, "conflict clarify");
        check(route("PDF bana do") == Intent.PDF, "pdf");
        check(route("prompt chat mein bhej do") == Intent.CHAT_TEXT, "prompt chat");
        check(route("music") == Intent.OTHER, "bare music");
        check(route("Google search karo") == Intent.WEB_SEARCH, "google search");
        check(route("music mat chalao") == Intent.OTHER, "negation guard");
        check("kesariya".equalsIgnoreCase(extractSongTitle("mere phone mein my files se kesariya gana chalao")), "song title extraction");

        AudioQueue q = new AudioQueue(2);
        long g = q.reset();
        check(!q.offer(g, new byte[2]), "not ready reject");
        check(q.ready(g), "ready ok");
        byte[] b = {1, 2};
        check(q.offer(g, b), "offer 1");
        b[0] = 4;
        check(q.poll(g)[0] == 1, "defensive copy");
        check(q.offer(g, b), "offer 2");
        check(q.offer(g, b), "offer 3");
        check(!q.offer(g, b), "overflow reject");
        check(q.dropped() == 3, "dropped count");
        check(q.poll(g) == null, "cleared on overflow");
        long next = q.reset();
        check(!q.ready(g), "stale generation");
        check(q.ready(next), "new generation ready");
        check(!q.offer(g, b), "reject stale gen offer");

        Transcript t = new Transcript();
        check("hello".equals(t.update("u1", "hello", false, false)), "t1");
        check("hello world".equals(t.update("u1", " world", true, true)), "t2");
        check(t.update("u1", "late", true, true) == null, "t3 ignore late");
        check("response".equals(t.update("a1", "response", false, true)), "t4");

        check(freshScreen("app", "app", 100), "fresh ok");
        check(!freshScreen("app", "other", 100), "pkg mismatch");
        check(!freshScreen("app", "app", 2000), "stale");

        check(!callCapability(false, true).canConfirm(), "sim dial unsupported");
        check(!callCapability(true, true).canConfirm(), "gateway pending");
        check(callCapability(false, false).status == Status.PENDING, "consent pending");
        check(Result.of(Status.SUCCESS, "persisted message").canConfirm(), "success confirm");
        check(!Result.of(Status.FAILED, "error").canConfirm(), "failed no confirm");

        System.out.println("RepairCoreTest: " + checks + " checks passed");
    }
}
