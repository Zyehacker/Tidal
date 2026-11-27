package dev.tidal.framegen.mixin;

import dev.tidal.framegen.client.render.TidalFrameGenRenderer;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.systems.GpuSurface;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class TidalFrameGenMinecraftMixin {
    @Inject(
            method = "renderFrame",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/systems/GpuSurface;blitFromTexture(Lcom/mojang/blaze3d/systems/CommandEncoder;Lcom/mojang/blaze3d/textures/GpuTextureView;)V"
            )
    )
    private void tidal$prePresent(boolean renderLevel, CallbackInfo ci) {
        TidalFrameGenRenderer.INSTANCE.onPrePresent(Minecraft.getInstance());
    }
}
