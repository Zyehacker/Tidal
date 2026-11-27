package dev.tidal.framegen.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GameRenderer.class)
public interface TidalFrameGenGameRendererAccessor {
    @Accessor("mainRenderTarget")
    @Mutable
    void tidal$setMainRenderTarget(RenderTarget target);
}
