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

import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.FontDescription;

final class TidalTheme {
    static final int DEFAULT_ACCENT = 0xFFFFFFFF;
    static final int DEFAULT_ACCENT_HOVER = 0xFFFFFFFF;
    static final int DEFAULT_ACCENT_PRESSED = 0xFFE8E8E8;

    static final class Spacing {
        static final int XS = 4;
        static final int SM = 8;
        static final int MD = 12;
        static final int LG = 16;
        static final int XL = 24;
        static final int XXL = 32;

        private Spacing() {}
    }

    static final class Radius {
        static final int WINDOW = 20;
        static final int PANEL = 14;
        static final int CARD = 12;
        static final int CONTROL = 8;
        static final int TOGGLE = 999;

        private Radius() {}
    }

    static final class TypeScale {
        static final float TITLE = 1.6f;
        static final float SECTION = 1.3f;
        static final float BODY = 1.0f;
        static final float CAPTION = 0.9f;

        private TypeScale() {}
    }

    static final class Contrast {
        static final float TEXT_MINIMUM = 4.5f;
        static final float BORDER_MINIMUM = 3.0f;

        private Contrast() {}
    }

    static final class Elevation {
        static final int NONE = 0;
        static final int RAISED = 1;
        static final int OVERLAY = 2;
        static final int MODAL = 3;

        private Elevation() {}
    }

    static final class Motion {
        static final float HOVER_STIFFNESS = 220.0f;
        static final float CONTROL_STIFFNESS = 260.0f;
        static final float PANEL_STIFFNESS = 190.0f;
        static final float SPRING_DAMPING = 0.82f;
        static final int HOVER_DURATION_MILLIS = 140;
        static final int TAB_DURATION_MILLIS = 180;
        static final int PANEL_OPEN_DURATION_MILLIS = 220;
        static final int PANEL_CLOSE_DURATION_MILLIS = 150;
        static final int STAGGER_TOTAL_MILLIS = 80;
        static final int MENU_DURATION_MILLIS = 210;

        private Motion() {}
    }

    static final class Glass {
        static final int SURFACE_OPACITY = 224;
        static final int SIDEBAR_OPACITY = 240;
        static final int OVERLAY_OPACITY = 235;
        static final int SHADOW_OPACITY = 72;
        static final int BLUR_RADIUS = 8;
        static final float BLUR_RADIUS_REFERENCE_HEIGHT = 1080.0f;
        static final int BACKDROP_DIM_ALPHA = 0x60;
        static final float BACKDROP_DIM_PERCENT = BACKDROP_DIM_ALPHA * 100.0f / 255.0f;

        private Glass() {}
    }

    static final class Surface {
        static final Surface WINDOW = new Surface(
                Radius.WINDOW, 0xFF101114, 0.60f, 0.72f, 0.14f, 0.035f);
        static final Surface PANEL = new Surface(
                Radius.PANEL, 0xFF1C1D20, 0.60f, 0.68f, 0.14f, 0.025f);
        static final Surface PANEL_INSET = new Surface(
                Radius.PANEL, 0xFF17191D, 0.60f, 0.62f, 0.14f, 0.02f);
        static final Surface CONTROL = new Surface(
                Radius.CONTROL, 0xFF232427, 0.60f, 0.56f, 0.16f, 0.02f);
        static final Surface CONTROL_HOVER = new Surface(
                Radius.CONTROL, 0xFF2D2E30, 0.60f, 0.56f, 0.16f, 0.02f);
        static final Surface CONTROL_PRESSED = new Surface(
                Radius.CONTROL, 0xFF1E1F22, 0.60f, 0.56f, 0.16f, 0.015f);
        static final Surface TAB_ACTIVE = new Surface(
                Radius.CONTROL, 0xFF303236, 0.68f, 0.48f, 0.0f, 0.0f);

        final int radius;
        int tintColor;
        float tintAlpha;
        float blur;
        float borderAlpha;
        float topHighlight;

        private Surface(int radius, int tintColor, float tintAlpha, float blur,
                        float borderAlpha, float topHighlight) {
            this.radius = radius;
            this.tintColor = tintColor;
            this.tintAlpha = tintAlpha;
            this.blur = blur;
            this.borderAlpha = borderAlpha;
            this.topHighlight = topHighlight;
        }

        private void set(int tintColor, float tintAlpha, float blur,
                         float borderAlpha, float topHighlight) {
            this.tintColor = tintColor;
            this.tintAlpha = tintAlpha;
            this.blur = blur;
            this.borderAlpha = borderAlpha;
            this.topHighlight = topHighlight;
        }

        static Surface forAsset(String path) {
            if (path == null) return null;
            if (path.equals("tidal/ui/polyglass_window_frame")) return WINDOW;
            if (path.equals("components/tab_active")
                    || path.equals("tidal/ui/nav_pill_active")) return TAB_ACTIVE;
            if (path.startsWith("surfaces/") || path.equals("components/menu_card")
                    || path.startsWith("components/card_")
                    || path.startsWith("components/panel")
                    || path.startsWith("tidal/ui/polyglass_card")
                    || path.startsWith("tidal/ui/polyglass_module_card")
                    || path.equals("tidal/ui/polyglass_hud_studio_drawer")) {
                return PANEL;
            }
            if (path.endsWith("_pressed") || path.endsWith("-pressed")) {
                return CONTROL_PRESSED;
            }
            if (path.endsWith("_hover") || path.endsWith("-hover")) {
                return CONTROL_HOVER;
            }
            if (path.startsWith("inputs/") || path.startsWith("buttons/")
                    || path.startsWith("components/button_")
                    || path.startsWith("components/icon_button")
                    || path.startsWith("tidal/ui/button_")) {
                return CONTROL;
            }
            return null;
        }
    }

    // Theme values and GUI texture tint colors use Minecraft's ARGB integer format.
    static int BACKGROUND = 0xE011141C;
    static int SURFACE = 0xF00B0D12;
    static int ELEVATED = 0xFF181B24;
    static int INTERACTIVE = 0xFF232836;
    static int HOVER = 0xFF1E222E;
    static int PRIMARY = 0xF2FFFFFF;
    static int SECONDARY = 0xA6FFFFFF;
    static int MUTED = 0x80FFFFFF;
    static int DISABLED = 0x66FFFFFF;
    static int BORDER = 0x14FFFFFF;
    static int BORDER_ELEVATED = 0x24FFFFFF;
    static int ACCENT = DEFAULT_ACCENT;
    static int ACCENT_HOVER = DEFAULT_ACCENT_HOVER;
    static int ACCENT_PRESSED = DEFAULT_ACCENT_PRESSED;
    static final int SUCCESS = 0xFF22C55E;
    static final int WARNING = 0xFFF59E0B;
    static final int ERROR = 0xFFEF4444;
    static boolean light;
    static final Identifier FONT = Identifier.fromNamespaceAndPath("tidal", "ui");
    static final FontDescription FONT_DESCRIPTION = new FontDescription.Resource(FONT);

    private TidalTheme() {}

    static void apply(boolean useLight, int accent) {
        light = useLight;
        BACKGROUND = useLight ? 0xFFF2F5F9 : 0xE011141C;
        SURFACE = useLight ? 0xFFFFFFFF : 0xF00B0D12;
        ELEVATED = useLight ? 0xFFF8FAFC : 0xFF181B24;
        INTERACTIVE = useLight ? 0xFFE9EEF5 : 0xFF232836;
        HOVER = useLight ? 0xFFDEE6F0 : 0xFF1E222E;
        PRIMARY = useLight ? 0xFF17202D : 0xF2FFFFFF;
        SECONDARY = useLight ? 0xFF465466 : 0xA6FFFFFF;
        MUTED = useLight ? 0xFF657387 : 0x80FFFFFF;
        DISABLED = useLight ? 0xFF9AA5B4 : 0x66FFFFFF;
        BORDER = useLight ? 0xFFD5DDE8 : 0x29FFFFFF;
        BORDER_ELEVATED = useLight ? 0xFFB8C4D3 : 0x40FFFFFF;
        ACCENT = useLight && accent == DEFAULT_ACCENT ? 0xFF3478D4
                : useLight ? accent : DEFAULT_ACCENT;
        ACCENT_HOVER = ACCENT == DEFAULT_ACCENT ? DEFAULT_ACCENT_HOVER
                : mix(ACCENT, 0xFFFFFFFF, useLight ? 0.12f : 0.16f);
        ACCENT_PRESSED = ACCENT == DEFAULT_ACCENT ? DEFAULT_ACCENT_PRESSED
                : mix(ACCENT, 0xFF000000, 0.12f);
        Surface.WINDOW.set(useLight ? 0xFFF7FAFE : 0xFF101114,
                useLight ? 0.84f : 0.60f, useLight ? 0.92f : 0.72f,
                useLight ? 0.28f : 0.14f, useLight ? 0.16f : 0.035f);
        Surface.PANEL.set(useLight ? 0xFFFFFFFF : 0xFF1C1D20,
                useLight ? 0.9f : 0.60f, useLight ? 0.76f : 0.68f,
                useLight ? 0.3f : 0.14f, useLight ? 0.16f : 0.025f);
        Surface.PANEL_INSET.set(useLight ? 0xFFF3F6FA : 0xFF17191D,
                useLight ? 0.88f : 0.60f, useLight ? 0.66f : 0.62f,
                useLight ? 0.28f : 0.14f, useLight ? 0.14f : 0.02f);
        Surface.CONTROL.set(useLight ? 0xFFF3F6FA : 0xFF232427,
                useLight ? 0.86f : 0.60f, 0.56f,
                useLight ? 0.28f : 0.16f, useLight ? 0.12f : 0.02f);
        Surface.CONTROL_HOVER.set(useLight ? 0xFFE9EEF5 : 0xFF2D2E30,
                useLight ? 0.88f : 0.60f, 0.56f,
                useLight ? 0.28f : 0.16f, useLight ? 0.12f : 0.02f);
        Surface.CONTROL_PRESSED.set(useLight ? 0xFFE1E7EF : 0xFF1E1F22,
                useLight ? 0.84f : 0.60f, 0.56f,
                useLight ? 0.28f : 0.16f, useLight ? 0.1f : 0.015f);
        int tabColor = mix(useLight ? 0xFFF8FAFC : 0xFF101114, ACCENT,
                useLight ? 0.1f : 0.18f);
        Surface.TAB_ACTIVE.set(tabColor, useLight ? 0.84f : 0.68f,
                0.48f, 0.0f, 0.0f);
        TidalUi.applyThemePalette();
    }

    private static int mix(int first, int second, float amount) {
        int red = Math.round(((first >>> 16) & 255) * (1 - amount)
                + ((second >>> 16) & 255) * amount);
        int green = Math.round(((first >>> 8) & 255) * (1 - amount)
                + ((second >>> 8) & 255) * amount);
        int blue = Math.round((first & 255) * (1 - amount) + (second & 255) * amount);
        return 0xFF000000 | red << 16 | green << 8 | blue;
    }
}
