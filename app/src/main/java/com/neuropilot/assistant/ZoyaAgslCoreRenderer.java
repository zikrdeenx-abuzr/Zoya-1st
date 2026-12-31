package com.neuropilot.assistant;

import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * v16.4 Turbo Native GPU AGSL Renderer (Android 13+):
 * 1) Zoya Living Flowing Hair + 3-band whisper-reactive aura & mouth voice waves
 * 2) JARVIS 3D Volumetric Cyan-Gold Neural Sphere (pure procedural GPU shader)
 * 3) ULTRON 3D Fractured Crimson-Orange Plasma Core with electric arcs (pure procedural GPU shader)
 * 100% crash-proof: atomic init, non-inverted smoothstep edges, try/catch fallback to ZoyaHologramRenderer.
 */
final class ZoyaAgslCoreRenderer {
    private static final ExecutorService ASSET_IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "zoya-agsl-io");
        t.setDaemon(true);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final String ZOYA_HAIR_AGSL =
        "uniform shader uTex;\n" +
        "uniform shader uMask;\n" +
        "uniform float2 uRes;\n" +
        "uniform float2 uImg;\n" +
        "uniform float2 uMaskSize;\n" +
        "uniform float uTime;\n" +
        "uniform float uAmp;\n" +
        "uniform float uLow;\n" +
        "uniform float uMid;\n" +
        "uniform float uHigh;\n" +
        "uniform float uSilent;\n" +
        "uniform float2 uTilt;\n" +
        "uniform float uScaleMult;\n" +
        "uniform float uCenterY;\n" +
        "\n" +
        "float hash(float2 p) {\n" +
        "    p = fract(p * float2(123.34, 456.21));\n" +
        "    p += dot(p, p + 45.32);\n" +
        "    return fract(p.x * p.y);\n" +
        "}\n" +
        "float vnoise(float2 p) {\n" +
        "    float2 i = floor(p);\n" +
        "    float2 f = fract(p);\n" +
        "    f = f * f * (3.0 - 2.0 * f);\n" +
        "    return mix(\n" +
        "        mix(hash(i), hash(i + float2(1.0, 0.0)), f.x),\n" +
        "        mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x),\n" +
        "        f.y\n" +
        "    );\n" +
        "}\n" +
        "float fbm(float2 p) {\n" +
        "    float a = 0.52;\n" +
        "    float s = 0.0;\n" +
        "    for (int i = 0; i < 3; i++) {\n" +
        "        s += a * vnoise(p);\n" +
        "        p = p * 2.03 + float2(1.7, 9.2);\n" +
        "        a *= 0.48;\n" +
        "    }\n" +
        "    return s;\n" +
        "}\n" +
        "\n" +
        "half4 main(float2 fragCoord) {\n" +
        "    float3 bgCol = float3(0.0157, 0.0275, 0.0510);\n" +
        "    float sc = min(uRes.x / uImg.x, uRes.y / uImg.y) * uScaleMult;\n" +
        "    float2 centerScr = float2(0.50, uCenterY);\n" +
        "    float2 scrNorm = fragCoord / max(uRes, float2(1.0));\n" +
        "    float2 uv = ((scrNorm - centerScr) * uRes) / (uImg * sc) + float2(0.5, 0.5);\n" +
        "\n" +
        "    float3 col = bgCol;\n" +
        "    if (uv.x >= 0.0 && uv.x <= 1.0 && uv.y >= 0.0 && uv.y <= 1.0) {\n" +
        "        float2 clampedUv = clamp(uv, float2(0.002), float2(0.998));\n" +
        "        float hair = float(uMask.eval(clampedUv * uMaskSize).r);\n" +
        "\n" +
        "        float2 headRoot = float2(0.61, 0.16);\n" +
        "        float dRoot = distance(uv * float2(1.0, 0.85), headRoot * float2(1.0, 0.85));\n" +
        "        float tip = smoothstep(0.04, 0.54, dRoot);\n" +
        "        float tipQuad = tip * tip;\n" +
        "\n" +
        "        float t = uTime;\n" +
        "        float gust = 0.65 + 0.35 * sin(t * 0.58) * sin(t * 0.29 + 1.4) + 0.22 * uLow;\n" +
        "        float ph = dRoot * 10.2 - t * (2.55 + uMid * 0.85);\n" +
        "        float primaryWave = sin(ph) + 0.45 * sin(ph * 1.9 + 1.1);\n" +
        "\n" +
        "        float2 q = uv * float2(3.6, 4.6);\n" +
        "        float n1 = fbm(q + float2(t * 0.54, t * 0.22)) - 0.5;\n" +
        "        float n2 = fbm(q * 1.22 - float2(t * 0.36, -t * 0.28) + 6.7) - 0.5;\n" +
        "\n" +
        "        float2 flowDir = normalize(float2(-1.0, 0.24));\n" +
        "        float2 flowPerp = float2(-flowDir.y, flowDir.x);\n" +
        "        float2 dHair = flowDir * (0.60 * primaryWave * gust + 1.40 * n1)\n" +
        "                     + flowPerp * (1.30 * n2 + 0.38 * sin(ph * 0.75 + 1.7));\n" +
        "\n" +
        "        float speakBoost = 1.0 + (uSilent < 0.5 ? (uMid * 0.35 + uLow * 0.20) : 0.0);\n" +
        "        float ampScale = 0.038 * uAmp * speakBoost * hair * (0.30 + 0.70 * tip);\n" +
        "        float2 disp = dHair * ampScale + uTilt * (0.032 * hair * tipQuad);\n" +
        "\n" +
        "        float2 samplePx = clamp(uv + disp, float2(0.002), float2(0.998)) * uImg;\n" +
        "        col = float3(uTex.eval(samplePx).rgb);\n" +
        "\n" +
        "        float shimmer = 0.5 + 0.5 * sin(t * 1.65 + dRoot * 7.2 + n1 * 3.0);\n" +
        "        float3 shimmerTint = uSilent > 0.5 ? float3(0.96, 0.25, 0.37) : float3(0.54, 0.89, 1.0);\n" +
        "        col += shimmerTint * hair * (0.03 + 0.08 * shimmer + 0.09 * uHigh) * (0.35 + 0.65 * tip);\n" +
        "\n" +
        "        float2 g = (uv * 420.0) / 19.0 + float2(t * 0.82, -t * 0.26);\n" +
        "        float2 cell = floor(g);\n" +
        "        float e = hash(cell);\n" +
        "        float2 ctr = float2(hash(cell + 3.1), hash(cell + 7.7)) * 0.6 + 0.2;\n" +
        "        float dd = length(fract(g) - ctr);\n" +
        "        float tw = pow(max(0.0, sin(t * 3.1 + e * 38.0)), 4.0);\n" +
        "        float spark = step(0.960 - uHigh * 0.025, e) * (1.0 - smoothstep(0.0, 0.18, dd)) * tw * hair * tip;\n" +
        "        col += float3(0.78, 0.95, 1.0) * spark * (0.85 + 0.55 * uHigh);\n" +
        "\n" +
        "        float edgeFade = smoothstep(0.0, 0.12, uv.x) * smoothstep(0.0, 0.12, 1.0 - uv.x)\n" +
        "                       * smoothstep(0.0, 0.14, uv.y) * smoothstep(0.0, 0.11, 1.0 - uv.y);\n" +
        "        float radFade = 1.0 - smoothstep(0.39, 0.54, length(uv - float2(0.50, 0.50)));\n" +
        "        col = mix(bgCol, col, edgeFade * (0.30 + 0.70 * radFade));\n" +
        "    }\n" +
        "\n" +
        "    if (uMid > 0.008 && uSilent < 0.5) {\n" +
        "        float2 mouth = float2(0.735, 0.415);\n" +
        "        float2 md = uv - mouth;\n" +
        "        float mr = length(md);\n" +
        "        if (mr > 0.018 && mr < 0.26) {\n" +
        "            float cosA = dot(md / mr, normalize(float2(1.0, 0.06)));\n" +
        "            float arcTaper = smoothstep(0.68, 0.92, cosA);\n" +
        "            float wSum = 0.0;\n" +
        "            for (int k = 0; k < 3; k++) {\n" +
        "                float p = fract(uTime * 0.78 + float(k) * 0.3333);\n" +
        "                float rad = 0.028 + p * 0.19;\n" +
        "                float dArc = abs(mr - rad);\n" +
        "                float core = 1.0 - smoothstep(0.0008, 0.0052, dArc);\n" +
        "                float halo = (1.0 - smoothstep(0.002, 0.017, dArc)) * 0.28;\n" +
        "                float env = smoothstep(0.0, 0.16, p) * (1.0 - smoothstep(0.42, 1.0, p));\n" +
        "                wSum += (core + halo) * env;\n" +
        "            }\n" +
        "            col += float3(0.50, 0.92, 1.0) * wSum * arcTaper * uMid * (0.32 + 0.10 * sin(uTime * 5.2));\n" +
        "        }\n" +
        "    }\n" +
        "    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);\n" +
        "}\n";

    /**
     * Pure procedural 120Hz GPU JARVIS (uMode = 0.0) & ULTRON (uMode = 1.0) 3D Volumetric Neural Core.
     * Driven directly by 3-band whisper-sensitive audio (uLow = bass pulse, uMid = core wave, uHigh = electric arcs).
     */
    private static final String NEURAL_CORE_AGSL =
        "uniform float2 uRes;\n" +
        "uniform float uTime;\n" +
        "uniform float uMode;\n" +      // 0.0 = JARVIS (Cyan-Gold), 1.0 = ULTRON (Crimson-Orange Plasma)
        "uniform float uLow;\n" +       // Bass / Core Expansion
        "uniform float uMid;\n" +       // Voice / Harmonic Rings
        "uniform float uHigh;\n" +      // High-freq / Electric Sparks & Lightning
        "uniform float uState;\n" +     // 0=Idle, 1=Listen, 2=Think, 3=Speak
        "uniform float uSilent;\n" +
        "uniform float2 uTilt;\n" +
        "\n" +
        "float hash21(float2 p) {\n" +
        "    p = fract(p * float2(234.34, 435.345));\n" +
        "    p += dot(p, p + 34.23);\n" +
        "    return fract(p.x * p.y);\n" +
        "}\n" +
        "float noise(float2 p) {\n" +
        "    float2 i = floor(p);\n" +
        "    float2 f = fract(p);\n" +
        "    f = f * f * (3.0 - 2.0 * f);\n" +
        "    return mix(\n" +
        "        mix(hash21(i), hash21(i + float2(1.0, 0.0)), f.x),\n" +
        "        mix(hash21(i + float2(0.0, 1.0)), hash21(i + float2(1.0, 1.0)), f.x),\n" +
        "        f.y\n" +
        "    );\n" +
        "}\n" +
        "float fbm3(float2 p) {\n" +
        "    float s = 0.0;\n" +
        "    float a = 0.54;\n" +
        "    for (int i = 0; i < 3; i++) {\n" +
        "        s += a * noise(p);\n" +
        "        p = p * 2.12 + float2(2.3, 5.1);\n" +
        "        a *= 0.48;\n" +
        "    }\n" +
        "    return s;\n" +
        "}\n" +
        "\n" +
        "half4 main(float2 fragCoord) {\n" +
        "    float minDim = max(1.0, min(uRes.x, uRes.y));\n" +
        "    float2 p = (fragCoord - uRes * float2(0.5, 0.47)) / (minDim * 0.5);\n" +
        "    p += uTilt * 0.065;\n" +
        "\n" +
        "    float r = length(p);\n" +
        "    float ang = atan(p.y, p.x);\n" +
        "    float t = uTime;\n" +
        "    float energy = max(uMid, max(uLow * 0.9, uHigh * 0.7));\n" +
        "    float thinkBoost = (uState > 1.5 && uState < 2.5) ? 0.55 : 0.0;\n" +
        "    float act = clamp(energy + thinkBoost, 0.0, 1.4);\n" +
        "\n" +
        "    // Palettes: JARVIS (Cyan + Solar Gold) vs ULTRON (Crimson Red + Molten Orange)\n" +
        "    float3 jPrimary = float3(0.06, 0.86, 1.00);\n" +
        "    float3 jAccent  = float3(1.00, 0.78, 0.22);\n" +
        "    float3 jBg      = float3(0.014, 0.032, 0.058);\n" +
        "\n" +
        "    float3 uPrimary = float3(1.00, 0.14, 0.22);\n" +
        "    float3 uAccent  = float3(1.00, 0.52, 0.10);\n" +
        "    float3 uBg      = float3(0.048, 0.010, 0.018);\n" +
        "\n" +
        "    float3 cPrim = mix(jPrimary, uPrimary, uMode);\n" +
        "    float3 cAcc  = mix(jAccent,  uAccent,  uMode);\n" +
        "    float3 bgCol = mix(jBg,      uBg,      uMode);\n" +
        "    if (uSilent > 0.5) {\n" +
        "        cPrim = float3(0.95, 0.24, 0.36);\n" +
        "        cAcc  = float3(0.55, 0.12, 0.22);\n" +
        "    }\n" +
        "\n" +
        "    float3 col = bgCol * (1.15 - smoothstep(0.0, 1.35, r) * 0.65);\n" +
        "\n" +
        "    // 1. Volumetric Plasma Core\n" +
        "    float coreRad = 0.26 + 0.03 * sin(t * 2.2) + 0.095 * uLow + 0.03 * thinkBoost;\n" +
        "    float2 swirlUv = p * (3.2 + uMode * 1.4) + float2(cos(t * 0.7), sin(t * 0.9)) * 0.65;\n" +
        "    float nVal = fbm3(swirlUv + float2(t * (0.6 + act * 0.9), -t * 0.4));\n" +
        "    float jag = mix(sin(ang * 6.0 + t * 2.8) * 0.015, abs(sin(ang * 9.0 - t * 5.2)) * 0.042, uMode);\n" +
        "    float dCore = r - (coreRad + jag * (0.4 + act) + (nVal - 0.5) * (0.08 + uMid * 0.11));\n" +
        "\n" +
        "    float innerGlow = 1.0 / (1.0 + max(0.0, r) * (6.2 - act * 2.1));\n" +
        "    float plasmaShell = (1.0 - smoothstep(0.0, 0.18 + uMid * 0.08, abs(dCore))) * (0.55 + 0.75 * nVal);\n" +
        "    float hotCenter = 1.0 - smoothstep(0.0, coreRad * 0.62, r);\n" +
        "    col += cPrim * innerGlow * (0.62 + 0.55 * act);\n" +
        "    col += mix(cPrim, cAcc, nVal) * plasmaShell * (0.65 + 0.70 * act);\n" +
        "    col += float3(1.0, 0.96, 0.90) * hotCenter * (0.45 + 0.45 * uLow + 0.25 * nVal);\n" +
        "\n" +
        "    // 2. Orbiting 3D Gyroscopic Telemetry Rings\n" +
        "    for (int i = 0; i < 3; i++) {\n" +
        "        float fi = float(i);\n" +
        "        float tiltA = fi * 1.047 + t * (0.42 + fi * 0.18 + act * 0.55) * (i == 1 ? -1.0 : 1.0);\n" +
        "        float cs = cos(tiltA);\n" +
        "        float sn = sin(tiltA);\n" +
        "        float2 rp = float2(p.x * cs - p.y * sn, p.x * sn + p.y * cs);\n" +
        "        float squash = 0.42 + 0.22 * sin(t * 0.8 + fi * 2.1);\n" +
        "        float er = length(float2(rp.x, rp.y / max(0.28, squash)));\n" +
        "        float targetR = 0.44 + fi * 0.13 + uLow * 0.055;\n" +
        "        float dRing = abs(er - targetR);\n" +
        "        float ringCore = 1.0 - smoothstep(0.002, 0.013 + uMid * 0.006, dRing);\n" +
        "        float seg = smoothstep(0.15, 0.55, sin(atan(rp.y, rp.x) * (3.0 + fi * 2.0) + t * (2.2 + fi)));\n" +
        "        float3 rCol = (i == 1) ? cAcc : cPrim;\n" +
        "        col += rCol * ringCore * (0.35 + 0.65 * seg) * (0.55 + 0.55 * act);\n" +
        "    }\n" +
        "\n" +
        "    // 3. Outer HUD Precision Tick Ring (Audio-reactive equalizer bars)\n" +
        "    float tickRad = 0.78 + uLow * 0.035;\n" +
        "    float tickAng = fract((ang + 3.1415926) / 6.2831853 * 48.0);\n" +
        "    float tickMask = (1.0 - smoothstep(0.18, 0.34, abs(tickAng - 0.5)));\n" +
        "    float barAmp = 0.025 + (0.04 + 0.11 * uMid) * (0.5 + 0.5 * sin(ang * 12.0 - t * 6.5));\n" +
        "    float inTick = smoothstep(tickRad - 0.01, tickRad, r) * (1.0 - smoothstep(tickRad + barAmp, tickRad + barAmp + 0.015, r));\n" +
        "    col += mix(cPrim, cAcc, 0.35 + 0.45 * uHigh) * tickMask * inTick * (0.45 + 0.65 * act);\n" +
        "\n" +
        "    // 4. Whisper-Reactive Shockwave Ripples & ULTRON Electric Arcs\n" +
        "    if (act > 0.04 && uSilent < 0.5) {\n" +
        "        float waveP = fract(t * (0.85 + uMode * 0.45));\n" +
        "        float wRad = 0.25 + waveP * 0.72;\n" +
        "        float wBand = 1.0 - smoothstep(0.003, 0.032, abs(r - wRad));\n" +
        "        float wEnv = smoothstep(0.0, 0.18, waveP) * (1.0 - smoothstep(0.35, 1.0, waveP));\n" +
        "        col += cAcc * wBand * wEnv * act * (0.55 + 0.45 * uMode);\n" +
        "\n" +
        "        // Electric fracture lightning driven by high-frequency transients (strongest in ULTRON)\n" +
        "        float boltNoise = fbm3(float2(ang * 4.5, r * 6.0 - t * (5.0 + uMode * 4.0)));\n" +
        "        float bolt = pow(max(0.0, 1.0 - abs(boltNoise - 0.5) * 14.0), 3.0);\n" +
        "        float boltMask = smoothstep(0.16, 0.32, r) * (1.0 - smoothstep(0.55, 0.90, r));\n" +
        "        col += mix(cPrim, float3(1.0, 0.92, 0.75), 0.55) * bolt * boltMask * (uHigh * 0.95 + uMode * 0.45 * act);\n" +
        "    }\n" +
        "\n" +
        "    // Smooth edge vignette into #04070D obsidian stage\n" +
        "    float vig = 1.0 - smoothstep(0.76, 1.18, r);\n" +
        "    col = mix(float3(0.0157, 0.0275, 0.0510), col, vig);\n" +
        "    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);\n" +
        "}\n";

    private static volatile Bitmap sharedPortrait;
    private static volatile Bitmap sharedHairMask;
    private static volatile int sharedImgW = 1024;
    private static volatile int sharedImgH = 1024;
    private static volatile int sharedMaskW = 1024;
    private static volatile int sharedMaskH = 1024;
    private static volatile boolean bitmapsReady = false;

    private final Paint hairPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private RuntimeShader hairShader;
    private RuntimeShader coreShader;
    private boolean hairFailed = false;
    private boolean coreFailed = false;

    static boolean isSupported() {
        return Build.VERSION.SDK_INT >= 33;
    }

    ZoyaAgslCoreRenderer(Context ctx, Runnable onReady) {
        if (!isSupported() || ctx == null) return;
        final Context app = ctx.getApplicationContext();
        if (hasValidBitmaps()) {
            if (onReady != null) MAIN.post(onReady);
            return;
        }
        ASSET_IO.execute(() -> {
            synchronized (ZoyaAgslCoreRenderer.class) {
                if (sharedPortrait == null || sharedPortrait.isRecycled()) {
                    sharedPortrait = decodeAsset(app, "zoya_hq_front.jpg");
                }
                if (sharedHairMask == null || sharedHairMask.isRecycled()) {
                    sharedHairMask = decodeAsset(app, "zoya_hair_mask.png");
                }
                if (sharedPortrait != null && !sharedPortrait.isRecycled()
                        && sharedHairMask != null && !sharedHairMask.isRecycled()) {
                    sharedImgW = Math.max(1, sharedPortrait.getWidth());
                    sharedImgH = Math.max(1, sharedPortrait.getHeight());
                    sharedMaskW = Math.max(1, sharedHairMask.getWidth());
                    sharedMaskH = Math.max(1, sharedHairMask.getHeight());
                    bitmapsReady = true;
                }
            }
            if (onReady != null && hasValidBitmaps()) {
                MAIN.post(onReady);
            }
        });
    }

    private static boolean hasValidBitmaps() {
        Bitmap p = sharedPortrait;
        Bitmap m = sharedHairMask;
        return bitmapsReady && p != null && !p.isRecycled() && m != null && !m.isRecycled();
    }

    boolean isHairReady() { return isSupported() && !hairFailed && hasValidBitmaps(); }
    boolean isCoreReady() { return isSupported() && !coreFailed; }

    @TargetApi(33)
    private boolean ensureHairShader() {
        if (hairShader != null && !hairFailed) return true;
        if (hairFailed || !hasValidBitmaps()) return false;
        try {
            Bitmap p = sharedPortrait;
            Bitmap m = sharedHairMask;
            if (p == null || p.isRecycled() || m == null || m.isRecycled()) return false;
            RuntimeShader rs = new RuntimeShader(ZOYA_HAIR_AGSL);
            rs.setInputShader("uTex", new BitmapShader(p, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            rs.setInputShader("uMask", new BitmapShader(m, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            hairPaint.setShader(rs);
            hairShader = rs;
            return true;
        } catch (Throwable ignored) {
            hairShader = null;
            hairPaint.setShader(null);
            hairFailed = true;
            return false;
        }
    }

    @TargetApi(33)
    private boolean ensureCoreShader() {
        if (coreShader != null && !coreFailed) return true;
        if (coreFailed) return false;
        try {
            RuntimeShader rs = new RuntimeShader(NEURAL_CORE_AGSL);
            corePaint.setShader(rs);
            coreShader = rs;
            return true;
        } catch (Throwable ignored) {
            coreShader = null;
            corePaint.setShader(null);
            coreFailed = true;
            return false;
        }
    }

    @TargetApi(33)
    boolean drawZoyaHair(
        Canvas canvas, float w, float h, float timeSec, float amp,
        float low, float mid, float high, boolean silent,
        float tiltX, float tiltY, float scaleMult, float centerY
    ) {
        if (Build.VERSION.SDK_INT < 33 || canvas == null || !canvas.isHardwareAccelerated() || w <= 0f || h <= 0f) return false;
        if (!ensureHairShader()) return false;
        try {
            RuntimeShader rs = hairShader;
            if (rs == null) return false;
            rs.setFloatUniform("uRes", w, h);
            rs.setFloatUniform("uImg", (float) sharedImgW, (float) sharedImgH);
            rs.setFloatUniform("uMaskSize", (float) sharedMaskW, (float) sharedMaskH);
            rs.setFloatUniform("uTime", timeSec);
            rs.setFloatUniform("uAmp", clamp(amp, 0f, 2f));
            rs.setFloatUniform("uLow", clamp(low, 0f, 1f));
            rs.setFloatUniform("uMid", clamp(mid, 0f, 1f));
            rs.setFloatUniform("uHigh", clamp(high, 0f, 1f));
            rs.setFloatUniform("uSilent", silent ? 1f : 0f);
            rs.setFloatUniform("uTilt", tiltX, tiltY);
            rs.setFloatUniform("uScaleMult", scaleMult);
            rs.setFloatUniform("uCenterY", centerY);
            canvas.drawRect(0f, 0f, w, h, hairPaint);
            return true;
        } catch (Throwable ignored) {
            hairShader = null;
            hairPaint.setShader(null);
            hairFailed = true;
            return false;
        }
    }

    @TargetApi(33)
    boolean drawNeuralCore(
        Canvas canvas, float w, float h, float timeSec, boolean ultronMode,
        float low, float mid, float high, int orbStateOrd, boolean silent,
        float tiltX, float tiltY
    ) {
        if (Build.VERSION.SDK_INT < 33 || canvas == null || !canvas.isHardwareAccelerated() || w <= 0f || h <= 0f) return false;
        if (!ensureCoreShader()) return false;
        try {
            RuntimeShader rs = coreShader;
            if (rs == null) return false;
            rs.setFloatUniform("uRes", w, h);
            rs.setFloatUniform("uTime", timeSec);
            rs.setFloatUniform("uMode", ultronMode ? 1f : 0f);
            rs.setFloatUniform("uLow", clamp(low, 0f, 1f));
            rs.setFloatUniform("uMid", clamp(mid, 0f, 1f));
            rs.setFloatUniform("uHigh", clamp(high, 0f, 1f));
            rs.setFloatUniform("uState", (float) orbStateOrd);
            rs.setFloatUniform("uSilent", silent ? 1f : 0f);
            rs.setFloatUniform("uTilt", tiltX, tiltY);
            canvas.drawRect(0f, 0f, w, h, corePaint);
            return true;
        } catch (Throwable ignored) {
            coreShader = null;
            corePaint.setShader(null);
            coreFailed = true;
            return false;
        }
    }

    private static float clamp(float v, float lo, float hi) {
        if (!Float.isFinite(v)) return lo;
        return Math.max(lo, Math.min(hi, v));
    }

    private static Bitmap decodeAsset(Context app, String name) {
        try (InputStream in = app.getAssets().open(name)) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeStream(in, null, opts);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
