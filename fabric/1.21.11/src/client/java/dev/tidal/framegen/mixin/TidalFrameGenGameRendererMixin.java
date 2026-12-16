package dev.tidal.framegen.mixin;

import cc.tidal.tidal.TidalMotionBlur;
import dev.tidal.framegen.client.render.TidalFrameGenRenderer;
import dev.tidal.framegen.client.render.TidalFsrUpscaler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class TidalFrameGenGameRendererMixin {
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void tidal$beginFsr(DeltaTracker deltaTracker, CallbackInfo ci) {
        TidalFsrUpscaler.INSTANCE.beginFrame(Minecraft.getInstance());
    }

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void tidal$finishFsrAndCapture(DeltaTracker deltaTracker, CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        TidalFsrUpscaler.INSTANCE.endFrame(client);
        TidalMotionBlur.INSTANCE.render(client);
        TidalFrameGenRenderer.INSTANCE.onRenderLevelEnd(client);
    }
}
