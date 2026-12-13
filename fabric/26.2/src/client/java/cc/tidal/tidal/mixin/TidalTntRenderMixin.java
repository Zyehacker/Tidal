package cc.tidal.tidal.mixin;

import cc.tidal.tidal.TidalCombatOverlay;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.TntRenderer;
import net.minecraft.client.renderer.entity.state.TntRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TntRenderer.class)
public abstract class TidalTntRenderMixin {
    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/TntRenderState;"
            + "Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;"
            + "Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("TAIL"))
    private void tidal$submitTnt(TntRenderState state, PoseStack poses,
                                 SubmitNodeCollector collector, CameraRenderState camera,
                                 CallbackInfo callback) {
        TidalCombatOverlay.submitTnt(state, poses, collector, camera);
    }
}
