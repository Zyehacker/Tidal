package dev.tidal.framegen.mixin;

import net.minecraft.class_276;
import net.minecraft.class_310;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin({class_310.class})
public interface TidalFrameGenMinecraftAccessorMixin {
   @Accessor("mainRenderTarget")
   @Mutable
   void tidal$setMainRenderTarget(class_276 var1);
}
