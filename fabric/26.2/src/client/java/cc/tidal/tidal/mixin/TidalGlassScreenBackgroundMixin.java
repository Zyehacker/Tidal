/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 */

package cc.tidal.tidal.mixin;

import cc.tidal.tidal.GlassRenderer;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Keeps vanilla's full-screen dim/blur out of Tidal's scene before glass composition. */
@Mixin(Screen.class)
public abstract class TidalGlassScreenBackgroundMixin {
    private static final Logger TIDAL$LOGGER = LoggerFactory.getLogger("Tidal Glass");
    private static boolean tidal$backgroundSkipLogged;

    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true, require = 0)
    private void tidal$preserveUndimmedBackdrop(CallbackInfo ci) {
        if (GlassRenderer.isTidalGlassScreen(this)) {
            ci.cancel();
            if (!tidal$backgroundSkipLogged) {
                TIDAL$LOGGER.info("Skipped vanilla screen background dim/blur for Tidal UI");
                tidal$backgroundSkipLogged = true;
            }
        }
    }
}
