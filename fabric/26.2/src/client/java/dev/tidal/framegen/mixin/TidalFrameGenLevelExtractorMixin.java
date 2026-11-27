package dev.tidal.framegen.mixin;

import dev.tidal.framegen.client.render.TidalFsrUpscaler;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelExtractor.class)
public abstract class TidalFrameGenLevelExtractorMixin {
    @Inject(
            method = "shouldShowEntityOutlines(Lnet/minecraft/client/Camera;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void tidal$suppressOutlinesDuringFsr(
            Camera camera,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (TidalFsrUpscaler.INSTANCE.fsrFrameActive()) {
            cir.setReturnValue(false);
        }
    }
}
