package com.neuropilot.assistant;
import android.content.SharedPreferences;
import android.net.Uri;
import android.telecom.Call;
import android.telecom.CallScreeningService;
import com.neuropilot.core.CallPolicy;

public final class PilotCallService extends CallScreeningService {
    @Override public void onScreenCall(Call.Details details) {
        if (details.getCallDirection() != Call.Details.DIRECTION_INCOMING) return;
        CallPolicy.Action action = CallPolicy.Action.RING;
        try {
            SharedPreferences p = getSharedPreferences("call_policy_v2", MODE_PRIVATE);
            Uri handle = details.getHandle();
            if (!LocalSettings.paused(this) && handle != null && "tel".equals(handle.getScheme())) {
                action = FocusSettings.decision(this,p,handle.getSchemeSpecificPart());
            }
        } catch (RuntimeException ignored) { action = CallPolicy.Action.RING; }
        // No network, contact lookup, audio, call history, or caller logging here.
        boolean reject = action == CallPolicy.Action.REJECT;
        respondToCall(details, new CallResponse.Builder().setDisallowCall(reject)
                .setRejectCall(reject).setSilenceCall(action == CallPolicy.Action.SILENCE)
                .setSkipCallLog(false).setSkipNotification(false).build());
    }
}
