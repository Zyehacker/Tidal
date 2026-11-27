package dev.tidal.framegen;

import com.mojang.logging.LogUtils;
import dev.tidal.framegen.client.TidalFrameGenClientSetup;
import dev.tidal.framegen.config.TidalFrameGenConfig;
import org.slf4j.Logger;

/**
 * Tidal-owned entry point for the Frame Generation + FSR source module.
 * Call initialize() once from Tidal's existing client initializer.
 */
public final class TidalFrameGen {
    public static final String MOD_ID = "tidal-framegen";
    public static final Logger LOGGER = LogUtils.getLogger();
    private static boolean initialized;

    private TidalFrameGen() {
    }

    public static synchronized void initialize() {
        if (initialized) {
            return;
        }
        initialized = true;
        LOGGER.info("Tidal Frame Generation + FSR source module initialized");
        TidalFrameGenConfig.load();
        TidalFrameGenClientSetup.init();
    }
}
