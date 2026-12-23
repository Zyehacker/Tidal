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

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.server.level.ParticleStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TidalPerformanceEngine {
    private static final long HUD_REFRESH_INTERVAL_NANOS = 100_000_000L;
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal Performance");
    private static long lastHudValuesRefreshNanos;
    private static boolean hasHudValuesRefresh;
    private static boolean applied;

    private TidalPerformanceEngine() {}

    public static boolean isFpsBoostEnabled() {
        return TidalConfig.fpsBoostEnabled;
    }

    static void tick(Minecraft client) {
        if (isFpsBoostEnabled()) {
            if (applied) return;

            JsonObject saved = TidalConfig.fpsBoostOriginalOptions;
            SettingsSnapshot original = saved == null ? null : SettingsSnapshot.fromJson(saved);
            if (original == null) {
                if (saved != null) {
                    LOGGER.warn("Invalid FPS Boost settings snapshot; capturing current options");
                }
                original = SettingsSnapshot.capture(client.options);
                TidalConfig.fpsBoostOriginalOptions = original.toJson();
                TidalConfig.save();
            }

            apply(client.options, balancedSettings(original));
            client.options.save();
            applied = true;
            return;
        }

        JsonObject saved = TidalConfig.fpsBoostOriginalOptions;
        if (saved != null) {
            SettingsSnapshot original = SettingsSnapshot.fromJson(saved);
            if (original != null) {
                apply(client.options, original);
                client.options.save();
            } else {
                LOGGER.error("Cannot restore invalid FPS Boost settings snapshot");
            }
            TidalConfig.fpsBoostOriginalOptions = null;
            TidalConfig.save();
        }
        applied = false;
    }

    static SettingsSnapshot balancedSettings(SettingsSnapshot original) {
        return new SettingsSnapshot(
                Math.min(original.renderDistance(), 8),
                Math.min(original.simulationDistance(), 6),
                CloudStatus.OFF,
                original.particles() == ParticleStatus.ALL
                        ? ParticleStatus.DECREASED : original.particles(),
                Math.min(original.biomeBlendRadius(), 2),
                false);
    }

    private static void apply(Options options, SettingsSnapshot settings) {
        options.renderDistance().set(settings.renderDistance());
        options.simulationDistance().set(settings.simulationDistance());
        options.cloudStatus().set(settings.cloudStatus());
        options.particles().set(settings.particles());
        options.biomeBlendRadius().set(settings.biomeBlendRadius());
        options.entityShadows().set(settings.entityShadows());
    }

    static record SettingsSnapshot(
            int renderDistance,
            int simulationDistance,
            CloudStatus cloudStatus,
            ParticleStatus particles,
            int biomeBlendRadius,
            boolean entityShadows) {
        private JsonObject toJson() {
            JsonObject json = new JsonObject();
            json.addProperty("renderDistance", renderDistance);
            json.addProperty("simulationDistance", simulationDistance);
            json.addProperty("cloudStatus", cloudStatus.name());
            json.addProperty("particles", particles.name());
            json.addProperty("biomeBlendRadius", biomeBlendRadius);
            json.addProperty("entityShadows", entityShadows);
            return json;
        }

        private static SettingsSnapshot capture(Options options) {
            return new SettingsSnapshot(
                    options.renderDistance().get(),
                    options.simulationDistance().get(),
                    options.cloudStatus().get(),
                    options.particles().get(),
                    options.biomeBlendRadius().get(),
                    options.entityShadows().get());
        }

        private static SettingsSnapshot fromJson(JsonObject json) {
            try {
                return new SettingsSnapshot(
                        readInt(json, "renderDistance"),
                        readInt(json, "simulationDistance"),
                        CloudStatus.valueOf(readString(json, "cloudStatus")),
                        ParticleStatus.valueOf(readString(json, "particles")),
                        readInt(json, "biomeBlendRadius"),
                        readBoolean(json, "entityShadows"));
            } catch (IllegalArgumentException | IllegalStateException exception) {
                LOGGER.warn("Invalid FPS Boost settings snapshot", exception);
                return null;
            }
        }

        private static int readInt(JsonObject json, String key) {
            JsonElement value = json.get(key);
            if (value == null || !value.isJsonPrimitive()
                    || !value.getAsJsonPrimitive().isNumber()) {
                throw new IllegalArgumentException("Expected numeric " + key);
            }
            int result = value.getAsInt();
            if (result < 0 || result > 64) {
                throw new IllegalArgumentException("Out-of-range " + key);
            }
            return result;
        }

        private static String readString(JsonObject json, String key) {
            JsonElement value = json.get(key);
            if (value == null || !value.isJsonPrimitive()
                    || !value.getAsJsonPrimitive().isString()) {
                throw new IllegalArgumentException("Expected string " + key);
            }
            return value.getAsString();
        }

        private static boolean readBoolean(JsonObject json, String key) {
            JsonElement value = json.get(key);
            if (value == null || !value.isJsonPrimitive()
                    || !value.getAsJsonPrimitive().isBoolean()) {
                throw new IllegalArgumentException("Expected boolean " + key);
            }
            return value.getAsBoolean();
        }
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
