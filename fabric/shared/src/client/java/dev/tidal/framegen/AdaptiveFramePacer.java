package dev.tidal.framegen;

public final class AdaptiveFramePacer {
    public static final double MAX_SOURCE_FRAME_SECONDS = 0.1;
    private static final double FRAME_EPSILON = 1.0e-6;
    private double fractionalDebt;

    public int framesToGenerate(double sourceFrameSeconds, int targetRefreshRate) {
        if (!Double.isFinite(sourceFrameSeconds) || sourceFrameSeconds <= 0.0
                || sourceFrameSeconds > MAX_SOURCE_FRAME_SECONDS
                || targetRefreshRate <= 0
                || sourceFrameSeconds <= 1.0 / targetRefreshRate) {
            reset();
            return 0;
        }

        fractionalDebt += targetRefreshRate * sourceFrameSeconds - 1.0;
        int frames = (int) Math.floor(fractionalDebt + FRAME_EPSILON);
        fractionalDebt -= frames;
        return Math.max(0, frames);
    }

    public void reset() {
        fractionalDebt = 0.0;
    }
}
