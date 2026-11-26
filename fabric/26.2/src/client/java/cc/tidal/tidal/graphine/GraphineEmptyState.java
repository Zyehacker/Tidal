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

import cc.tidal.tidal.TidalUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Graphine Composer - Empty State Component.
 * Minimalist, uncluttered state view with icon, title, description, and optional action.
 */
public final class GraphineEmptyState {
    private GraphineEmptyState() {}

    public static void draw(GuiGraphicsExtractor graphics, int centerX, int centerY,
                            String title, String description, String iconKey) {
        Font font = Minecraft.getInstance().font;
        int y = centerY - 32;

        if (iconKey != null && !iconKey.isBlank()) {
            int iconSize = 28;
            GraphineIconRegistry.drawIcon(graphics, iconKey, centerX - iconSize / 2, y,
                    iconSize, GraphineTheme.muted());
            y += iconSize + 12;
        }

        int titleW = font.width(title);
        TidalUi.label(graphics, font, title, centerX - titleW / 2, y, GraphineTheme.primary());
        y += font.lineHeight + 4;

        if (description != null && !description.isBlank()) {
            int descW = font.width(description);
            TidalUi.label(graphics, font, description, centerX - descW / 2, y, GraphineTheme.secondary());
        }
    }
}
