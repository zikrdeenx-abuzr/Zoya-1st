package com.neuropilot.assistant;

/**
 * v16.9 Precision Screen-Tap Coordinate Mapping (ported from EricTechPro/jarvis pointing.mjs).
 * Maps both normalized 0-1000 grid coordinates (norm1000) and downscaled screenshot pixels
 * cleanly onto real Android screen pixels with safe edge clamping.
 */
final class ZoyaPointingMath {
    private ZoyaPointingMath() {}

    static float mapNorm1000X(float nx, int screenW) {
        float clamped = Math.max(2f, Math.min(998f, nx));
        return (clamped / 1000f) * Math.max(1, screenW);
    }

    static float mapNorm1000Y(float ny, int screenH) {
        float clamped = Math.max(2f, Math.min(998f, ny));
        return (clamped / 1000f) * Math.max(1, screenH);
    }

    static float mapImagePixelToScreen(float px, int imgSize, int screenSize) {
        if (imgSize <= 0 || screenSize <= 0) return Math.max(0f, px);
        float mapped = (px / (float) imgSize) * (float) screenSize;
        return Math.max(2f, Math.min(screenSize - 2f, mapped));
    }
}
