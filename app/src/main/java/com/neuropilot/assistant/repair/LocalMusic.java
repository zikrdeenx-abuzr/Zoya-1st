package com.neuropilot.assistant.repair;

import android.content.*;
import android.database.Cursor;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import java.util.*;
import java.util.function.Consumer;
import static com.neuropilot.assistant.repair.RepairCore.*;

/** Owned by foreground service. All player operations run on main looper with AudioFocus, playlist & exact seek controls. */
public final class LocalMusic {
    private static final class Track {
        final Uri uri;
        final String title;
        Track(Uri uri, String title) { this.uri = uri; this.title = title; }
    }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private MediaPlayer player;
    private final List<Track> playlist = new ArrayList<>();
    private int currentIndex = -1;
    private long request;
    private boolean closed;

    private final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            pause();
        } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
            if (player != null) {
                try { player.setVolume(1f, 1f); } catch (Exception ignored) {}
            }
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            if (player != null) {
                try { player.setVolume(0.25f, 0.25f); } catch (Exception ignored) {}
            }
        }
    };

    public LocalMusic(Context c) {
        this.context = c.getApplicationContext();
        this.audioManager = (AudioManager) this.context.getSystemService(Context.AUDIO_SERVICE);
    }

    public boolean isPlaying() {
        try {
            return player != null && player.isPlaying();
        } catch (Exception e) {
            return false;
        }
    }

    public boolean hasActivePlayer() {
        return player != null;
    }

    public String currentTrackTitle() {
        if (currentIndex >= 0 && currentIndex < playlist.size()) {
            return playlist.get(currentIndex).title;
        }
        return "";
    }

    public void play(String title, Consumer<Result> callback) {
        playAt(title, 0, callback);
    }

    public void playAt(String title, int startSeconds, Consumer<Result> callback) {
        final int safeSeekSec = Math.max(0, startSeconds);
        main.post(() -> {
            if (closed) {
                callback.accept(Result.of(Status.FAILED, "Player closed"));
                return;
            }
            final long id = ++request;
            release();
            new Thread(() -> {
                List<Track> foundTracks = new ArrayList<>();
                try {
                    queryTracks(foundTracks, MediaStore.Audio.Media.IS_MUSIC + "!=0");
                    if (foundTracks.isEmpty()) {
                        // Fallback for OnePlus/My Files downloads where IS_MUSIC flag may be 0
                        queryTracks(foundTracks, MediaStore.Audio.Media.DURATION + ">=4000");
                    }
                } catch (SecurityException e) {
                    main.post(() -> {
                        if (id == request) callback.accept(Result.of(Status.NEEDS_PERMISSION, "Grant local audio access (READ_MEDIA_AUDIO)"));
                    });
                    return;
                } catch (Exception e) {
                    main.post(() -> {
                        if (id == request) callback.accept(Result.of(Status.FAILED, "Audio index unavailable"));
                    });
                    return;
                }

                String q = title == null ? "" : title.trim().toLowerCase(Locale.ROOT);
                int chosenIdx = pickBestTrackIndex(foundTracks, q);
                if (chosenIdx < 0 && !foundTracks.isEmpty() && !q.isEmpty()) {
                    // Expand search to all local audio files (including Downloads/WhatsApp Audio) if query missed IS_MUSIC
                    List<Track> allTracks = new ArrayList<>();
                    try { queryTracks(allTracks, MediaStore.Audio.Media.DURATION + ">=4000"); } catch (Exception ignored) {}
                    if (!allTracks.isEmpty()) {
                        int altIdx = pickBestTrackIndex(allTracks, q);
                        if (altIdx >= 0) {
                            foundTracks = allTracks;
                            chosenIdx = altIdx;
                        }
                    }
                }
                if (chosenIdx < 0 && !foundTracks.isEmpty()) {
                    chosenIdx = 0;
                }

                final List<Track> finalTracks = foundTracks;
                final int finalIdx = chosenIdx;
                main.post(() -> {
                    if (id != request || closed) return;
                    playlist.clear();
                    playlist.addAll(finalTracks);
                    if (playlist.isEmpty() || finalIdx < 0) {
                        callback.accept(Result.of(Status.FAILED, "No matching local audio in phone storage"));
                        return;
                    }
                    currentIndex = finalIdx;
                    playIndexInternal(id, currentIndex, safeSeekSec, callback);
                });
            }, "zoya-media-query").start();
        });
    }

    private void queryTracks(List<Track> out, String selection) {
        try (Cursor c = context.getContentResolver().query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            new String[]{"_id", "title", "_display_name", "duration"},
            selection,
            null,
            "date_modified DESC"
        )) {
            if (c == null) return;
            while (c.moveToNext()) {
                long rowId = c.getLong(0);
                String tName = c.getString(1);
                String dName = c.getString(2);
                long dur = c.getLong(3);
                if (dur > 0 && dur < 3000) continue;
                String label = (tName != null && !tName.isBlank()) ? tName : (dName == null ? "Audio Track" : dName);
                Uri uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, rowId);
                out.add(new Track(uri, label));
                if (out.size() >= 300) break;
            }
        }
    }

    private int pickBestTrackIndex(List<Track> tracks, String q) {
        if (tracks.isEmpty()) return -1;
        if (q.isEmpty()) return 0;
        for (int i = 0; i < tracks.size(); i++) {
            if (tracks.get(i).title.toLowerCase(Locale.ROOT).contains(q)) return i;
        }
        String[] words = q.split("\\s+");
        int bestIdx = -1;
        int bestScore = 0;
        for (int i = 0; i < tracks.size(); i++) {
            String low = tracks.get(i).title.toLowerCase(Locale.ROOT);
            int score = 0;
            for (String w : words) {
                if (w.length() >= 3 && low.contains(w)) score++;
            }
            if (score > bestScore) {
                bestScore = score;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    public boolean seekToSeconds(int seconds) {
        MediaPlayer p = player;
        if (p == null) return false;
        int targetMs = Math.max(0, seconds) * 1000;
        main.post(() -> {
            try {
                if (player != null) {
                    int dur = player.getDuration();
                    int clamped = dur > 1500 ? Math.min(targetMs, dur - 1000) : targetMs;
                    if (Build.VERSION.SDK_INT >= 26) player.seekTo(Math.max(0, clamped), MediaPlayer.SEEK_CLOSEST); else player.seekTo(Math.max(0, clamped));
                    if (!player.isPlaying() && requestAudioFocus()) player.start();
                }
            } catch (Exception ignored) {}
        });
        return true;
    }

    public boolean seekRelativeSeconds(int deltaSeconds) {
        MediaPlayer p = player;
        if (p == null) return false;
        main.post(() -> {
            try {
                if (player != null) {
                    int cur = player.getCurrentPosition();
                    int dur = player.getDuration();
                    int next = Math.max(0, cur + (deltaSeconds * 1000));
                    if (dur > 1500) next = Math.min(next, dur - 1000);
                    if (Build.VERSION.SDK_INT >= 26) player.seekTo(next, MediaPlayer.SEEK_CLOSEST); else player.seekTo(next);
                    if (!player.isPlaying() && requestAudioFocus()) player.start();
                }
            } catch (Exception ignored) {}
        });
        return true;
    }

    public void next(Consumer<Result> callback) {
        main.post(() -> {
            if (closed || playlist.isEmpty()) {
                if (callback != null) callback.accept(Result.of(Status.FAILED, "No local playlist loaded"));
                return;
            }
            long id = ++request;
            currentIndex = (currentIndex + 1) % playlist.size();
            playIndexInternal(id, currentIndex, 0, callback == null ? r -> {} : callback);
        });
    }

    public void previous(Consumer<Result> callback) {
        main.post(() -> {
            if (closed || playlist.isEmpty()) {
                if (callback != null) callback.accept(Result.of(Status.FAILED, "No local playlist loaded"));
                return;
            }
            long id = ++request;
            currentIndex = (currentIndex - 1 + playlist.size()) % playlist.size();
            playIndexInternal(id, currentIndex, 0, callback == null ? r -> {} : callback);
        });
    }

    public void pause() {
        main.post(() -> {
            try {
                if (player != null && player.isPlaying()) player.pause();
            } catch (Exception ignored) {}
        });
    }

    public void resume() {
        main.post(() -> {
            try {
                if (player != null && !player.isPlaying() && requestAudioFocus()) player.start();
            } catch (Exception ignored) {}
        });
    }

    private void playIndexInternal(long id, int idx, int startSeconds, Consumer<Result> callback) {
        release();
        if (idx < 0 || idx >= playlist.size()) {
            callback.accept(Result.of(Status.FAILED, "Invalid local track index"));
            return;
        }
        Track tr = playlist.get(idx);
        try {
            requestAudioFocus();
            MediaPlayer p = new MediaPlayer();
            player = p;
            p.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build());
            p.setDataSource(context, tr.uri);
            p.setOnPreparedListener(mp -> {
                if (id != request || mp != player) return;
                try {
                    if (startSeconds > 0) {
                        int dur = mp.getDuration();
                        long targetMs = startSeconds * 1000L;
                        if (dur > 0 && targetMs > dur) {
                            release();
                            callback.accept(Result.of(Status.FAILED, "Timestamp (" + formatTime(startSeconds) + ") exceeds track duration (" + formatTime(dur / 1000) + ")"));
                            return;
                        }
                        final long clamped = dur > 1500 ? Math.min(targetMs, dur - 1000L) : targetMs;
                        final boolean[] seekDone = {false};
                        mp.setOnSeekCompleteListener(v -> {
                            if (id != request || v != player || seekDone[0]) return;
                            seekDone[0] = true;
                            try {
                                v.start();
                                boolean playing = v.isPlaying();
                                long actualPos = v.getCurrentPosition();
                                boolean posOk = Math.abs(actualPos - clamped) <= 3500L;
                                if (playing && posOk) {
                                    callback.accept(Result.of(Status.SUCCESS, "Verified local track: " + tr.title + " at " + formatTime((int) (actualPos / 1000L))));
                                } else {
                                    callback.accept(Result.of(Status.FAILED, "Local seek/play verification failed at " + actualPos + "ms"));
                                }
                            } catch (Exception e) {
                                release();
                                callback.accept(Result.of(Status.FAILED, "Playback start failed after seek"));
                            }
                        });
                        if (Build.VERSION.SDK_INT >= 26) {
                            mp.seekTo(Math.max(0L, clamped), MediaPlayer.SEEK_CLOSEST);
                        } else {
                            mp.seekTo((int) Math.max(0L, clamped));
                        }
                        main.postDelayed(() -> {
                            if (id == request && mp == player && !seekDone[0]) {
                                seekDone[0] = true;
                                callback.accept(Result.of(Status.FAILED, "Local seek timed out"));
                            }
                        }, 5000L);
                    } else {
                        mp.start();
                        boolean started = mp.isPlaying();
                        callback.accept(Result.of(started ? Status.SUCCESS : Status.FAILED, started ? ("Verified local track: " + tr.title) : "Playback did not start"));
                    }
                } catch (Exception e) {
                    release();
                    callback.accept(Result.of(Status.FAILED, "Playback start failed"));
                }
            });
            p.setOnCompletionListener(mp -> {
                if (id == request && mp == player && !playlist.isEmpty()) {
                    currentIndex = (currentIndex + 1) % playlist.size();
                    playIndexInternal(id, currentIndex, 0, r -> {});
                }
            });
            p.setOnErrorListener((mp, w, x) -> {
                if (id == request && mp == player) {
                    release();
                    callback.accept(Result.of(Status.FAILED, "Media playback error " + w));
                }
                return true;
            });
            p.prepareAsync();
        } catch (Exception e) {
            release();
            callback.accept(Result.of(Status.FAILED, "Cannot open local audio"));
        }
    }

    private static String formatTime(int sec) {
        int m = sec / 60;
        int s = sec % 60;
        return m + ":" + (s < 10 ? "0" + s : String.valueOf(s));
    }

    private boolean requestAudioFocus() {
        if (audioManager == null) return true;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build())
                    .setOnAudioFocusChangeListener(focusListener)
                    .build();
                return audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            }
            return true;
        } catch (Exception e) {
            return true;
        }
    }

    private void abandonAudioFocus() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26 && focusRequest != null) {
                audioManager.abandonAudioFocusRequest(focusRequest);
                focusRequest = null;
            }
        } catch (Exception ignored) {}
    }

    private void release() {
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) {}
            try { player.release(); } catch (Exception ignored) {}
            player = null;
        }
        abandonAudioFocus();
    }

    public void stop() {
        main.post(() -> {
            ++request;
            release();
        });
    }

    public void close() {
        main.post(() -> {
            closed = true;
            ++request;
            release();
        });
    }
}
