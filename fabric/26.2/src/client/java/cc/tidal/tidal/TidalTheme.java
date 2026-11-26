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

public final class TidalTheme {
    public static final int DEFAULT_ACCENT = 0xFF2B52FB;
    public static final int DEFAULT_ACCENT_HOVER = 0xFF3B60FF;
    public static final int DEFAULT_ACCENT_PRESSED = 0xFF2243D6;

    public static final class Spacing {
        public static final int XS = 4;
        public static final int SM = 8;
        public static final int MD = 12;
        public static final int LG = 16;
        public static final int XL = 24;
        public static final int XXL = 32;

        private Spacing() {}
    }

    public static final class Radius {
        public static final int WINDOW = 22;
        public static final int PANEL = 16;
        public static final int CARD = 16;
        public static final int CONTROL = 10;
        public static final int PILL = 999;
        public static final int TOGGLE = 999;

        private Radius() {}
    }

    public static final class Elevation {
        public static final int NONE = 0;
        public static final int RAISED = 1;
        public static final int OVERLAY = 2;
        public static final int MODAL = 3;

        private Elevation() {}
    }

    public static final class Motion {
        public static final float HOVER_STIFFNESS = 220.0f;
        public static final float CONTROL_STIFFNESS = 260.0f;
        public static final float PANEL_STIFFNESS = 190.0f;
        public static final float SPRING_DAMPING = 0.82f;
        public static final int MENU_DURATION_MILLIS = 210;

        private Motion() {}
    }

    public static final class Glass {
        public static final int SURFACE_OPACITY = 224;
        public static final int SIDEBAR_OPACITY = 240;
        public static final int OVERLAY_OPACITY = 235;
        public static final int SHADOW_OPACITY = 72;
        public static final int BLUR_RADIUS = 20;

        private Glass() {}
    }

    // Theme values and GUI texture tint colors use Minecraft's ARGB integer format.
    public static int BACKGROUND = 0xE011141C;
    public static int SURFACE = 0xF00B0D12;
    public static int ELEVATED = 0xFF181B24;
    public static int INTERACTIVE = 0xFF232836;
    public static int HOVER = 0xFF1E222E;
    public static int PRIMARY = 0xFFF3F5F8;
    public static int SECONDARY = 0xFFADB6C5;
    public static int LABEL = 0xE0AEB7C6;
    public static int MUTED = 0xFF7F8999;
    public static int DISABLED = 0xFF7F8999;
    public static int BORDER = 0x14FFFFFF;
    public static int BORDER_ELEVATED = 0x24FFFFFF;
    public static int ACCENT = DEFAULT_ACCENT;
    public static int ACCENT_HOVER = DEFAULT_ACCENT_HOVER;
    public static int ACCENT_PRESSED = DEFAULT_ACCENT_PRESSED;
    public static final int SUCCESS = 0xFF22C55E;
    public static final int WARNING = 0xFFF59E0B;
    public static final int ERROR = 0xFFEF4444;
    public static boolean light;
    public static final Identifier FONT = Identifier.fromNamespaceAndPath("tidal", "ui");
    public static final FontDescription FONT_DESCRIPTION = new FontDescription.Resource(FONT);

    private TidalTheme() {}

    static void apply(boolean useLight, int accent) {
        light = useLight;
        BACKGROUND = useLight ? 0xFFF2F5F9 : 0xE011141C;
        SURFACE = useLight ? 0xFFFFFFFF : 0xF00B0D12;
        ELEVATED = useLight ? 0xFFF8FAFC : 0xFF181B24;
        INTERACTIVE = useLight ? 0xFFE9EEF5 : 0xFF232836;
        HOVER = useLight ? 0xFFDEE6F0 : 0xFF1E222E;
        PRIMARY = useLight ? 0xFF17202D : 0xFFF3F5F8;
        SECONDARY = useLight ? 0xFF465466 : 0xFFADB6C5;
        MUTED = useLight ? 0xFF657387 : 0xFF7F8999;
        DISABLED = useLight ? 0xFF9AA5B4 : 0xFF7F8999;
        BORDER = useLight ? 0xFFD5DDE8 : 0x14FFFFFF;
        BORDER_ELEVATED = useLight ? 0xFFB8C4D3 : 0x24FFFFFF;
        ACCENT = accent;
        ACCENT_HOVER = accent == DEFAULT_ACCENT ? DEFAULT_ACCENT_HOVER
                : mix(accent, 0xFFFFFFFF, useLight ? 0.12f : 0.16f);
        ACCENT_PRESSED = accent == DEFAULT_ACCENT ? DEFAULT_ACCENT_PRESSED
                : mix(accent, 0xFF000000, 0.12f);
        TidalGlassFrostConfig.reloadForThemeChange();
        TidalUi.applyThemePalette();
    }

    static void applyGlassTypography(TidalGlassFrostConfig.Typography typography) {
        PRIMARY = 0xFF000000 | typography.primary();
        SECONDARY = Math.round(typography.secondaryAlpha() * 255.0f) << 24
                | typography.secondary() & 0x00FFFFFF;
        LABEL = Math.round(typography.labelAlpha() * 255.0f) << 24
                | typography.secondary() & 0x00FFFFFF;
        DISABLED = Math.round(typography.disabledAlpha() * 255.0f) << 24
                | DISABLED & 0x00FFFFFF;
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
