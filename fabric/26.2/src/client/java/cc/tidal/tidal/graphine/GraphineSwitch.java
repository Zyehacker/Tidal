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
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * Graphine Composer - Native Glass Switch (Toggle).
 * Features smooth slide animation, Quiet Utility styling, and accessible narration.
 */
public final class GraphineSwitch extends AbstractWidget {
    private boolean checked;
    private final Consumer<Boolean> onToggle;
    private float animationProgress;
    private long lastAnimTime;

    public GraphineSwitch(int x, int y, int width, int height, boolean initialChecked,
                          Consumer<Boolean> onToggle) {
        super(x, y, width, height, Component.literal("Toggle"));
        this.checked = initialChecked;
        this.onToggle = onToggle;
        this.animationProgress = initialChecked ? 1.0f : 0.0f;
        this.lastAnimTime = System.currentTimeMillis();
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean checked) {
        this.checked = checked;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                            float delta) {
        long now = System.currentTimeMillis();
        float dt = Math.min(0.1f, (now - lastAnimTime) / 1000.0f);
        lastAnimTime = now;

        float target = checked ? 1.0f : 0.0f;
        animationProgress += (target - animationProgress) * Math.min(1.0f, dt * 16.0f);

        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();

        // Track background
        int trackColor = checked ? GraphineTheme.accent() : 0x40121722;
        int borderColor = checked ? 0x802B52FB : 0x25FFFFFF;

        graphics.fill(x, y, x + w, y + h, trackColor);
        graphics.fill(x, y, x + w, y + 1, borderColor);
        graphics.fill(x, y + h - 1, x + w, y + h, borderColor);
        graphics.fill(x, y + 1, x + 1, y + h - 1, borderColor);
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, borderColor);

        // Thumb geometry
        int thumbSize = h - 4;
        int minThumbX = x + 2;
        int maxThumbX = x + w - thumbSize - 2;
        int thumbX = minThumbX + Math.round((maxThumbX - minThumbX) * animationProgress);
        int thumbY = y + 2;

        int thumbColor = 0xFFFFFFFF;
        graphics.fill(thumbX, thumbY, thumbX + thumbSize, thumbY + thumbSize, thumbColor);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        checked = !checked;
        TidalUi.playClick();
        if (onToggle != null) {
            onToggle.accept(checked);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
        defaultButtonNarrationText(narrationElementOutput);
    }
}
