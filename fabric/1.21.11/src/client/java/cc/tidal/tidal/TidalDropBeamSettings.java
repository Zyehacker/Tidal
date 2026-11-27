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

import java.util.Locale;

public final class TidalDropBeamSettings {
    public static boolean skyMode = true;
    public static int beamHeight = 128;
    public static int beamSize = 50;
    public static int glowIntensity = 70;
    public static int glowSize = 200;
    public static int fadeStart = 75;
    public static boolean groundRing = true;
    public static String colorScheme = "RARITY";
    public static int commonColor = 0xC8D2DF;
    public static int uncommonColor = 0x45DF8A;
    public static int rareColor = 0x35AEFF;
    public static int epicColor = 0xC077FF;
    public static String filterMode = "ALL";
    public static String itemFilter = "";
    public static boolean showName = true;
    public static boolean showCount = true;
    public static int maxLabelDistance = 32;
    public static int maxDistance = 128;
    public static int maxBeams = 16;
    public static String priorityMode = "RARITY";

    private TidalDropBeamSettings() {}

    public static void reset() {
        skyMode = true;
        beamHeight = 128;
        beamSize = 50;
        glowIntensity = 70;
        glowSize = 200;
        fadeStart = 75;
        groundRing = true;
        colorScheme = "RARITY";
        commonColor = 0xC8D2DF;
        uncommonColor = 0x45DF8A;
        rareColor = 0x35AEFF;
        epicColor = 0xC077FF;
        filterMode = "ALL";
        itemFilter = "";
        showName = true;
        showCount = true;
        maxLabelDistance = 32;
        maxDistance = 128;
        maxBeams = 16;
        priorityMode = "RARITY";
    }

    public static void load(JsonObject root) {
        reset();
        if (root == null || !root.has("dropBeam")
                || !root.get("dropBeam").isJsonObject()) return;
        JsonObject settings = root.getAsJsonObject("dropBeam");
        skyMode = readBoolean(settings, "skyMode", skyMode);
        beamHeight = readInt(settings, "beamHeight", beamHeight, 16, 512);
        beamSize = readInt(settings, "beamSize", beamSize, 10, 120);
        glowIntensity = readInt(settings, "glowIntensity", glowIntensity, 0, 100);
        glowSize = readInt(settings, "glowSize", glowSize, 100, 400);
        fadeStart = readInt(settings, "fadeStart", fadeStart, 0, 95);
        groundRing = readBoolean(settings, "groundRing", groundRing);
        colorScheme = readChoice(settings, "colorScheme", colorScheme,
                "RARITY", "TIDAL", "MONOCHROME", "CUSTOM");
        commonColor = readColor(settings, "commonColor", commonColor);
        uncommonColor = readColor(settings, "uncommonColor", uncommonColor);
        rareColor = readColor(settings, "rareColor", rareColor);
        epicColor = readColor(settings, "epicColor", epicColor);
        filterMode = readChoice(settings, "filterMode", filterMode,
                "ALL", "WHITELIST", "BLACKLIST");
        itemFilter = readString(settings, "itemFilter", itemFilter, 2048);
        showName = readBoolean(settings, "showName", showName);
        showCount = readBoolean(settings, "showCount", showCount);
        maxLabelDistance = readInt(settings, "maxLabelDistance",
                maxLabelDistance, 8, 96);
        maxDistance = readInt(settings, "maxDistance", maxDistance, 16, 256);
        maxBeams = readInt(settings, "maxBeams", maxBeams, 8, 32);
        priorityMode = readChoice(settings, "priorityMode", priorityMode,
                "NEAREST", "RARITY");
    }

    public static void write(JsonObject root) {
        JsonObject settings = new JsonObject();
        settings.addProperty("skyMode", skyMode);
        settings.addProperty("beamHeight", beamHeight);
        settings.addProperty("beamSize", beamSize);
        settings.addProperty("glowIntensity", glowIntensity);
        settings.addProperty("glowSize", glowSize);
        settings.addProperty("fadeStart", fadeStart);
        settings.addProperty("groundRing", groundRing);
        settings.addProperty("colorScheme", colorScheme);
        settings.addProperty("commonColor", commonColor);
        settings.addProperty("uncommonColor", uncommonColor);
        settings.addProperty("rareColor", rareColor);
        settings.addProperty("epicColor", epicColor);
        settings.addProperty("filterMode", filterMode);
        settings.addProperty("itemFilter", itemFilter);
        settings.addProperty("showName", showName);
        settings.addProperty("showCount", showCount);
        settings.addProperty("maxLabelDistance", maxLabelDistance);
        settings.addProperty("maxDistance", maxDistance);
        settings.addProperty("maxBeams", maxBeams);
        settings.addProperty("priorityMode", priorityMode);
        root.add("dropBeam", settings);
    }

    private static boolean readBoolean(JsonObject source, String key, boolean fallback) {
        JsonElement element = source.get(key);
        return element != null && element.isJsonPrimitive()
                && element.getAsJsonPrimitive().isBoolean()
                ? element.getAsBoolean() : fallback;
    }

    private static int readInt(JsonObject source, String key, int fallback,
                               int minimum, int maximum) {
        JsonElement element = source.get(key);
        if (element == null || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isNumber()) return fallback;
        return Math.max(minimum, Math.min(maximum, element.getAsInt()));
    }

    private static int readColor(JsonObject source, String key, int fallback) {
        return readInt(source, key, fallback, 0, 0xFFFFFF);
    }

    private static String readString(JsonObject source, String key,
                                     String fallback, int maximumLength) {
        JsonElement element = source.get(key);
        if (element == null || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isString()) return fallback;
        String value = element.getAsString();
        return value.length() <= maximumLength ? value : value.substring(0, maximumLength);
    }

    private static String readChoice(JsonObject source, String key, String fallback,
                                     String... options) {
        String value = readString(source, key, fallback, 24)
                .toUpperCase(Locale.ROOT);
        for (String option : options) {
            if (option.equals(value)) return value;
        }
        return fallback;
    }
}
