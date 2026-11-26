package cc.tidal.tidal.graphine;

import cc.tidal.tidal.LiquidGlassAssets;
import cc.tidal.tidal.GraphineGlassRenderer;
import cc.tidal.tidal.TidalUi;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class GraphineGlassBackend {
    private GraphineGlassBackend() {}

    /** Returns true when the glass surface was queued for the shared compositor. */
    public static boolean drawSurface(GuiGraphicsExtractor graphics, int x, int y,
                                      int width, int height, float opacity,
                                      String componentId) {
        if (graphics == null || width <= 0 || height <= 0) return false;
        if (!LiquidGlassAssets.contains("tidal/ui/polyglass_card")) return false;
        return TidalUi.drawAsset(graphics, "tidal/ui/polyglass_card", x, y, width, height,
                0xFFFFFFFF, componentId, false, false, false,
                new GraphineComposer.Material(opacity, 0.06f, 0.03f, 1.0f));
    }

    public static void release() {
        GraphineGlassRenderer.invalidateGpuResources();
    }
}
