package cc.tidal.tidal;

import net.minecraft.client.gui.components.AbstractWidget;

final class TidalWidgetAdapterImpl implements TidalWidgetAdapter {
    @Override
    public boolean isVisible(AbstractWidget widget) {
        return widget.isVisible();
    }

    @Override
    public void setVisible(AbstractWidget widget, boolean visible) {
        widget.setVisible(visible);
    }
}
