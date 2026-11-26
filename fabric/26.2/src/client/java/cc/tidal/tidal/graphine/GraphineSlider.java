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
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;

/**
 * Graphine Composer - Native Glass Slider.
 * Quiet utility slider with precision dragging, keyboard step support, and clear value formatting.
 */
public final class GraphineSlider extends AbstractWidget {
    private final String label;
    private final double min;
    private final double max;
    private final double step;
    private double value;
    private final Consumer<Double> onChange;
    private boolean dragging;

    public GraphineSlider(int x, int y, int width, int height, String label,
                          double min, double max, double step, double initialValue,
                          Consumer<Double> onChange) {
        super(x, y, width, height, Component.literal(label));
        this.label = label;
        this.min = min;
        this.max = max;
        this.step = step;
        this.value = Math.max(min, Math.min(max, initialValue));
        this.onChange = onChange;
    }

    public double getValue() {
        return value;
    }

    public void setValue(double value) {
        this.value = Math.max(min, Math.min(max, value));
    }

    private void updateFromMouse(double mouseX) {
        int trackX = getX() + 4;
        int trackW = getWidth() - 8;
        double progress = Math.max(0.0, Math.min(1.0, (mouseX - trackX) / (double) trackW));
        double rawVal = min + progress * (max - min);
        if (step > 0) {
            rawVal = Math.round(rawVal / step) * step;
        }
        double clamped = Math.max(min, Math.min(max, rawVal));
        if (Double.compare(clamped, value) != 0) {
            value = clamped;
            if (onChange != null) onChange.accept(value);
        }
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                            float delta) {
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();

        // Track background
        int trackY = y + (h - 4) / 2;
        int trackH = 4;
        graphics.fill(x + 4, trackY, x + w - 4, trackY + trackH, 0x40121722);

        // Filled portion
        double progress = (value - min) / (max - min);
        int fillWidth = Math.round((float) ((w - 8) * progress));
        graphics.fill(x + 4, trackY, x + 4 + fillWidth, trackY + trackH, GraphineTheme.accent());

        // Thumb
        int thumbSize = 12;
        int thumbX = x + 4 + fillWidth - thumbSize / 2;
        int thumbY = y + (h - thumbSize) / 2;
        int thumbColor = (dragging || isHovered()) ? 0xFFFFFFFF : 0xFFE0E4EC;
        graphics.fill(thumbX, thumbY, thumbX + thumbSize, thumbY + thumbSize, thumbColor);
        graphics.fill(thumbX, thumbY, thumbX + thumbSize, thumbY + 1, 0x40000000);

        // Value text
        var font = Minecraft.getInstance().font;
        String formattedVal = (step >= 1.0) ? String.valueOf((int) Math.round(value))
                : String.format(java.util.Locale.ROOT, "%.1f", value);
        String text = label + ": " + formattedVal;
        int textY = y - 10;
        if (textY >= 0) {
            TidalUi.label(graphics, font, text, x, textY, GraphineTheme.secondary());
        }
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        dragging = true;
        updateFromMouse(event.x());
        TidalUi.playClick();
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        dragging = false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
        if (dragging) {
            updateFromMouse(event.x());
            return true;
        }
        return super.mouseDragged(event, deltaX, deltaY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (!isFocused()) return false;
        double delta = (step > 0) ? step : (max - min) / 20.0;
        int code = event.key();
        if (code == GLFW.GLFW_KEY_LEFT || code == GLFW.GLFW_KEY_DOWN) {
            setValue(value - delta);
            if (onChange != null) onChange.accept(value);
            return true;
        } else if (code == GLFW.GLFW_KEY_RIGHT || code == GLFW.GLFW_KEY_UP) {
            setValue(value + delta);
            if (onChange != null) onChange.accept(value);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
        defaultButtonNarrationText(narrationElementOutput);
    }
}
