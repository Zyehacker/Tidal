package dev.tidal.framegen.mixin;

import dev.tidal.framegen.client.render.TidalFsrUpscaler;
import dev.tidal.framegen.client.render.TidalFrameGenRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class TidalFrameGenLevelRendererMixin {
    @Inject(method = "shouldShowEntityOutlines", at = @At("HEAD"),
            cancellable = true, require = 0)
    private void tidal$suppressOutlinesDuringFsr(CallbackInfoReturnable<Boolean> cir) {
        if (TidalFsrUpscaler.INSTANCE.fsrFrameActive()) cir.setReturnValue(false);
    }

    @Inject(method = "renderLevel", at = @At("TAIL"), require = 0)
    private void tidal$captureWorldDepth(CallbackInfo ci) {
        TidalFrameGenRenderer.INSTANCE.onWorldRenderEnd(Minecraft.getInstance());
    }
}
