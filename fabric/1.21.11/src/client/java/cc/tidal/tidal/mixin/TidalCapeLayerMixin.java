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
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayer.class)
public abstract class TidalCapeLayerMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true, require = 1)
    private void tidal$replaceCape(CallbackInfoReturnable<PlayerSkin> cir) {
        PlayerSkin skin = cir.getReturnValue();
        if (skin == null) return;
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        AbstractClientPlayer player = (AbstractClientPlayer) (Object) this;
        if (!client.player.getUUID().equals(player.getUUID())) return;
        Identifier cape = CapeBackendBridge.textureForPlayer(player.getUUID());
        if (cape == null) return;
        ClientAsset.Texture current = skin.cape();
        if (current != null && cape.equals(current.texturePath())) return;
        cir.setReturnValue(new PlayerSkin(skin.body(),
                new ClientAsset.ResourceTexture(cape, cape),
                skin.elytra(), skin.model(), skin.secure()));
    }
}
