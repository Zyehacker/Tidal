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
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Graphine Composer - Native Glass Material System.
 * Composes translucent SVG surfaces over Minecraft's native menu background blur.
 */
public final class GraphineSurface {
    private static final String CARD_PATH = "tidal/ui/polyglass_card";
    private static final String CARD_HOVER_PATH = "tidal/ui/polyglass_card_hover";
    private static final String MODULE_CARD_PATH = "tidal/ui/polyglass_module_card";
    private static final String MODULE_CARD_HOVER_PATH = "tidal/ui/polyglass_module_card_hover";
    private static final String WINDOW_FRAME_PATH = "tidal/ui/polyglass_window_frame";

    private GraphineSurface() {}

    public enum SurfaceType {
        WINDOW,
        CARD,
        MODULE_CARD,
        NAVIGATION,
        CONTROL,
        PRIMARY,
        DANGER,
        BRAND_CARD,
        TITLE_BUTTON,
        TITLE_ICON_BUTTON,
        POPOVER,
        TOOLTIP,
        HUD_DRAWER,
        STANDARD,
        ELEVATED
    }

    public enum SurfaceState {
        NORMAL,
        HOVERED,
        PRESSED,
        SELECTED,
        FOCUSED,
        DISABLED
    }

    public static void draw(GuiGraphicsExtractor graphics, SurfaceType type, SurfaceState state,
                            int x, int y, int width, int height) {
        draw(graphics, type, state, GraphineComposer.Material.IDENTITY,
                x, y, width, height);
    }

    public static void draw(GuiGraphicsExtractor graphics, SurfaceType type, SurfaceState state,
                            GraphineComposer.Material material,
                            int x, int y, int width, int height) {
        draw(graphics, type, state, material, x, y, width, height,
                state == SurfaceState.HOVERED ? 1.0f : 0.0f,
                state == SurfaceState.PRESSED ? 1.0f : 0.0f);
    }

    public static void draw(GuiGraphicsExtractor graphics, SurfaceType type, SurfaceState state,
                            GraphineComposer.Material material,
                            int x, int y, int width, int height,
                            float hoverProgress, float pressProgress) {
        if (width <= 0 || height <= 0) return;
        String path = CARD_PATH;
        String componentId = "standard";
        switch (type) {
            case WINDOW -> {
                path = WINDOW_FRAME_PATH;
                componentId = "main-window";
            }
            case MODULE_CARD -> {
                path = state == SurfaceState.SELECTED || state == SurfaceState.HOVERED
                        || state == SurfaceState.PRESSED
                        ? MODULE_CARD_HOVER_PATH : MODULE_CARD_PATH;
                componentId = "module-card";
            }
            case NAVIGATION -> {
                path = state == SurfaceState.SELECTED || state == SurfaceState.HOVERED
                        ? CARD_HOVER_PATH : CARD_PATH;
                componentId = "sidebar-item";
            }
            case POPOVER, TOOLTIP -> {
                path = "tidal/ui/polyglass_card";
                componentId = type == SurfaceType.TOOLTIP ? "tooltip" : "popover";
            }
            case HUD_DRAWER -> {
                path = "tidal/ui/polyglass_hud_studio_drawer";
                componentId = "hud-inspector-drawer";
            }
            case CONTROL -> {
                path = state == SurfaceState.HOVERED || state == SurfaceState.PRESSED
                        || state == SurfaceState.SELECTED
                        ? CARD_HOVER_PATH : CARD_PATH;
                componentId = "pill-control";
            }
            case PRIMARY -> {
                path = state == SurfaceState.HOVERED
                        ? "tidal/ui/button_primary_hover"
                        : state == SurfaceState.PRESSED
                                ? "tidal/ui/button_primary_pressed"
                                : "tidal/ui/button_primary";
                componentId = "pill-control";
            }
            case DANGER -> {
                path = state == SurfaceState.HOVERED
                        ? "tidal/ui/polyglass_card_hover" : "tidal/ui/polyglass_card";
                componentId = "pill-control";
            }
            case BRAND_CARD -> {
                path = "components/menu_card";
                componentId = "brand-card";
            }
            case TITLE_BUTTON -> {
                path = state == SurfaceState.HOVERED
                        ? "components/menu_button_hover"
                        : "components/menu_button";
                componentId = "title-button";
            }
            case TITLE_ICON_BUTTON -> {
                path = state == SurfaceState.HOVERED
                        ? "components/menu_icon_button_hover"
                        : "components/menu_icon_button";
                componentId = "title-icon-button";
            }
            case ELEVATED -> {
                path = CARD_HOVER_PATH;
                componentId = "elevated";
            }
            case STANDARD -> {
                path = CARD_PATH;
                componentId = "standard";
            }
        }
        int alpha = state == SurfaceState.DISABLED ? 150 : 255;
        TidalUi.drawAsset(graphics, path, x, y, width, height,
                TidalUi.withAlpha(0xFFFFFFFF, alpha), componentId,
                state == SurfaceState.SELECTED, state == SurfaceState.HOVERED,
                state == SurfaceState.PRESSED, material, hoverProgress, pressProgress);
    }

    /**
     * Renders a primary glass card surface.
     */
    public static void glassCard(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        glassCard(graphics, x, y, width, height, false);
    }

    /**
     * Renders a primary glass card surface with hover state.
     */
    public static void glassCard(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                                 boolean hovered) {
        String path = hovered ? CARD_HOVER_PATH : CARD_PATH;
        TidalUi.drawAsset(graphics, path, x, y, width, height);
    }

    /**
     * Renders a glass panel (e.g. for drawers, sidebars, settings areas).
     */
    public static void glassPanel(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        TidalUi.drawAsset(graphics, CARD_PATH, x, y, width, height);
    }

    /**
     * Renders the main top-level window frame.
     */
    public static void windowFrame(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        TidalUi.drawAsset(graphics, WINDOW_FRAME_PATH, x, y, width, height);
    }

    /**
     * Renders a module card surface with interactive states.
     */
    public static void moduleCard(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                                  boolean selected, boolean hovered, boolean pressed) {
        String path = (hovered || selected) ? MODULE_CARD_HOVER_PATH : MODULE_CARD_PATH;
        TidalUi.drawAsset(graphics, path, x, y, width, height);
    }

    /**
     * Renders a custom glass surface or fallback.
     */
    public static void glassSurface(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                                    int tint) {
        if (width <= 0 || height <= 0) return;
        // TidalUi draws the SVG over Minecraft's shared native menu blur.
        TidalUi.drawAsset(graphics, "tidal/ui/polyglass_card", x, y, width, height,
                tint, "graphine-glass-surface", false, false, false);
    }

    public static void surface(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                               boolean nested, boolean hovered, boolean pressed) {
        if (width <= 0 || height <= 0) return;
        String path = pressed || hovered
                ? CARD_HOVER_PATH : nested ? MODULE_CARD_PATH : CARD_PATH;
        TidalUi.drawAsset(graphics, path, x, y, width, height,
                0xFFFFFFFF, "graphine-" + (nested ? "nested" : "surface"),
                false, hovered, pressed);
    }

    public static void highlightSelection(GuiGraphicsExtractor graphics,
                                          int x, int y, int width, int height) {
        TidalUi.drawAsset(graphics, "tidal/ui/polyglass_card_hover", x, y, width, height,
                TidalUi.withAlpha(GraphineTheme.ACCENT, 48));
    }
}
