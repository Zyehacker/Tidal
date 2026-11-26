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

import com.google.gson.JsonObject;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.server.level.ParticleStatus;

/** Applies reversible client-option reductions while FPS Boost is enabled. */
public final class TidalPerformanceEngine {
    private TidalPerformanceEngine() {}

    public static boolean isFpsBoostEnabled() {
        return TidalConfig.fpsBoostEnabled;
    }

    public static void toggle(Minecraft minecraft) {
        setEnabled(minecraft, !TidalConfig.fpsBoostEnabled);
    }

    public static void setEnabled(Minecraft minecraft, boolean enabled) {
        if (enabled == TidalConfig.fpsBoostEnabled) return;
        Options options = minecraft.options;
        if (enabled) {
            TidalConfig.fpsBoostSnapshot = new JsonObject();
            apply(options, true);
            TidalConfig.fpsBoostEnabled = true;
        } else {
            restore(options);
            TidalConfig.fpsBoostEnabled = false;
            TidalConfig.fpsBoostSnapshot = new JsonObject();
        }
        options.save();
        TidalConfig.save();
    }

    public static void resume(Minecraft minecraft) {
        if (TidalConfig.fpsBoostEnabled) {
            apply(minecraft.options, false);
            minecraft.options.save();
        }
    }

    private static void apply(Options options, boolean snapshot) {
        lower(options.renderDistance(), 12, "renderDistance", snapshot);
        lower(options.entityDistanceScaling(), 0.75, "entityDistanceScaling", snapshot);
        if (options.particles().get() != ParticleStatus.DECREASED) {
            remember("particles", options.particles().get().name(), snapshot);
            options.particles().set(ParticleStatus.DECREASED);
        }
        if (options.cloudStatus().get() != CloudStatus.OFF) {
            remember("cloudStatus", options.cloudStatus().get().name(), snapshot);
            options.cloudStatus().set(CloudStatus.OFF);
        }
        lower(options.biomeBlendRadius(), 1, "biomeBlendRadius", snapshot);
        lower(options.mipmapLevels(), 2, "mipmapLevels", snapshot);
        if (options.entityShadows().get()) {
            remember("entityShadows", true, snapshot);
            options.entityShadows().set(false);
        }
        if (options.framerateLimit().get() != Options.UNLIMITED_FRAMERATE_CUTOFF) {
            remember("framerateLimit", options.framerateLimit().get(), snapshot);
            options.framerateLimit().set(Options.UNLIMITED_FRAMERATE_CUTOFF);
        }
        if (options.inactivityFpsLimit().get() == InactivityFpsLimit.MINIMIZED) {
            remember("inactivityFpsLimit", InactivityFpsLimit.MINIMIZED.name(), snapshot);
            options.inactivityFpsLimit().set(InactivityFpsLimit.AFK);
        }
    }

    private static <T extends Number & Comparable<T>> void lower(
            net.minecraft.client.OptionInstance<T> option, T target, String key,
            boolean snapshot) {
        T current = option.get();
        if (current.compareTo(target) > 0) {
            remember(key, current, snapshot);
            option.set(target);
        }
    }

    private static void remember(String key, Object value, boolean snapshot) {
        if (!snapshot || TidalConfig.fpsBoostSnapshot.has(key)) return;
        TidalConfig.fpsBoostSnapshot.addProperty(key, String.valueOf(value));
    }

    private static void restore(Options options) {
        JsonObject saved = TidalConfig.fpsBoostSnapshot;
        restoreInt(saved, "renderDistance", options.renderDistance());
        restoreDouble(saved, "entityDistanceScaling", options.entityDistanceScaling());
        restoreEnum(saved, "particles", ParticleStatus.class, options.particles());
        restoreEnum(saved, "cloudStatus", CloudStatus.class, options.cloudStatus());
        restoreInt(saved, "biomeBlendRadius", options.biomeBlendRadius());
        restoreInt(saved, "mipmapLevels", options.mipmapLevels());
        if (saved.has("entityShadows") && !options.entityShadows().get()) {
            options.entityShadows().set(true);
        }
        restoreInt(saved, "framerateLimit", options.framerateLimit());
        restoreEnum(saved, "inactivityFpsLimit", InactivityFpsLimit.class,
                options.inactivityFpsLimit());
    }

    private static void restoreInt(JsonObject saved, String key,
                                   net.minecraft.client.OptionInstance<Integer> option) {
        if (!saved.has(key)) return;
        int target = switch (key) {
            case "renderDistance" -> 12;
            case "biomeBlendRadius" -> 1;
            case "mipmapLevels" -> 2;
            default -> Options.UNLIMITED_FRAMERATE_CUTOFF;
        };
        if (option.get() == target) option.set(saved.get(key).getAsInt());
    }

    private static void restoreDouble(JsonObject saved, String key,
                                      net.minecraft.client.OptionInstance<Double> option) {
        if (saved.has(key) && Double.compare(option.get(), 0.75) == 0) {
            option.set(saved.get(key).getAsDouble());
        }
    }

    private static <E extends Enum<E>> void restoreEnum(
            JsonObject saved, String key, Class<E> type,
            net.minecraft.client.OptionInstance<E> option) {
        if (!saved.has(key)) return;
        E boostedValue = switch (key) {
            case "particles" -> type.cast(ParticleStatus.DECREASED);
            case "cloudStatus" -> type.cast(CloudStatus.OFF);
            case "inactivityFpsLimit" -> type.cast(InactivityFpsLimit.AFK);
            default -> null;
        };
        if (boostedValue != null && option.get() == boostedValue) {
            option.set(Enum.valueOf(type, saved.get(key).getAsString()));
        }
    }
}
