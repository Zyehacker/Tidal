package cc.tidal.tidal.mixin;

import cc.tidal.tidal.TidalConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public abstract class TidalOwnLivingNametagMixin {
    @Inject(
            method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void tidal$showOwnNametagInThirdPerson(LivingEntity entity,
                                                   double distanceToCameraSq,
                                                   CallbackInfoReturnable<Boolean> callback) {
        Minecraft minecraft = Minecraft.getInstance();
        if (entity == minecraft.player) {
            callback.setReturnValue(TidalConfig.showOwnNametag
                    && !minecraft.options.getCameraType().isFirstPerson());
        }
    }
}
