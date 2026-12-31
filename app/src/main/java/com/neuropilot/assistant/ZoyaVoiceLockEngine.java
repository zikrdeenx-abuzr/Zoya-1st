package com.neuropilot.assistant;

import java.util.Arrays;
import java.util.List;

final class ZoyaVoiceLockEngine {
    static final int BIO_DIM = 26;
    private static final int SAMPLE_RATE = 16000;
    private static final int FRAME_SIZE = 512;
    private static final int HOP_SIZE = 256;
    private static final int NUM_BANDS = 20;
    private static final int NUM_MFCC = 14;
    private static final double[] BAND_FREQS = {
        240, 310, 390, 480, 580, 700, 835, 990, 1165, 1365,
        1595, 1855, 2150, 2485, 2865, 3295, 3780, 4330, 4950, 5650
    };

    private ZoyaVoiceLockEngine() {}

    record SamplePrint(float[] bioVec, double medianPitchHz, double formantRatio, double centroidHz) {}
    record FrequencyMeta(
        double bossPitchHz,
        double pitchSpreadHz,
        double formantRatio,
        double selfMaxBioDist,
        double selfMaxSpkDist,
        double minPitchHz,
        double maxPitchHz,
        double formantSpread
    ) {}
    record VerifyResult(boolean accepted, double distance, double threshold, double livePitchHz, double bossPitchHz, String engine, String reason) {}

    static short[] trimSilence(short[] samples) {
        if (samples == null || samples.length < FRAME_SIZE) return new short[0];
        int frames = (samples.length - FRAME_SIZE) / HOP_SIZE + 1;
        double[] rms = new double[frames];
        double maxRms = 0.0;
        for (int f = 0; f < frames; f++) {
            int off = f * HOP_SIZE;
            double sum = 0.0;
            for (int i = 0; i < FRAME_SIZE; i++) {
                double s = samples[off + i] / 32768.0;
                sum += s * s;
            }
            rms[f] = Math.sqrt(sum / FRAME_SIZE);
            if (rms[f] > maxRms) maxRms = rms[f];
        }
        if (maxRms < 0.0028) return new short[0];
        double gate = Math.max(0.0022, maxRms * 0.13);
        int voicedFrames = 0;
        for (double v : rms) {
            if (v >= gate) voicedFrames++;
        }
        if (voicedFrames < 5) return new short[0];
        int first = 0;
        while (first < frames && rms[first] < gate) first++;
        int last = frames - 1;
        while (last > first && rms[last] < gate) last--;
        int startIdx = Math.max(0, first * HOP_SIZE - HOP_SIZE);
        int endIdx = Math.min(samples.length, last * HOP_SIZE + FRAME_SIZE + HOP_SIZE);
        if (endIdx - startIdx < 3200) return new short[0];
        short[] trimmed = Arrays.copyOfRange(samples, startIdx, endIdx);
        if (maxRms > 0.0028 && maxRms < 0.15) {
            double gain = Math.min(8.5, 0.20 / maxRms);
            for (int i = 0; i < trimmed.length; i++) {
                int boosted = (int) Math.round(trimmed[i] * gain);
                trimmed[i] = (short) Math.max(-32000, Math.min(32000, boosted));
            }
        }
        return trimmed;
    }

    static SamplePrint extractSamplePrint(short[] rawSamples) {
        short[] samples = trimSilence(rawSamples);
        if (samples.length < 3200) return null;

        int frames = (samples.length - FRAME_SIZE) / HOP_SIZE + 1;
        double[] win = new double[FRAME_SIZE];
        for (int i = 0; i < FRAME_SIZE; i++) {
            win[i] = 0.54 - 0.46 * Math.cos(2.0 * Math.PI * i / (FRAME_SIZE - 1));
        }

        double[] bandCos = new double[NUM_BANDS];
        for (int b = 0; b < NUM_BANDS; b++) {
            double k = Math.round((BAND_FREQS[b] * FRAME_SIZE) / SAMPLE_RATE);
            bandCos[b] = 2.0 * Math.cos(2.0 * Math.PI * k / FRAME_SIZE);
        }

        double[][] dct = new double[NUM_MFCC][NUM_BANDS];
        for (int c = 0; c < NUM_MFCC; c++) {
            for (int b = 0; b < NUM_BANDS; b++) {
                dct[c][b] = Math.cos(Math.PI * (c + 1) * (b + 0.5) / NUM_BANDS);
            }
        }

        double[] mfccMean = new double[NUM_MFCC];
        double[] mfccSq = new double[NUM_MFCC];
        double[] pitches = new double[frames];
        int pitchCount = 0;
        double sumCentroid = 0.0;
        double sumFormantRatio = 0.0;
        double sumTilt = 0.0;
        double sumZcr = 0.0;
        int usedFrames = 0;

        double[] rawBuf = new double[FRAME_SIZE];
        double[] emphBuf = new double[FRAME_SIZE];
        double[] logBand = new double[NUM_BANDS];

        for (int f = 0; f < frames; f++) {
            int off = f * HOP_SIZE;
            double energy = 0.0;
            int zc = 0;
            double prevRaw = samples[off] / 32768.0;
            for (int i = 0; i < FRAME_SIZE; i++) {
                double s = samples[off + i] / 32768.0;
                if (i > 0 && ((prevRaw >= 0 && s < 0) || (prevRaw < 0 && s >= 0))) zc++;
                double pe = i == 0 ? s : (s - 0.95 * prevRaw);
                prevRaw = s;
                rawBuf[i] = s;
                emphBuf[i] = pe * win[i];
                energy += s * s;
            }
            double rms = Math.sqrt(energy / FRAME_SIZE);
            if (rms < 0.008) continue;

            double totalMag = 1e-9;
            double numCent = 0.0;
            double lowFormant = 0.0;
            double highFormant = 0.0;
            for (int b = 0; b < NUM_BANDS; b++) {
                double coeff = bandCos[b];
                double q0 = 0.0, q1 = 0.0, q2 = 0.0;
                for (int i = 0; i < FRAME_SIZE; i++) {
                    q0 = coeff * q1 - q2 + emphBuf[i];
                    q2 = q1;
                    q1 = q0;
                }
                double power = Math.max(1e-10, q1 * q1 + q2 * q2 - q1 * q2 * coeff);
                double lg = Math.log(power + 1e-9);
                logBand[b] = lg;
                double mag = Math.sqrt(power);
                totalMag += mag;
                numCent += BAND_FREQS[b] * mag;
                if (b < 7) lowFormant += lg;
                else if (b >= 10 && b < 17) highFormant += lg;
            }

            for (int c = 0; c < NUM_MFCC; c++) {
                double val = 0.0;
                for (int b = 0; b < NUM_BANDS; b++) {
                    val += logBand[b] * dct[c][b];
                }
                val /= NUM_BANDS;
                mfccMean[c] += val;
                mfccSq[c] += val * val;
            }

            sumFormantRatio += (lowFormant / 7.0) - (highFormant / 7.0);
            sumTilt += (logBand[0] + logBand[1] + logBand[2] + logBand[3]) * 0.25
                - (logBand[14] + logBand[15] + logBand[16] + logBand[17]) * 0.25;
            sumCentroid += (numCent / totalMag);
            sumZcr += (zc / (double) FRAME_SIZE);

            double f0 = estimatePitchYin(rawBuf);
            if (f0 >= 65.0 && f0 <= 380.0) {
                pitches[pitchCount++] = f0;
            }
            usedFrames++;
        }

        if (usedFrames < 4) return null;

        double medianPitch = 0.0;
        if (pitchCount >= 3) {
            Arrays.sort(pitches, 0, pitchCount);
            medianPitch = pitches[pitchCount / 2];
        }
        double avgCentroid = sumCentroid / usedFrames;
        double avgFormant = sumFormantRatio / usedFrames;
        double avgTilt = sumTilt / usedFrames;
        double avgZcr = sumZcr / usedFrames;

        float[] feat = new float[BIO_DIM];
        for (int c = 0; c < NUM_MFCC; c++) {
            double mean = mfccMean[c] / usedFrames;
            feat[c] = (float) (mean * (1.0 + 0.14 * Math.sin(Math.PI * (c + 1) / NUM_MFCC)));
        }
        for (int c = 0; c < 8; c++) {
            double mean = mfccMean[c] / usedFrames;
            double var = Math.max(0.0, (mfccSq[c] / usedFrames) - mean * mean);
            feat[14 + c] = (float) (Math.sqrt(var) * 0.65);
        }
        feat[22] = (float) ((avgCentroid - 1700.0) / 850.0) * 0.65f;
        feat[23] = (float) (avgFormant / 4.5) * 0.75f;
        feat[24] = (float) (avgTilt / 5.5) * 0.55f;
        feat[25] = (float) ((avgZcr - 0.11) / 0.08) * 0.45f;

        return new SamplePrint(normalize(feat), medianPitch, avgFormant, avgCentroid);
    }

    private static double estimatePitchYin(double[] buf) {
        int minTau = SAMPLE_RATE / 380;
        int maxTau = SAMPLE_RATE / 65;
        int half = buf.length - maxTau;
        if (half < 150) return 0.0;

        double[] diff = new double[maxTau + 1];
        for (int tau = 1; tau <= maxTau; tau++) {
            double sum = 0.0;
            for (int i = 0; i < half; i++) {
                double d = buf[i] - buf[i + tau];
                sum += d * d;
            }
            diff[tau] = sum;
        }

        double[] cmnd = new double[maxTau + 1];
        cmnd[0] = 1.0;
        double runningSum = 0.0;
        for (int tau = 1; tau <= maxTau; tau++) {
            runningSum += diff[tau];
            cmnd[tau] = runningSum > 1e-9 ? (diff[tau] * tau / runningSum) : 1.0;
        }

        double threshold = 0.27;
        int bestTau = -1;
        for (int tau = minTau; tau <= maxTau; tau++) {
            if (cmnd[tau] < threshold) {
                while (tau + 1 <= maxTau && cmnd[tau + 1] < cmnd[tau]) {
                    tau++;
                }
                bestTau = tau;
                break;
            }
        }
        if (bestTau < 0) {
            double minVal = 1.0;
            for (int tau = minTau; tau <= maxTau; tau++) {
                if (cmnd[tau] < minVal) {
                    minVal = cmnd[tau];
                    bestTau = tau;
                }
            }
            if (minVal > 0.38 || bestTau <= 0) return 0.0;
        }

        double betterTau = bestTau;
        if (bestTau > minTau && bestTau < maxTau) {
            double s0 = cmnd[bestTau - 1];
            double s1 = cmnd[bestTau];
            double s2 = cmnd[bestTau + 1];
            double denom = 2.0 * (2.0 * s1 - s2 - s0);
            if (Math.abs(denom) > 1e-9) {
                betterTau = bestTau + (s2 - s0) / denom;
            }
        }
        if (betterTau <= 0.0) return 0.0;
        return SAMPLE_RATE / betterTau;
    }

    static float[] buildMeanBioVec(List<SamplePrint> samples) {
        if (samples == null || samples.isEmpty()) return null;
        float[] sum = new float[BIO_DIM];
        int count = 0;
        for (SamplePrint sp : samples) {
            if (sp != null && sp.bioVec() != null && sp.bioVec().length == BIO_DIM) {
                for (int i = 0; i < BIO_DIM; i++) sum[i] += sp.bioVec()[i];
                count++;
            }
        }
        return count == 0 ? null : normalize(sum);
    }

    static FrequencyMeta calibrate(List<SamplePrint> samples, float[] meanBio, List<float[]> spkList, float[] meanSpk) {
        double pSum = 0.0;
        int pCount = 0;
        double minP = Double.MAX_VALUE;
        double maxP = 0.0;
        double fSum = 0.0;
        int fCount = 0;
        double minF = Double.MAX_VALUE;
        double maxF = -Double.MAX_VALUE;
        double maxBio = 0.09;
        if (samples != null) {
            for (SamplePrint sp : samples) {
                if (sp == null) continue;
                if (sp.medianPitchHz() > 0.0) {
                    double p = sp.medianPitchHz();
                    pSum += p;
                    pCount++;
                    if (p < minP) minP = p;
                    if (p > maxP) maxP = p;
                }
                double fr = sp.formantRatio();
                fSum += fr;
                fCount++;
                if (fr < minF) minF = fr;
                if (fr > maxF) maxF = fr;
                if (meanBio != null && sp.bioVec() != null && sp.bioVec().length == meanBio.length) {
                    double d = cosineDist(sp.bioVec(), meanBio);
                    if (d > maxBio) maxBio = d;
                }
            }
        }
        double bossPitch = pCount > 0 ? (pSum / pCount) : 0.0;
        if (pCount == 0) {
            minP = 0.0;
            maxP = 0.0;
        }
        double spread = 14.0;
        if (pCount >= 2 && samples != null) {
            double vSum = 0.0;
            for (SamplePrint sp : samples) {
                if (sp != null && sp.medianPitchHz() > 0.0) {
                    double diff = sp.medianPitchHz() - bossPitch;
                    vSum += diff * diff;
                }
            }
            spread = Math.max(10.0, Math.min(38.0, Math.sqrt(vSum / pCount)));
        }
        double maxSpk = 0.30;
        if (spkList != null && meanSpk != null) {
            for (float[] v : spkList) {
                if (v != null && v.length == meanSpk.length) {
                    double d = cosineDist(normalize(v), normalize(meanSpk));
                    if (d > maxSpk) maxSpk = d;
                }
            }
        }
        double bossFormant = fCount > 0 ? (fSum / fCount) : 0.0;
        double formantSpread = fCount >= 2 ? Math.max(0.6, (maxF - minF) * 0.65) : 0.9;
        return new FrequencyMeta(bossPitch, spread, bossFormant, maxBio, maxSpk, minP, maxP, formantSpread);
    }

    static float[] metaToArray(FrequencyMeta m) {
        if (m == null) return null;
        return new float[]{
            (float) m.bossPitchHz(),
            (float) m.pitchSpreadHz(),
            (float) m.formantRatio(),
            (float) m.selfMaxBioDist(),
            (float) m.selfMaxSpkDist(),
            (float) m.minPitchHz(),
            (float) m.maxPitchHz(),
            (float) m.formantSpread()
        };
    }

    static FrequencyMeta arrayToMeta(float[] a) {
        if (a == null || a.length < 5) return null;
        double bp = a[0];
        double minP = (a.length >= 7 && a[5] > 0f) ? a[5] : Math.max(65.0, bp * 0.84);
        double maxP = (a.length >= 7 && a[6] > 0f) ? a[6] : (bp * 1.18);
        double fSpread = (a.length >= 8 && a[7] > 0f) ? a[7] : 0.9;
        return new FrequencyMeta(bp, a[1], a[2], a[3], a[4], minP, maxP, fSpread);
    }

    static float[] normalize(float[] v) {
        if (v == null) return null;
        double s = 0.0;
        for (float x : v) s += x * x;
        float n = (float) Math.sqrt(s);
        if (n == 0f) return v;
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) out[i] = v[i] / n;
        return out;
    }

    static double cosineDist(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return 2.0;
        double d = 0.0;
        for (int i = 0; i < a.length; i++) d += a[i] * b[i];
        return Math.max(0.0, 1.0 - d);
    }

    static VerifyResult verify(
        SamplePrint liveSample,
        float[] liveSpk,
        float[] savedBio,
        float[] savedSpk,
        FrequencyMeta meta,
        int strictness
    ) {
        return verifyMulti(liveSample, liveSpk, savedBio, null, savedSpk, null, meta, strictness);
    }

    static VerifyResult verifyMulti(
        SamplePrint liveSample,
        float[] liveSpk,
        float[] savedBio,
        List<float[]> extraBioSamples,
        float[] savedSpk,
        FrequencyMeta meta,
        int strictness
    ) {
        return verifyMulti(liveSample, liveSpk, savedBio, extraBioSamples, savedSpk, null, meta, strictness);
    }

    static VerifyResult verifyMulti(
        SamplePrint liveSample,
        float[] liveSpk,
        float[] savedBio,
        List<float[]> extraBioSamples,
        float[] savedSpk,
        List<float[]> extraSpkSamples,
        FrequencyMeta meta,
        int strictness
    ) {
        int st = Math.max(0, Math.min(10, strictness));
        double livePitch = liveSample == null ? 0.0 : liveSample.medianPitchHz();
        double bossPitch = meta == null ? 0.0 : meta.bossPitchHz();

        if (bossPitch > 0.0 && livePitch > 0.0) {
            double loRef = (meta != null && meta.minPitchHz() > 0.0) ? meta.minPitchHz() : bossPitch;
            double hiRef = (meta != null && meta.maxPitchHz() > 0.0) ? meta.maxPitchHz() : bossPitch;
            double semitonesOutside = 0.0;
            if (livePitch < loRef) {
                semitonesOutside = 12.0 * Math.abs(Math.log(livePitch / loRef) / Math.log(2.0));
            } else if (livePitch > hiRef) {
                semitonesOutside = 12.0 * Math.abs(Math.log(livePitch / hiRef) / Math.log(2.0));
            }
            double maxMargin = Math.max(2.6, 5.4 - 0.25 * st);
            if (semitonesOutside > maxMargin) {
                return new VerifyResult(
                    false, semitonesOutside, maxMargin, livePitch, bossPitch,
                    "4Tone-Pitch", "Pitch outside Boss range (" + Math.round(livePitch) + "Hz vs " + Math.round(loRef) + "-" + Math.round(hiRef) + "Hz)"
                );
            }
        }

        if (liveSample != null && meta != null && bossPitch > 0.0) {
            double formantDiff = Math.abs(liveSample.formantRatio() - meta.formantRatio());
            double maxFormant = Math.max(1.9, 3.6 - 0.14 * st + meta.formantSpread() * 0.55);
            if (formantDiff > maxFormant) {
                return new VerifyResult(
                    false, formantDiff, maxFormant, livePitch, bossPitch,
                    "Formant", "Vocal tone mismatch (" + Math.round(livePitch) + "Hz)"
                );
            }
        }

        boolean hasSpk = liveSpk != null && (savedSpk != null || (extraSpkSamples != null && !extraSpkSamples.isEmpty()));
        boolean hasBio = liveSample != null && liveSample.bioVec() != null && (savedBio != null || (extraBioSamples != null && !extraBioSamples.isEmpty()));

        double baseBioTh = 0.42 - 0.017 * st;
        if (meta != null && meta.selfMaxBioDist() > 0.01) {
            double adaptiveBio = meta.selfMaxBioDist() * (2.35 - 0.05 * st) + 0.11;
            double floorBio = Math.max(0.22, 0.36 - 0.015 * st);
            baseBioTh = Math.max(floorBio, Math.min(baseBioTh, adaptiveBio));
        }

        double baseSpkTh = 0.68 - 0.028 * st;
        if (meta != null && meta.selfMaxSpkDist() > 0.05) {
            double adaptiveSpk = meta.selfMaxSpkDist() * (1.90 - 0.03 * st) + 0.09;
            baseSpkTh = Math.max(0.38, Math.min(baseSpkTh, adaptiveSpk));
        }

        double bestBioDist = 2.0;
        if (hasBio) {
            float[] normLive = normalize(liveSample.bioVec());
            if (savedBio != null && savedBio.length == normLive.length) {
                bestBioDist = cosineDist(normLive, normalize(savedBio));
            }
            if (extraBioSamples != null) {
                for (float[] sVec : extraBioSamples) {
                    if (sVec != null && sVec.length == normLive.length) {
                        double d = cosineDist(normLive, normalize(sVec));
                        if (d < bestBioDist) bestBioDist = d;
                    }
                }
            }
        }

        double bestSpkDist = 2.0;
        if (hasSpk) {
            float[] normSpk = normalize(liveSpk);
            if (savedSpk != null && savedSpk.length == normSpk.length) {
                bestSpkDist = cosineDist(normSpk, normalize(savedSpk));
            }
            if (extraSpkSamples != null) {
                for (float[] sVec : extraSpkSamples) {
                    if (sVec != null && sVec.length == normSpk.length) {
                        double d = cosineDist(normSpk, normalize(sVec));
                        if (d < bestSpkDist) bestSpkDist = d;
                    }
                }
            }
        }

        if (hasSpk && hasBio) {
            boolean bothOk = bestSpkDist <= baseSpkTh && bestBioDist <= baseBioTh * 1.18;
            boolean strongSpk = bestSpkDist <= baseSpkTh * 0.85;
            boolean strongBio = bestBioDist <= baseBioTh * 0.78 && bestSpkDist <= baseSpkTh * 1.22;
            boolean ok = bothOk || strongSpk || strongBio;
            String reason = ok ? "Boss Verified (4-Tone)" : (bestSpkDist > baseSpkTh ? "Voiceprint mismatch" : "Tone mismatch");
            double ratio = ok
                ? Math.min(bestSpkDist / Math.max(0.05, baseSpkTh), bestBioDist / Math.max(0.05, baseBioTh))
                : Math.max(bestSpkDist / Math.max(0.05, baseSpkTh), bestBioDist / Math.max(0.05, baseBioTh));
            return new VerifyResult(ok, ratio, 1.0, livePitch, bossPitch, "4Tone+Dual", reason);
        }
        if (hasSpk) {
            boolean ok = bestSpkDist <= baseSpkTh;
            return new VerifyResult(ok, bestSpkDist, baseSpkTh, livePitch, bossPitch, "4Tone+SPK", ok ? "Boss Verified" : "Voiceprint mismatch");
        }
        if (hasBio) {
            boolean ok = bestBioDist <= baseBioTh;
            return new VerifyResult(ok, bestBioDist, baseBioTh, livePitch, bossPitch, "4Tone+MFCC", ok ? "Boss Verified" : "Tone mismatch");
        }
        return new VerifyResult(false, 2.0, 0.5, livePitch, bossPitch, "None", "Unclear voice");
    }
}
