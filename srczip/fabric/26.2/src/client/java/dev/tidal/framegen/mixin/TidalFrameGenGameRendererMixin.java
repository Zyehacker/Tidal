package dev.tidal.framegen.mixin;

import dev.tidal.framegen.client.render.TidalFrameGenRenderer;
import dev.tidal.framegen.client.render.TidalFsrUpscaler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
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

    @Inject(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lorg/joml/Matrix4fc;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V",
                    shift = At.Shift.AFTER
            )
    )
    private void tidal$captureWorldDepth(DeltaTracker deltaTracker, CallbackInfo ci) {
        TidalFrameGenRenderer.INSTANCE.onWorldRenderEnd(Minecraft.getInstance());
    }

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void tidal$finishFsrAndCapture(DeltaTracker deltaTracker, CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        TidalFsrUpscaler.INSTANCE.endFrame(client);
        TidalFrameGenRenderer.INSTANCE.onRenderLevelEnd(client);
    }
}
