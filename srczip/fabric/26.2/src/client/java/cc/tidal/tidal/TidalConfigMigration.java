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

import java.util.List;
import java.util.Map;

final class TidalConfigMigration {
    private TidalConfigMigration() {}

    static void removeLegacyCrosshairState(JsonObject settings) {
        for (String key : List.of("crosshairSize", "crosshairGap", "crosshairThickness",
                "crosshairColor", "crosshairShape", "crosshairOutline", "dynamicCrosshair")) {
            settings.remove(key);
        }
        if (settings.has("modules") && settings.get("modules").isJsonObject()) {
            settings.getAsJsonObject("modules").remove("custom_crosshair");
        }
        for (String key : List.of("hudLayouts", "configProfiles")) {
            JsonElement entries = settings.get(key);
            if (entries == null || !entries.isJsonObject()) continue;
            for (Map.Entry<String, JsonElement> entry : entries.getAsJsonObject().entrySet()) {
                if (entry.getValue().isJsonObject()) {
                    removeLegacyCrosshairState(entry.getValue().getAsJsonObject());
                }
            }
        }
    }
}
