package dev.tidal.framegen.mixin;

import dev.tidal.framegen.TidalFrameGen;
import dev.tidal.framegen.client.render.TidalFrameGenRenderer;
import net.minecraft.class_310;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({class_310.class})
public abstract class TidalFrameGenMinecraftMixin {
   @Inject(
      method = {"runTick"},
      at = {@At(
   value = "INVOKE",
   target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;blitToScreen(II)V"
)}
   )
   private void tidal$prePresent(boolean renderLevel, CallbackInfo ci) {
      try {
         TidalFrameGenRenderer.INSTANCE.onPrePresent(class_310.method_1551());
      } catch (Throwable t) {
         TidalFrameGen.LOGGER.error("TidalFrameGen: error in the synthetic frame, disabling frame generation", t);
         TidalFrameGenRenderer.INSTANCE.disable("error in the synthetic frame", t);
      }

   }
}
