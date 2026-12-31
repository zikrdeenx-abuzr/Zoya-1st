package com.neuropilot.assistant;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import java.util.List;

final class ZoyaAudioRouter {
    private ZoyaAudioRouter() {}

    static AudioAttributes buildPlaybackAttributes(boolean earbudsCallMode) {
        int usage = earbudsCallMode
            ? AudioAttributes.USAGE_VOICE_COMMUNICATION
            : AudioAttributes.USAGE_MEDIA;
        return new AudioAttributes.Builder()
            .setUsage(usage)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build();
    }

    static boolean isHeadsetConnected(Context ctx) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return false;
            for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = d.getType();
                if (t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                    || t == AudioDeviceInfo.TYPE_WIRED_HEADSET
                    || t == AudioDeviceInfo.TYPE_USB_HEADSET
                    || t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                    || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
                    return true;
                }
                if (Build.VERSION.SDK_INT >= 31 && t == AudioDeviceInfo.TYPE_BLE_HEADSET) {
                    return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    static boolean isBluetoothConnected(Context ctx) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return false;
            for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = d.getType();
                if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
                    return true;
                }
                if (Build.VERSION.SDK_INT >= 31 && t == AudioDeviceInfo.TYPE_BLE_HEADSET) {
                    return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    @SuppressWarnings("deprecation")
    static void applyMode(Context ctx, boolean earbudsCallMode) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        try {
            if (earbudsCallMode) {
                am.setMode(AudioManager.MODE_IN_COMMUNICATION);
                if (Build.VERSION.SDK_INT >= 31) {
                    AudioDeviceInfo chosen = pickPrivateDevice(am);
                    if (chosen != null) am.setCommunicationDevice(chosen);
                } else {
                    am.setSpeakerphoneOn(false);
                    if (isBluetoothConnected(ctx)) {
                        am.startBluetoothSco();
                        am.setBluetoothScoOn(true);
                    }
                }
            } else {
                if (Build.VERSION.SDK_INT >= 31) {
                    am.clearCommunicationDevice();
                } else {
                    try { am.stopBluetoothSco(); } catch (Exception ignored) {}
                    try { am.setBluetoothScoOn(false); } catch (Exception ignored) {}
                    am.setSpeakerphoneOn(true);
                }
                am.setMode(AudioManager.MODE_NORMAL);
            }
        } catch (Exception ignored) {}
    }

    @SuppressWarnings("deprecation")
    static void restoreNormal(Context ctx) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                am.clearCommunicationDevice();
            } else {
                try { am.stopBluetoothSco(); } catch (Exception ignored) {}
                try { am.setBluetoothScoOn(false); } catch (Exception ignored) {}
                am.setSpeakerphoneOn(false);
            }
            am.setMode(AudioManager.MODE_NORMAL);
        } catch (Exception ignored) {}
    }

    private static AudioDeviceInfo pickPrivateDevice(AudioManager am) {
        if (Build.VERSION.SDK_INT < 31) return null;
        List<AudioDeviceInfo> list = am.getAvailableCommunicationDevices();
        AudioDeviceInfo bt = null;
        AudioDeviceInfo wired = null;
        AudioDeviceInfo earpiece = null;
        for (AudioDeviceInfo d : list) {
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || t == AudioDeviceInfo.TYPE_BLE_HEADSET) {
                bt = d;
            } else if (t == AudioDeviceInfo.TYPE_WIRED_HEADSET || t == AudioDeviceInfo.TYPE_USB_HEADSET) {
                wired = d;
            } else if (t == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) {
                earpiece = d;
            }
        }
        if (bt != null) return bt;
        if (wired != null) return wired;
        return earpiece;
    }

    static final class FocusHandle {
        private final AudioManager am;
        private final android.media.AudioFocusRequest req;
        private final AudioManager.OnAudioFocusChangeListener listener;

        FocusHandle(AudioManager am, android.media.AudioFocusRequest req, AudioManager.OnAudioFocusChangeListener listener) {
            this.am = am;
            this.req = req;
            this.listener = listener;
        }

        @SuppressWarnings("deprecation")
        void release() {
            if (am == null) return;
            try {
                if (Build.VERSION.SDK_INT >= 26 && req != null) {
                    am.abandonAudioFocusRequest(req);
                } else if (listener != null) {
                    am.abandonAudioFocus(listener);
                }
            } catch (Throwable ignored) {}
        }
    }

    @SuppressWarnings("deprecation")
    static FocusHandle requestSpeechFocus(Context ctx, boolean earbudsCallMode, java.util.function.IntConsumer onFocusChange) {
        if (ctx == null) return null;
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return null;
        AudioManager.OnAudioFocusChangeListener listener = change -> {
            if (onFocusChange != null) {
                try { onFocusChange.accept(change); } catch (Throwable ignored) {}
            }
        };
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                android.media.AudioFocusRequest req = new android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(buildPlaybackAttributes(earbudsCallMode))
                    .setAcceptsDelayedFocusGain(false)
                    .setWillPauseWhenDucked(false)
                    .setOnAudioFocusChangeListener(listener)
                    .build();
                am.requestAudioFocus(req);
                return new FocusHandle(am, req, listener);
            } else {
                int stream = earbudsCallMode ? AudioManager.STREAM_VOICE_CALL : AudioManager.STREAM_MUSIC;
                am.requestAudioFocus(listener, stream, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
                return new FocusHandle(am, null, listener);
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    static String currentRouteSummary(Context ctx, boolean earbudsCallMode) {
        if (earbudsCallMode) {
            if (isBluetoothConnected(ctx)) return "🎧 Earbuds Calling Mode (Bluetooth connected — private)";
            if (isHeadsetConnected(ctx)) return "🎧 Headset Calling Mode (Private)";
            return "🎧 Private Calling Mode (Phone Earpiece)";
        }
        return "🔊 Direct Speaker Mode (Loudspeaker ON)";
    }
}
