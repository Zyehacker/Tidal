package dev.tidal.framegen.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Minecraft.class)
public interface TidalFrameGenMinecraftAccessor {
    @Accessor("mainRenderTarget")
    @Mutable
    void tidal$setMainRenderTarget(RenderTarget target);
}
