package dev.tidal.framegen.mixin;

import dev.tidal.framegen.TidalFrameGen;
import dev.tidal.framegen.client.render.TidalFrameGenRenderer;
import dev.tidal.framegen.client.render.TidalFsrUpscaler;
import net.minecraft.class_310;
import net.minecraft.class_761;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({class_761.class})
public abstract class TidalFrameGenLevelRendererMixin {
   @Inject(
      method = {"shouldShowEntityOutlines"},
      at = {@At("HEAD")},
      cancellable = true,
      require = 0
   )
   private void tidal$suppressOutlinesDuringFsr(CallbackInfoReturnable<Boolean> cir) {
      if (TidalFsrUpscaler.INSTANCE.fsrFrameActive()) {
         cir.setReturnValue(false);
      }

   }

   @Inject(
      method = {"renderLevel"},
      at = {@At("TAIL")},
      require = 0
   )
   private void tidal$levelRenderTail(CallbackInfo ci) {
      try {
         TidalFrameGenRenderer.INSTANCE.onWorldRenderEnd(class_310.method_1551());
      } catch (Throwable t) {
         TidalFrameGen.LOGGER.error("TidalFrameGen: error in frame-generation depth capture", t);
         TidalFrameGenRenderer.INSTANCE.disable("error in frame-generation depth capture", t);
      }

   }
}
