package cc.tidal.tsunami.client;

import com.mojang.blaze3d.platform.InputConstants.Type;
import cc.tidal.tsunami.client.gui.TsunamiConfigScreen;
import cc.tidal.tsunami.client.render.FrameGenDiag;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping.Category;

public final class ClientSetup {
   public static final KeyMapping KEY_OPEN_CONFIG_SCREEN;
   public static final KeyMapping KEY_TOGGLE_OVERLAY;
   private static final KeyMapping KEY_DIAG_DUMP;

   public static boolean isDiagDumpPressed() {
      return KEY_DIAG_DUMP.isDown();
   }

   private ClientSetup() {
   }

   public static void init() {
      TsunamiHud.init();
      ClientTickEvents.END_CLIENT_TICK.register(ClientSetup::onClientTick);
   }

   private static void onClientTick(Minecraft mc) {
      while(KEY_OPEN_CONFIG_SCREEN.consumeClick()) {
         mc.gui.setScreen(new TsunamiConfigScreen(mc.gui.screen()));
      }

      while(KEY_TOGGLE_OVERLAY.consumeClick()) {
         TsunamiHud.cycleMode();
      }

      while(KEY_DIAG_DUMP.consumeClick()) {
         FrameGenDiag.requestDumpBurst();
      }

   }

   static {
      KEY_OPEN_CONFIG_SCREEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.tsunami.open_config", Type.KEYSYM, 295, Category.MISC));
      KEY_TOGGLE_OVERLAY = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.tsunami.toggle_overlay", Type.KEYSYM, 296, Category.MISC));
      KEY_DIAG_DUMP = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.tsunami.diag_dump", Type.KEYSYM, 297, Category.MISC));
   }
}
