/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 */

package cc.tidal.tidal.mixin;

import cc.tidal.tidal.GlassRenderer;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class TidalGlassMinecraftMixin {
    @Inject(method = "close", at = @At("HEAD"))
    private void tidal$closeGlassRenderer(CallbackInfo ci) {
        GlassRenderer.close();
    }
}
