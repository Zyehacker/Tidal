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

import cc.tidal.tidal.CapeBackendBridge;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
public abstract class TidalAvatarCapeRenderStateMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;"
            + "Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"), require = 1)
    private void tidal$enableEquippedCape(Avatar avatar, AvatarRenderState state,
                                          float tickProgress, CallbackInfo ci) {
        if (!(avatar instanceof AbstractClientPlayer player)) return;
        Identifier cape = CapeBackendBridge.textureForPlayer(player.getUUID());
        if (cape == null || state.skin == null) return;
        PlayerSkin skin = state.skin;
        ClientAsset.Texture current = skin.cape();
        if (current == null || !cape.equals(current.texturePath())) {
            state.skin = new PlayerSkin(skin.body(),
                    new ClientAsset.ResourceTexture(cape, cape),
                    skin.elytra(), skin.model(), skin.secure());
        }
        state.showCape = true;
    }
}
