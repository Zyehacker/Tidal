package dev.tidal.framegen.gui;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.tidal.framegen.client.gui.TidalFrameGenScreen;

/** Optional adapter only for standalone Fabric/Mod Menu testing. */
public final class TidalFrameGenModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return TidalFrameGenScreen::new;
    }
}
