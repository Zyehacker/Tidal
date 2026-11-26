package cc.tidal.tidal.graphine;

import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class GraphineIconProvider {
    private GraphineIconProvider() {}

    public static String resolve(String iconId) {
        return GraphineIconRegistry.resolve(iconId);
    }

    public static boolean draw(GuiGraphicsExtractor graphics, String iconId,
                               int x, int y, int size, int tint) {
        if (graphics == null || size <= 0) return false;
        if (GraphineComposer.isRecording()) {
            GraphineComposer.drawIcon(graphics, iconId, x, y, size, tint);
            return true;
        }
        GraphineIconRegistry.drawIcon(graphics, iconId, x, y, size, tint);
        return true;
    }
}
