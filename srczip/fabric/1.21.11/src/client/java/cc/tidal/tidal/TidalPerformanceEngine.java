/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 *
 * provided here for inspection only.
 * this notice does not claim ownership of other contributors' material.
 * no general permission is granted by graphine studios to reuse, copy,
 * modify, redistribute or create derivative works from this file.
 */

package cc.tidal.tidal;

public final class TidalPerformanceEngine {
    private static final long HUD_REFRESH_INTERVAL_NANOS = 100_000_000L;
    private static long lastHudValuesRefreshNanos;
    private static boolean hasHudValuesRefresh;

    private TidalPerformanceEngine() {}

    public static boolean isFpsBoostEnabled() {
        return TidalConfig.fpsBoostEnabled;
    }

    static boolean shouldRefreshHudValues() {
        if (!isFpsBoostEnabled()) {
            hasHudValuesRefresh = false;
            return true;
        }
        long now = System.nanoTime();
        if (!shouldRefreshHudValues(true, now, lastHudValuesRefreshNanos,
                hasHudValuesRefresh)) return false;
        lastHudValuesRefreshNanos = now;
        hasHudValuesRefresh = true;
        return true;
    }

    static boolean shouldRefreshHudValues(boolean enabled, long nowNanos,
                                          long lastRefreshNanos, boolean initialized) {
        return !enabled || !initialized
                || nowNanos - lastRefreshNanos >= HUD_REFRESH_INTERVAL_NANOS;
    }
}
