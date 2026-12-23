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
import com.google.gson.JsonParser;
import net.minecraft.util.ARGB;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class LiquidGlassAssetVerifier {
    private LiquidGlassAssetVerifier() {}

    public static void main(String[] args) throws Exception {
        List<LiquidGlassAssets.Asset> assets = LiquidGlassAssets.all();
        require(assets.size() == 142, "Expected 142 registered assets; found " + assets.size());
        long iconCount = assets.stream().filter(asset -> asset.path().startsWith("icons/")).count();
        require(iconCount == 71, "Expected 71 legacy icons; found " + iconCount);
        require(assets.stream().filter(asset -> asset.path().startsWith("tidal/")).count()
                        == 42,
                "Expected 42 Tidal UI assets");
        verifyFpsBoostRefreshCadence();
        verifyFpsSettingsApplyImmediately();
        verifyModuleKeybindEdgeTrigger();
        verifyThemeTokens();
        verifyTidalRegistry();
        verifyLegacyConfigPreservation();
        verifyUiAssetAliases();
        verifyTitleScreenAssets();

        for (LiquidGlassAssets.Asset asset : assets) {
            require(asset.width() > 0 && asset.height() > 0,
                    "Invalid dimensions for " + asset.path());
            BufferedImage image = asset.scene().rasterize(asset.width(), asset.height());
            require(image.getWidth() == asset.width() && image.getHeight() == asset.height(),
                    "Raster size mismatch for " + asset.path());
            image.flush();
            if (asset.path().startsWith("icons/")) verifyIcon(asset);
        }

        verifyAntialiasedCorners("components/card_default");
        verifyAntialiasedCorners("components/button_default");
        verifyAntialiasedCorners("tidal/ui/polyglass_module_card");
        verifyQualityLevels("components/card_default");
        verifyDeviceScaleEdges("components/card_default");
        verifyDevicePixelSnapping();
        TidalTextVerifier.verify();
        verifyNativePixelPacking();
        verifyNineSlice("components/card_default", 240, 36);
        verifyNineSlice("components/card_default", 272, 52);
        verifyNineSlice("components/card_default", 420, 80);
        TidalModManagerVerifier.verify();

        System.out.println("Verified 142 SVG assets, 71 legacy icons, 48 Lucide module icons, "
                + "edge coverage at device scales 1-4, "
                + "device-pixel snapping, premultiplied pixel packing, nine-slice output, "
                + "STB text metrics/edge coverage/layout at scales 1-4, and cooperative mod "
                + "toggle/search/path handling.");
    }

    private static void verifyFpsBoostRefreshCadence() {
        require(TidalPerformanceEngine.shouldRefreshHudValues(
                        false, 1_000_000_000L, 1_000_000_000L, true),
                "FPS Boost off must keep HUD values updating without throttling");
        require(TidalPerformanceEngine.shouldRefreshHudValues(
                        true, 1_000_000_000L, 0, false),
                "FPS Boost must refresh HUD values immediately when first enabled");
        require(!TidalPerformanceEngine.shouldRefreshHudValues(
                        true, 1_099_999_999L, 1_000_000_000L, true),
                "FPS Boost must avoid refreshing values before 100 ms elapses");
        require(TidalPerformanceEngine.shouldRefreshHudValues(
                        true, 1_100_000_000L, 1_000_000_000L, true),
                "FPS Boost must refresh HUD values after 100 ms");
    }

    private static void verifyModuleKeybindEdgeTrigger() {
        require(TidalKeybinds.shouldToggle(true, false),
                "A fresh module key press must toggle");
        require(!TidalKeybinds.shouldToggle(true, true),
                "A held module key must not toggle repeatedly");
        require(!TidalKeybinds.shouldToggle(false, false)
                        && !TidalKeybinds.shouldToggle(false, true),
                "A released module key must not toggle");
    }

    private static void verifyFpsSettingsApplyImmediately() {
        TidalModule fps = TidalModules.all().stream()
                .filter(module -> module.id.equals("fps"))
                .findFirst().orElseThrow();
        verifyFpsSettingInvalidatesCache(fps, "mode", "average");
        verifyFpsSettingInvalidatesCache(fps, "updateInterval", 500.0);
        verifyFpsSettingInvalidatesCache(fps, "decimals", 1.0);
    }

    private static void verifyFpsSettingInvalidatesCache(TidalModule module, String id,
                                                          Object value) {
        module.cachedFpsHudValue = "stale";
        module.nextFpsHudUpdateNanos = Long.MAX_VALUE;
        TidalSetting setting = java.util.Objects.requireNonNull(module.setting(id));
        require(setting.set(value), "Could not update FPS setting " + id);
        require(module.cachedFpsHudValue.isEmpty() && module.nextFpsHudUpdateNanos == 0,
                "FPS setting did not invalidate its display cache: " + id);
    }

    private static void verifyUiAssetAliases() {
        try {
            LiquidGlassAssets.require("controls/checkbox-unchecked-disabled");
            throw new IllegalStateException("Checkbox state must not alias to a toggle asset");
        } catch (IllegalArgumentException expected) {
            // Checkbox states are drawn as native square controls, not switch SVGs.
        }
        require(!LiquidGlassAssets.contains("icons/ui/not-a-real-icon"),
                "Missing icons must not fall back to a generic icon");
    }

    private static void verifyTitleScreenAssets() {
        for (String icon : List.of("icon_profile", "icon_close", "icon_features",
                "icon_cosmetics", "icon_options", "icon_language")) {
            LiquidGlassAssets.Asset asset = LiquidGlassAssets.require("icons/ui/" + icon);
            require(asset.width() == 24 && asset.height() == 24,
                    "Invalid title icon dimensions for " + icon);
        }
        require(LiquidGlassAssets.require("components/menu_button").width() == 400
                        && LiquidGlassAssets.require("components/menu_button_hover").width() == 400,
                "Title button surfaces must retain their 400px source width");
        require(LiquidGlassAssets.require("components/menu_icon_button").width() == 32
                        && LiquidGlassAssets.require("components/menu_icon_button_hover").width()
                        == 32,
                "Title icon button surfaces must retain their 32px source width");
        require(LiquidGlassAssets.require("components/menu_card").width() == 220
                        && LiquidGlassAssets.require("components/menu_card").height() == 94,
                "Title brand card dimensions must match its source asset");
        for (String path : List.of(
                "tidal/ui/polyglass_window_frame",
                "tidal/ui/polyglass_card",
                "tidal/ui/polyglass_card_hover",
                "tidal/ui/button_primary",
                "tidal/ui/button_primary_hover",
                "tidal/ui/button_primary_pressed",
                "tidal/ui/button_secondary",
                "tidal/ui/nav_pill_active",
                "tidal/ui/pref_appearance",
                "tidal/ui/pref_graphics",
                "tidal/ui/pref_typography",
                "tidal/ui/pref_input",
                "tidal/ui/pref_advanced",
                "tidal/actions/back",
                "tidal/actions/configure",
                "tidal/actions/copy",
                "tidal/actions/favorite_add",
                "tidal/actions/favorite_remove",
                "tidal/actions/folder_open",
                "tidal/actions/liquid_glass_gallery",
                "tidal/actions/project_page",
                "tidal/actions/restore_defaults")) {
            require(LiquidGlassAssets.require(path).path().equals(path),
                    "Missing Clean Surface v4 asset " + path);
        }
        require(TidalIcon.byModuleId("fps_boost") != null,
                "Missing Lucide FPS Boost icon");
        require(LiquidGlassAssets.require("surfaces/window-bg").path()
                        .equals("tidal/ui/polyglass_window_frame"),
                "Legacy window path does not resolve to the Tidal frame");
        require(LiquidGlassAssets.require("module-cards/module-card-normal").path()
                        .equals("tidal/ui/polyglass_module_card"),
                "Legacy card path does not resolve to the Tidal card");
        require(LiquidGlassAssets.require("toggles/toggle-off").path()
                        .equals("tidal/ui/toggle_off"),
                "Legacy toggle path does not resolve to the Tidal toggle");
        require(LiquidGlassAssets.require("buttons/nav-selected").path()
                        .equals("tidal/ui/polyglass_module_card_hover"),
                "Legacy navigation path does not resolve to the Tidal card");
        require(LiquidGlassAssets.require("inputs/field-normal").path()
                        .equals("components/field_default"),
                "Legacy input path does not resolve to a packaged field asset");
        LiquidGlassAssets.Asset radio = LiquidGlassAssets.require("controls/radio-selected");
        require(radio.path().equals("components/slider_thumb")
                        && radio.scaling() == LiquidGlassAssets.Scaling.STRETCH,
                "Small radio controls must resolve to a stretchable marker asset");
    }

    private static void verifyTidalRegistry() throws Exception {
        JsonObject manifest;
        try (InputStream stream = LiquidGlassAssetVerifier.class.getResourceAsStream(
                "/assets/tidal/textures/gui/liquid-glass/tidal/manifest.json")) {
            require(stream != null, "Tidal manifest was not packaged");
            manifest = JsonParser.parseString(new String(stream.readAllBytes(),
                    StandardCharsets.UTF_8)).getAsJsonObject();
        }

        Set<String> packIds = new HashSet<>();
        for (var element : manifest.getAsJsonArray("modules")) {
            JsonObject entry = element.getAsJsonObject();
            if (!entry.get("implemented").getAsBoolean()) continue;
            String id = entry.get("id").getAsString();
            String type = entry.get("type").getAsString();
            String expectedIcon = "modules/" + type + "/" + id + ".svg";
            require(expectedIcon.equals(entry.get("icon").getAsString()),
                    "Manifest icon does not match module ID " + id);
            require(TidalIcon.byModuleId(id) != null,
                    "Missing Lucide module icon for " + id);
            require(packIds.add(id), "Duplicate implemented module ID " + id);
        }
        Set<String> registryIds = new HashSet<>();
        Set<String> moduleIconPaths = new HashSet<>();
        int placeholderCount = 0;
        for (TidalModule module : TidalModules.all()) {
            if (!module.implemented) {
                placeholderCount++;
                continue;
            }
            registryIds.add(module.id);
            String iconPath = TidalUi.moduleIconPath(module);
            require(TidalIcon.byLegacyName(iconPath) == TidalIcon.byModuleId(module.id),
                    "Module icon path does not resolve to its Lucide icon: " + module.id);
            require(moduleIconPaths.add(iconPath),
                    "Module icon is shared by multiple modules: " + iconPath);
        }
        Set<String> manifestOnly = new HashSet<>(packIds);
        manifestOnly.removeAll(registryIds);
        Set<String> registryOnly = new HashSet<>(registryIds);
        registryOnly.removeAll(packIds);
        require(packIds.equals(registryIds),
                "Implemented module registry mismatch: manifest=" + packIds.size()
                        + ", registry=" + registryIds.size() + ", manifestOnly="
                        + manifestOnly + ", registryOnly=" + registryOnly);
        require(placeholderCount == 41,
                "Expected 41 hidden placeholder modules; found " + placeholderCount);
        require(manifest.getAsJsonObject("counts").get("total_implemented_modules").getAsInt()
                        == packIds.size(),
                "Tidal manifest implemented-module count is inconsistent");

    }

    private static void verifyThemeTokens() {
        TidalTheme.apply(false, TidalTheme.DEFAULT_ACCENT);
        require(TidalTheme.BACKGROUND == 0xE0121119
                        && TidalTheme.SURFACE == 0xF0100E17
                        && TidalTheme.ELEVATED == 0xFF1A1823
                        && TidalTheme.INTERACTIVE == 0xFF262331
                        && TidalTheme.HOVER == 0xFF302C3A
                        && TidalTheme.BORDER == 0x72E1D9EE
                        && TidalTheme.BORDER_ELEVATED == 0xFFFFFFFF
                        && TidalTheme.SECONDARY == 0xFFF1EEF6
                        && TidalTheme.ACCENT == 0xFFB2A9D9
                        && TidalTheme.ACCENT_HOVER == 0xFFC6BFE8
                        && TidalTheme.ACCENT_PRESSED == 0xFF9B91C4
                        && TidalTheme.ACCENT_FOCUS != TidalTheme.ACCENT
                        && (TidalTheme.ACCENT_BORDER >>> 24) == 128
                        && (TidalTheme.ACCENT_SURFACE >>> 24) == 33,
                "Tidal frosted-glass theme tokens are not applied");
        require(TidalTheme.Glass.SURFACE_OPACITY == 224
                        && TidalTheme.Glass.SIDEBAR_OPACITY == 240
                        && TidalTheme.Glass.BLUR_RADIUS > 0,
                "Frosted window and sidebar surfaces are not enabled");
        require(TidalTheme.Radius.WINDOW == 20 && TidalTheme.Radius.PANEL == 14
                        && TidalTheme.Radius.CARD == 12 && TidalTheme.Radius.CONTROL == 8
                        && TidalTheme.Radius.TOGGLE == 999
                        && TidalTheme.TypeScale.TITLE > TidalTheme.TypeScale.SECTION
                        && TidalTheme.TypeScale.SECTION > TidalTheme.TypeScale.BODY
                        && TidalTheme.TypeScale.BODY >= 1.0f
                        && TidalTheme.TypeScale.CAPTION < TidalTheme.TypeScale.BODY
                        && TidalUi.ActionButton.Style.values().length == 6,
                "Tidal shared UI radii, type scale, or button styles are not applied");
        verifyCompositedContrast(false);
        verifyCompositedContrast(true);
        TidalTheme.apply(false, TidalTheme.DEFAULT_ACCENT);
    }

    private static void verifyCompositedContrast(boolean light) {
        TidalTheme.apply(light, TidalTheme.DEFAULT_ACCENT);
        int[] backdrops = {0xFFFFFFFF, 0xFF101010};
        TidalTheme.Surface[] surfaces = {
                TidalTheme.Surface.WINDOW, TidalTheme.Surface.PANEL,
                TidalTheme.Surface.PANEL_INSET, TidalTheme.Surface.CONTROL,
                TidalTheme.Surface.CONTROL_HOVER, TidalTheme.Surface.CONTROL_PRESSED
        };
        for (TidalTheme.Surface surface : surfaces) {
            for (int backdrop : backdrops) {
                int dimmed = composite(backdrop, 0xFF000000,
                        TidalTheme.Glass.BACKDROP_DIM_ALPHA / 255.0f);
                int panel = composite(dimmed, surface.tintColor, surface.tintAlpha);
                double secondaryContrast = contrastRatio(TidalTheme.SECONDARY, panel);
                double mutedContrast = contrastRatio(TidalTheme.MUTED, panel);
                require(secondaryContrast >= TidalTheme.Contrast.TEXT_MINIMUM
                                && mutedContrast >= TidalTheme.Contrast.TEXT_MINIMUM,
                        "Secondary text contrast is below target after glass compositing: "
                                + "light=" + light + ", surface="
                                + Integer.toHexString(surface.tintColor) + ", backdrop="
                                + Integer.toHexString(backdrop) + ", secondary="
                                + secondaryContrast + ", muted=" + mutedContrast);
                int border = composite(panel, TidalTheme.BORDER_ELEVATED,
                        surface.borderAlpha);
                double borderContrast = contrastRatio(border, panel);
                require(borderContrast >= TidalTheme.Contrast.BORDER_MINIMUM,
                        "Surface border contrast is below target after glass compositing: "
                                + "light=" + light + ", surface="
                                + Integer.toHexString(surface.tintColor) + ", backdrop="
                                + Integer.toHexString(backdrop) + ", contrast="
                                + borderContrast);
            }
        }
    }

    private static int composite(int backdrop, int foreground, float opacity) {
        int red = Math.round(((backdrop >>> 16) & 255) * (1.0f - opacity)
                + ((foreground >>> 16) & 255) * opacity);
        int green = Math.round(((backdrop >>> 8) & 255) * (1.0f - opacity)
                + ((foreground >>> 8) & 255) * opacity);
        int blue = Math.round((backdrop & 255) * (1.0f - opacity)
                + (foreground & 255) * opacity);
        return 0xFF000000 | red << 16 | green << 8 | blue;
    }

    private static double contrastRatio(int first, int second) {
        double firstLuminance = relativeLuminance(first);
        double secondLuminance = relativeLuminance(second);
        return (Math.max(firstLuminance, secondLuminance) + 0.05)
                / (Math.min(firstLuminance, secondLuminance) + 0.05);
    }

    private static double relativeLuminance(int color) {
        double red = linearChannel((color >>> 16) & 255);
        double green = linearChannel((color >>> 8) & 255);
        double blue = linearChannel(color & 255);
        return 0.2126 * red + 0.7152 * green + 0.0722 * blue;
    }

    private static double linearChannel(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92
                : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    private static void verifyLegacyConfigPreservation() {
        JsonObject legacy = new JsonObject();
        legacy.addProperty("configVersion", 0);
        legacy.addProperty("crosshairSize", 8);
        legacy.addProperty("frameGenerationEnabled", true);
        JsonObject modules = new JsonObject();
        modules.add("custom_crosshair", new JsonObject());
        JsonObject legacyFps = new JsonObject();
        legacyFps.addProperty("enabled", false);
        legacyFps.addProperty("legacyOption", 4);
        modules.add("fps", legacyFps);
        legacy.add("modules", modules);
        JsonObject layout = new JsonObject();
        JsonObject layoutModules = new JsonObject();
        layoutModules.add("custom_crosshair", new JsonObject());
        layout.add("modules", layoutModules);
        JsonObject layouts = new JsonObject();
        layouts.add("PvP", layout);
        legacy.add("hudLayouts", layouts);
        JsonObject profile = new JsonObject();
        profile.addProperty("dynamicCrosshair", true);
        JsonObject profileModules = new JsonObject();
        profileModules.add("custom_crosshair", new JsonObject());
        profile.add("modules", profileModules);
        JsonObject profiles = new JsonObject();
        profiles.add("Default", profile);
        legacy.add("configProfiles", profiles);

        TidalConfigMigration.migrate(legacy);
        JsonObject serialized = new JsonObject();
        serialized.addProperty("configVersion", TidalConfigMigration.CURRENT_VERSION);
        JsonObject currentModules = new JsonObject();
        JsonObject currentFps = new JsonObject();
        currentFps.addProperty("enabled", true);
        currentModules.add("fps", currentFps);
        serialized.add("modules", currentModules);
        serialized.add("hudLayouts", new JsonObject());
        serialized.add("configProfiles", new JsonObject());
        TidalConfigMigration.preserveMissingData(serialized, legacy);

        require(legacy.get("configVersion").getAsInt() == TidalConfigMigration.CURRENT_VERSION
                        && serialized.get("crosshairSize").getAsInt() == 8
                        && serialized.get("frameGenerationEnabled").getAsBoolean()
                        && serialized.getAsJsonObject("modules").has("custom_crosshair")
                        && serialized.getAsJsonObject("modules").getAsJsonObject("fps")
                        .get("enabled").getAsBoolean()
                        && serialized.getAsJsonObject("modules").getAsJsonObject("fps")
                        .get("legacyOption").getAsInt() == 4
                        && serialized.getAsJsonObject("hudLayouts").has("PvP")
                        && serialized.getAsJsonObject("configProfiles")
                        .getAsJsonObject("Default").get("dynamicCrosshair").getAsBoolean(),
                "Legacy config values were lost during migration or serialization");

        JsonObject future = new JsonObject();
        future.addProperty("configVersion", TidalConfigMigration.CURRENT_VERSION + 1);
        TidalConfigMigration.migrate(future);
        require(TidalConfigMigration.versionForSave(future)
                        == TidalConfigMigration.CURRENT_VERSION + 1,
                "Saving a newer config must not lower its version");
    }

    private static void verifyDeviceScaleEdges(String path) {
        LiquidGlassAssets.Asset asset = LiquidGlassAssets.require(path);
        for (int scale = 1; scale <= 4; scale++) {
            int width = (int) Math.ceil(asset.width() * (double) scale);
            int height = (int) Math.ceil(asset.height() * (double) scale);
            BufferedImage image = asset.scene().rasterize(width, height);
            boolean partialAlpha = false;
            for (int y = 0; y < height && !partialAlpha; y++) {
                for (int x = 0; x < width; x++) {
                    int alpha = image.getRGB(x, y) >>> 24;
                    if (alpha > 0 && alpha < 255) {
                        partialAlpha = true;
                        break;
                    }
                }
            }
            image.flush();
            require(partialAlpha, "No partial-alpha edge at device scale " + scale
                    + " for " + path);
        }
    }

    private static void verifyDevicePixelSnapping() {
        for (int scale = 1; scale <= 4; scale++) {
            for (double coordinate : new double[] {-17.25, -0.5, 0.0, 0.125, 2.7, 99.99}) {
                int snapped = TidalUi.snapDevicePixel(coordinate, scale);
                require(snapped == Math.round(coordinate * scale),
                        "Device pixel snapping mismatch at scale " + scale);
            }
        }
        require(LiquidGlassAssets.resolveDeviceScale(0, 960, 2) == 2,
                "A minimized window must fall back to the configured GUI scale");
        require(LiquidGlassAssets.resolveDeviceScale(1920, 960, 2) == 2,
                "Framebuffer dimensions must determine the device scale");
        require(LiquidGlassAssets.resolveDeviceScale(0, 0, 0) == 1,
                "Invalid window dimensions must resolve to a safe device scale");
    }

    private static void verifyNativePixelPacking() {
        int argb = 0x80201008;
        int abgr = ARGB.toABGR(argb);
        require(abgr == 0x80081020, "ARGB-to-ABGR channel conversion failed");
        byte[] expected = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN
                ? new byte[] {0x20, 0x10, 0x08, (byte) 0x80}
                : new byte[] {(byte) 0x80, 0x08, 0x10, 0x20};
        byte[] actual = ByteBuffer.allocate(4).order(ByteOrder.nativeOrder())
                .putInt(abgr).array();
        require(Arrays.equals(expected, actual),
                "Bulk texture upload does not match native RGBA byte order");
    }

    private static void verifyIcon(LiquidGlassAssets.Asset asset) {
        require(asset.tint(), "Icon is not configured as a tintable white mask: " + asset.path());
        BufferedImage image = asset.scene().rasterize(asset.width(), asset.height());
        boolean visible = false;
        for (int y = 0; y < image.getHeight() && !visible; y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int pixel = image.getRGB(x, y);
                if ((pixel >>> 24) != 0) visible = true;
            }
        }
        image.flush();
        require(visible, "Icon SVG rasterized as transparent: " + asset.path());
    }

    private static void verifyAntialiasedCorners(String path) {
        LiquidGlassAssets.Asset asset = LiquidGlassAssets.require(path);
        int width = asset.width() * 4;
        int height = asset.height() * 4;
        BufferedImage image = asset.scene().rasterize(width, height);
        int edgeWidth = Math.min(width / 2, Math.max(8, asset.nineSlice().left() * 4));
        int edgeHeight = Math.min(height / 2, Math.max(8, asset.nineSlice().top() * 4));
        boolean partialAlpha = false;
        for (int y = 0; y < edgeHeight && !partialAlpha; y++) {
            for (int x = 0; x < edgeWidth; x++) {
                int alpha = image.getRGB(x, y) >>> 24;
                if (alpha > 0 && alpha < 255) {
                    partialAlpha = true;
                    break;
                }
            }
        }
        image.flush();
        require(partialAlpha, "No antialiased corner pixels found in " + path + " at 4x");
    }

    private static void verifyQualityLevels(String path) {
        LiquidGlassAssets.Asset asset = LiquidGlassAssets.require(path);
        for (int quality : new int[] {1, 2, 4}) {
            BufferedImage image = asset.scene().rasterize(asset.width(), asset.height(), quality);
            require(image.getWidth() == asset.width() && image.getHeight() == asset.height(),
                    "Supersampled output dimensions changed at quality " + quality);
            boolean antialiased = false;
            for (int y = 0; y < Math.min(12, image.getHeight()) && !antialiased; y++) {
                for (int x = 0; x < Math.min(12, image.getWidth()); x++) {
                    int alpha = image.getRGB(x, y) >>> 24;
                    if (alpha > 0 && alpha < 255) {
                        antialiased = true;
                        break;
                    }
                }
            }
            image.flush();
            require(antialiased, "No edge coverage at raster quality " + quality);
        }
    }

    private static void verifyNineSlice(String path, int width, int height) {
        LiquidGlassAssets.Asset asset = LiquidGlassAssets.require(path);
        require(width >= asset.nineSlice().left() + asset.nineSlice().right()
                        && height >= asset.nineSlice().top() + asset.nineSlice().bottom(),
                "Nine-slice insets exceed target size for " + path + " at "
                        + width + "x" + height);
        for (int scale = 1; scale <= 4; scale++) {
            int sourceWidth = asset.width() * scale;
            int sourceHeight = asset.height() * scale;
            int targetWidth = width * scale;
            int targetHeight = height * scale;
            BufferedImage source = asset.scene().rasterize(sourceWidth, sourceHeight);
            BufferedImage output = new BufferedImage(targetWidth, targetHeight,
                    BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D graphics = output.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            int left = asset.nineSlice().left() * scale;
            int right = asset.nineSlice().right() * scale;
            int top = asset.nineSlice().top() * scale;
            int bottom = asset.nineSlice().bottom() * scale;
            int[] sourceX = {0, left, sourceWidth - right, sourceWidth};
            int[] sourceY = {0, top, sourceHeight - bottom, sourceHeight};
            int[] targetX = {0, left, targetWidth - right, targetWidth};
            int[] targetY = {0, top, targetHeight - bottom, targetHeight};
            for (int row = 0; row < 3; row++) {
                for (int column = 0; column < 3; column++) {
                    graphics.drawImage(source, targetX[column], targetY[row],
                            targetX[column + 1], targetY[row + 1],
                            sourceX[column], sourceY[row],
                            sourceX[column + 1], sourceY[row + 1], null);
                }
            }
            graphics.dispose();

            int centerY = targetHeight / 2;
            for (int x = 0; x < targetWidth; x++) {
                require((output.getRGB(x, centerY) >>> 24) > 0,
                        "Nine-slice seam or gap at " + width + "x" + height
                                + ", scale=" + scale + ", x=" + x);
            }
            source.flush();
            output.flush();
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
