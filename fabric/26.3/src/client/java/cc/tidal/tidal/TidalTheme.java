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
    static final int DEFAULT_ACCENT = 0xFFB2A9D9;
    static final int DEFAULT_ACCENT_HOVER = 0xFFC6BFE8;
    static final int DEFAULT_ACCENT_PRESSED = 0xFF9B91C4;
    static final int LIGHT_ACCENT = 0xFF786D9E;
    static final int SECONDARY_ACCENT = 0xFFC8B2D0;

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
        static final int CONFIRM_DURATION_MILLIS = 3000;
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
                Radius.WINDOW, 0xFF292631, 0.64f, 0.72f, 0.68f, 0.08f, 0.85f, 2.2f);
        static final Surface PANEL = new Surface(
                Radius.PANEL, 0xFF34313D, 0.62f, 0.62f, 0.68f, 0.06f, 0.68f, 1.4f);
        static final Surface INSPECTOR = new Surface(
                Radius.PANEL, 0xFF302D39, 0.86f, 0.78f, 0.82f, 0.11f, 0.92f, 2.8f);
        static final Surface PANEL_INSET = new Surface(
                Radius.PANEL, 0xFF2E2B36, 0.58f, 0.52f, 0.68f, 0.04f, 0.38f, 0.6f);
        static final Surface CONTROL = new Surface(
                Radius.CONTROL, 0xFF35323E, 0.54f, 0.50f, 0.68f, 0.06f, 0.62f, 1.0f);
        static final Surface CONTROL_HOVER = new Surface(
                Radius.CONTROL, 0xFF45414E, 0.68f, 0.52f, 0.82f, 0.095f, 0.78f, 1.4f);
        static final Surface CONTROL_PRESSED = new Surface(
                Radius.CONTROL, 0xFF2E2B36, 0.62f, 0.44f, 0.68f, 0.04f, 0.45f, 0.5f);
        static final Surface SELECTED = new Surface(
                Radius.CONTROL, 0xFF2E2B36, 0.38f, 0.44f, 0.75f, 0.04f, 0.0f, 0.0f);
        static final Surface HUD_GLASS = new Surface(
                Radius.CARD, 0xFF14131B, 0.34f, 0.68f, 0.74f, 0.085f, 0.92f, 1.6f);

        final int radius;
        int tintColor;
        float tintAlpha;
        float blur;
        float borderAlpha;
        float topHighlight;
        float refraction;
        float elevation;

        private Surface(int radius, int tintColor, float tintAlpha, float blur,
                        float borderAlpha, float topHighlight,
                        float refraction, float elevation) {
            this.radius = radius;
            this.tintColor = tintColor;
            this.tintAlpha = tintAlpha;
            this.blur = blur;
            this.borderAlpha = borderAlpha;
            this.topHighlight = topHighlight;
            this.refraction = refraction;
            this.elevation = elevation;
        }

        private void set(int tintColor, float tintAlpha, float blur,
                         float borderAlpha, float topHighlight,
                         float refraction, float elevation) {
            this.tintColor = tintColor;
            this.tintAlpha = tintAlpha;
            this.blur = blur;
            this.borderAlpha = borderAlpha;
            this.topHighlight = topHighlight;
            this.refraction = refraction;
            this.elevation = elevation;
        }

        static Surface forAsset(String path) {
            if (path == null) return null;
            if (path.startsWith("tidal/ui/polyglass_module_card")) return INSPECTOR;
            if (path.equals("tidal/ui/polyglass_window_frame")) return WINDOW;
            if (path.startsWith("surfaces/") || path.equals("components/menu_card")
                    || path.startsWith("components/card_")
                    || path.startsWith("components/panel")
                    || path.startsWith("tidal/ui/polyglass_card")
                    || path.equals("tidal/ui/polyglass_hud_studio_drawer")) {
                return PANEL;
            }
            if (path.contains("selected")) return SELECTED;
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

    static void applyGlassConfig() {
        TidalGlassConfig.Settings config = TidalGlassConfig.settings();
        applyGlassTier(Surface.WINDOW, config.tiers().get("window"), config.rimShine(),
                config.bend());
        applyGlassTier(Surface.PANEL, config.tiers().get("card"), config.rimShine(),
                config.bend());
        applyGlassTier(Surface.INSPECTOR, config.tiers().get("card"), config.rimShine(),
                config.bend());
        applyGlassTier(Surface.PANEL_INSET, config.tiers().get("card"), config.rimShine(),
                config.bend());
        applyGlassTier(Surface.CONTROL, config.tiers().get("control"), config.rimShine(),
                config.bend());
        applyGlassTier(Surface.CONTROL_HOVER, config.tiers().get("control"),
                config.rimShine(), config.bend());
        applyGlassTier(Surface.CONTROL_PRESSED, config.tiers().get("control"),
                config.rimShine(), config.bend());
        applyGlassTier(Surface.SELECTED, config.tiers().get("selected"), config.rimShine(),
                config.bend());
        applyGlassTier(Surface.HUD_GLASS, config.tiers().get("hud"), config.rimShine(),
                config.bend());
    }

    private static void applyGlassTier(Surface surface, TidalGlassConfig.Tier tier,
                                      float rimShine, float bend) {
        surface.set(tier.tintColor(), tier.tintOpacity(), 1.0f, tier.rimAlpha(),
                rimShine, bend, tier.shadowOpacity());
    }

    // Theme values and GUI texture tint colors use Minecraft's ARGB integer format.
    static int BACKGROUND = 0xE0121119;
    static int SURFACE = 0xF0100E17;
    static int ELEVATED = 0xFF1A1823;
    static int INTERACTIVE = 0xFF262331;
    static int HOVER = 0xFF302C3A;
    static int PRIMARY = 0xFFF5F2F8;
    static int SECONDARY = 0xFFF1EEF6;
    static int MUTED = 0xFFE9E5EF;
    static int DISABLED = 0xFF898392;
    static int BORDER = 0x72E1D9EE;
    static int BORDER_ELEVATED = 0xFFFFFFFF;
    static int ACCENT = DEFAULT_ACCENT;
    static int ACCENT_HOVER = DEFAULT_ACCENT_HOVER;
    static int ACCENT_PRESSED = DEFAULT_ACCENT_PRESSED;
    static int ACCENT_FOCUS = DEFAULT_ACCENT_HOVER;
    static int ACCENT_BORDER = 0x80B2A9D9;
    static int ACCENT_SURFACE = 0x21B2A9D9;
    static final int SUCCESS = 0xFF91C4A8;
    static final int WARNING = 0xFFE1C27D;
    static final int ERROR = 0xFFE196A0;
    static boolean light;
    static final Identifier FONT = Identifier.fromNamespaceAndPath("tidal", "ui");
    static final FontDescription FONT_DESCRIPTION = new FontDescription.Resource(FONT);

    private TidalTheme() {}

    static void apply(boolean useLight, int accent) {
        light = useLight;
        BACKGROUND = useLight ? 0xFFF4F1F7 : 0xE0121119;
        SURFACE = useLight ? 0xFFFFFFFF : 0xF0100E17;
        ELEVATED = useLight ? 0xFFFCFAFD : 0xFF1A1823;
        INTERACTIVE = useLight ? 0xFFECE8F1 : 0xFF262331;
        HOVER = useLight ? 0xFFE4DFEA : 0xFF302C3A;
        PRIMARY = useLight ? 0xFF272230 : 0xFFF5F2F8;
        SECONDARY = useLight ? 0xFF37323F : 0xFFF1EEF6;
        MUTED = useLight ? 0xFF46404F : 0xFFE9E5EF;
        DISABLED = useLight ? 0xFF8A8494 : 0xFF898392;
        BORDER = useLight ? 0xFFCEC7D8 : 0x72E1D9EE;
        BORDER_ELEVATED = useLight ? 0xFF354254 : 0xFFFFFFFF;
        ACCENT = useLight && accent == DEFAULT_ACCENT ? LIGHT_ACCENT : accent;
        ACCENT_HOVER = ACCENT == DEFAULT_ACCENT ? DEFAULT_ACCENT_HOVER
                : mix(ACCENT, 0xFFFFFFFF, useLight ? 0.12f : 0.16f);
        ACCENT_PRESSED = ACCENT == DEFAULT_ACCENT ? DEFAULT_ACCENT_PRESSED
                : mix(ACCENT, 0xFF000000, 0.12f);
        ACCENT_FOCUS = mix(ACCENT, 0xFFFFFFFF, useLight ? 0.08f : 0.18f);
        ACCENT_BORDER = withAlpha(ACCENT, useLight ? 0.58f : 0.50f);
        ACCENT_SURFACE = withAlpha(ACCENT, useLight ? 0.10f : 0.13f);
        Surface.WINDOW.set(useLight ? 0xFFFAF8FC : 0xFF292631,
                useLight ? 0.82f : 0.64f, useLight ? 0.72f : 0.72f,
                useLight ? 0.84f : 0.68f, useLight ? 0.14f : 0.08f,
                0.85f, 2.2f);
        Surface.PANEL.set(useLight ? 0xFFFCFAFD : 0xFF34313D,
                useLight ? 0.86f : 0.62f, useLight ? 0.60f : 0.62f,
                useLight ? 0.84f : 0.68f, useLight ? 0.12f : 0.06f,
                0.68f, 1.4f);
        Surface.INSPECTOR.set(useLight ? 0xFFFBF9FE : 0xFF302D39,
                useLight ? 0.94f : 0.86f, useLight ? 0.76f : 0.78f,
                useLight ? 0.88f : 0.82f, useLight ? 0.14f : 0.11f,
                0.92f, 2.8f);
        Surface.PANEL_INSET.set(useLight ? 0xFFF3EFF7 : 0xFF2E2B36,
                useLight ? 0.82f : 0.58f, useLight ? 0.50f : 0.52f,
                useLight ? 0.84f : 0.68f, useLight ? 0.10f : 0.04f,
                0.38f, 0.6f);
        Surface.CONTROL.set(useLight ? 0xFFF2EEF6 : 0xFF35323E,
                useLight ? 0.82f : 0.54f, 0.50f,
                useLight ? 0.84f : 0.68f, useLight ? 0.11f : 0.06f,
                0.62f, 1.0f);
        Surface.CONTROL_HOVER.set(useLight ? 0xFFEAE5F0 : 0xFF45414E,
                useLight ? 0.84f : 0.68f, 0.52f,
                useLight ? 0.90f : 0.82f, useLight ? 0.14f : 0.095f,
                0.78f, 1.4f);
        Surface.CONTROL_PRESSED.set(useLight ? 0xFFE3DDEB : 0xFF2E2B36,
                useLight ? 0.80f : 0.62f, 0.44f,
                useLight ? 0.84f : 0.68f, useLight ? 0.08f : 0.04f,
                0.45f, 0.5f);
        Surface.HUD_GLASS.set(useLight ? 0xFFF8F6FB : 0xFF14131B,
                useLight ? 0.54f : 0.34f, useLight ? 0.64f : 0.68f,
                useLight ? 0.84f : 0.74f, useLight ? 0.14f : 0.085f,
                0.92f, 1.6f);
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

    private static int withAlpha(int color, float opacity) {
        int alpha = Math.round(Math.max(0.0f, Math.min(1.0f, opacity)) * 255.0f);
        return alpha << 24 | color & 0x00FFFFFF;
    }
}
