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

import cc.tidal.tidal.TidalKeybinds;
import cc.tidal.tidal.TidalModule;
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
 * Graphine Composer - Interactive Keybind Recorder.
 * Displays bound key, captures new key inputs on click, supports clear with Escape.
 */
public final class GraphineKeybindInput extends AbstractWidget {
    private final TidalModule module;
    private final Consumer<Integer> onKeyBound;
    private boolean listening;

    public GraphineKeybindInput(int x, int y, int width, int height, TidalModule module,
                                Consumer<Integer> onKeyBound) {
        super(x, y, width, height, Component.literal("Keybind"));
        this.module = module;
        this.onKeyBound = onKeyBound;
    }

    public boolean isListening() {
        return listening;
    }

    public void setListening(boolean listening) {
        this.listening = listening;
    }

    private String getKeyName() {
        if (listening) return "Press key...";
        if (module == null || module.keyCode == 0) {
            return "None";
        }
        return TidalKeybinds.displayName(module.keyCode);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                            float delta) {
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();

        int fillColor = listening ? 0x242B52FB : (isHovered() ? 0x241E2638 : 0x1A141A28);
        int borderColor = listening ? 0xFFFFFFFF : (isHovered() ? 0x40FFFFFF : 0x25FFFFFF);

        graphics.fill(x, y, x + w, y + h, fillColor);
        graphics.fill(x, y, x + w, y + 1, borderColor);
        graphics.fill(x, y + h - 1, x + w, y + h, borderColor);
        graphics.fill(x, y + 1, x + 1, y + h - 1, borderColor);
        graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, borderColor);

        var font = Minecraft.getInstance().font;
        String keyText = getKeyName();
        int textW = font.width(keyText);
        int textX = x + (w - textW) / 2;
        int textY = y + (h - 8) / 2;
        int textColor = listening ? GraphineTheme.ON_ACCENT : GraphineTheme.primary();
        TidalUi.label(graphics, font, keyText, textX, textY, textColor);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        listening = !listening;
        TidalUi.playClick();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (!listening) return super.keyPressed(event);

        int code = event.key();
        if (code == GLFW.GLFW_KEY_ESCAPE) {
            if (module != null) {
                TidalKeybinds.setKeyCode(module, 0);
            }
            listening = false;
            if (onKeyBound != null) onKeyBound.accept(0);
            TidalUi.playClick();
            return true;
        }

        if (module != null) {
            TidalKeybinds.setKeyCode(module, code);
        }
        listening = false;
        if (onKeyBound != null) onKeyBound.accept(code);
        TidalUi.playClick();
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
        defaultButtonNarrationText(narrationElementOutput);
    }
}
