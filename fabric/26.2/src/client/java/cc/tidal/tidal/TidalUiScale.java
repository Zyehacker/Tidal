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

public final class TidalUiScale {
    private static final float DESIGN_WIDTH = 780.0f;
    private static final float DESIGN_HEIGHT = 500.0f;
    private static final float MIN_SCALE = 0.5f;
    private static final float MAX_SCALE = 1.25f;

    private TidalUiScale() {}

    public static float forViewport(int guiWidth, int guiHeight, float preference) {
        float widthScale = Math.max(1.0f, guiWidth - 32.0f) / DESIGN_WIDTH;
        float heightScale = Math.max(1.0f, guiHeight - 32.0f) / DESIGN_HEIGHT;
        float fitScale = Math.min(widthScale, heightScale);
        float preferredScale = Math.max(0.75f, Math.min(MAX_SCALE, preference));
        return Math.max(MIN_SCALE, Math.min(preferredScale, fitScale));
    }
}
