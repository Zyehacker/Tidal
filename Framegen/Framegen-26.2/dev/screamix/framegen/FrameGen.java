package dev.screamix.framegen;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

public final class FrameGen {
   public static final String MODID = "framegen";
   public static final Logger LOGGER = LogUtils.getLogger();

   private FrameGen() {
   }

   public static void initializeClient() {
      FrameGenConfig.load();
      LOGGER.info("FrameGen loaded");
   }
}
