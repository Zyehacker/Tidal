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
import net.minecraft.client.gui.components.AbstractWidget;

/**
 * Graphine Composer - Settings Section Header.
 * Minimalist, Quiet Utility section divider and header label.
 */
public final class GraphineSettingsSection {
    private GraphineSettingsSection() {}

    public static void draw(GuiGraphicsExtractor graphics, int x, int y, int width, String title) {
        Font font = Minecraft.getInstance().font;
        TidalUi.label(graphics, font, title.toUpperCase(), x, y, GraphineTheme.accent());
    }
}
