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
        static final int WINDOW = 14;
        static final int PANEL = 8;
        static final int CARD = 8;
        static final int CONTROL = 6;
        static final int PILL = 6;
        static final int TOGGLE = 999;

        private Radius() {}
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
        static final int MENU_DURATION_MILLIS = 210;

        private Motion() {}
    }

    static final class Glass {
        static final int SURFACE_OPACITY = 224;
        static final int SIDEBAR_OPACITY = 240;
        static final int OVERLAY_OPACITY = 235;
        static final int SHADOW_OPACITY = 72;
        static final int BLUR_RADIUS = 8;

        private Glass() {}
    }

    enum Surface {
        PANEL, PANEL_INSET, CONTROL
    }

    // Theme values and GUI texture tint colors use Minecraft's ARGB integer format.
    static int BACKGROUND = 0xE01B1922;
    static int SURFACE = 0xF01B1922;
    static int ELEVATED = 0xFF292631;
    static int INTERACTIVE = 0xFF35323E;
    static int HOVER = 0xFF45414E;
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
        BACKGROUND = useLight ? 0xFFF4F1F7 : 0xE01B1922;
        SURFACE = useLight ? 0xFFFFFFFF : 0xF01B1922;
        ELEVATED = useLight ? 0xFFFCFAFD : 0xFF292631;
        INTERACTIVE = useLight ? 0xFFECE8F1 : 0xFF35323E;
        HOVER = useLight ? 0xFFE4DFEA : 0xFF45414E;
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
