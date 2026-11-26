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

package cc.tidal.tidal.graphine;

import cc.tidal.tidal.LiquidGlassAssets;
import cc.tidal.tidal.TidalUi;
import dev.tidal.graphine.draw.SvgIconRegistry;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Graphine Composer - Central SVG Icon Registry.
 * Maps Tidal features, navigation, HUD elements, module categories, and settings to stable SVG assets.
 * Caches valid resolutions and rejects unknown icons instead of substituting unrelated art.
 */
public final class GraphineIconRegistry {
    private static final Map<String, String> ICON_CACHE = new ConcurrentHashMap<>();

    // Main Navigation
    public static final String NAV_MODULES = "nav_modules";
    public static final String NAV_HUD = "nav_hud";
    public static final String NAV_MODS = "nav_mods";
    public static final String NAV_SETTINGS = "nav_settings";
    public static final String NAV_PROFILES = "nav_profiles";
    public static final String NAV_KEYBINDS = "nav_keybinds";
    public static final String NAV_THEMES = "nav_themes";

    // Categories
    public static final String CAT_ALL = "cat_all";
    public static final String CAT_HUD = "cat_hud";
    public static final String CAT_COMBAT = "cat_combat";
    public static final String CAT_PLAYER = "cat_player";
    public static final String CAT_WORLD = "cat_world";
    public static final String CAT_VISUALS = "cat_visuals";
    public static final String CAT_MOVEMENT = "cat_movement";
    public static final String CAT_PERFORMANCE = "cat_performance";

    // HUD Studio
    public static final String HUD_LOCK = "hud_lock";
    public static final String HUD_RESET = "hud_reset";
    public static final String HUD_MERGE = "hud_merge";
    public static final String HUD_EDIT = "hud_edit";

    // Generic Controls
    public static final String SEARCH = "search";
    public static final String SETTINGS_GEAR = "settings_gear";
    public static final String CHEVRON_DOWN = "chevron_down";
    public static final String ARROW_BACK = "arrow_back";
    public static final String ARROW_FORWARD = "arrow_forward";
    public static final String CLOSE = "close";
    public static final String NOTIFICATION_BELL = "notification_bell";

    private GraphineIconRegistry() {}

    public static String resolve(String key) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("Icon key must not be blank");
        }
        return ICON_CACHE.computeIfAbsent(key, GraphineIconRegistry::lookupAssetPath);
    }

    public static String resolveModuleIcon(cc.tidal.tidal.TidalModule module) {
        if (module == null) throw new IllegalArgumentException("Module must not be null");
        String iconId = module.id.equals("cps") ? "combined_cps" : module.id;
        String category = module.group == cc.tidal.tidal.TidalModule.Group.HUD
                ? "hud" : "gameplay";
        String path = "tidal/modules/" + category + "/" + iconId;
        if (!LiquidGlassAssets.contains(path)) {
            throw new IllegalArgumentException("No SVG registered for module "
                    + module.id + ": " + path);
        }
        return path;
    }

    private static String lookupAssetPath(String key) {
        String path = SvgIconRegistry.resolve(key);
        if (path == null) {
            path = switch (key) {
                case "icon_close" -> "icons/ui/icon_close";
                case "icon_cosmetics" -> "icons/ui/icon_cosmetics";
                case "icon_features" -> "icons/ui/icon_features";
                case "icon_language" -> "icons/ui/icon_language";
                case "icon_options" -> "icons/ui/icon_options";
                case "icon_profile" -> "icons/ui/icon_profile";
                default -> null;
            };
        }
        if (path == null) {
            String moduleId = key.startsWith("module.")
                    ? key.substring(key.lastIndexOf('.') + 1) : key;
            var module = cc.tidal.tidal.TidalModules.byId(moduleId);
            if (module != null) return resolveModuleIcon(module);
            if (LiquidGlassAssets.contains(key)) path = key;
        }
        if (path == null || !LiquidGlassAssets.contains(path)) {
            throw new IllegalArgumentException("No SVG asset registered for icon key: " + key
                    + (path == null ? "" : " -> " + path));
        }
        return path;
    }

    /**
     * Draws an icon centered within a target bounds with custom tint.
     */
    public static void drawIcon(GuiGraphicsExtractor graphics, String iconKey, int x, int y,
                                int size, int tint) {
        if (graphics == null || size <= 0) return;
        String path = resolve(iconKey);
        int assetWidth = LiquidGlassAssets.width(path);
        int assetHeight = LiquidGlassAssets.height(path);
        float scale = Math.min((float) size / assetWidth, (float) size / assetHeight);
        int w = Math.max(1, Math.round(assetWidth * scale));
        int h = Math.max(1, Math.round(assetHeight * scale));
        int drawX = x + (size - w) / 2;
        int drawY = y + (size - h) / 2;
        TidalUi.drawAsset(graphics, path, drawX, drawY, w, h, tint);
    }
}
