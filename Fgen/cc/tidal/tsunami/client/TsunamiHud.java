package cc.tidal.tsunami.client;

import cc.tidal.tsunami.client.render.FrameGen;
import cc.tidal.tsunami.config.TsunamiConfig;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class TsunamiHud {
   private static Mode mode;

   private TsunamiHud() {
   }

   public static void init() {
      HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("tsunami", "status_overlay"), TsunamiHud::render);
   }

   public static void cycleMode() {
      Mode[] values = TsunamiHud.Mode.values();
      mode = values[(mode.ordinal() + 1) % values.length];
   }

   public static Mode mode() {
      return mode;
   }

   private static void render(GuiGraphicsExtractor guiGraphics, DeltaTracker deltaTracker) {
      boolean showStats = mode == TsunamiHud.Mode.FULL || TsunamiConfig.showPerformanceStats();
      if (mode != TsunamiHud.Mode.HIDDEN || showStats) {
         Font font = Minecraft.getInstance().font;
         int x = 4;
         int y = 4;
         String fgStatus = FrameGen.INSTANCE.statusLine();
         if (fgStatus != null) {
            drawBackedText(guiGraphics, font, fgStatus, x, y, FrameGen.INSTANCE.isDisabledForSession() ? 16736352 : 8454016);
            y += 10;
         }

         if (showStats) {
            drawBackedText(guiGraphics, font, FrameGen.INSTANCE.performanceLine(), x, y, 12632256);
         }

      }
   }

   private static void drawBackedText(GuiGraphicsExtractor guiGraphics, Font font, String text, int x, int y, int color) {
      Component component = Component.literal(text);
      int width = font.width(component);
      guiGraphics.fill(x - 2, y - 2, x + width + 2, y + 9, -1879048192);
      guiGraphics.text(font, component, x, y, color, false);
   }

   static {
      mode = TsunamiHud.Mode.HIDDEN;
   }

   public static enum Mode {
      HIDDEN,
      STATUS,
      FULL;

      // $FF: synthetic method
      private static Mode[] $values() {
         return new Mode[]{HIDDEN, STATUS, FULL};
      }
   }
}
