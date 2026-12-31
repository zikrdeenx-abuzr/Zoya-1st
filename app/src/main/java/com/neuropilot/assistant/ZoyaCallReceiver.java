package com.neuropilot.assistant;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.telephony.TelephonyManager;

public final class ZoyaCallReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(intent.getAction())) return;
        String state = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
        if (TelephonyManager.EXTRA_STATE_IDLE.equals(state) || TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state)) {
            if (AbuzarBus.serviceRunning) {
                Intent endSvc = new Intent(context, AbuzarBackgroundService.class);
                endSvc.setAction(AbuzarBackgroundService.ACTION_CALL_ENDED);
                endSvc.putExtra(AbuzarBackgroundService.EXTRA_TEXT, state);
                try { if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(endSvc); else context.startService(endSvc); } catch (Exception ignored) {}
            }
            return;
        }
        if (!TelephonyManager.EXTRA_STATE_RINGING.equals(state)) return;
        AbuzarVault vault = new AbuzarVault(context);
        if (!vault.autoAnswerCalls() && !vault.proactiveAlerts()) return;
        String num = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
        Intent svc = new Intent(context, AbuzarBackgroundService.class);
        svc.setAction(AbuzarBackgroundService.ACTION_INCOMING_CALL);
        if (num != null) svc.putExtra(AbuzarBackgroundService.EXTRA_TEXT, num);
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(svc);
            else context.startService(svc);
        } catch (Exception ignored) {}
    }
}
