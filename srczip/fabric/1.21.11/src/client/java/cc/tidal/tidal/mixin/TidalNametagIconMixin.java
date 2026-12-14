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

import cc.tidal.tidal.TidalNametagIconRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SubmitNodeStorage.class)
public abstract class TidalNametagIconMixin {
    @Inject(method = "submitNameTag", at = @At("HEAD"))
    private void tidal$submitIcon(PoseStack poses, Vec3 offset, int color, Component name,
                                  boolean normalPass, int light, double distance,
                                  CameraRenderState camera, CallbackInfo callback) {
        TidalNametagIconRenderer.submitWorldIcon(
                (SubmitNodeCollector) (Object) this, poses, offset, name,
                normalPass, light, camera);
    }
}
