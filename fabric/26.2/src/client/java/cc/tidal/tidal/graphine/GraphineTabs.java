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
 * Graphine Composer - Navigation Tabs with Quiet Utility pill indicator.
 */
public final class GraphineTabs extends AbstractWidget {
    private final List<String> tabTitles;
    private int selectedIndex;
    private final Consumer<Integer> onSelect;

    public GraphineTabs(int x, int y, int width, int height, List<String> tabTitles,
                        int initialIndex, Consumer<Integer> onSelect) {
        super(x, y, width, height, Component.literal("Tabs"));
        this.tabTitles = List.copyOf(tabTitles);
        this.selectedIndex = Math.max(0, Math.min(tabTitles.size() - 1, initialIndex));
        this.onSelect = onSelect;
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public void setSelectedIndex(int index) {
        this.selectedIndex = Math.max(0, Math.min(tabTitles.size() - 1, index));
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                            float delta) {
        if (tabTitles.isEmpty()) return;

        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();

        // Subtle background container
        graphics.fill(x, y, x + w, y + h, 0x40121722);
        graphics.fill(x, y, x + w, y + 1, 0x20FFFFFF);
        graphics.fill(x, y + h - 1, x + w, y + h, 0x20FFFFFF);

        int tabWidth = w / tabTitles.size();
        var font = Minecraft.getInstance().font;

        for (int i = 0; i < tabTitles.size(); i++) {
            int tabX = x + i * tabWidth;
            boolean selected = (i == selectedIndex);
            boolean hovered = mouseX >= tabX && mouseX < tabX + tabWidth
                    && mouseY >= y && mouseY < y + h;

            if (selected) {
                // Active pill highlight with #2B52FB accent
                graphics.fill(tabX + 2, y + 2, tabX + tabWidth - 2, y + h - 2, GraphineTheme.accent());
            } else if (hovered) {
                graphics.fill(tabX + 2, y + 2, tabX + tabWidth - 2, y + h - 2, 0x20FFFFFF);
            }

            String title = tabTitles.get(i);
            int textW = font.width(title);
            int textX = tabX + (tabWidth - textW) / 2;
            int textY = y + (h - 8) / 2;
            int textColor = selected ? GraphineTheme.ON_ACCENT : (hovered ? GraphineTheme.primary() : GraphineTheme.secondary());
            TidalUi.label(graphics, font, title, textX, textY, textColor);
        }
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (tabTitles.isEmpty()) return;
        int tabWidth = getWidth() / tabTitles.size();
        int clickedIndex = (int) ((event.x() - getX()) / tabWidth);
        if (clickedIndex >= 0 && clickedIndex < tabTitles.size()) {
            selectedIndex = clickedIndex;
            TidalUi.playClick();
            if (onSelect != null) {
                onSelect.accept(selectedIndex);
            }
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
        defaultButtonNarrationText(narrationElementOutput);
    }
}
