package com.neuropilot.assistant;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import com.neuropilot.core.PaymentPolicy;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Autonomous Hands-Free E-Commerce Shopping Autopilot.
 * Supports Flipkart, Amazon, Myntra, Meesho, Blinkit, Zepto, Swiggy, and Zomato.
 * Launches direct search inside the app, navigates results via Accessibility + Vision AI,
 * adds the matching product to Cart, and enforces a HARD SAFETY STOP before payment/checkout.
 */
final class ZoyaShoppingAutopilot {
    record ShopResult(boolean ok, String summary) {}

    private ZoyaShoppingAutopilot() {}

    static ShopResult runAutonomousShopping(
            Context ctx,
            AbuzarVault vault,
            String storeRaw,
            String productQuery,
            int maxPriceInr,
            boolean addToCart) {
        if (ctx == null || productQuery == null || productQuery.isBlank()) {
            return new ShopResult(false, "Product name batayein (jaise 'Flipkart par wireless earbuds under 1500').");
        }
        Context appCtx = ctx.getApplicationContext();
        String store = normalizeStore(storeRaw);
        String query = productQuery.trim();
        String encoded;
        try {
            encoded = URLEncoder.encode(query + (maxPriceInr > 0 ? (" under " + maxPriceInr) : ""), StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            encoded = query.replace(" ", "+");
        }

        String pkg = packageForStore(store);
        String searchUrl = searchUrlForStore(store, encoded);

        try {
            // Step 1: Deep-link directly into the shopping app's search results (or browser fallback)
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (isInstalled(appCtx, pkg)) {
                intent.setPackage(pkg);
            }
            appCtx.startActivity(intent);
        } catch (Throwable t) {
            // Fallback: launch app home if deep-link rejected
            try {
                Intent launch = appCtx.getPackageManager().getLaunchIntentForPackage(pkg);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    appCtx.startActivity(launch);
                } else {
                    Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse(searchUrl));
                    web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    appCtx.startActivity(web);
                }
            } catch (Throwable t2) {
                ZoyaRealtimeEngine.recordFault("shop_launch", t2);
                return new ShopResult(false, store + " open nahi ho paya: " + t2.getMessage());
            }
        }

        if (!addToCart || !ZoyaAccessibilityService.isConnected()) {
            return new ShopResult(true,
                store + " par '" + query + "' search khol diya hai."
                + (addToCart ? " Auto Add-to-Cart ke liye Accessibility ON rakhein." : ""));
        }

        // Step 2: Autonomous hands-free UI + Vision execution (stops safely BEFORE payment!)
        try {
            Thread.sleep(2400L); // Wait for e-commerce search results render
            String activePkg = ZoyaAccessibilityService.activePackageName();
            if (PaymentPolicy.isProtectedPaymentPackage(activePkg)) {
                return new ShopResult(false, "Safety Gate: Payment screen detected — auto action stopped.");
            }

            // Locate & tap best matching first product card using Vision AI
            String targetCard = "first relevant product result for " + query
                + (maxPriceInr > 0 ? (" priced at or under Rs " + maxPriceInr) : "");
            ZoyaVisionScreenAgent.VisionResult pick = ZoyaVisionScreenAgent.locateAndOptionallyTap(appCtx, vault, targetCard, true);
            if (!pick.ok()) {
                return new ShopResult(true,
                    store + " par '" + query + "' ke results khul gaye hain. Auto-select manual review ke liye ready hai (" + pick.summary() + ").");
            }

            Thread.sleep(2200L); // Wait for product page load
            activePkg = ZoyaAccessibilityService.activePackageName();
            if (PaymentPolicy.isProtectedPaymentPackage(activePkg)) {
                return new ShopResult(false, "Safety Gate: Payment screen detected — stopped.");
            }

            // Try fast Accessibility text click for Add to Cart first, then Vision AI fallback
            boolean added = ZoyaAccessibilityService.clickTextOnScreen("Add to cart")
                || ZoyaAccessibilityService.clickTextOnScreen("ADD TO CART")
                || ZoyaAccessibilityService.clickTextOnScreen("Add to Bag")
                || ZoyaAccessibilityService.clickTextOnScreen("Add");
            if (!added) {
                ZoyaVisionScreenAgent.VisionResult cartTap = ZoyaVisionScreenAgent.locateAndOptionallyTap(
                    appCtx, vault, "Add to Cart or Add to Bag button", true);
                added = cartTap.ok();
            }

            if (added) {
                return new ShopResult(true,
                    "✅ " + store + " par '" + query + "' Cart mein add ho gaya hai! Safety Gate: Final checkout/payment ke liye aapka Fingerprint/Biometric approval zaroori hai.");
            }
            return new ShopResult(true,
                store + " par '" + query + "' ka product page khol diya hai. Size/variant select karke Cart mein add kar lein.");
        } catch (Throwable t) {
            ZoyaRealtimeEngine.recordFault("shop_autopilot", t);
            return new ShopResult(true, store + " par '" + query + "' search open ho gaya hai (autopilot note: " + t.getMessage() + ").");
        }
    }

    private static boolean isInstalled(Context ctx, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        try {
            ctx.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static String normalizeStore(String raw) {
        String s = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (s.contains("amazon")) return "Amazon";
        if (s.contains("myntra")) return "Myntra";
        if (s.contains("meesho")) return "Meesho";
        if (s.contains("blinkit") || s.contains("grofer")) return "Blinkit";
        if (s.contains("zepto")) return "Zepto";
        if (s.contains("swiggy")) return "Swiggy";
        if (s.contains("zomato")) return "Zomato";
        return "Flipkart";
    }

    private static String packageForStore(String store) {
        switch (store) {
            case "Amazon": return "in.amazon.mShop.android.shopping";
            case "Myntra": return "com.myntra.android";
            case "Meesho": return "com.meesho.supply";
            case "Blinkit": return "com.grofers.customerapp";
            case "Zepto": return "com.zeptoconsumerapp";
            case "Swiggy": return "in.swiggy.android";
            case "Zomato": return "com.application.zomato";
            default: return "com.flipkart.android";
        }
    }

    private static String searchUrlForStore(String store, String encodedQuery) {
        switch (store) {
            case "Amazon": return "https://www.amazon.in/s?k=" + encodedQuery;
            case "Myntra": return "https://www.myntra.com/" + encodedQuery;
            case "Meesho": return "https://www.meesho.com/search?q=" + encodedQuery;
            case "Blinkit": return "https://blinkit.com/s/?q=" + encodedQuery;
            case "Zepto": return "https://www.zeptonow.com/search?query=" + encodedQuery;
            case "Swiggy": return "https://www.swiggy.com/search?query=" + encodedQuery;
            case "Zomato": return "https://www.zomato.com/search?q=" + encodedQuery;
            default: return "https://www.flipkart.com/search?q=" + encodedQuery;
        }
    }
}
