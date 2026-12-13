/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 */

package cc.tidal.tidal.mixin;

import cc.tidal.tidal.GlassRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Places native glass before GUI elements, after the scene/background is ready. */
@Mixin(GuiRenderer.class)
public abstract class TidalGlassGuiRendererMixin {
    @Inject(
            method = "draw",
            at = @At("HEAD")
    )
    private void tidal$renderGlassSurfaces(CallbackInfo ci) {
        GlassRenderer.renderSurfaces(Minecraft.getInstance());
    }
}
