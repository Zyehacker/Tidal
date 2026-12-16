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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class TidalSettings {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal Settings");
    private static final Set<String> REPORTED_UNREAD = new HashSet<>();

    private TidalSettings() {}

    static List<TidalSetting> forModule(TidalModule module) {
        List<TidalSetting> settings = new ArrayList<>();
        if (module.id.equals("motion_blur")) {
            settings.add(TidalSetting.slider("blurStrength", "Blur strength",
                    module.motionBlurStrength, 0, 100, 5, "%",
                    () -> module.motionBlurStrength,
                    value -> module.motionBlurStrength = value));
            settings.add(TidalSetting.choice("sampleQuality", "Sample quality",
                    module.motionBlurSampleQuality, List.of("low", "medium", "high"),
                    () -> module.motionBlurSampleQuality,
                    value -> module.motionBlurSampleQuality = value));
            settings.add(TidalSetting.slider("cameraSensitivity", "Camera sensitivity",
                    module.motionBlurSensitivity, 0, 200, 10, "%",
                    () -> module.motionBlurSensitivity,
                    value -> module.motionBlurSensitivity = value));
            settings.add(TidalSetting.slider("intensity", "Intensity",
                    module.intensity, 0, 100, 5, "%",
                    () -> (double) module.intensity,
                    value -> module.intensity = value.intValue()));
            settings.add(TidalSetting.keybind("toggleKeybind", "Toggle key",
                    module.keyCode, () -> module.keyCode, value -> module.keyCode = value));
            return settings;
        }
        if (module.group != TidalModule.Group.HUD) return settings;

        settings.add(TidalSetting.slider("scale", "Scale", module.scale * 100.0,
                50, 200, 5, "%", () -> (double) module.scale * 100,
                value -> module.scale = (float) (value / 100)));
        settings.add(TidalSetting.slider("opacity", "Opacity", module.opacity,
                0, 100, 5, "%", () -> (double) module.opacity,
                value -> module.opacity = value.intValue()));
        settings.add(TidalSetting.color("textColor", "Text color", module.textColor,
                () -> module.textColor, value -> module.textColor = value));
        settings.add(TidalSetting.toggle("textShadow", "Text shadow", module.textShadow,
                () -> module.textShadow, value -> module.textShadow = value));
        settings.add(TidalSetting.toggle("backgroundEnabled", "Background",
                module.backgroundEnabled, () -> module.backgroundEnabled,
                value -> module.backgroundEnabled = value));
        settings.add(TidalSetting.color("backgroundColor", "Background color",
                module.backgroundColor, () -> module.backgroundColor,
                value -> module.backgroundColor = value));
        settings.add(TidalSetting.slider("backgroundOpacity", "Background opacity",
                module.backgroundOpacity, 0, 100, 5, "%",
                () -> (double) module.backgroundOpacity,
                value -> module.backgroundOpacity = value.intValue()));
        settings.add(TidalSetting.slider("backgroundRadius", "Corner radius",
                module.backgroundRadius, 0, 16, 1, " px",
                () -> (double) module.backgroundRadius,
                value -> module.backgroundRadius = value.intValue()));
        settings.add(TidalSetting.slider("padding", "Padding", module.padding,
                0, 20, 1, " px", () -> (double) module.padding,
                value -> module.padding = value.intValue()));
        settings.add(TidalSetting.choice("textAlignment", "Text alignment",
                module.textAlignment, List.of("left", "center", "right"),
                () -> module.textAlignment, value -> module.textAlignment = value));
        settings.add(TidalSetting.toggle("hideInF1", "Hide in F1", module.hideInF1,
                () -> module.hideInF1, value -> module.hideInF1 = value));
        settings.add(TidalSetting.toggle("hideWhenChatOpen", "Hide in chat",
                module.hideWhenChatOpen, () -> module.hideWhenChatOpen,
                value -> module.hideWhenChatOpen = value));
        settings.add(TidalSetting.toggle("hideWhenGuiOpen", "Hide with GUI",
                module.hideWhenGuiOpen, () -> module.hideWhenGuiOpen,
                value -> module.hideWhenGuiOpen = value));
        settings.add(TidalSetting.keybind("toggleKeybind", "Toggle key",
                module.keyCode, () -> module.keyCode, value -> module.keyCode = value));

        if (module.id.equals("fps")) {
            settings.add(TidalSetting.choice("mode", "FPS mode", module.fpsMode,
                    List.of("current", "average", "1% lows"),
                    () -> module.fpsMode, value -> {
                        module.fpsMode = value;
                        invalidateFpsHudValue(module);
                    }));
            settings.add(TidalSetting.slider("updateInterval", "Update interval",
                    module.fpsUpdateInterval, 100, 1000, 100, " ms",
                    () -> (double) module.fpsUpdateInterval,
                    value -> {
                        module.fpsUpdateInterval = value.intValue();
                        invalidateFpsHudValue(module);
                    }));
            settings.add(TidalSetting.toggle("showLabel", "Show label", module.fpsShowLabel,
                    () -> module.fpsShowLabel, value -> module.fpsShowLabel = value));
            settings.add(TidalSetting.text("colorThresholds", "Color thresholds",
                    module.fpsColorThresholds, () -> module.fpsColorThresholds,
                    value -> module.fpsColorThresholds = value,
                    TidalSettings::validThresholds));
            settings.add(TidalSetting.slider("decimals", "Decimals", module.fpsDecimals,
                    0, 2, 1, "", () -> (double) module.fpsDecimals,
                    value -> {
                        module.fpsDecimals = value.intValue();
                        invalidateFpsHudValue(module);
                    }));
        }
        return settings;
    }

    private static void invalidateFpsHudValue(TidalModule module) {
        module.cachedFpsHudValue = "";
        module.nextFpsHudUpdateNanos = 0;
    }

    static boolean validThresholds(String value) {
        String[] parts = value.split(",", -1);
        if (parts.length != 2) return false;
        try {
            int low = Integer.parseInt(parts[0].trim());
            int high = Integer.parseInt(parts[1].trim());
            return low >= 1 && high <= 1000 && high > low;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    static boolean booleanValue(TidalModule module, String id, boolean fallback) {
        TidalSetting setting = module.setting(id);
        return setting == null ? fallback : (Boolean) setting.behaviorValue();
    }

    static int integerValue(TidalModule module, String id, int fallback) {
        TidalSetting setting = module.setting(id);
        return setting == null ? fallback : ((Number) setting.behaviorValue()).intValue();
    }

    static double numberValue(TidalModule module, String id, double fallback) {
        TidalSetting setting = module.setting(id);
        return setting == null ? fallback : ((Number) setting.behaviorValue()).doubleValue();
    }

    static String stringValue(TidalModule module, String id, String fallback) {
        TidalSetting setting = module.setting(id);
        return setting == null ? fallback : (String) setting.behaviorValue();
    }

    static void debugCheckReads(TidalModule module) {
        if (!Boolean.getBoolean("tidal.debugSettingsReads")) return;
        for (TidalSetting setting : module.settings) {
            if (setting.wasReadByBehavior()) continue;
            String key = module.id + "." + setting.id;
            if (REPORTED_UNREAD.add(key)) LOGGER.warn("Declared setting is never read: {}", key);
        }
    }
}
