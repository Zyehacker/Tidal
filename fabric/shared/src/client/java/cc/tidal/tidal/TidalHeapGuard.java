package cc.tidal.tidal;

import net.fabricmc.loader.api.FabricLoader;

final class TidalHeapGuard {
    private static final System.Logger LOGGER =
            System.getLogger(TidalHeapGuard.class.getName());
    private static final boolean ENABLED = FabricLoader.getInstance().isDevelopmentEnvironment()
            && Boolean.getBoolean("tidal.devDiagnostics");
    private static final long SAMPLE_INTERVAL_NANOS = 10_000_000_000L;
    private static long nextSampleNanos;
    private static boolean warningActive;

    private TidalHeapGuard() {}

    static void tick() {
        if (!ENABLED) return;
        long now = System.nanoTime();
        if (now < nextSampleNanos) return;
        nextSampleNanos = now + SAMPLE_INTERVAL_NANOS;

        Runtime runtime = Runtime.getRuntime();
        long maximum = runtime.maxMemory();
        long used = runtime.totalMemory() - runtime.freeMemory();
        if (maximum <= 0) return;
        long percent = used * 100 / maximum;
        if (percent >= 90 && !warningActive) {
            warningActive = true;
            LOGGER.log(System.Logger.Level.WARNING,
                    "Tidal heap usage reached " + percent + "% of the configured maximum");
        } else if (percent < 75) {
            warningActive = false;
        }
    }
}
