package com.neuropilot.assistant;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public final class ZoyaQuickTileService extends TileService {
    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile != null) {
            boolean active = AbuzarBus.liveActive || AbuzarBus.serviceRunning;
            tile.setLabel("NeuroPilot Zoya");
            if (Build.VERSION.SDK_INT >= 29) {
                String sub = AbuzarBus.silentModeActive
                    ? "Silent"
                    : (AbuzarBus.liveActive ? "Listening" : (AbuzarBus.serviceRunning ? "24/7 Ready" : "Tap to Wake"));
                tile.setSubtitle(sub);
            }
            tile.setState(active ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            tile.updateTile();
        }
    }

    @Override
    public void onClick() {
        super.onClick();
        try {
            Intent open = new Intent(this, AbuzarHubActivity.class);
            open.putExtra(AbuzarHubActivity.EXTRA_WAKE_GREET, true);
            open.putExtra(AbuzarHubActivity.EXTRA_WIDGET_CMD, "talk");
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            if (Build.VERSION.SDK_INT >= 34) {
                PendingIntent pi = PendingIntent.getActivity(this, 1209, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                startActivityAndCollapse(pi);
            } else {
                launchLegacy(open);
            }
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings("deprecation")
    private void launchLegacy(Intent open) {
        startActivityAndCollapse(open);
    }
}
