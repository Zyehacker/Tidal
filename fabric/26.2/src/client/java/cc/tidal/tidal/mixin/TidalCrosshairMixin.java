package cc.tidal.tidal.mixin;

import cc.tidal.tidal.TidalScreenMarker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public abstract class TidalCrosshairMixin {
    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void tidal$hideCrosshairOnScreen(CallbackInfo ci) {
        if (Minecraft.getInstance().gui.screen() instanceof TidalScreenMarker) ci.cancel();
    }
}
