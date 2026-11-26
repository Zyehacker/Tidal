package cc.tidal.tidal.mixin;

import cc.tidal.tidal.TidalClient;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderer.class)
abstract class GraphineGuiRendererMixin {
    @Inject(method = "render",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/render/GuiRenderer;prepare()V"))
    private void tidal$captureBackdropBeforeGuiElements(CallbackInfo callback) {
        TidalClient.GRAPHINE_BACKEND.captureBackdropForGui();
    }
}
