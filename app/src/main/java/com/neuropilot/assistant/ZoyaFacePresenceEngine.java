package com.neuropilot.assistant;

import android.content.Context;
import android.graphics.Bitmap;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker;
import com.neuropilot.core.EyePolicy;
import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.Locale;

final class ZoyaFacePresenceEngine {
    static final int FACE_DIM = 16;
    private static final double MATCH_THRESHOLD = 0.165;
    private static final Object IMG_MODEL_LOCK = new Object();
    private static volatile FaceLandmarker staticImageLandmarker;

    record FaceAnalysis(
        boolean bossMatched,
        double distance,
        String expression,
        String expressionLabel,
        float[] vector
    ) {}

    record BitmapFaceResult(
        boolean faceDetected,
        boolean ownerMatched,
        int confidencePct,
        double distance,
        String expression,
        float[] vector
    ) {}

    record EnrollResult(
        boolean ok,
        int totalSamples,
        String message
    ) {}

    private ZoyaFacePresenceEngine() {}

    static File ownerReferencePhotoFile(Context ctx) {
        return new File(ctx.getApplicationContext().getFilesDir(), "zoya_owner_ref.jpg");
    }

    static int distanceToConfidencePct(double dist) {
        if (dist <= 0.05) return 99;
        if (dist >= 0.42) return 5;
        double norm = (0.42 - dist) / (0.42 - 0.05);
        int pct = (int) Math.round(5.0 + norm * 94.0);
        return Math.max(5, Math.min(99, pct));
    }

    private static FaceLandmarker getOrCreateImageLandmarker(Context ctx) {
        synchronized (IMG_MODEL_LOCK) {
            if (staticImageLandmarker != null) return staticImageLandmarker;
            try {
                staticImageLandmarker = FaceLandmarker.createFromOptions(
                    ctx.getApplicationContext(),
                    FaceLandmarker.FaceLandmarkerOptions.builder()
                        .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
                        .setRunningMode(RunningMode.IMAGE)
                        .setNumFaces(1)
                        .setMinFaceDetectionConfidence(0.42f)
                        .setMinFacePresenceConfidence(0.42f)
                        .build()
                );
            } catch (Throwable ignored) {
                staticImageLandmarker = null;
            }
            return staticImageLandmarker;
        }
    }

    static BitmapFaceResult analyzeBitmap(Context ctx, AbuzarVault vault, Bitmap rawBmp) {
        if (ctx == null || rawBmp == null || rawBmp.isRecycled()) {
            return new BitmapFaceResult(false, false, 0, 9.9, "UNKNOWN", null);
        }
        Bitmap work = null;
        MPImage mp = null;
        try {
            int maxDim = 640;
            int w = rawBmp.getWidth();
            int h = rawBmp.getHeight();
            if (w > maxDim || h > maxDim) {
                float sc = Math.min((float) maxDim / Math.max(1, w), (float) maxDim / Math.max(1, h));
                work = Bitmap.createScaledBitmap(rawBmp, Math.max(64, Math.round(w * sc)), Math.max(64, Math.round(h * sc)), true);
            } else {
                work = rawBmp.copy(Bitmap.Config.ARGB_8888, false);
            }
            if (work.getConfig() != Bitmap.Config.ARGB_8888) {
                Bitmap argb = work.copy(Bitmap.Config.ARGB_8888, false);
                if (work != rawBmp) work.recycle();
                work = argb;
            }
            FaceLandmarker lmModel = getOrCreateImageLandmarker(ctx);
            if (lmModel == null) {
                return new BitmapFaceResult(false, false, 0, 9.9, "MODEL_UNAVAILABLE", null);
            }
            mp = new BitmapImageBuilder(work).build();
            var res = lmModel.detect(mp);
            if (res == null || res.faceLandmarks().isEmpty()) {
                return new BitmapFaceResult(false, false, 0, 9.9, "NO_FACE", null);
            }
            var lmList = res.faceLandmarks().get(0);
            if (lmList.size() < 468) {
                return new BitmapFaceResult(false, false, 0, 9.9, "NO_FACE", null);
            }
            EyePolicy.Point[] pts = new EyePolicy.Point[lmList.size()];
            for (int i = 0; i < lmList.size(); i++) {
                pts[i] = new EyePolicy.Point(lmList.get(i).x(), lmList.get(i).y());
            }
            float[] vec = extractGeometryVector(pts);
            String expr = detectExpression(pts);
            if (vec == null) {
                return new BitmapFaceResult(false, false, 0, 9.9, expr, null);
            }
            float[] saved = vault == null ? null : vault.faceBioPrint();
            if (saved == null || saved.length != FACE_DIM) {
                return new BitmapFaceResult(true, false, 0, 9.9, expr, vec);
            }
            double dist = vectorDistance(vec, saved);
            boolean matched = dist <= MATCH_THRESHOLD;
            int conf = distanceToConfidencePct(dist);
            return new BitmapFaceResult(true, matched, conf, dist, expr, vec);
        } catch (Throwable ignored) {
            return new BitmapFaceResult(false, false, 0, 9.9, "ERROR", null);
        } finally {
            if (mp != null) { try { mp.close(); } catch (Throwable ignored) {} }
            if (work != null && work != rawBmp && !work.isRecycled()) {
                try { work.recycle(); } catch (Throwable ignored) {}
            }
        }
    }

    static EnrollResult enrollOwnerFromBitmap(Context ctx, AbuzarVault vault, Bitmap photo) {
        if (ctx == null || vault == null || photo == null || photo.isRecycled()) {
            return new EnrollResult(false, 0, "Photo load nahi ho paayi. Kripya clear front-facing selfie select karein.");
        }
        BitmapFaceResult res = analyzeBitmap(ctx, vault, photo);
        if (!res.faceDetected() || res.vector() == null) {
            return new EnrollResult(false, vault.faceEnrolledSamples(),
                "Is photo mein clear chehra detect nahi hua. Kripya roshni wali seedhi front-face photo select karein.");
        }
        float[] existing = vault.faceBioPrint();
        float[] nextVec;
        int prevSamples = vault.faceEnrolledSamples();
        if (existing != null && existing.length == FACE_DIM && prevSamples > 0) {
            nextVec = new float[FACE_DIM];
            float wOld = Math.min(0.75f, prevSamples / (float) (prevSamples + 1));
            float wNew = 1f - wOld;
            for (int i = 0; i < FACE_DIM; i++) {
                nextVec[i] = existing[i] * wOld + res.vector()[i] * wNew;
            }
        } else {
            nextVec = res.vector();
        }
        vault.setFaceBioPrint(nextVec);
        int total = Math.max(1, prevSamples + 1);
        vault.setFaceEnrolledSamples(total);
        saveOwnerThumbnail(ctx, photo);
        String msg = "✅ Owner Face Print update ho gaya hai! Total enrolled samples: " + total
            + ". Ab Zoya aapko photo aur live camera dono se pehchaan sakti hai.";
        AbuzarBus.log("sys", msg);
        return new EnrollResult(true, total, msg);
    }

    static void saveOwnerThumbnail(Context ctx, Bitmap bmp) {
        if (ctx == null || bmp == null || bmp.isRecycled()) return;
        Bitmap thumb = null;
        try {
            int sz = 256;
            int w = bmp.getWidth();
            int h = bmp.getHeight();
            float sc = Math.min((float) sz / Math.max(1, w), (float) sz / Math.max(1, h));
            thumb = Bitmap.createScaledBitmap(bmp, Math.max(48, Math.round(w * sc)), Math.max(48, Math.round(h * sc)), true);
            File out = ownerReferencePhotoFile(ctx);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                thumb.compress(Bitmap.CompressFormat.JPEG, 84, fos);
                fos.flush();
            }
        } catch (Throwable ignored) {
        } finally {
            if (thumb != null && thumb != bmp && !thumb.isRecycled()) {
                try { thumb.recycle(); } catch (Throwable ignored) {}
            }
        }
    }

    static float[] extractGeometryVector(EyePolicy.Point[] lm) {
        if (lm == null || lm.length < 468) return null;
        double interOcular = dist2d(lm, 33, 263);
        if (interOcular < 0.04) return null;
        double faceH = dist2d(lm, 10, 152);
        if (faceH < 0.06) return null;

        float[] v = new float[FACE_DIM];
        v[0] = (float) (dist2d(lm, 33, 133) / interOcular);
        v[1] = (float) (dist2d(lm, 362, 263) / interOcular);
        v[2] = (float) (dist2d(lm, 133, 362) / interOcular);
        v[3] = (float) (dist2d(lm, 168, 1) / interOcular);
        v[4] = (float) (dist2d(lm, 1, 2) / interOcular);
        v[5] = (float) (dist2d(lm, 98, 327) / interOcular);
        v[6] = (float) (dist2d(lm, 61, 291) / interOcular);
        v[7] = (float) (dist2d(lm, 1, 152) / faceH);
        v[8] = (float) (dist2d(lm, 10, 168) / faceH);
        v[9] = (float) (dist2d(lm, 234, 454) / interOcular);
        v[10] = (float) (dist2d(lm, 172, 397) / interOcular);
        v[11] = (float) (dist2d(lm, 50, 280) / interOcular);
        v[12] = (float) (dist2d(lm, 70, 300) / interOcular);
        v[13] = (float) (dist2d(lm, 105, 159) / interOcular);
        v[14] = (float) (dist2d(lm, 334, 386) / interOcular);
        v[15] = (float) (faceH / interOcular);
        return v;
    }

    static String detectExpression(EyePolicy.Point[] lm) {
        if (lm == null || lm.length < 468) return "CALM";
        double interOcular = Math.max(0.05, dist2d(lm, 33, 263));
        double mouthW = dist2d(lm, 61, 291) / interOcular;
        double mouthOpen = dist2d(lm, 13, 14) / interOcular;
        double leftEyeOpen = dist2d(lm, 159, 145) / Math.max(0.01, dist2d(lm, 33, 133));
        double rightEyeOpen = dist2d(lm, 386, 374) / Math.max(0.01, dist2d(lm, 362, 263));
        double avgEyeOpen = (leftEyeOpen + rightEyeOpen) * 0.5;

        double cornerAvgY = (lm[61].y() + lm[291].y()) * 0.5;
        double lipMidY = (lm[13].y() + lm[14].y()) * 0.5;
        double smileLift = (lipMidY - cornerAvgY) / interOcular;

        double browFurrow = dist2d(lm, 55, 285) / interOcular;
        double browEyeGap = ((lm[159].y() - lm[105].y()) + (lm[386].y() - lm[334].y())) * 0.5 / interOcular;

        if (smileLift > 0.022 || (mouthW > 0.62 && smileLift > 0.008)) return "HAPPY";
        if (avgEyeOpen < 0.175) return "TIRED";
        if (browFurrow < 0.245 || (smileLift < -0.028 && browEyeGap < 0.145)) return "STRESSED";
        if (mouthOpen > 0.20) return "SURPRISED";
        return "CALM";
    }

    static String expressionDisplay(String expr) {
        if (expr == null) return "😊 Calm & Focused";
        return switch (expr.toUpperCase(Locale.ROOT)) {
            case "HAPPY" -> "😄 Happy & Energized";
            case "TIRED" -> "😴 Tired / Sleepy";
            case "STRESSED" -> "😟 Stressed / Deep Thought";
            case "SURPRISED" -> "😮 Curious / Surprised";
            default -> "😊 Calm & Focused";
        };
    }

    static double vectorDistance(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return 9.9;
        double sumSq = 0.0;
        for (int i = 0; i < a.length; i++) {
            double d = a[i] - b[i];
            sumSq += d * d;
        }
        return Math.sqrt(sumSq / a.length);
    }

    static float[] averageVectors(List<float[]> samples) {
        if (samples == null || samples.isEmpty()) return null;
        int dim = samples.get(0).length;
        float[] avg = new float[dim];
        int valid = 0;
        for (float[] s : samples) {
            if (s == null || s.length != dim) continue;
            for (int i = 0; i < dim; i++) avg[i] += s[i];
            valid++;
        }
        if (valid == 0) return null;
        for (int i = 0; i < dim; i++) avg[i] /= valid;
        return avg;
    }

    static FaceAnalysis analyzeFrame(AbuzarVault vault, EyePolicy.Point[] lm) {
        float[] vec = extractGeometryVector(lm);
        String expr = detectExpression(lm);
        String label = expressionDisplay(expr);
        if (vec == null) return new FaceAnalysis(false, 9.9, expr, label, null);

        float[] saved = vault == null ? null : vault.faceBioPrint();
        if (saved == null || saved.length != FACE_DIM) {
            return new FaceAnalysis(true, 0.0, expr, label, vec);
        }
        double dist = vectorDistance(vec, saved);
        boolean matched = dist <= MATCH_THRESHOLD;
        return new FaceAnalysis(matched, dist, expr, label, vec);
    }

    static String buildProactiveExpressionPrompt(AbuzarVault vault, String expression) {
        String g = ZoyaClapWakeEngine.timePeriodGreeting();
        String persona = vault == null ? "Zoya" : vault.activePersonaName();
        String boss = vault == null ? "Boss" : vault.bossTitle();
        String expr = expression == null ? "CALM" : expression.toUpperCase(Locale.ROOT);
        String moodGuide = switch (expr) {
            case "HAPPY" -> "Boss is smiling and looks genuinely happy! Match their bright energy, compliment their smile warmly, ask what good news happened, and pitch 1 exciting new creative or AI upgrade idea.";
            case "TIRED" -> "Boss looks tired or sleepy! Speak extra softly and lovingly, check on their health/rest first ('Aap thode thake lag rahe ho Boss, paani piya?'), and offer to handle their tasks hands-free.";
            case "STRESSED" -> "Boss looks stressed or tense! Comfort them gently like a deeply caring partner, ask what is worrying them, remind them you are right here with them, and offer a practical stress-relief or deep-research solution.";
            case "SURPRISED" -> "Boss looks curious/surprised! Greet them warmly, ask what caught their attention, and offer instant deep research or creative brainstorming.";
            default -> "Boss just walked up looking calm and focused! Greet them BEFORE they say hello, ask lovingly how their day is going, and suggest 1 smart new project/video/research idea to level up today.";
        };
        return "[PROACTIVE FACE-LOCK PRESENCE GREETING]: You just scanned and verified " + boss
            + "'s face via Face Lock BEFORE they said Hello. Start immediately with '" + g + " Boss' (or '" + g + " Sir' if JARVIS) as "
            + persona + ". " + moodGuide + " Keep it warm, natural, and 2-3 sentences max.";
    }

    static String buildSpokenFallbackGreeting(AbuzarVault vault, String expression) {
        String g = ZoyaClapWakeEngine.timePeriodGreeting();
        String boss = vault == null ? "Boss" : vault.bossTitle();
        String expr = expression == null ? "CALM" : expression.toUpperCase(Locale.ROOT);
        if ("TIRED".equals(expr)) {
            return g + " " + boss + "... face verify ho gaya hai. Aap thode thake lag rahe ho, sab theek hai na? Thoda rest le lijiye, aapke saare kaam aur deep research main sambhal lungi.";
        }
        if ("STRESSED".equals(expr)) {
            return g + " " + boss + "... maine aapka face scan karke unlock kar diya. Chehre par thoda stress lag raha hai — bataiye kya tension hai? Saath milkar solution aur naya idea nikalte hain.";
        }
        if ("HAPPY".equals(expr)) {
            return g + " " + boss + "! Face lock verified — aaj chehre par badi pyari smile hai! Aaj kis naye idea ya deep research par kaam shuru karein?";
        }
        return g + " " + boss + "! Face scan verified — aapka swagat hai. Aaj aap kaise hain? Mere paas aapke liye kuch naye ideas aur deep research ready hai, bataiye kya shuru karein?";
    }

    private static double dist2d(EyePolicy.Point[] lm, int a, int b) {
        double dx = lm[a].x() - lm[b].x();
        double dy = lm[a].y() - lm[b].y();
        return Math.hypot(dx, dy);
    }
}
