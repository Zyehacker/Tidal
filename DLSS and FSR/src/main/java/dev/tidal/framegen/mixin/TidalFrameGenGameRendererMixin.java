package dev.tidal.framegen.mixin;

import dev.tidal.framegen.TidalFrameGen;
import dev.tidal.framegen.client.render.TidalFrameGenRenderer;
import dev.tidal.framegen.client.render.TidalFsrUpscaler;
import net.minecraft.class_310;
import net.minecraft.class_757;
import net.minecraft.class_9779;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({class_757.class})
public abstract class TidalFrameGenGameRendererMixin {
   @Inject(
      method = {"renderLevel"},
      at = {@At("HEAD")}
   )
   private void tidal$renderLevelHead(class_9779 deltaTracker, CallbackInfo ci) {
      try {
         TidalFsrUpscaler.INSTANCE.beginFrame(class_310.method_1551());
      } catch (Throwable t) {
         TidalFrameGen.LOGGER.error("TidalFrameGen: error before level render, disabling FSR", t);
         TidalFsrUpscaler.INSTANCE.disable("error before level render", t);
      }

   }

   @Inject(
      method = {"renderLevel"},
      at = {@At("TAIL")}
   )
   private void tidal$renderLevelTail(class_9779 deltaTracker, CallbackInfo ci) {
      class_310 mc = class_310.method_1551();

      try {
         TidalFsrUpscaler.INSTANCE.endFrame(mc);
      } catch (Throwable t) {
         TidalFrameGen.LOGGER.error("TidalFrameGen: error after level render, disabling FSR", t);
         TidalFsrUpscaler.INSTANCE.disable("error after level render", t);
      }

      try {
         TidalFrameGenRenderer.INSTANCE.onRenderLevelEnd(mc);
      } catch (Throwable t) {
         TidalFrameGen.LOGGER.error("TidalFrameGen: error in frame-generation capture", t);
         TidalFrameGenRenderer.INSTANCE.disable("error in frame-generation capture", t);
      }

   }
}
