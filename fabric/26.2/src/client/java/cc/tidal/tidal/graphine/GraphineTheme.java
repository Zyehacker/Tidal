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

import cc.tidal.tidal.TidalTheme;

/**
 * Graphine Composer - Theme & Design Tokens.
 * Embodies the "Quiet Utility" design direction with restrained `#2B52FB` accent,
 * controlled contrast, subtle translucent surfaces, and smooth motion curves.
 */
public final class GraphineTheme {
    // Quiet Utility Accent Palette
    public static final int ACCENT = 0xFF2B52FB;
    public static final int ACCENT_HOVER = 0xFF3D66FF;
    public static final int ACCENT_PRESSED = 0xFF1F40D6;
    public static final int ON_ACCENT = 0xFFFFFFFF;
    public static final int FOCUS_RING = 0xFF2B52FB;

    // Neutral Surfaces
    public static final int BACKGROUND = 0xFF141417;
    public static final int SURFACE = 0xFF1D1F24;
    public static final int SURFACE_RAISED = 0xFF25272E;
    public static final int SURFACE_OVERLAY = 0xFF2C2F37;
    public static final int GLASS_TINT = 0x180B1226;
    public static final int GLASS_TINT_HOVER = 0x24182238;
    public static final int GLASS_TINT_PRESSED = 0x20121B30;

    // Typography & Content
    public static final int TEXT_PRIMARY = 0xFFF2F3F5;
    public static final int TEXT_SECONDARY = 0xFF9A9DA6;
    public static final int TEXT_MUTED = 0xFF626670;
    public static final int TEXT_DISABLED = 0xFF4A4E58;

    // Borders & Dividers
    public static final int BORDER_SUBTLE = 0x20FFFFFF;
    public static final int BORDER_MEDIUM = 0x35FFFFFF;
    public static final int BORDER_STRONG = 0x50FFFFFF;

    // Status Signals
    public static final int STATUS_SUCCESS = 0xFF42C98A;
    public static final int STATUS_WARNING = 0xFFFFB547;
    public static final int STATUS_DANGER = 0xFFFF5C66;

    // Metrics (in logical pixels)
    public static final int RADIUS_CONTROL = 6;
    public static final int RADIUS_CARD = 10;
    public static final int RADIUS_PANEL = 14;
    public static final int RADIUS_WINDOW = 16;
    public static final int CONTROL_HEIGHT = 26;

    private GraphineTheme() {}

    public static int primary() {
        return TidalTheme.PRIMARY != 0 ? TidalTheme.PRIMARY : TEXT_PRIMARY;
    }

    public static int secondary() {
        return TidalTheme.SECONDARY != 0 ? TidalTheme.SECONDARY : TEXT_SECONDARY;
    }

    public static int muted() {
        return TidalTheme.MUTED != 0 ? TidalTheme.MUTED : TEXT_MUTED;
    }

    public static int accent() {
        return ACCENT;
    }

    public static int accentHover() {
        return ACCENT_HOVER;
    }

    public static int accentPressed() {
        return ACCENT_PRESSED;
    }

    public static int background() {
        return TidalTheme.BACKGROUND != 0 ? TidalTheme.BACKGROUND : BACKGROUND;
    }

    public static int surface() {
        return TidalTheme.SURFACE != 0 ? TidalTheme.SURFACE : SURFACE;
    }

    public static int border() {
        return BORDER_SUBTLE;
    }

    public static int borderStrong() {
        return BORDER_STRONG;
    }

    public static int statusSuccess() {
        return STATUS_SUCCESS;
    }

    public static int statusWarning() {
        return STATUS_WARNING;
    }

    public static int statusDanger() {
        return STATUS_DANGER;
    }
}
