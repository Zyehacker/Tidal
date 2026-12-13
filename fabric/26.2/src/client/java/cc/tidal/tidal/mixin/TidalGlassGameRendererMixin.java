/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 */

package cc.tidal.tidal.mixin;

import cc.tidal.tidal.GlassRenderer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Bridges Minecraft's world and GUI render phases to the native glass backend. */
@Mixin(GameRenderer.class)
public abstract class TidalGlassGameRendererMixin {
    @Inject(method = "render", at = @At("HEAD"), require = 0)
    private void tidal$beginGlassCaptureFrame(CallbackInfo ci) {
        GlassRenderer.beginCaptureFrame();
    }

    @Inject(method = "processBlurEffect", at = @At("HEAD"), cancellable = true, require = 0)
    private void tidal$skipVanillaScreenBlur(CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        Object screen = client.gui.screen();
        if (GlassRenderer.isTidalGlassScreen(screen)) {
            ci.cancel();
        }
    }

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void tidal$captureGlassBackdrop(DeltaTracker deltaTracker, CallbackInfo ci) {
        GlassRenderer.captureBackdrop(Minecraft.getInstance());
    }

}
