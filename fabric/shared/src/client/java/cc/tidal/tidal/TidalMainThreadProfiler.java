package cc.tidal.tidal;

import net.fabricmc.loader.api.FabricLoader;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;

final class TidalMainThreadProfiler {
    private static final System.Logger LOGGER =
            System.getLogger(TidalMainThreadProfiler.class.getName());
    private static final boolean ENABLED = FabricLoader.getInstance().isDevelopmentEnvironment()
            && Boolean.getBoolean("tidal.devDiagnostics");
    private static final long SAMPLE_INTERVAL_NANOS = 10_000_000_000L;
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
    private static long threadId = -1;
    private static long previousWallNanos;
    private static long previousCpuNanos;
    private static boolean unsupportedReported;

    private TidalMainThreadProfiler() {}

    static void tick() {
        if (!ENABLED) return;
        if (!THREADS.isThreadCpuTimeSupported() || !THREADS.isThreadCpuTimeEnabled()) {
            if (!unsupportedReported) {
                LOGGER.log(System.Logger.Level.WARNING,
                        "Tidal main-thread CPU profiling is unsupported by this runtime");
                unsupportedReported = true;
            }
            return;
        }

        long currentThreadId = Thread.currentThread().getId();
        long now = System.nanoTime();
        long cpu = THREADS.getThreadCpuTime(currentThreadId);
        if (cpu < 0) return;
        if (threadId != currentThreadId || previousWallNanos == 0) {
            threadId = currentThreadId;
            previousWallNanos = now;
            previousCpuNanos = cpu;
            return;
        }
        long wallDelta = now - previousWallNanos;
        if (wallDelta < SAMPLE_INTERVAL_NANOS) return;
        long cpuDelta = Math.max(0, cpu - previousCpuNanos);
        double percent = Math.min(100.0, cpuDelta * 100.0 / wallDelta);
        LOGGER.log(System.Logger.Level.INFO,
                "Tidal main-thread CPU: " + String.format(java.util.Locale.ROOT, "%.1f%%", percent));
        previousWallNanos = now;
        previousCpuNanos = cpu;
    }
}
