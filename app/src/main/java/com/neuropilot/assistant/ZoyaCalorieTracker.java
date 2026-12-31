package com.neuropilot.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

final class ZoyaCalorieTracker {
    private static final String PREF = "zoya_calorie_log_v1580";
    private static final int DEFAULT_GOAL_KCAL = 2000;

    private ZoyaCalorieTracker() {}

    static String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    static int dailyGoal(Context ctx) {
        if (ctx == null) return DEFAULT_GOAL_KCAL;
        return ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("goal_kcal", DEFAULT_GOAL_KCAL);
    }

    static void setDailyGoal(Context ctx, int goalKcal) {
        if (ctx == null) return;
        int safe = Math.max(800, Math.min(6000, goalKcal));
        ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt("goal_kcal", safe).apply();
    }

    static int todayTotal(AbuzarVault vault) {
        if (vault == null) return 0;
        if (!todayKey().equals(vault.calorieDate())) return 0;
        return Math.max(0, vault.calorieTodayTotal());
    }

    static String logFoodCalories(Context ctx, AbuzarVault vault, String foodName, int kcal) {
        String food = (foodName == null || foodName.isBlank()) ? "Food item" : foodName.trim();
        int add = Math.max(0, Math.min(5000, kcal));
        String today = todayKey();
        int cur = (vault != null && today.equals(vault.calorieDate())) ? Math.max(0, vault.calorieTodayTotal()) : 0;
        int updated = cur + add;
        if (vault != null) {
            vault.setCalorieDate(today);
            vault.setCalorieTodayTotal(updated);
        }
        int goal = dailyGoal(ctx);
        int remaining = Math.max(0, goal - updated);
        int pct = Math.min(100, Math.round((updated * 100f) / Math.max(1, goal)));

        appendDailyItem(ctx, today, food, add);

        String entry = food + " (~" + add + " kcal) | Daily Total: " + updated + "/" + goal + " kcal";
        if (vault != null) vault.addNote("Calories [" + today + "]: " + entry);
        if (ctx != null) {
            ZoyaInfiniteMemoryDb.get(ctx).saveMemory("HealthCalories", entry, 3, vault == null || !vault.isPublicUserMode());
        }
        String status = updated > goal
            ? (" ⚠️ Daily goal se " + (updated - goal) + " kcal upar.")
            : (" Remaining budget: " + remaining + " kcal (" + pct + "% of goal).");
        String out = "🍎 Logged " + food + " (" + add + " kcal). Today: " + updated + "/" + goal + " kcal." + status;
        AbuzarBus.log("sys", out);
        return out;
    }

    static String undoLastEntry(Context ctx, AbuzarVault vault) {
        if (ctx == null || vault == null) return "Calorie log unavailable.";
        String today = todayKey();
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
        if (!today.equals(sp.getString("items_date", ""))) return "Aaj koi calorie entry undo karne ke liye nahi hai.";
        try {
            JSONArray arr = new JSONArray(sp.getString("items_json", "[]"));
            if (arr.length() == 0) return "Aaj koi calorie entry nahi hai.";
            JSONObject last = arr.optJSONObject(arr.length() - 1);
            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length() - 1; i++) next.put(arr.get(i));
            sp.edit().putString("items_json", next.toString()).apply();
            int removed = last == null ? 0 : last.optInt("kcal", 0);
            String fname = last == null ? "item" : last.optString("food", "item");
            int newTotal = Math.max(0, todayTotal(vault) - removed);
            vault.setCalorieDate(today);
            vault.setCalorieTodayTotal(newTotal);
            return "↩️ Removed '" + fname + "' (" + removed + " kcal). Updated today's total: " + newTotal + " kcal.";
        } catch (Exception e) {
            return "Undo error: " + e.getMessage();
        }
    }

    static String summary(AbuzarVault vault) {
        return summaryWithContext(null, vault);
    }

    static String summaryWithContext(Context ctx, AbuzarVault vault) {
        int tot = todayTotal(vault);
        int goal = dailyGoal(ctx);
        int rem = Math.max(0, goal - tot);
        StringBuilder sb = new StringBuilder();
        sb.append("🍎 Today's Nutrition (").append(todayKey()).append("): ")
          .append(tot).append(" / ").append(goal).append(" kcal (Remaining: ").append(rem).append(" kcal)");
        if (ctx != null) {
            try {
                SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
                if (todayKey().equals(sp.getString("items_date", ""))) {
                    JSONArray arr = new JSONArray(sp.getString("items_json", "[]"));
                    if (arr.length() > 0) {
                        sb.append("\nMeals: ");
                        for (int i = 0; i < Math.min(6, arr.length()); i++) {
                            JSONObject o = arr.optJSONObject(i);
                            if (o == null) continue;
                            if (i > 0) sb.append(", ");
                            sb.append(o.optString("food", "Item")).append(" (").append(o.optInt("kcal", 0)).append(")");
                        }
                    }
                }
            } catch (Exception ignored) {}
        }
        return sb.toString();
    }

    private static void appendDailyItem(Context ctx, String today, String food, int kcal) {
        if (ctx == null) return;
        try {
            SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
            JSONArray arr = today.equals(sp.getString("items_date", ""))
                ? new JSONArray(sp.getString("items_json", "[]"))
                : new JSONArray();
            arr.put(new JSONObject().put("food", food).put("kcal", kcal).put("ts", System.currentTimeMillis()));
            sp.edit().putString("items_date", today).putString("items_json", arr.toString()).apply();
        } catch (Exception ignored) {}
    }
}
