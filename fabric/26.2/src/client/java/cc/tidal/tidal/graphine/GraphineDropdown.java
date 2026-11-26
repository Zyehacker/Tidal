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

import java.util.List;
import java.util.function.Consumer;

/**
 * Graphine Composer - Native Glass Dropdown Selector.
 * Displays current selection and expands an options menu on click.
 */
public final class GraphineDropdown<T> extends AbstractWidget {
    private final List<T> options;
    private int selectedIndex;
    private final Consumer<T> onSelect;
    private boolean expanded;

    public GraphineDropdown(int x, int y, int width, int height, List<T> options,
                            int initialIndex, Consumer<T> onSelect) {
        super(x, y, width, height, Component.literal("Dropdown"));
        this.options = List.copyOf(options);
        this.selectedIndex = Math.max(0, Math.min(options.size() - 1, initialIndex));
        this.onSelect = onSelect;
    }

    public T getSelected() {
        if (options.isEmpty()) return null;
        return options.get(selectedIndex);
    }

    public void setSelectedIndex(int index) {
        this.selectedIndex = Math.max(0, Math.min(options.size() - 1, index));
    }

    public boolean isExpanded() {
        return expanded;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                            float delta) {
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();

        // Main button
        int fillColor = (isHovered() || expanded) ? 0x241E2638 : 0x1A141A28;
        int borderColor = expanded ? GraphineTheme.accent() : (isHovered() ? 0x40FFFFFF : 0x25FFFFFF);

        graphics.fill(x, y, x + w, y + h, fillColor);
        graphics.fill(x, y, x + w, y + 1, borderColor);
        graphics.fill(x, y + h - 1, x + w, y + h, borderColor);
        graphics.fill(x, y + 1, x + 1, y + h - 1, borderColor);
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, borderColor);

        // Chevron icon
        int iconSize = 12;
        int iconY = y + (h - iconSize) / 2;
        GraphineIconRegistry.drawIcon(graphics, GraphineIconRegistry.CHEVRON_DOWN,
                x + w - iconSize - 8, iconY, iconSize, GraphineTheme.secondary());

        // Selected text
        if (!options.isEmpty()) {
            var font = Minecraft.getInstance().font;
            String text = String.valueOf(options.get(selectedIndex));
            TidalUi.label(graphics, font, text, x + 10, y + (h - 8) / 2, GraphineTheme.primary());
        }

        // Expanded options list
        if (expanded && !options.isEmpty()) {
            int menuY = y + h + 2;
            int itemH = h;
            int menuH = options.size() * itemH;
            graphics.fill(x, menuY, x + w, menuY + menuH, 0xF0141822);
            graphics.fill(x, menuY, x + w, menuY + 1, 0x50FFFFFF);
            graphics.fill(x, menuY + menuH - 1, x + w, menuY + menuH, 0x50FFFFFF);
            graphics.fill(x, menuY + 1, x + 1, menuY + menuH - 1, 0x50FFFFFF);
            graphics.fill(x + w - 1, menuY + 1, x + w, menuY + menuH - 1, 0x50FFFFFF);

            var font = Minecraft.getInstance().font;
            for (int i = 0; i < options.size(); i++) {
                int itemTop = menuY + i * itemH;
                boolean itemHover = mouseX >= x && mouseX < x + w && mouseY >= itemTop && mouseY < itemTop + itemH;
                if (itemHover) {
                    graphics.fill(x + 1, itemTop, x + w - 1, itemTop + itemH, 0x302B52FB);
                } else if (i == selectedIndex) {
                    graphics.fill(x + 1, itemTop, x + w - 1, itemTop + itemH, 0x202B52FB);
                }
                String text = String.valueOf(options.get(i));
                int color = (i == selectedIndex) ? GraphineTheme.accent() : GraphineTheme.primary();
                TidalUi.label(graphics, font, text, x + 10, itemTop + (itemH - 8) / 2, color);
            }
        }
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (!expanded) {
            expanded = true;
            TidalUi.playClick();
        } else {
            // Check if clicked in options
            int itemH = getHeight();
            int menuY = getY() + itemH + 2;
            for (int i = 0; i < options.size(); i++) {
                int itemTop = menuY + i * itemH;
                if (event.x() >= getX() && event.x() < getX() + getWidth()
                        && event.y() >= itemTop && event.y() < itemTop + itemH) {
                    selectedIndex = i;
                    if (onSelect != null) onSelect.accept(options.get(i));
                    break;
                }
            }
            expanded = false;
            TidalUi.playClick();
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
        defaultButtonNarrationText(narrationElementOutput);
    }
}
