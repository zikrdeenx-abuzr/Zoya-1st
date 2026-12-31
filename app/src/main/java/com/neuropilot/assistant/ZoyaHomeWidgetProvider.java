package com.neuropilot.assistant;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public final class ZoyaHomeWidgetProvider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        if (context == null || appWidgetManager == null || appWidgetIds == null) return;
        try {
            AbuzarVault vault = new AbuzarVault(context);
            String greet = ZoyaClapWakeEngine.timePeriodGreeting() + ", " + vault.activeSpeakerName();
            String stateLbl = AbuzarBus.silentModeActive ? "Silent" : (AbuzarBus.liveActive ? "Live" : "Ready");
            String tvTag = AbuzarBus.tvConnected ? " · TV✓" : "";
            String namazTag = "";
            try {
                ZoyaDeenIbadahEngine.PrayerSchedule ps = ZoyaDeenIbadahEngine.computeToday(vault.savedLat(), vault.savedLon(), vault.hanafiAsr());
                if (ps != null && ps.nextName() != null && !ps.nextName().isEmpty()) {
                    namazTag = " · " + ps.nextName() + " " + ps.nextTime();
                }
            } catch (Throwable ignored) {}
            String sub = vault.activePersonaName() + " · " + stateLbl + tvTag + namazTag;

            for (int id : appWidgetIds) {
                RemoteViews rv = new RemoteViews(context.getPackageName(), R.layout.zoya_home_widget);
                rv.setTextViewText(R.id.zoya_widget_title, greet);
                rv.setTextViewText(R.id.zoya_widget_sub, sub);

                Intent talkI = new Intent(context, AbuzarHubActivity.class);
                talkI.putExtra(AbuzarHubActivity.EXTRA_WIDGET_CMD, "talk");
                talkI.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                rv.setOnClickPendingIntent(R.id.zoya_widget_talk, PendingIntent.getActivity(context, 1201, talkI, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

                Intent hudI = new Intent(context, AbuzarHubActivity.class);
                hudI.putExtra(AbuzarHubActivity.EXTRA_WAKE_GREET, true);
                hudI.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                rv.setOnClickPendingIntent(R.id.zoya_widget_hud, PendingIntent.getActivity(context, 1202, hudI, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

                Intent guardI = new Intent(context, AbuzarHubActivity.class);
                guardI.putExtra(AbuzarHubActivity.EXTRA_WIDGET_CMD, "guard");
                guardI.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                rv.setOnClickPendingIntent(R.id.zoya_widget_guard, PendingIntent.getActivity(context, 1203, guardI, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

                Intent resI = new Intent(context, AbuzarHubActivity.class);
                resI.putExtra(AbuzarHubActivity.EXTRA_WIDGET_CMD, "research");
                resI.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                rv.setOnClickPendingIntent(R.id.zoya_widget_res, PendingIntent.getActivity(context, 1204, resI, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

                appWidgetManager.updateAppWidget(id, rv);
            }
        } catch (Throwable ignored) {}
    }
}
