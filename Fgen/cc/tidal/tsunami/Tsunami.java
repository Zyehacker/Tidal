package cc.tidal.tsunami;

import com.mojang.logging.LogUtils;
import cc.tidal.tsunami.client.ClientSetup;
import cc.tidal.tsunami.config.TsunamiConfig;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.slf4j.Logger;

@Environment(EnvType.CLIENT)
public final class Tsunami implements ClientModInitializer {
   public static final String MOD_ID = "tsunami";
   public static final Logger LOGGER = LogUtils.getLogger();

   public void onInitializeClient() {
      LOGGER.info("Tsunami {} loaded on client - Frame Generation hooks registered", Tsunami.class.getPackage().getImplementationVersion() == null ? "(dev)" : Tsunami.class.getPackage().getImplementationVersion());
      LOGGER.info("Tsunami: press F7 in game to show the Frame Generation status overlay");
      TsunamiConfig.load();
      ClientSetup.init();
   }
}
