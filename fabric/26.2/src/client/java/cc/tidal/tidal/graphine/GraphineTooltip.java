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
 * Graphine Composer - Native Glass Tooltip.
 * Renders contextual hints on hover with subtle glass styling and auto-padding.
 */
public final class GraphineTooltip {
    private GraphineTooltip() {}

    public static void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, String text) {
        if (text == null || text.isBlank()) return;

        Font font = Minecraft.getInstance().font;
        int textW = font.width(text);
        int padX = 8;
        int padY = 5;
        int w = textW + padX * 2;
        int h = font.lineHeight + padY * 2;

        int x = mouseX + 10;
        int y = mouseY + 10;

        // Glass tooltip surface
        graphics.fill(x, y, x + w, y + h, 0xF0121622);
        graphics.fill(x, y, x + w, y + 1, 0x40FFFFFF);
        graphics.fill(x, y + h - 1, x + w, y + h, 0x40FFFFFF);
        graphics.fill(x, y + 1, x + 1, y + h - 1, 0x40FFFFFF);
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, 0x40FFFFFF);

        TidalUi.label(graphics, font, text, x + padX, y + padY, GraphineTheme.primary());
    }
}
