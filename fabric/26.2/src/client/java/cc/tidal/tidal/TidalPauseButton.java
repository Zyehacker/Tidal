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

package cc.tidal.tidal;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

final class TidalPauseButton extends TidalClickableWidget {
    private final Runnable action;

    TidalPauseButton(int x, int y, int width, int height, Runnable action) {
        super(x, y, width, height, Component.literal("Open Tidal"), SoundMode.VANILLA);
        this.action = action;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX,
                                            int mouseY, float delta) {
        TidalUi.panel(graphics, getX(), getY(), getWidth(), getHeight(),
                TidalTheme.ELEVATED, 8);
        var font = Minecraft.getInstance().font;
        int color = isHoveredOrFocused() ? TidalUi.PRIMARY : TidalUi.SECONDARY;
        TidalUi.centeredLabel(graphics, font, getMessage().getString(),
                getX() + getWidth() / 2,
                getY() + Math.max(0, (getHeight() - font.lineHeight) / 2), color);
    }

    @Override
    protected void onActivated(MouseButtonEvent event, boolean doubleClick) {
        action.run();
    }

    @Override
    protected void updateWidgetNarration(
            net.minecraft.client.gui.narration.NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
