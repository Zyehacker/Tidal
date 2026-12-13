package dev.tidal.framegen;

public final class AdaptiveFramePacerVerifier {
    private AdaptiveFramePacerVerifier() {}

    public static void main(String[] args) {
        verifyThirtyToSixty();
        verifyFortyFiveToSixty();
        verifyHigherRefreshIsNotMultiplierCapped();
        verifyNoSynthesisAboveRefresh();
        verifyLongFrameResetsPacing();
    }

    private static void verifyThirtyToSixty() {
        AdaptiveFramePacer pacer = new AdaptiveFramePacer();
        int generated = 0;
        for (int i = 0; i < 30; i++) generated += pacer.framesToGenerate(1.0 / 30.0, 60);
        require(generated == 30, "30 FPS input did not adapt to 60 output frames");
    }

    private static void verifyFortyFiveToSixty() {
        AdaptiveFramePacer pacer = new AdaptiveFramePacer();
        int generated = 0;
        for (int i = 0; i < 45; i++) generated += pacer.framesToGenerate(1.0 / 45.0, 60);
        require(generated == 15, "45 FPS input did not fill the 60 FPS output cadence");
    }

    private static void verifyHigherRefreshIsNotMultiplierCapped() {
        AdaptiveFramePacer pacer = new AdaptiveFramePacer();
        require(pacer.framesToGenerate(1.0 / 30.0, 240) == 7,
                "Adaptive synthesis retained a fixed multiplier cap");
    }

    private static void verifyNoSynthesisAboveRefresh() {
        AdaptiveFramePacer pacer = new AdaptiveFramePacer();
        for (int i = 0; i < 120; i++) {
            require(pacer.framesToGenerate(1.0 / 120.0, 60) == 0,
                    "Synthesis ran when the source already exceeded refresh");
        }
    }

    private static void verifyLongFrameResetsPacing() {
        AdaptiveFramePacer pacer = new AdaptiveFramePacer();
        require(pacer.framesToGenerate(0.2, 60) == 0,
                "A stalled frame triggered a synthetic-frame burst");
        require(pacer.framesToGenerate(1.0 / 30.0, 60) == 1,
                "Pacing did not recover after a stalled frame");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
