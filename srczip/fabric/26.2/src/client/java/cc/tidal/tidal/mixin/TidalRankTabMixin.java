/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 *
 * provided here for inspection only.
 * this notice does not claim ownership of other contributors' material.
 * no general permission is granted by graphine studios to reuse, copy,
 * modify, redistribute or create derivative works from this file.
 */

package cc.tidal.tidal.mixin;

import cc.tidal.tidal.TidalConfig;
import cc.tidal.tidal.TidalClient;
import cc.tidal.tidal.TidalNametags;
import cc.tidal.tidal.TidalNametagIconRenderer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerTabOverlay.class)
public abstract class TidalRankTabMixin {
    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
    private void tidal$addRankBadge(PlayerInfo playerInfo,
                                    CallbackInfoReturnable<Component> callback) {
        Component original = callback.getReturnValue();
        if (playerInfo == null || original == null) return;
        Component name = original;
        if (TidalConfig.showTidalRankBadges) {
            name = TidalNametags.withRankBadge(name, playerInfo.getProfile().id());
        }
        if (TidalClient.isTidalPlayer(playerInfo.getProfile().id())) {
            name = TidalNametags.withIconSpace(name);
        }
        if (name != original) callback.setReturnValue(name);
    }

    @Redirect(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;III)V"))
    private void tidal$drawNametagIcon(GuiGraphicsExtractor graphics, Font font,
                                      FormattedCharSequence text, int x, int y, int color) {
        TidalNametagIconRenderer.drawTabIcon(graphics, font, text, x, y);
        graphics.text(font, text, x, y, color);
    }
}
