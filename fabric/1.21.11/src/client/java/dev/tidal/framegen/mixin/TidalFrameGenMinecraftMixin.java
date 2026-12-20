package dev.tidal.framegen.mixin;

import dev.tidal.framegen.client.render.TidalFrameGenRenderer;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class TidalFrameGenMinecraftMixin {
    @Inject(
            method = "runTick",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;blitToScreen()V"
            ),
            require = 0
    )
    private void tidal$beforeRealPresent(boolean renderLevel, CallbackInfo ci) {
        TidalFrameGenRenderer.INSTANCE.onPrePresent(Minecraft.getInstance());
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void tidal$releaseFrameGenResources(CallbackInfo ci) {
        TidalFrameGenRenderer.INSTANCE.close();
    }
}
