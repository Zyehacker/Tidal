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
import cc.tidal.tidal.TidalMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Graphine Composer - Interactive Glass Button.
 * Features subtle translucent styling, smooth hover/press animations, and Quiet Utility aesthetics.
 */
public final class GraphineGlassButton extends AbstractWidget {
    public enum Style {
        PRIMARY,
        CONTROL,
        ACCENT,
        DANGER
    }

    private final Style style;
    private final Runnable onPress;
    private final String iconKey;
    private float hover;
    private float press;

    public GraphineGlassButton(int x, int y, int width, int height, String text,
                               Style style, Runnable onPress) {
        this(x, y, width, height, text, null, style, onPress);
    }

    public GraphineGlassButton(int x, int y, int width, int height, String text,
                               String iconKey, Style style, Runnable onPress) {
        super(x, y, width, height, Component.literal(text));
        this.style = style;
        this.onPress = onPress;
        this.iconKey = iconKey;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                            float delta) {
        boolean hovered = isHovered();
        hover = TidalMotion.approach(hover, hovered ? 1.0f : 0.0f, 16.0f);
        press = TidalMotion.approach(press, 0.0f, 24.0f);

        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();

        GraphineSurface.draw(graphics,
                style == Style.PRIMARY || style == Style.ACCENT
                        ? GraphineSurface.SurfaceType.PRIMARY
                        : style == Style.DANGER
                                ? GraphineSurface.SurfaceType.DANGER
                                : GraphineSurface.SurfaceType.CONTROL,
                press > 0.05f ? GraphineSurface.SurfaceState.PRESSED
                        : hover > 0.5f ? GraphineSurface.SurfaceState.HOVERED
                        : GraphineSurface.SurfaceState.NORMAL,
                GraphineComposer.Material.IDENTITY, x, y, w, h, hover, press);
        if (style == Style.DANGER) {
            graphics.fill(x + 4, y + 4, x + 6, y + h - 4,
                    GraphineTheme.STATUS_DANGER);
        }

        // Icon if present
        int textOffset = 0;
        if (iconKey != null) {
            int iconSize = Math.min(16, h - 6);
            int iconX = x + 8;
            int iconY = y + (h - iconSize) / 2;
            GraphineIconRegistry.drawIcon(graphics, iconKey, iconX, iconY, iconSize,
                    GraphineTheme.primary());
            textOffset = iconSize + 6;
        }

        // Label
        String label = getMessage().getString();
        var font = Minecraft.getInstance().font;
        int labelWidth = font.width(label);
        int labelX = iconKey != null ? x + 8 + textOffset : x + (w - labelWidth) / 2;
        int labelY = y + (h - 8) / 2;
        int textColor = (style == Style.PRIMARY || style == Style.ACCENT)
                ? GraphineTheme.ON_ACCENT : style == Style.DANGER
                ? GraphineTheme.STATUS_DANGER : GraphineTheme.primary();
        TidalUi.label(graphics, font, label, labelX, labelY, textColor);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        TidalUi.playClick();
        press = 1.0f;
        if (onPress != null) {
            onPress.run();
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
        defaultButtonNarrationText(narrationElementOutput);
    }
}
