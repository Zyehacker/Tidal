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
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Graphine Composer - Interactive Glass Card.
 * Displays title, subtitle/status, an optional SVG icon, and handles click interactions.
 */
public final class GraphineGlassCard extends AbstractWidget {
    private final String title;
    private final String subtitle;
    private final String iconKey;
    private final Runnable onClick;

    public GraphineGlassCard(int x, int y, int width, int height, String title,
                             String subtitle, String iconKey, Runnable onClick) {
        super(x, y, width, height, Component.literal(title));
        this.title = title;
        this.subtitle = subtitle;
        this.iconKey = iconKey;
        this.onClick = onClick;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                            float delta) {
        boolean hovered = isHovered();
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();

        // Render glass surface
        GraphineSurface.glassCard(graphics, x, y, w, h, hovered);

        int contentX = x + 12;
        if (iconKey != null && !iconKey.isBlank()) {
            int iconSize = 20;
            int iconY = y + (h - iconSize) / 2;
            GraphineIconRegistry.drawIcon(graphics, iconKey, contentX, iconY, iconSize,
                    GraphineTheme.primary());
            contentX += iconSize + 10;
        }

        var font = Minecraft.getInstance().font;
        int titleY = subtitle != null && !subtitle.isBlank() ? y + 10 : y + (h - 8) / 2;
        TidalUi.label(graphics, font, title, contentX, titleY, GraphineTheme.primary());

        if (subtitle != null && !subtitle.isBlank()) {
            TidalUi.label(graphics, font, subtitle, contentX, y + 26, GraphineTheme.secondary());
        }
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        TidalUi.playClick();
        if (onClick != null) {
            onClick.run();
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
        defaultButtonNarrationText(narrationElementOutput);
    }
}
