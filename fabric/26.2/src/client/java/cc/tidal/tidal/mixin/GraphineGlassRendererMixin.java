package cc.tidal.tidal.mixin;

import cc.tidal.tidal.LiquidGlassAssets;
import cc.tidal.tidal.GraphineGlassRenderer;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GraphineGlassRendererMixin {
    @Inject(method = "resize", at = @At("HEAD"))
    private void tidal$onResize(int width, int height, CallbackInfo callback) {
        GraphineGlassRenderer.onResize();
        LiquidGlassAssets.onResize();
    }
}
