package dev.tidal.framegen.mixin;

import cc.tidal.tidal.BetterGlassRenderer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderer.class)
public abstract class TidalBetterGlassGuiRendererMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void tidal$renderBetterGlass(GpuBufferSlice projectionMatrix, CallbackInfo ci) {
        BetterGlassRenderer.renderPending();
    }
}
