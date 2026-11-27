package dev.tidal.framegen.config;

import cc.tidal.tidal.TidalConfig;

public final class TidalFrameGenConfig {
    public enum FrameGenMode { DEPTH_REPROJECT, MOTION_VECTORS }

    private TidalFrameGenConfig() {}

    // Keep the persisted fsrEnabled key for compatibility; runtime FSR is disabled.
    public static boolean enabled() { return false; }
    public static boolean frameGeneration() { return TidalConfig.frameGenerationEnabled; }
    public static FrameGenMode frameGenMode() {
        return "MOTION_VECTORS".equals(TidalConfig.frameGenMode)
                ? FrameGenMode.MOTION_VECTORS : FrameGenMode.DEPTH_REPROJECT;
    }
    public static int frameGenMultiplier() { return TidalConfig.frameGenMultiplier; }
    public static double scalePercent() { return TidalConfig.frameGenScalePercent; }
    public static int overrideWidth() { return TidalConfig.frameGenOutputWidth; }
    public static int overrideHeight() { return TidalConfig.frameGenOutputHeight; }
    public static boolean lockAspectRatio() { return TidalConfig.frameGenAspectLock; }
    public static double rcasSharpening() { return TidalConfig.frameGenRcasSharpening; }
    public static int nativeWidth(int width, int height) {
        return TidalConfig.frameGenRenderWidth(width, height);
    }
    public static int nativeHeight(int width, int height) {
        return TidalConfig.frameGenRenderHeight(width, height);
    }
}
