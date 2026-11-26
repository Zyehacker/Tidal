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

import cc.tidal.tidal.TidalModule;
import cc.tidal.tidal.TidalUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * Graphine Composer - Reusable Module Row / Entry.
 * Clean, Quiet Utility design with embedded icon, status toggle, keybind badge, and settings shortcut.
 */
public final class GraphineModuleCard extends AbstractWidget {
    private final TidalModule module;
    private final Consumer<TidalModule> onToggle;
    private final Consumer<TidalModule> onOpenSettings;
    private float hoverProgress;
    private long lastAnimTime;

    public GraphineModuleCard(int x, int y, int width, int height, TidalModule module,
                              Consumer<TidalModule> onToggle, Consumer<TidalModule> onOpenSettings) {
        super(x, y, width, height, Component.literal(module.name));
        this.module = module;
        this.onToggle = onToggle;
        this.onOpenSettings = onOpenSettings;
        this.lastAnimTime = System.currentTimeMillis();
    }

    public TidalModule getModule() {
        return module;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                            float delta) {
        long now = System.currentTimeMillis();
        float dt = Math.min(0.1f, (now - lastAnimTime) / 1000.0f);
        lastAnimTime = now;

        boolean hovered = isHovered();
        float targetHover = hovered ? 1.0f : 0.0f;
        hoverProgress += (targetHover - hoverProgress) * Math.min(1.0f, dt * 14.0f);

        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();

        // Glass module card surface
        GraphineSurface.moduleCard(graphics, x, y, w, h, module.enabled, hovered, false);

        // Icon badge
        int iconSize = 20;
        int iconX = x + 12;
        int iconY = y + (h - iconSize) / 2;
        int iconTint = module.enabled ? GraphineTheme.accent() : GraphineTheme.primary();
        GraphineIconRegistry.drawIcon(graphics,
                "module." + module.group.name().toLowerCase(java.util.Locale.ROOT)
                        + "." + module.id,
                iconX, iconY, iconSize, iconTint);

        // Module Title and description
        Font font = Minecraft.getInstance().font;
        int textX = iconX + iconSize + 12;
        int titleY = y + (h - font.lineHeight * 2 - 2) / 2;
        TidalUi.label(graphics, font, module.name, textX, titleY,
                module.enabled ? GraphineTheme.primary() : GraphineTheme.secondary());
        TidalUi.label(graphics, font, module.description, textX, titleY + font.lineHeight + 2,
                GraphineTheme.muted());

        // Status switch indicator on the right
        int switchW = 32;
        int switchH = 16;
        int switchX = x + w - switchW - 14;
        int switchY = y + (h - switchH) / 2;

        int trackColor = module.enabled ? GraphineTheme.accent() : 0x40121722;
        graphics.fill(switchX, switchY, switchX + switchW, switchY + switchH, trackColor);
        int thumbSize = switchH - 4;
        int thumbX = module.enabled ? (switchX + switchW - thumbSize - 2) : (switchX + 2);
        int thumbY = switchY + 2;
        graphics.fill(thumbX, thumbY, thumbX + thumbSize, thumbY + thumbSize, 0xFFFFFFFF);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        module.enabled = !module.enabled;
        TidalUi.playClick();
        if (onToggle != null) {
            onToggle.accept(module);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
        defaultButtonNarrationText(narrationElementOutput);
    }
}
