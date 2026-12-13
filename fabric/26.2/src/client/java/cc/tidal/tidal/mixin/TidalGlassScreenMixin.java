/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 */

package cc.tidal.tidal.mixin;

import cc.tidal.tidal.GlassRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Starts one Composer surface request list before a screen extracts its state. */
@Mixin(Screen.class)
public abstract class TidalGlassScreenMixin {
    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"))
    private void tidal$beginGlassFrame(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                       float delta, CallbackInfo ci) {
        GlassRenderer.beginFrame();
    }
}
