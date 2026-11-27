package cc.tidal.tsunami.mixin;

import cc.tidal.tsunami.Tsunami;
import cc.tidal.tsunami.client.render.FrameGen;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({GameRenderer.class})
public abstract class GameRendererMixin {
   @Inject(
      method = {"renderLevel"},
      at = {@At("TAIL")}
   )
   private void tsunami$renderLevelTail(DeltaTracker deltaTracker, CallbackInfo ci) {
      Minecraft mc = Minecraft.getInstance();
      try {
         FrameGen.INSTANCE.onRenderLevelEnd(mc);
      } catch (Throwable t) {
         Tsunami.LOGGER.error("Tsunami: error in frame-generation capture", t);
         FrameGen.INSTANCE.disable("error in frame-generation capture", t);
      }

   }
}
