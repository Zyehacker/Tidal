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
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * Graphine Composer - Native Glass Search Field.
 * Quiet utility search input with embedded SVG search icon and focus ring.
 */
public final class GraphineSearchField extends EditBox {
    private final int outerX;
    private final int outerY;
    private final int outerWidth;
    private final int outerHeight;
    private String hintText = "Search...";

    public GraphineSearchField(Font font, int x, int y, int width, int height, String placeholder,
                               Consumer<String> onQueryChange) {
        super(font, x + 30, y + (height - font.lineHeight) / 2, Math.max(10, width - 38),
                font.lineHeight + 2, Component.literal(placeholder));
        this.outerX = x;
        this.outerY = y;
        this.outerWidth = width;
        this.outerHeight = height;
        this.hintText = placeholder;
        setBordered(false);
        if (onQueryChange != null) {
            setResponder(onQueryChange);
        }
    }

    public void setHint(String hint) {
        this.hintText = hint;
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                         float delta) {
        // Glass input surface
        boolean focused = isFocused();
        int fillColor = focused ? 0x241E2638 : 0x1A141A28;
        int borderColor = focused ? GraphineTheme.FOCUS_RING : 0x25FFFFFF;

        graphics.fill(outerX, outerY, outerX + outerWidth, outerY + outerHeight, fillColor);
        graphics.fill(outerX, outerY, outerX + outerWidth, outerY + 1, borderColor);
        graphics.fill(outerX, outerY + outerHeight - 1, outerX + outerWidth, outerY + outerHeight, borderColor);
        graphics.fill(outerX, outerY + 1, outerX + 1, outerY + outerHeight - 1, borderColor);
        graphics.fill(outerX + outerWidth - 1, outerY + 1, outerX + outerWidth, outerY + outerHeight - 1, borderColor);

        // Search icon
        int iconSize = 14;
        int iconY = outerY + (outerHeight - iconSize) / 2;
        GraphineIconRegistry.drawIcon(graphics, GraphineIconRegistry.SEARCH, outerX + 8, iconY,
                iconSize, focused ? GraphineTheme.accent() : GraphineTheme.secondary());

        // Placeholder hint when empty
        if (getValue().isEmpty() && !focused) {
            Font font = net.minecraft.client.Minecraft.getInstance().font;
            TidalUi.label(graphics, font, hintText, outerX + 30, getY(), GraphineTheme.muted());
        }

        super.extractWidgetRenderState(graphics, mouseX, mouseY, delta);
    }
}
