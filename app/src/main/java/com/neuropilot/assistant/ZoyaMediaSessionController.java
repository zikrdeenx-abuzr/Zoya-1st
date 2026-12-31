package com.neuropilot.assistant;

import android.content.ComponentName;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Verified External Media Session Controller (upgraded from NeuroPilot v16 AndroidMediaExecutor).
 * Uses Android's official MediaSessionManager via existing MessageListener NotificationListenerService
 * to seek to exact milliseconds and verify PlaybackState without blind screen taps.
 */
final class ZoyaMediaSessionController {
    interface Reporter {
        void report(String state, String detail);
    }

    private final Context ctx;
    private final ComponentName listener;
    private final HandlerThread ht;
    private final Handler h;
    private int generation = 0;

    ZoyaMediaSessionController(Context context) {
        this.ctx = context.getApplicationContext();
        this.listener = new ComponentName(this.ctx, MessageListener.class);
        this.ht = new HandlerThread("zoya-media-session");
        this.ht.start();
        this.h = new Handler(this.ht.getLooper());
    }

    void cancel() {
        h.post(() -> generation++);
    }

    void shutdown() {
        cancel();
        try { ht.quitSafely(); } catch (Exception ignored) {}
    }

    /**
     * Synchronous check: attempts to seek/play/pause active external media session (YouTube/Spotify/etc.)
     * using official MediaController.TransportControls and verifies position/state.
     * Returns null if Notification Listener access is not enabled so caller can gracefully fallback.
     */
    String executeBlocking(String targetPkgPrefix, String action, Long seekMs, boolean isRelative, long timeoutMs) {
        if (Looper.myLooper() == h.getLooper()) return null;
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        final String[] resultState = {""};
        final String[] resultDetail = {""};

        executeAsync(targetPkgPrefix, action, seekMs, isRelative, (state, detail) -> {
            AbuzarBus.publishControlStatus(state, detail);
            if (!"waiting".equals(state) && !"running".equals(state)) {
                resultState[0] = state;
                resultDetail[0] = detail;
                latch.countDown();
            }
        });

        try {
            latch.await(Math.max(2500L, timeoutMs), java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (Exception ignored) {}

        if ("permission_required".equals(resultState[0]) || resultState[0].isEmpty()) {
            return null;
        }
        return resultState[0].toUpperCase(Locale.ROOT) + ": " + resultDetail[0];
    }

    /**
     * Async post-launch verifier for YouTube direct video watch?v=<id>&t=<sec>s.
     * Polls YouTube's MediaController up to 10 seconds:
     * - If YouTube ignored &t=XXs and started near 0s, enforces exact seekTo(targetMs) + play()!
     * - Publishes verified status to HUD once YouTube reports STATE_PLAYING near targetMs.
     */
    void verifyYouTubeLaunchAt(long targetMs) {
        h.post(() -> {
            final int id = ++generation;
            AbuzarBus.publishControlStatus("waiting", targetMs > 0
                ? ("Verifying YouTube playback at " + formatMs(targetMs) + "…")
                : "Verifying YouTube playback…");
            pollLaunch(id, targetMs, 0, false);
        });
    }

    private void pollLaunch(int id, long targetMs, int attempt, boolean enforcedSeek) {
        if (id != generation) return;
        if (attempt >= 20) {
            AbuzarBus.publishControlStatus("handoff", "YouTube opened (playback session could not be verified — check Notification Access).");
            return;
        }
        try {
            MediaSessionManager mgr = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (mgr == null) return;
            List<MediaController> all = mgr.getActiveSessions(listener);
            MediaController yt = null;
            for (MediaController c : all) {
                if (c != null && "com.google.android.youtube".equals(c.getPackageName())) {
                    yt = c;
                    break;
                }
            }
            if (yt == null) {
                h.postDelayed(() -> pollLaunch(id, targetMs, attempt + 1, enforcedSeek), 500L);
                return;
            }
            PlaybackState s = yt.getPlaybackState();
            if (s == null) {
                h.postDelayed(() -> pollLaunch(id, targetMs, attempt + 1, enforcedSeek), 500L);
                return;
            }
            long pos = s.getPosition();
            int st = s.getState();
            if (st == PlaybackState.STATE_BUFFERING || st == PlaybackState.STATE_CONNECTING) {
                h.postDelayed(() -> pollLaunch(id, targetMs, attempt + 1, enforcedSeek), 500L);
                return;
            }
            if (targetMs > 0) {
                MediaMetadata md = yt.getMetadata();
                long dur = md != null ? md.getLong(MediaMetadata.METADATA_KEY_DURATION) : 0L;
                // Wait if an ad (<20s) is shorter than targetMs or let ad-skipper handle it
                if (dur > 0 && dur < targetMs && attempt < 12) {
                    h.postDelayed(() -> pollLaunch(id, targetMs, attempt + 1, enforcedSeek), 600L);
                    return;
                }
                if (pos >= 0 && Math.abs(pos - targetMs) <= 4500L && st == PlaybackState.STATE_PLAYING) {
                    AbuzarBus.publishControlStatus("verified", "YouTube verified playing at " + formatMs(pos));
                    return;
                }
                if (!enforcedSeek && (s.getActions() & PlaybackState.ACTION_SEEK_TO) != 0) {
                    long clamped = (dur > 1500L) ? Math.min(targetMs, dur - 1000L) : targetMs;
                    yt.getTransportControls().seekTo(Math.max(0L, clamped));
                    if (st != PlaybackState.STATE_PLAYING) {
                        yt.getTransportControls().play();
                    }
                    h.postDelayed(() -> pollLaunch(id, targetMs, attempt + 1, true), 550L);
                    return;
                }
            }
            if (st == PlaybackState.STATE_PLAYING) {
                AbuzarBus.publishControlStatus("verified", "YouTube verified playing" + (pos >= 0 ? (" at " + formatMs(pos)) : ""));
                return;
            }
            if (attempt >= 3 && (s.getActions() & (PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PLAY_PAUSE)) != 0) {
                yt.getTransportControls().play();
            }
            h.postDelayed(() -> pollLaunch(id, targetMs, attempt + 1, enforcedSeek), 500L);
        } catch (SecurityException se) {
            AbuzarBus.publishControlStatus("handoff", "YouTube opened (enable Notification Access for live playback verification).");
        } catch (Exception ignored) {
            AbuzarBus.publishControlStatus("handoff", "YouTube launched.");
        }
    }

    void executeAsync(String targetPkgPrefix, String action, Long seekMs, boolean isRelative, Reporter r) {
        h.post(() -> {
            final int id = ++generation;
            pollCommand(id, targetPkgPrefix, action, seekMs, isRelative, r, 0, null, null, false);
        });
    }

    private void pollCommand(
        int id,
        String targetPkgPrefix,
        String action,
        Long seekMs,
        boolean isRelative,
        Reporter r,
        int attempt,
        String tokenKey,
        Long resolvedTargetMs,
        boolean sent
    ) {
        if (id != generation) return;
        if (attempt >= 14) {
            r.report("failed", "Media playback state could not be verified");
            return;
        }
        try {
            MediaSessionManager mgr = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (mgr == null) {
                r.report("unsupported", "MediaSessionManager unavailable");
                return;
            }
            List<MediaController> all = mgr.getActiveSessions(listener);
            List<MediaController> matches = new ArrayList<>();
            for (MediaController c : all) {
                if (c == null) continue;
                String pkg = c.getPackageName() == null ? "" : c.getPackageName();
                if (targetPkgPrefix == null || targetPkgPrefix.isEmpty() || pkg.contains(targetPkgPrefix)) {
                    matches.add(c);
                }
            }
            if (matches.isEmpty()) {
                r.report("waiting", "Waiting for active media session…");
                h.postDelayed(() -> pollCommand(id, targetPkgPrefix, action, seekMs, isRelative, r, attempt + 1, tokenKey, resolvedTargetMs, sent), 450L);
                return;
            }
            // Pick actively playing session first, else first matching session
            MediaController c = matches.get(0);
            for (MediaController cand : matches) {
                PlaybackState ps = cand.getPlaybackState();
                if (ps != null && ps.getState() == PlaybackState.STATE_PLAYING) {
                    c = cand;
                    break;
                }
            }
            String key = c.getSessionToken().toString();
            PlaybackState s = c.getPlaybackState();
            if (s == null) {
                h.postDelayed(() -> pollCommand(id, targetPkgPrefix, action, seekMs, isRelative, r, attempt + 1, tokenKey, resolvedTargetMs, sent), 450L);
                return;
            }
            if (sent && tokenKey != null && !key.equals(tokenKey)) {
                r.report("failed", "Media session changed during verification");
                return;
            }
            if (!sent) {
                long actions = s.getActions();
                Long targetPosMs = seekMs;
                if (seekMs != null) {
                    if ((actions & PlaybackState.ACTION_SEEK_TO) == 0) {
                        r.report("unsupported", "Active player does not expose seekTo()");
                        return;
                    }
                    long basePos = Math.max(0L, s.getPosition());
                    targetPosMs = isRelative ? Math.max(0L, basePos + seekMs) : Math.max(0L, seekMs);
                    MediaMetadata md = c.getMetadata();
                    long dur = md != null ? md.getLong(MediaMetadata.METADATA_KEY_DURATION) : 0L;
                    if (dur > 0 && targetPosMs > dur) {
                        r.report("failed", "Timestamp (" + formatMs(targetPosMs) + ") exceeds media duration (" + formatMs(dur) + ")");
                        return;
                    }
                    c.getTransportControls().seekTo(targetPosMs);
                }
                if ("play".equals(action)) {
                    c.getTransportControls().play();
                } else if ("pause".equals(action)) {
                    c.getTransportControls().pause();
                } else if ("next".equals(action)) {
                    c.getTransportControls().skipToNext();
                } else if ("prev".equals(action)) {
                    c.getTransportControls().skipToPrevious();
                }
                final Long finalTarget = targetPosMs;
                r.report("waiting", "Verifying media player state…");
                h.postDelayed(() -> pollCommand(id, targetPkgPrefix, action, seekMs, isRelative, r, attempt + 1, key, finalTarget, true), 500L);
                return;
            }

            long pos = s.getPosition();
            boolean seekOk = resolvedTargetMs == null || (pos >= 0 && Math.abs(pos - resolvedTargetMs) <= 3500L);
            boolean stateOk = "seek".equals(action) || "next".equals(action) || "prev".equals(action)
                || ("play".equals(action) ? s.getState() == PlaybackState.STATE_PLAYING : s.getState() == PlaybackState.STATE_PAUSED);
            if (seekOk && stateOk) {
                String label = resolvedTargetMs != null
                    ? ("Verified media at " + formatMs(Math.max(0L, pos)))
                    : ("Verified media " + action);
                r.report("verified", label);
                return;
            }
            h.postDelayed(() -> pollCommand(id, targetPkgPrefix, action, seekMs, isRelative, r, attempt + 1, key, resolvedTargetMs, true), 500L);
        } catch (SecurityException e) {
            r.report("permission_required", "Enable Notification Access (NeuroPilot Message Access) for verified media control");
        } catch (Exception e) {
            r.report("failed", e.getClass().getSimpleName());
        }
    }

    static String queryPlaybackSummary(Context context) {
        if (context == null) return "";
        try {
            Context app = context.getApplicationContext();
            MediaSessionManager mgr = (MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (mgr == null) return "";
            List<MediaController> all = mgr.getActiveSessions(new ComponentName(app, MessageListener.class));
            if (all == null || all.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (MediaController c : all) {
                if (c == null) continue;
                PlaybackState ps = c.getPlaybackState();
                if (ps == null) continue;
                int st = ps.getState();
                String stName = (st == PlaybackState.STATE_PLAYING) ? "PLAYING"
                    : (st == PlaybackState.STATE_PAUSED) ? "PAUSED"
                    : (st == PlaybackState.STATE_BUFFERING) ? "BUFFERING"
                    : (st == PlaybackState.STATE_STOPPED) ? "STOPPED" : "";
                if (stName.isEmpty()) continue;
                String pkg = c.getPackageName() == null ? "media" : c.getPackageName();
                MediaMetadata md = c.getMetadata();
                String title = md == null ? "" : md.getString(MediaMetadata.METADATA_KEY_TITLE);
                long pos = ps.getPosition();
                long dur = md == null ? 0L : md.getLong(MediaMetadata.METADATA_KEY_DURATION);
                if (sb.length() > 0) sb.append(" | ");
                sb.append(pkg).append(" [").append(stName);
                if (pos >= 0) sb.append(" ").append(formatMs(pos));
                if (dur > 0) sb.append("/").append(formatMs(dur));
                sb.append("]");
                if (title != null && !title.isBlank()) sb.append(" '").append(title.trim()).append("'");
            }
            return sb.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String formatMs(long ms) {
        long totalSec = Math.max(0L, ms / 1000L);
        long m = totalSec / 60L;
        long s = totalSec % 60L;
        return m + ":" + (s < 10 ? "0" + s : String.valueOf(s));
    }
}
