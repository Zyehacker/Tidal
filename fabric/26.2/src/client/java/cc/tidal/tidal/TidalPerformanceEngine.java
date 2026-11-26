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

    private static void apply(Options o, boolean snapshot) {
        lower(o.renderDistance(), 12, "renderDistance", snapshot);
        lower(o.entityDistanceScaling(), 0.75, "entityDistanceScaling", snapshot);
        if (o.particles().get() != ParticleStatus.DECREASED) {
            remember("particles", o.particles().get().name(), snapshot);
            o.particles().set(ParticleStatus.DECREASED);
        }
        if (o.cloudStatus().get() != CloudStatus.OFF) {
            remember("cloudStatus", o.cloudStatus().get().name(), snapshot);
            o.cloudStatus().set(CloudStatus.OFF);
        }
        lower(o.biomeBlendRadius(), 1, "biomeBlendRadius", snapshot);
        lower(o.mipmapLevels(), 2, "mipmapLevels", snapshot);
        if (o.entityShadows().get()) {
            remember("entityShadows", true, snapshot);
            o.entityShadows().set(false);
        }
        if (o.framerateLimit().get() != Options.UNLIMITED_FRAMERATE_CUTOFF) {
            remember("framerateLimit", o.framerateLimit().get(), snapshot);
            o.framerateLimit().set(Options.UNLIMITED_FRAMERATE_CUTOFF);
        }
        if (o.inactivityFpsLimit().get() == InactivityFpsLimit.MINIMIZED) {
            remember("inactivityFpsLimit", InactivityFpsLimit.MINIMIZED.name(), snapshot);
            o.inactivityFpsLimit().set(InactivityFpsLimit.AFK);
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

    private static void restore(Options o) {
        JsonObject saved = TidalConfig.fpsBoostSnapshot;
        restoreInt(saved, "renderDistance", o.renderDistance());
        restoreDouble(saved, "entityDistanceScaling", o.entityDistanceScaling());
        restoreEnum(saved, "particles", ParticleStatus.class, o.particles());
        restoreEnum(saved, "cloudStatus", CloudStatus.class, o.cloudStatus());
        restoreInt(saved, "biomeBlendRadius", o.biomeBlendRadius());
        restoreInt(saved, "mipmapLevels", o.mipmapLevels());
        if (saved.has("entityShadows") && !o.entityShadows().get()) o.entityShadows().set(true);
        restoreInt(saved, "framerateLimit", o.framerateLimit());
        restoreEnum(saved, "inactivityFpsLimit", InactivityFpsLimit.class, o.inactivityFpsLimit());
    }

    private static void restoreInt(JsonObject s, String k, net.minecraft.client.OptionInstance<Integer> o) {
        if (s.has(k) && o.get() == switch (k) { case "renderDistance" -> 12; case "biomeBlendRadius" -> 1; case "mipmapLevels" -> 2; default -> Options.UNLIMITED_FRAMERATE_CUTOFF; }) o.set(s.get(k).getAsInt());
    }
    private static void restoreDouble(JsonObject s, String k, net.minecraft.client.OptionInstance<Double> o) {
        if (s.has(k) && Double.compare(o.get(), 0.75) == 0) o.set(s.get(k).getAsDouble());
    }
    private static <E extends Enum<E>> void restoreEnum(JsonObject s, String k, Class<E> type,
            net.minecraft.client.OptionInstance<E> o) {
        if (!s.has(k)) return;
        E target = switch (k) {
            case "particles" -> type.cast(ParticleStatus.DECREASED);
            case "cloudStatus" -> type.cast(CloudStatus.OFF);
            case "inactivityFpsLimit" -> type.cast(InactivityFpsLimit.AFK);
            default -> null;
        };
        if (target != null && o.get() == target) o.set(Enum.valueOf(type, s.get(k).getAsString()));
    }
}
