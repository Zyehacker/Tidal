package dev.tidal.framegen.client;

import dev.tidal.framegen.client.render.TidalFrameGenRenderer;
import dev.tidal.framegen.client.render.TidalFsrUpscaler;
import dev.tidal.framegen.config.TidalFrameGenConfig;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_327;
import net.minecraft.class_332;
import net.minecraft.class_9779;

public final class TidalFrameGenHud {
   private static Mode mode;

   private TidalFrameGenHud() {
   }

   public static void init() {
      HudRenderCallback.EVENT.register(TidalFrameGenHud::render);
   }

   public static void cycleMode() {
      Mode[] values = TidalFrameGenHud.Mode.values();
      mode = values[(mode.ordinal() + 1) % values.length];
   }

   public static Mode mode() {
      return mode;
   }

   private static void render(class_332 guiGraphics, class_9779 deltaTracker) {
      if (mode != TidalFrameGenHud.Mode.HIDDEN) {
         TidalFsrUpscaler fsr = TidalFsrUpscaler.INSTANCE;
         class_310 mc = class_310.method_1551();
         class_327 font = mc.field_1772;
         String status = fsr.statusLine();
         if (status == null) {
            if (mode != TidalFrameGenHud.Mode.FULL) {
               return;
            }

            status = "FSR OFF (open Tidal Graphics settings with F6)";
         }

         int x = 4;
         int y = 4;
         drawBackedText(guiGraphics, font, status, x, y, activeColor(fsr));
         y += 10;
         String fgStatus = TidalFrameGenRenderer.INSTANCE.statusLine();
         if (fgStatus != null) {
            drawBackedText(guiGraphics, font, fgStatus, x, y, TidalFrameGenRenderer.INSTANCE.isDisabledForSession() ? 16736352 : 8454016);
            y += 10;
         }

         if (mode == TidalFrameGenHud.Mode.FULL) {
            String gpu = fsr.gpuDescription();
            drawBackedText(guiGraphics, font, "GPU: " + (gpu != null ? gpu : "<not initialized - FSR has not run yet>"), x, y, 12632256);
            y += 10;
            long var10002 = fsr.framesComposited();
            drawBackedText(guiGraphics, font, "Frames composited: " + var10002 + " | Scale " + Math.round(TidalFrameGenConfig.scalePercent()) + "% | Sharpening " + Math.round(TidalFrameGenConfig.rcasSharpening()) + "%", x, y, 12632256);
            y += 10;
            if (fsr.isDisabledForSession()) {
               drawBackedText(guiGraphics, font, "Vanilla rendering is active - see the log for the full error", x, y, 16744576);
            }
         }

      }
   }

   private static void drawBackedText(class_332 guiGraphics, class_327 font, String text, int x, int y, int color) {
      class_2561 component = class_2561.method_43470(text);
      int width = font.method_27525(component);
      guiGraphics.method_25294(x - 2, y - 2, x + width + 2, y + 9, -1879048192);
      guiGraphics.method_51439(font, component, x, y, color, false);
   }

   private static int activeColor(TidalFsrUpscaler fsr) {
      if (fsr.isDisabledForSession()) {
         return 16736352;
      } else {
         return fsr.isActive() ? 8454016 : 16760928;
      }
   }

   static {
      mode = TidalFrameGenHud.Mode.HIDDEN;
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
