package cc.tidal.tidal.mixin;

import cc.tidal.tidal.TidalConfig;
import cc.tidal.tidal.TidalClient;
import cc.tidal.tidal.TidalNametags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderer.class)
public abstract class TidalOwnNametagMixin {
    @Inject(method = "shouldShowName", at = @At("HEAD"), cancellable = true)
    private void tidal$showOwnNametag(Entity entity, double distanceToCameraSq,
                                      CallbackInfoReturnable<Boolean> callback) {
        Minecraft minecraft = Minecraft.getInstance();
        if (entity == minecraft.player) {
            callback.setReturnValue(TidalConfig.showOwnNametag
                    && !minecraft.options.getCameraType().isFirstPerson());
        }
    }

    @Inject(method = "getNameTag", at = @At("RETURN"), cancellable = true)
    private void tidal$addLogoToOwnNametag(Entity entity,
                                           CallbackInfoReturnable<Component> callback) {
        Minecraft minecraft = Minecraft.getInstance();
        Component original = callback.getReturnValue();
        if (!(entity instanceof Player player) || original == null) return;
        Component name = TidalNametags.withNameEffect(original, player.getUUID());
        if (TidalConfig.showTidalRankNametags) {
            name = TidalNametags.withRankBadge(name, player.getUUID());
        }
        if (entity == minecraft.player) {
            if (TidalConfig.showOwnNametag
                    && !minecraft.options.getCameraType().isFirstPerson()) {
                name = TidalNametags.withIconSpace(name);
            }
        } else if (TidalClient.isTidalPlayer(player.getUUID())) {
            name = TidalNametags.withIconSpace(name);
        }
        if (name != original) callback.setReturnValue(name);
    }
}
