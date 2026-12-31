package com.neuropilot.assistant;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * v16.6 Next-Gen Zero-GC 3D Hologram Engine for JARVIS (Quantum Cyber-Sentinel).
 * Original 3-Stage Morphing Hologram (Cyan + Arc-Gold + Sapphire):
 *   Stage 0 (Idle / Speak / Listen): 3D Sculpted Cyber-Sentinel Hologram Bust
 *            with gyro head-tracking, segmented diamond optical visors, blinking,
 *            neck acoustic resonance rings, shoulder wave floor & laser scan-plane.
 *   Stage 1 (Thinking): 3D Rotating Dual-Hemisphere Quantum Synaptic Brain
 *            with 220 cortical nodes & real-time firing neural pathways.
 *   Stage 2 (Wake / Energy Surge): 3D Rotating Geodesic Icosahedron Lattice Orb
 *            with glowing vertices & horizontal acoustic waveform beam.
 * Plus mirror-symmetric whisper-reactive 3-band equalizer bar strip at base.
 * 100% Zero-GC inside render() for silky 60-120 FPS on Android 10-15+.
 */
final class ZoyaJarvisHolo3DEngine {
    static final int MODE_AUTO = 0;
    static final int MODE_BUST = 1;
    static final int MODE_BRAIN = 2;
    static final int MODE_ORB = 3;

    // Head/Neck/Shoulder 3D contour ring resolution
    private static final int RING_SEGS = 34;
    private static final int HEAD_RINGS = 20;
    private static final int NECK_RINGS = 7;
    private static final int SHOULDER_RINGS = 6;

    // 3D Dual-Hemisphere Synaptic Brain geometry
    private static final int BRAIN_NODES = 220;
    private static final int MAX_BRAIN_EDGES = 360;
    private final float[] brainX = new float[BRAIN_NODES];
    private final float[] brainY = new float[BRAIN_NODES];
    private final float[] brainZ = new float[BRAIN_NODES];
    private final float[] brainPhase = new float[BRAIN_NODES];
    private final float[] brainProjX = new float[BRAIN_NODES];
    private final float[] brainProjY = new float[BRAIN_NODES];
    private final float[] brainProjZ = new float[BRAIN_NODES];
    private final int[] brainEdgeA = new int[MAX_BRAIN_EDGES];
    private final int[] brainEdgeB = new int[MAX_BRAIN_EDGES];
    private int brainEdgeCount = 0;

    // 3D Subdivided Geodesic Icosahedron Lattice Orb (42 vertices, 120 edges)
    private static final int MAX_ORB_VERTS = 48;
    private static final int MAX_ORB_EDGES = 140;
    private final float[] orbX = new float[MAX_ORB_VERTS];
    private final float[] orbY = new float[MAX_ORB_VERTS];
    private final float[] orbZ = new float[MAX_ORB_VERTS];
    private final float[] orbProjX = new float[MAX_ORB_VERTS];
    private final float[] orbProjY = new float[MAX_ORB_VERTS];
    private final float[] orbProjZ = new float[MAX_ORB_VERTS];
    private final int[] orbEdgeA = new int[MAX_ORB_EDGES];
    private final int[] orbEdgeB = new int[MAX_ORB_EDGES];
    private int orbVertCount = 0;
    private int orbEdgeCount = 0;

    // Pre-allocated scratch buffers for 3D bust ring projection (Zero-GC)
    private final float[] ringPx = new float[RING_SEGS + 1];
    private final float[] ringPy = new float[RING_SEGS + 1];
    private final float[] ringPz = new float[RING_SEGS + 1];
    private final float[] ribPrevX = new float[8];
    private final float[] ribPrevY = new float[8];
    private final float[] ribPrevZ = new float[8];
    private final float[] cosRing = new float[RING_SEGS + 1];
    private final float[] sinRing = new float[RING_SEGS + 1];
    private final float[] visorLx = new float[4];
    private final float[] visorLy = new float[4];
    private final float[] visorLz = new float[4];

    // Pre-allocated Paints, Paths & Rects
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hudPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path visorPath = new Path();
    private final Path wavePath = new Path();
    private final RectF hudRect = new RectF();
    private final RectF eqRect = new RectF();

    private RadialGradient cachedBgShader;
    private RadialGradient cachedCoreHalo;
    private float cachedW = -1f;
    private float cachedH = -1f;
    private boolean cachedSilent = false;

    // Smooth morph blend weights
    private float brainWeight = 0f;
    private float orbWeight = 0f;
    private int overrideMode = MODE_AUTO;

    ZoyaJarvisHolo3DEngine() {
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);

        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);

        fillPaint.setStyle(Paint.Style.FILL);

        hudPaint.setStyle(Paint.Style.STROKE);
        hudPaint.setStrokeCap(Paint.Cap.ROUND);

        for (int i = 0; i <= RING_SEGS; i++) {
            double a = (i / (double) RING_SEGS) * Math.PI * 2.0;
            cosRing[i] = (float) Math.cos(a);
            sinRing[i] = (float) Math.sin(a);
        }

        buildBrainGeometry();
        buildGeodesicOrbGeometry();
    }

    void setOverrideMode(int mode) {
        overrideMode = Math.max(MODE_AUTO, Math.min(MODE_ORB, mode));
    }

    int getOverrideMode() {
        return overrideMode;
    }

    int cycleOverrideMode() {
        overrideMode = (overrideMode + 1) % 4;
        return overrideMode;
    }

    static String modeLabel(int mode) {
        return switch (mode) {
            case MODE_BUST -> "3D Cyber-Sentinel Bust";
            case MODE_BRAIN -> "3D Quantum Synaptic Brain";
            case MODE_ORB -> "3D Geodesic Lattice Orb";
            default -> "Auto Morph (Bust ⇄ Brain ⇄ Orb)";
        };
    }

    private void buildBrainGeometry() {
        // Deterministic pseudo-random golden-spiral distribution across Left & Right cortical hemispheres
        int half = BRAIN_NODES / 2;
        double goldenAngle = 2.399963229728653;
        for (int i = 0; i < BRAIN_NODES; i++) {
            boolean right = (i >= half);
            int k = right ? (i - half) : i;
            float u = (k + 0.5f) / (float) half; // 0..1
            float y = 1.0f - 2.0f * u; // 1..-1
            float rSlice = (float) Math.sqrt(Math.max(0f, 1f - y * y));
            double theta = k * goldenAngle + (right ? 0.45 : 0.0);

            float sx = (float) Math.cos(theta) * rSlice;
            float sz = (float) Math.sin(theta) * rSlice;
            float sy = y;

            // Flatten medial fissure face & sculpt realistic elongated cortical hemisphere
            float medial = Math.abs(sx);
            float hemiX = (right ? 1f : -1f) * (0.09f + medial * 0.52f);
            float lobeScaleZ = 0.78f + 0.14f * (float) Math.cos(sy * 2.1f);
            float hemiZ = sz * lobeScaleZ;
            float hemiY = sy * 0.56f - 0.05f * (float) Math.sin(sz * 2.4f);

            // Gyri surface undulation (organic folded cortex feel)
            float gyri = 1.0f + 0.075f * (float) Math.sin(hemiX * 14f + hemiZ * 9f) * (float) Math.cos(hemiY * 13f);
            // Slight inward pull for deep inner cortical nodes (20% interior nodes)
            float radialLayer = (k % 5 == 0) ? 0.68f : 1.0f;

            brainX[i] = hemiX * gyri * radialLayer;
            brainY[i] = hemiY * gyri * radialLayer;
            brainZ[i] = hemiZ * gyri * radialLayer;
            brainPhase[i] = (float) ((i * 1.6180339) % 6.2831853);
        }

        // Build sparse nearest-neighbor synaptic edges (fast & visually rich)
        brainEdgeCount = 0;
        for (int i = 0; i < BRAIN_NODES && brainEdgeCount < MAX_BRAIN_EDGES; i++) {
            int links = 0;
            for (int j = i + 1; j < BRAIN_NODES && brainEdgeCount < MAX_BRAIN_EDGES && links < 3; j++) {
                float dx = brainX[i] - brainX[j];
                float dy = brainY[i] - brainY[j];
                float dz = brainZ[i] - brainZ[j];
                float d2 = dx * dx + dy * dy + dz * dz;
                boolean sameSide = (i < half) == (j < half);
                float maxD2 = sameSide ? 0.095f : 0.11f;
                if (d2 > 0.015f && d2 < maxD2) {
                    if (!sameSide && (i % 7 != 0)) continue; // sparse corpus callosum bridges
                    brainEdgeA[brainEdgeCount] = i;
                    brainEdgeB[brainEdgeCount] = j;
                    brainEdgeCount++;
                    links++;
                }
            }
        }
    }

    private void buildGeodesicOrbGeometry() {
        // Start with regular icosahedron (12 verts, 30 edges), subdivide each edge once -> 42 vertices, 120 edges
        float phi = (float) ((1.0 + Math.sqrt(5.0)) * 0.5);
        float[][] baseV = {
            {-1, phi, 0}, {1, phi, 0}, {-1, -phi, 0}, {1, -phi, 0},
            {0, -1, phi}, {0, 1, phi}, {0, -1, -phi}, {0, 1, -phi},
            {phi, 0, -1}, {phi, 0, 1}, {-phi, 0, -1}, {-phi, 0, 1}
        };
        orbVertCount = 0;
        for (float[] v : baseV) {
            addNormalizedOrbVert(v[0], v[1], v[2]);
        }

        int[][] faces = {
            {0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11},
            {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6}, {7, 1, 8},
            {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9},
            {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}
        };

        orbEdgeCount = 0;
        for (int[] f : faces) {
            int a = f[0], b = f[1], c = f[2];
            int ab = findOrAddMidpoint(a, b);
            int bc = findOrAddMidpoint(b, c);
            int ca = findOrAddMidpoint(c, a);
            addUniqueOrbEdge(a, ab); addUniqueOrbEdge(ab, b);
            addUniqueOrbEdge(b, bc); addUniqueOrbEdge(bc, c);
            addUniqueOrbEdge(c, ca); addUniqueOrbEdge(ca, a);
            addUniqueOrbEdge(ab, bc); addUniqueOrbEdge(bc, ca); addUniqueOrbEdge(ca, ab);
        }
    }

    private int addNormalizedOrbVert(float x, float y, float z) {
        float inv = 1f / (float) Math.sqrt(Math.max(1e-6f, x * x + y * y + z * z));
        float nx = x * inv, ny = y * inv, nz = z * inv;
        for (int i = 0; i < orbVertCount; i++) {
            float dx = orbX[i] - nx, dy = orbY[i] - ny, dz = orbZ[i] - nz;
            if (dx * dx + dy * dy + dz * dz < 1e-4f) return i;
        }
        if (orbVertCount >= MAX_ORB_VERTS) return orbVertCount - 1;
        int idx = orbVertCount++;
        orbX[idx] = nx; orbY[idx] = ny; orbZ[idx] = nz;
        return idx;
    }

    private int findOrAddMidpoint(int a, int b) {
        return addNormalizedOrbVert(
            (orbX[a] + orbX[b]) * 0.5f,
            (orbY[a] + orbY[b]) * 0.5f,
            (orbZ[a] + orbZ[b]) * 0.5f
        );
    }

    private void addUniqueOrbEdge(int a, int b) {
        int lo = Math.min(a, b), hi = Math.max(a, b);
        for (int i = 0; i < orbEdgeCount; i++) {
            if (orbEdgeA[i] == lo && orbEdgeB[i] == hi) return;
        }
        if (orbEdgeCount < MAX_ORB_EDGES) {
            orbEdgeA[orbEdgeCount] = lo;
            orbEdgeB[orbEdgeCount] = hi;
            orbEdgeCount++;
        }
    }

    private void ensureBackdropShaders(float w, float h, boolean silent) {
        if (cachedBgShader != null && cachedW == w && cachedH == h && cachedSilent == silent) return;
        cachedW = w;
        cachedH = h;
        cachedSilent = silent;
        float cx = w * 0.5f;
        float cy = h * 0.44f;
        float maxR = Math.max(w, h) * 0.68f;
        int coreCol = silent ? 0xFF280814 : 0xFF072136;
        int midCol = silent ? 0xFF14050C : 0xFF051324;
        cachedBgShader = new RadialGradient(
            cx, cy, Math.max(10f, maxR),
            new int[]{coreCol, midCol, 0xFF04070D},
            new float[]{0f, 0.48f, 1f},
            Shader.TileMode.CLAMP
        );
        cachedCoreHalo = new RadialGradient(
            cx, cy, Math.max(10f, Math.min(w, h) * 0.46f),
            new int[]{silent ? 0x44FF3355 : 0x3C00F5FF, silent ? 0x16FF3355 : 0x161D8CFF, 0x00000000},
            new float[]{0f, 0.55f, 1f},
            Shader.TileMode.CLAMP
        );
    }

    /**
     * Render one frame of the 3-Stage Morphing Quantum JARVIS Hologram.
     * @param stateOrd 0=IDLE, 1=LISTEN, 2=THINK, 3=SPEAK
     */
    void render(
        Canvas c, float w, float h, float t,
        float low, float mid, float high,
        int stateOrd, boolean silent,
        float tiltX, float tiltY, boolean pulseGlow, boolean wallpaperLayout
    ) {
        if (c == null || w <= 0f || h <= 0f) return;
        ensureBackdropShaders(w, h, silent);

        // Palette: Quantum Ice-Cyan + Arc-Reactor Gold (or Crimson Rose in Silent Mode)
        int cPrim = silent ? 0xFFFF3355 : 0xFF00F5FF;
        int cAcc  = silent ? 0xFFFF8FA3 : 0xFFFFD166;
        int cDeep = silent ? 0xFF881337 : 0xFF1E6BFF;

        float energy = Math.min(1.25f, Math.max(mid, low * 0.9f) + (pulseGlow ? 0.35f : 0f));

        // Target weights for smooth morphing across the 3 hologram stages
        float targetBrain = 0f;
        float targetOrb = 0f;
        if (overrideMode == MODE_BRAIN) {
            targetBrain = 1f;
        } else if (overrideMode == MODE_ORB) {
            targetOrb = 1f;
        } else if (overrideMode == MODE_AUTO) {
            if (stateOrd == 2) {
                targetBrain = 1f; // THINK -> 3D Synaptic Brain
            } else if (pulseGlow && stateOrd != 3) {
                targetOrb = 1f; // Wake/Tap Pulse -> 3D Geodesic Orb
            }
        }

        brainWeight += (targetBrain - brainWeight) * 0.14f;
        orbWeight += (targetOrb - orbWeight) * 0.14f;
        if (brainWeight < 0.01f) brainWeight = 0f;
        if (orbWeight < 0.01f) orbWeight = 0f;
        float bustWeight = Math.max(0f, 1f - Math.max(brainWeight, orbWeight));

        // 1. Background obsidian + radial quantum aura
        bgPaint.setShader(cachedBgShader);
        c.drawRect(0f, 0f, w, h, bgPaint);

        float minDim = Math.min(w, h);
        float cx = w * 0.5f;
        float cy = h * (wallpaperLayout ? 0.43f : 0.44f);
        float scale = minDim * (wallpaperLayout ? 0.36f : 0.41f);

        bgPaint.setShader(cachedCoreHalo);
        bgPaint.setAlpha(Math.min(255, (int) (140 + energy * 105)));
        c.drawCircle(cx, cy, minDim * 0.48f, bgPaint);
        bgPaint.setAlpha(255);
        bgPaint.setShader(null);

        // 2. Flowing background quantum wave-field (behind shoulders/core)
        drawBackgroundWaveField(c, w, h, cy + scale * 0.52f, t, low, mid, cPrim, cDeep);

        // 3. Outer HUD Compass/Radar Ring
        drawOuterHudRadar(c, cx, cy, scale * 1.04f, t, energy, stateOrd, cPrim, cAcc, cDeep);

        // 4. Primary 3D Morphing Hologram Layers
        if (bustWeight > 0.02f) {
            drawCyberSentinelBust3D(c, cx, cy, scale, t, low, mid, high, stateOrd, silent, tiltX, tiltY, cPrim, cAcc, cDeep, bustWeight);
        }
        if (brainWeight > 0.02f) {
            drawSynapticBrain3D(c, cx, cy, scale * 0.88f, t, low, mid, high, tiltX, tiltY, cPrim, cAcc, cDeep, brainWeight);
        }
        if (orbWeight > 0.02f) {
            drawGeodesicOrb3D(c, cx, cy, scale * 0.76f, t, low, mid, high, tiltX, tiltY, cPrim, cAcc, cDeep, orbWeight);
        }

        // 5. Crisp Bottom Mirror Equalizer Strip (whisper-reactive 3-band)
        float eqY = wallpaperLayout ? (h * 0.72f) : (h * 0.89f);
        float eqW = Math.min(w * 0.78f, scale * 2.0f);
        drawLiveEqualizerStrip(c, cx, eqY, eqW, minDim * 0.085f, t, low, mid, high, stateOrd, silent, cPrim, cAcc);
    }

    private void drawBackgroundWaveField(
        Canvas c, float w, float h, float baseY, float t, float low, float mid, int cPrim, int cDeep
    ) {
        linePaint.setStrokeWidth(Math.max(1f, w * 0.0028f));
        for (int row = 0; row < 5; row++) {
            float rf = row / 4f;
            float yOff = baseY + (rf - 0.5f) * (h * 0.14f);
            wavePath.reset();
            int steps = 26;
            for (int i = 0; i <= steps; i++) {
                float u = i / (float) steps;
                float x = u * w;
                float env = (float) Math.sin(u * Math.PI);
                float wy = (float) Math.sin(u * 8.5f + t * (1.2f + rf * 0.4f) + row * 1.1f) * (6f + low * 16f)
                    + (float) Math.cos(u * 15f - t * 1.9f + row) * (3f + mid * 8f);
                float py = yOff + wy * env;
                if (i == 0) wavePath.moveTo(x, py);
                else wavePath.lineTo(x, py);
            }
            linePaint.setColor(row % 2 == 0 ? cPrim : cDeep);
            linePaint.setAlpha((int) ((18 + rf * 24) * (1f + mid * 0.5f)));
            c.drawPath(wavePath, linePaint);
        }
    }

    private void drawOuterHudRadar(
        Canvas c, float cx, float cy, float R, float t, float energy, int stateOrd, int cPrim, int cAcc, int cDeep
    ) {
        float strokeBase = Math.max(1.2f, R * 0.009f);

        // Subtle full orbital circle
        hudPaint.setStrokeWidth(strokeBase);
        hudPaint.setColor(cDeep);
        hudPaint.setAlpha(72);
        c.drawCircle(cx, cy, R, hudPaint);

        // 48 precision radar ticks around perimeter
        hudPaint.setColor(cPrim);
        float rot = t * (stateOrd == 2 ? 0.55f : 0.16f);
        for (int i = 0; i < 48; i++) {
            float a = (float) (i * (Math.PI * 2.0 / 48.0)) + rot;
            boolean major = (i % 6 == 0);
            float r1 = R * (major ? 0.945f : 0.972f);
            float r2 = R * (major ? 1.035f + energy * 0.03f : 1.008f);
            hudPaint.setAlpha(major ? 145 : 58);
            hudPaint.setStrokeWidth(major ? strokeBase * 1.4f : strokeBase * 0.85f);
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            c.drawLine(cx + ca * r1, cy + sa * r1, cx + ca * r2, cy + sa * r2, hudPaint);
        }

        // Dual counter-rotating telemetry arcs
        hudRect.set(cx - R * 0.89f, cy - R * 0.89f, cx + R * 0.89f, cy + R * 0.89f);
        hudPaint.setColor(cAcc);
        hudPaint.setAlpha((int) (85 + energy * 95));
        hudPaint.setStrokeWidth(strokeBase * 1.7f);
        float deg1 = (t * (28f + energy * 45f)) % 360f;
        c.drawArc(hudRect, deg1, 42f, false, hudPaint);
        c.drawArc(hudRect, deg1 + 180f, 42f, false, hudPaint);

        hudRect.set(cx - R * 1.06f, cy - R * 1.06f, cx + R * 1.06f, cy + R * 1.06f);
        hudPaint.setColor(cPrim);
        hudPaint.setAlpha((int) (60 + energy * 80));
        hudPaint.setStrokeWidth(strokeBase * 1.2f);
        float deg2 = (-t * 19f) % 360f;
        c.drawArc(hudRect, deg2, 65f, false, hudPaint);
        c.drawArc(hudRect, deg2 + 180f, 65f, false, hudPaint);
    }

    /**
     * Stage 0: Original 3D Sculpted Cyber-Sentinel Hologram Bust.
     */
    private void drawCyberSentinelBust3D(
        Canvas c, float cx, float cy, float scale, float t,
        float low, float mid, float high, int stateOrd, boolean silent,
        float tiltX, float tiltY, int cPrim, int cAcc, int cDeep, float alphaMult
    ) {
        // Real-time 3D head orientation (gyro tilt + organic idle/speech motion)
        float yaw = tiltX * 0.36f + (float) Math.sin(t * 0.65f) * 0.14f + (stateOrd == 1 ? (float) Math.sin(t * 1.4f) * 0.06f : 0f);
        float pitch = tiltY * 0.22f + (float) Math.sin(t * 1.15f) * 0.045f + (stateOrd == 3 ? (float) Math.sin(t * 6.0f) * mid * 0.06f : 0f);
        float cyaw = (float) Math.cos(yaw), syaw = (float) Math.sin(yaw);
        float cpitch = (float) Math.cos(pitch), spitch = (float) Math.sin(pitch);

        float headCenterY = cy - scale * 0.14f + (float) Math.sin(t * 1.5f) * (scale * 0.015f);
        float baseStroke = Math.max(1.1f, scale * 0.0085f);

        // Sweeping vertical laser scan-plane position (-0.75 .. +1.05 in normalized bust Y)
        float scanY = -0.78f + ((t * 0.52f) % 1.95f);

        // --- A. 3D Sculpted Head Contour Rings + 8 Vertical Meridian Ribs ---
        boolean hasPrevRib = false;
        for (int r = 0; r < HEAD_RINGS; r++) {
            float u = r / (float) (HEAD_RINGS - 1); // 0 = crown top, 1 = chin tip
            float ny = -0.66f + u * 1.04f; // normalized Y: -0.66 .. +0.38

            // Original sculpted Cyber-Sentinel head profile (wider temples, angular cheekbones, sleek tapered jaw)
            float dome = (float) Math.sin(Math.pow(u, 0.78) * Math.PI);
            float rx = (0.43f * dome + (u > 0.22f && u < 0.56f ? 0.045f : 0f)) * (u > 0.62f ? (1f - (u - 0.62f) * 0.42f) : 1f);
            float rz = (0.47f * dome) * (u > 0.58f ? (1f - (u - 0.58f) * 0.28f) : 1f);
            rx = Math.max(0.055f, rx);
            rz = Math.max(0.055f, rz);

            // Subtle jaw resonance expansion on lower rings when speaking
            float speakJaw = (u > 0.64f) ? (mid * 0.055f * (u - 0.64f) * 2.5f) : 0f;
            float scanBoost = Math.max(0f, 1f - Math.abs(ny - scanY) * 7.5f);

            // Project ring vertices in 3D
            for (int i = 0; i <= RING_SEGS; i++) {
                float ca = cosRing[i], sa = sinRing[i];
                // Subtle angular cyber-facet shaping on brow & cheekbones
                float facet = 1.0f + 0.045f * (float) Math.cos(i * (Math.PI * 2.0 / RING_SEGS) * 4.0) * (u > 0.20f && u < 0.72f ? 1f : 0.3f);
                float lx = ca * (rx + speakJaw) * facet;
                float lz = sa * (rz + speakJaw * 0.7f);
                // Slight recessed visor brow groove
                if (u > 0.30f && u < 0.44f && sa > 0.55f) lz -= 0.035f;
                // Forward chin ridge
                if (u > 0.72f && sa > 0.6f) lz += 0.025f;

                float x1 = lx * cyaw + lz * syaw;
                float z1 = -lx * syaw + lz * cyaw;
                float y2 = ny * cpitch - z1 * spitch;
                float z2 = ny * spitch + z1 * cpitch;
                float persp = 2.75f / Math.max(0.9f, 2.75f - z2);

                ringPx[i] = cx + x1 * scale * persp;
                ringPy[i] = headCenterY + y2 * scale * persp;
                ringPz[i] = z2;
            }

            // Draw front & back contour segments with depth-based brightness
            for (int i = 0; i < RING_SEGS; i++) {
                float zm = (ringPz[i] + ringPz[i + 1]) * 0.5f;
                boolean front = zm >= -0.05f;
                float depth01 = Math.max(0f, Math.min(1f, (zm + 0.55f) / 1.1f));
                int col = scanBoost > 0.35f ? cAcc : (front ? cPrim : cDeep);
                int a = (int) (((front ? (55 + depth01 * 155) : (18 + depth01 * 45)) + scanBoost * 85) * alphaMult);
                linePaint.setColor(col);
                linePaint.setAlpha(Math.min(255, Math.max(0, a)));
                linePaint.setStrokeWidth(baseStroke * (front ? (0.95f + scanBoost * 0.9f) : 0.6f));
                c.drawLine(ringPx[i], ringPy[i], ringPx[i + 1], ringPy[i + 1], linePaint);
            }

            // Draw 8 vertical meridian wireframe ribs connecting rings
            if (hasPrevRib) {
                for (int m = 0; m < 8; m++) {
                    int idx = (m * RING_SEGS) / 8;
                    float zm = (ringPz[idx] + ribPrevZ[m]) * 0.5f;
                    if (zm > -0.10f) {
                        float pulseGlint = 0.5f + 0.5f * (float) Math.sin(u * 10f - t * 4.2f + m * 0.9f);
                        linePaint.setColor(pulseGlint > 0.85f ? cAcc : cPrim);
                        linePaint.setAlpha((int) ((28 + pulseGlint * 56) * alphaMult));
                        linePaint.setStrokeWidth(baseStroke * 0.72f);
                        c.drawLine(ribPrevX[m], ribPrevY[m], ringPx[idx], ringPy[idx], linePaint);
                    }
                }
            }
            for (int m = 0; m < 8; m++) {
                int idx = (m * RING_SEGS) / 8;
                ribPrevX[m] = ringPx[idx];
                ribPrevY[m] = ringPy[idx];
                ribPrevZ[m] = ringPz[idx];
            }
            hasPrevRib = true;
        }

        // --- B. Twin Segmented Diamond-Arc Optical Visor Eyes (Original Futuristic Design) ---
        drawSentinelVisorEyes(c, cx, headCenterY, scale, t, mid, high, stateOrd, silent, cyaw, syaw, cpitch, spitch, cPrim, cAcc, alphaMult);

        // --- C. Floating Acoustic Cyber-Neck Rings (7 rings that ripple to voice!) ---
        for (int n = 0; n < NECK_RINGS; n++) {
            float nf = n / (float) (NECK_RINGS - 1);
            float ny = 0.43f + nf * 0.34f;
            float voiceRipple = (float) Math.sin(nf * 6.5f - t * 9.5f) * (mid * 0.045f + low * 0.025f);
            float rx = 0.21f + nf * 0.045f + voiceRipple;
            float rz = 0.20f + nf * 0.035f + voiceRipple * 0.7f;
            float scanBoost = Math.max(0f, 1f - Math.abs(ny - scanY) * 7.5f);

            for (int i = 0; i <= RING_SEGS; i++) {
                float lx = cosRing[i] * rx;
                float lz = sinRing[i] * rz;
                float x1 = lx * cyaw + lz * syaw;
                float z1 = -lx * syaw + lz * cyaw;
                float y2 = ny * cpitch - z1 * spitch;
                float z2 = ny * spitch + z1 * cpitch;
                float persp = 2.75f / Math.max(0.9f, 2.75f - z2);
                ringPx[i] = cx + x1 * scale * persp;
                ringPy[i] = headCenterY + y2 * scale * persp;
                ringPz[i] = z2;
            }
            for (int i = 0; i < RING_SEGS; i++) {
                float zm = (ringPz[i] + ringPz[i + 1]) * 0.5f;
                boolean front = zm >= -0.02f;
                linePaint.setColor((scanBoost > 0.3f || (n == 3 && mid > 0.25f)) ? cAcc : (front ? cPrim : cDeep));
                int a = (int) (((front ? (95 + mid * 110) : 28) + scanBoost * 80) * alphaMult);
                linePaint.setAlpha(Math.min(255, Math.max(0, a)));
                linePaint.setStrokeWidth(baseStroke * (front ? (1.25f + mid * 0.55f) : 0.65f));
                c.drawLine(ringPx[i], ringPy[i], ringPx[i + 1], ringPy[i + 1], linePaint);
            }
        }

        // --- D. Sculpted Holographic Shoulders & Arc-Reactor Chest Core ---
        for (int s = 0; s < SHOULDER_RINGS; s++) {
            float sf = s / (float) (SHOULDER_RINGS - 1);
            float ny = 0.78f + sf * 0.27f;
            float rx = 0.34f + sf * 0.72f;
            float rz = 0.24f + sf * 0.22f;
            float scanBoost = Math.max(0f, 1f - Math.abs(ny - scanY) * 7.5f);

            for (int i = 0; i <= RING_SEGS; i++) {
                float lx = cosRing[i] * rx;
                float lz = sinRing[i] * rz;
                float dropY = ny + Math.abs(cosRing[i]) * sf * 0.08f; // organic shoulder slope
                float x1 = lx * cyaw + lz * syaw;
                float z1 = -lx * syaw + lz * cyaw;
                float y2 = dropY * cpitch - z1 * spitch;
                float z2 = dropY * spitch + z1 * cpitch;
                float persp = 2.75f / Math.max(0.9f, 2.75f - z2);
                ringPx[i] = cx + x1 * scale * persp;
                ringPy[i] = headCenterY + y2 * scale * persp;
                ringPz[i] = z2;
            }
            for (int i = 0; i < RING_SEGS; i++) {
                float zm = (ringPz[i] + ringPz[i + 1]) * 0.5f;
                if (zm < -0.15f) continue;
                float fadeOut = 1f - sf * 0.42f;
                linePaint.setColor(scanBoost > 0.35f ? cAcc : cPrim);
                int a = (int) (((52 + (zm + 0.3f) * 90) * fadeOut + scanBoost * 65) * alphaMult);
                linePaint.setAlpha(Math.min(255, Math.max(0, a)));
                linePaint.setStrokeWidth(baseStroke * (1.05f - sf * 0.22f));
                c.drawLine(ringPx[i], ringPy[i], ringPx[i + 1], ringPy[i + 1], linePaint);
            }
        }

        // Chest Arc-Core diamond emblem pulsing with bass/low energy
        float chestZ = 0.36f * cyaw;
        float chestX = 0.36f * syaw;
        float chestY = 0.90f * cpitch - chestZ * spitch;
        float cPersp = 2.75f / Math.max(0.9f, 2.75f - (0.90f * spitch + chestZ * cpitch));
        float ccx = cx + chestX * scale * cPersp;
        float ccy = headCenterY + chestY * scale * cPersp;
        float coreR = scale * (0.068f + low * 0.028f);
        fillPaint.setColor(cAcc);
        fillPaint.setAlpha((int) ((75 + low * 145) * alphaMult));
        c.drawCircle(ccx, ccy, coreR * 1.45f, fillPaint);
        fillPaint.setColor(0xFFFFFFFF);
        fillPaint.setAlpha((int) ((165 + mid * 85) * alphaMult));
        c.drawCircle(ccx, ccy, coreR * 0.52f, fillPaint);
    }

    private void drawSentinelVisorEyes(
        Canvas c, float cx, float headCenterY, float scale, float t,
        float mid, float high, int stateOrd, boolean silent,
        float cyaw, float syaw, float cpitch, float spitch,
        int cPrim, int cAcc, float alphaMult
    ) {
        // Realistic periodic blink every ~4.3s
        float blinkCycle = t % 4.3f;
        float blinkOpen = 1f;
        if (blinkCycle > 4.08f && blinkCycle < 4.24f) {
            float p = Math.abs(blinkCycle - 4.16f) / 0.08f;
            blinkOpen = Math.max(0.08f, p);
        }
        // Alert narrowing when speaking/listening
        float hScale = blinkOpen * (stateOrd == 3 ? (0.85f + mid * 0.28f) : 1.0f);

        for (int side = -1; side <= 1; side += 2) {
            // 4-point angular diamond-visor polygon in local 3D head space
            float innerX = side * 0.075f;
            float outerX = side * 0.295f;
            float midX   = side * 0.195f;
            float baseY  = -0.155f;
            float zFront = 0.435f;

            visorLx[0] = innerX; visorLx[1] = midX; visorLx[2] = outerX; visorLx[3] = midX;
            visorLy[0] = baseY + 0.018f * hScale;
            visorLy[1] = baseY - 0.036f * hScale;
            visorLy[2] = baseY - 0.022f * hScale;
            visorLy[3] = baseY + 0.030f * hScale;
            visorLz[0] = zFront + 0.025f; visorLz[1] = zFront + 0.005f;
            visorLz[2] = zFront - 0.065f; visorLz[3] = zFront + 0.002f;

            visorPath.reset();
            for (int k = 0; k < 4; k++) {
                float x1 = visorLx[k] * cyaw + visorLz[k] * syaw;
                float z1 = -visorLx[k] * syaw + visorLz[k] * cyaw;
                float y2 = visorLy[k] * cpitch - z1 * spitch;
                float z2 = visorLy[k] * spitch + z1 * cpitch;
                float persp = 2.75f / Math.max(0.9f, 2.75f - z2);
                float px = cx + x1 * scale * persp;
                float py = headCenterY + y2 * scale * persp;
                if (k == 0) visorPath.moveTo(px, py);
                else visorPath.lineTo(px, py);
            }
            visorPath.close();

            // Outer glowing halo
            glowPaint.setColor(silent ? 0xFFFF3355 : (high > 0.35f ? cAcc : cPrim));
            glowPaint.setStrokeWidth(scale * (0.048f + mid * 0.026f));
            glowPaint.setAlpha((int) ((85 + mid * 95) * alphaMult));
            c.drawPath(visorPath, glowPaint);

            // Mid electric glow
            glowPaint.setColor(cPrim);
            glowPaint.setStrokeWidth(scale * 0.020f);
            glowPaint.setAlpha((int) (185 * alphaMult));
            c.drawPath(visorPath, glowPaint);

            // White-hot crisp inner visor core
            fillPaint.setColor(silent ? 0xFFFFD6DF : 0xFFF2FEFF);
            fillPaint.setAlpha((int) (245 * alphaMult));
            c.drawPath(visorPath, fillPaint);
        }
    }

    /**
     * Stage 1: 3D Rotating Dual-Hemisphere Quantum Synaptic Brain (auto-activates when THINKING).
     */
    private void drawSynapticBrain3D(
        Canvas c, float cx, float cy, float scale, float t,
        float low, float mid, float high, float tiltX, float tiltY,
        int cPrim, int cAcc, int cDeep, float alphaMult
    ) {
        float yaw = t * 0.48f + tiltX * 0.55f;
        float pitch = 0.22f + (float) Math.sin(t * 0.7f) * 0.14f + tiltY * 0.35f;
        float cyaw = (float) Math.cos(yaw), syaw = (float) Math.sin(yaw);
        float cpitch = (float) Math.cos(pitch), spitch = (float) Math.sin(pitch);

        float pulseScale = scale * (1.0f + low * 0.08f + 0.025f * (float) Math.sin(t * 3.0f));
        for (int i = 0; i < BRAIN_NODES; i++) {
            float x = brainX[i], y = brainY[i], z = brainZ[i];
            float x1 = x * cyaw + z * syaw;
            float z1 = -x * syaw + z * cyaw;
            float y2 = y * cpitch - z1 * spitch;
            float z2 = y * spitch + z1 * cpitch;
            float persp = 2.6f / Math.max(0.85f, 2.6f - z2);
            brainProjX[i] = cx + x1 * pulseScale * persp;
            brainProjY[i] = cy + y2 * pulseScale * persp;
            brainProjZ[i] = z2;
        }

        // Draw firing neural synapse pathways
        float baseW = Math.max(1.0f, scale * 0.008f);
        for (int e = 0; e < brainEdgeCount; e++) {
            int a = brainEdgeA[e], b = brainEdgeB[e];
            float zm = (brainProjZ[a] + brainProjZ[b]) * 0.5f;
            float depth01 = Math.max(0f, Math.min(1f, (zm + 0.85f) / 1.7f));
            float fire = 0.5f + 0.5f * (float) Math.sin(t * (5.5f + high * 6.0f) + brainPhase[a] * 2.3f + e * 0.31f);
            boolean hot = fire > 0.84f;
            linePaint.setColor(hot ? cAcc : (depth01 > 0.45f ? cPrim : cDeep));
            int alpha = (int) (((22 + depth01 * 95) + (hot ? 120 : 0)) * alphaMult);
            linePaint.setAlpha(Math.min(255, Math.max(0, alpha)));
            linePaint.setStrokeWidth(baseW * (hot ? 1.85f : (0.65f + depth01 * 0.55f)));
            c.drawLine(brainProjX[a], brainProjY[a], brainProjX[b], brainProjY[b], linePaint);
        }

        // Draw glowing cortical neuron nodes
        for (int i = 0; i < BRAIN_NODES; i++) {
            float depth01 = Math.max(0f, Math.min(1f, (brainProjZ[i] + 0.85f) / 1.7f));
            float spark = 0.5f + 0.5f * (float) Math.sin(t * 6.2f + brainPhase[i] * 3.1f);
            boolean bright = spark > 0.82f;
            float r = scale * (0.010f + depth01 * 0.012f + (bright ? 0.011f : 0f));
            fillPaint.setColor(bright ? 0xFFFFFFFF : (spark > 0.55f ? cAcc : cPrim));
            fillPaint.setAlpha((int) ((55 + depth01 * 185) * alphaMult));
            c.drawCircle(brainProjX[i], brainProjY[i], r, fillPaint);
        }
    }

    /**
     * Stage 2: 3D Rotating Geodesic Icosahedron Neural Lattice Orb + Horizontal Live Waveform.
     */
    private void drawGeodesicOrb3D(
        Canvas c, float cx, float cy, float scale, float t,
        float low, float mid, float high, float tiltX, float tiltY,
        int cPrim, int cAcc, int cDeep, float alphaMult
    ) {
        float yaw = t * 0.55f + tiltX * 0.65f;
        float pitch = t * 0.32f + tiltY * 0.45f;
        float cyaw = (float) Math.cos(yaw), syaw = (float) Math.sin(yaw);
        float cpitch = (float) Math.cos(pitch), spitch = (float) Math.sin(pitch);

        for (int i = 0; i < orbVertCount; i++) {
            float ripple = 1.0f + (0.04f + low * 0.14f) * (float) Math.sin(t * 4.5f + orbX[i] * 5f + orbY[i] * 4f);
            float x = orbX[i] * ripple, y = orbY[i] * ripple, z = orbZ[i] * ripple;
            float x1 = x * cyaw + z * syaw;
            float z1 = -x * syaw + z * cyaw;
            float y2 = y * cpitch - z1 * spitch;
            float z2 = y * spitch + z1 * cpitch;
            float persp = 2.7f / Math.max(0.85f, 2.7f - z2);
            orbProjX[i] = cx + x1 * scale * persp;
            orbProjY[i] = cy + y2 * scale * persp;
            orbProjZ[i] = z2;
        }

        float baseW = Math.max(1.1f, scale * 0.011f);
        for (int e = 0; e < orbEdgeCount; e++) {
            int a = orbEdgeA[e], b = orbEdgeB[e];
            float zm = (orbProjZ[a] + orbProjZ[b]) * 0.5f;
            float depth01 = Math.max(0f, Math.min(1f, (zm + 1.0f) * 0.5f));
            boolean accentEdge = (e % 7 == 0) && (high > 0.2f || mid > 0.2f);
            linePaint.setColor(accentEdge ? cAcc : (depth01 > 0.45f ? cPrim : cDeep));
            linePaint.setAlpha((int) ((32 + depth01 * 185) * alphaMult));
            linePaint.setStrokeWidth(baseW * (0.55f + depth01 * 0.95f));
            c.drawLine(orbProjX[a], orbProjY[a], orbProjX[b], orbProjY[b], linePaint);
        }

        for (int i = 0; i < orbVertCount; i++) {
            float depth01 = Math.max(0f, Math.min(1f, (orbProjZ[i] + 1.0f) * 0.5f));
            float r = scale * (0.016f + depth01 * 0.022f + high * 0.012f);
            fillPaint.setColor(depth01 > 0.72f ? 0xFFFFFFFF : cAcc);
            fillPaint.setAlpha((int) ((70 + depth01 * 185) * alphaMult));
            c.drawCircle(orbProjX[i], orbProjY[i], r, fillPaint);
        }

        // Horizontal acoustic waveform beam slicing across the Geodesic Orb
        wavePath.reset();
        float beamW = scale * 2.15f;
        float startX = cx - beamW * 0.5f;
        int pts = 32;
        for (int i = 0; i <= pts; i++) {
            float u = i / (float) pts;
            float env = (float) Math.sin(u * Math.PI);
            float amp = scale * (0.04f + mid * 0.24f + high * 0.12f);
            float wy = (float) Math.sin(u * 18f - t * 11f) * amp * env;
            float px = startX + u * beamW;
            float py = cy + wy;
            if (i == 0) wavePath.moveTo(px, py);
            else wavePath.lineTo(px, py);
        }
        linePaint.setColor(cAcc);
        linePaint.setAlpha((int) (210 * alphaMult));
        linePaint.setStrokeWidth(baseW * 1.6f);
        c.drawPath(wavePath, linePaint);
    }

    /**
     * Mirror-symmetric 29-bar whisper-reactive live equalizer strip at the base.
     */
    void drawLiveEqualizerStrip(
        Canvas c, float cx, float cy, float totalW, float maxH, float t,
        float low, float mid, float high, int stateOrd, boolean silent,
        int cPrim, int cAcc
    ) {
        int bars = 29;
        int center = bars / 2;
        float step = totalW / (float) bars;
        float barW = Math.max(2f, step * 0.46f);
        float minH = Math.max(3f, maxH * 0.12f);
        float activeBoost = silent ? 0.08f : Math.max(0.14f, Math.min(1.0f, mid * 1.15f + low * 0.35f + (stateOrd == 2 ? 0.32f : 0f)));

        for (int i = 0; i < bars; i++) {
            float dist = Math.abs(i - center) / (float) center; // 0 at center, 1 at edges
            float env = 1.0f - dist * dist * 0.82f;
            float bandEnergy = dist < 0.35f ? (0.35f + low * 0.85f) : (dist < 0.7f ? (0.30f + mid * 0.90f) : (0.25f + high * 0.95f));
            float wave = 0.5f + 0.5f * (float) Math.sin(t * (5.8f + activeBoost * 6.5f) - dist * 7.5f + (i % 3) * 0.7f);
            float bh = minH + (maxH - minH) * env * Math.min(1f, activeBoost * bandEnergy * (0.42f + 0.78f * wave));
            float bx = cx - totalW * 0.5f + i * step + (step - barW) * 0.5f;
            eqRect.set(bx, cy - bh * 0.5f, bx + barW, cy + bh * 0.5f);
            fillPaint.setColor(dist < 0.22f ? 0xFFFFFFFF : (dist < 0.55f ? cPrim : cAcc));
            fillPaint.setAlpha((int) (135 + 120 * env * Math.min(1f, activeBoost + 0.25f)));
            c.drawRoundRect(eqRect, barW * 0.5f, barW * 0.5f, fillPaint);
        }
    }
}
