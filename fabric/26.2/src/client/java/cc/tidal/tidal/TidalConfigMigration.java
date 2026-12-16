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

final class TidalConfigMigration {
    static final int CURRENT_VERSION = 1;

    private TidalConfigMigration() {}

    static void migrate(JsonObject settings) {
        int version = settings.has("configVersion")
                ? settings.get("configVersion").getAsInt() : 0;
        if (version < 0) throw new IllegalArgumentException("Invalid Tidal config version");
        if (version < CURRENT_VERSION) version = CURRENT_VERSION;
        settings.addProperty("configVersion", version);
    }

    static int versionForSave(JsonObject preservedSettings) {
        int preservedVersion = preservedSettings.has("configVersion")
                ? preservedSettings.get("configVersion").getAsInt() : CURRENT_VERSION;
        return Math.max(CURRENT_VERSION, preservedVersion);
    }

    static void preserveMissingData(JsonObject serialized, JsonObject original) {
        for (var entry : original.entrySet()) {
            String key = entry.getKey();
            var previousValue = entry.getValue();
            if (!serialized.has(key)) {
                serialized.add(key, previousValue.deepCopy());
            } else if (serialized.get(key).isJsonObject() && previousValue.isJsonObject()) {
                preserveMissingData(serialized.getAsJsonObject(key),
                        previousValue.getAsJsonObject());
            }
        }
    }
}
