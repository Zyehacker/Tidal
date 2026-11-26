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

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Graphine Composer - Scrollable View container helper.
 * Handles viewport clipping and scrollbar rendering with Quiet Utility ergonomics.
 */
public final class GraphineScrollView {
    private GraphineScrollView() {}

    public static void drawScrollbar(GuiGraphicsExtractor graphics, int x, int y, int height,
                                     int totalContentHeight, int currentScroll) {
        if (totalContentHeight <= height) return;

        int trackW = 4;
        graphics.fill(x, y, x + trackW, y + height, 0x20121722);

        float viewRatio = (float) height / totalContentHeight;
        int thumbH = Math.max(16, Math.round(height * viewRatio));
        float maxScroll = totalContentHeight - height;
        float scrollProgress = Math.max(0.0f, Math.min(1.0f, currentScroll / maxScroll));
        int thumbY = y + Math.round((height - thumbH) * scrollProgress);

        graphics.fill(x, thumbY, x + trackW, thumbY + thumbH, 0x60FFFFFF);
    }
}
