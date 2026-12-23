package cc.tidal.tidal;

import net.minecraft.client.gui.components.AbstractWidget;

interface TidalWidgetAdapter {
    boolean isVisible(AbstractWidget widget);

    void setVisible(AbstractWidget widget, boolean visible);
}

final class TidalWidgetCompat {
    private static final TidalWidgetAdapter ADAPTER = new TidalWidgetAdapterImpl();

    private TidalWidgetCompat() {}

    static boolean isVisible(AbstractWidget widget) {
        return ADAPTER.isVisible(widget);
    }

    static void setVisible(AbstractWidget widget, boolean visible) {
        ADAPTER.setVisible(widget, visible);
    }
}
