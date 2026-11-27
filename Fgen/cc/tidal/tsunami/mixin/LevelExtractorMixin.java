package cc.tidal.tsunami.mixin;

import cc.tidal.tsunami.client.render.FsrUpscaler;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelExtractor.class)
public abstract class LevelExtractorMixin {
   @Inject(
      method = "shouldShowEntityOutlines(Lnet/minecraft/client/Camera;)Z",
      at = @At("HEAD"),
      cancellable = true
   )
   private void tsunami$suppressOutlinesDuringFsr(Camera camera, CallbackInfoReturnable<Boolean> cir) {
      if (FsrUpscaler.INSTANCE.fsrFrameActive()) {
         cir.setReturnValue(false);
      }
   }
}
