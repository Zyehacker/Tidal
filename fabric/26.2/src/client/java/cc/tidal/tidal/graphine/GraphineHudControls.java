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
import net.minecraft.client.gui.components.AbstractWidget;

import java.util.function.Consumer;

/**
 * Graphine Composer - HUD Studio Controls.
 * Factory and builder for HUD Studio editing controls: Snapping, Alignment, Grouping, Locking, and Undo/Redo.
 */
public final class GraphineHudControls {
    private GraphineHudControls() {}

    public static GraphineGlassButton createSnapToggle(int x, int y, int width, int height,
                                                      boolean snapping, Consumer<Boolean> onToggle) {
        return new GraphineGlassButton(x, y, width, height, snapping ? "Snap: ON" : "Snap: OFF",
                snapping ? GraphineGlassButton.Style.ACCENT : GraphineGlassButton.Style.CONTROL,
                () -> {
                    boolean next = !snapping;
                    if (onToggle != null) onToggle.accept(next);
                });
    }

    public static GraphineGlassButton createLockToggle(int x, int y, int width, int height,
                                                      boolean locked, Consumer<Boolean> onToggle) {
        return new GraphineGlassButton(x, y, width, height, locked ? "Locked" : "Unlock",
                GraphineIconRegistry.HUD_LOCK,
                locked ? GraphineGlassButton.Style.ACCENT : GraphineGlassButton.Style.CONTROL,
                () -> {
                    boolean next = !locked;
                    if (onToggle != null) onToggle.accept(next);
                });
    }

    public static GraphineGlassButton createResetButton(int x, int y, int width, int height,
                                                       Runnable onReset) {
        return new GraphineGlassButton(x, y, width, height, "Reset",
                GraphineIconRegistry.HUD_RESET,
                GraphineGlassButton.Style.CONTROL, onReset);
    }

    public static GraphineGlassButton createUndoButton(int x, int y, int width, int height,
                                                      boolean enabled, Runnable onUndo) {
        GraphineGlassButton btn = new GraphineGlassButton(x, y, width, height, "Undo",
                GraphineGlassButton.Style.CONTROL, onUndo);
        btn.active = enabled;
        return btn;
    }

    public static GraphineGlassButton createRedoButton(int x, int y, int width, int height,
                                                      boolean enabled, Runnable onRedo) {
        GraphineGlassButton btn = new GraphineGlassButton(x, y, width, height, "Redo",
                GraphineGlassButton.Style.CONTROL, onRedo);
        btn.active = enabled;
        return btn;
    }
}
