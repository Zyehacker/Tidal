package cc.tidal.tidal.mixin;

import cc.tidal.tidal.GraphineGlassRenderer;
import cc.tidal.tidal.TidalMotion;
import cc.tidal.tidal.graphine.GraphineComposer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderState.class)
abstract class TidalGuiRenderStateMixin {
    @Inject(method = "reset", at = @At("HEAD"))
    private void tidal$beginRenderFrame(CallbackInfo callback) {
        TidalMotion.beginFrame();
        GraphineComposer.beginFrame(TidalMotion.frameDeltaSeconds());
        GraphineGlassRenderer.beginFrame();
    }
}
