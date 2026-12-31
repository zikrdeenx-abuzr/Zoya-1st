package com.neuropilot.assistant.repair;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;

/** Read-only extraction from an explicitly authorized, supported non-sensitive foreground app. */
public final class ScreenText {
    private static final class Entry {
        final int top;
        final int left;
        final String text;
        Entry(int top, int left, String text) {
            this.top = top;
            this.left = left;
            this.text = text;
        }
    }

    private ScreenText() {}

    public static List<String> extract(AccessibilityNodeInfo root, String allowedPackage) {
        List<String> result = new ArrayList<>();
        if (root == null || allowedPackage == null) return result;
        CharSequence pkg = root.getPackageName();
        if (pkg == null || !allowedPackage.contentEquals(pkg)) return result;
        List<Entry> entries = new ArrayList<>();
        walk(root, entries, new int[]{0}, 0);
        entries.sort((a, b) -> a.top != b.top ? Integer.compare(a.top, b.top) : Integer.compare(a.left, b.left));
        LinkedHashSet<String> dedup = new LinkedHashSet<>();
        for (Entry e : entries) {
            dedup.add(e.text);
        }
        result.addAll(dedup);
        return result;
    }

    private static void walk(AccessibilityNodeInfo n, List<Entry> out, int[] count, int depth) {
        if (n == null || depth > 25 || count[0]++ >= 300 || n.isPassword() || !n.isVisibleToUser() || n.isEditable()) return;
        CharSequence t = n.getText();
        if (t == null || t.length() == 0) t = n.getContentDescription();
        if (t != null && t.length() > 0) {
            String clean = t.subSequence(0, Math.min(200, t.length())).toString().trim();
            if (!clean.isEmpty()) {
                Rect r = new Rect();
                n.getBoundsInScreen(r);
                out.add(new Entry(r.top, r.left, clean));
            }
        }
        for (int i = 0; i < n.getChildCount() && count[0] < 300; i++) {
            AccessibilityNodeInfo child = n.getChild(i);
            if (child != null) {
                try { walk(child, out, count, depth + 1); } finally { child.recycle(); }
            }
        }
    }
}
