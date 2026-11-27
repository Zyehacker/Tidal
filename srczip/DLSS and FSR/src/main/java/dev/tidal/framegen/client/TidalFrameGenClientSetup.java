package dev.tidal.framegen.client;

import dev.tidal.framegen.TidalFrameGen;
import dev.tidal.framegen.client.gui.TidalFrameGenScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.class_304;
import net.minecraft.class_310;
import net.minecraft.class_437;
import net.minecraft.class_3675.class_307;

public final class TidalFrameGenClientSetup {
   public static final class_304 KEY_OPEN_CONFIG_SCREEN;
   public static final class_304 KEY_TOGGLE_OVERLAY;



   private TidalFrameGenClientSetup() {
   }

   public static void init() {
      TidalFrameGenHud.init();
      ClientTickEvents.END_CLIENT_TICK.register(TidalFrameGenClientSetup::onClientTick);
   }

   private static void onClientTick(class_310 mc) {
      while(KEY_OPEN_CONFIG_SCREEN.method_1436()) {
         mc.method_1507(new TidalFrameGenScreen(mc.field_1755));
      }

      while(KEY_TOGGLE_OVERLAY.method_1436()) {
         TidalFrameGenHud.cycleMode();
      }


   }



   static {
      KEY_OPEN_CONFIG_SCREEN = KeyBindingHelper.registerKeyBinding(new class_304("key.tidal.framegen.open_config", class_307.field_1668, 295, "key.categories.tidal.framegen"));
      KEY_TOGGLE_OVERLAY = KeyBindingHelper.registerKeyBinding(new class_304("key.tidal.framegen.toggle_overlay", class_307.field_1668, 296, "key.categories.tidal.framegen"));
   }
}
