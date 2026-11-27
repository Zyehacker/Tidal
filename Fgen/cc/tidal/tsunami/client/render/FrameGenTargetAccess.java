package cc.tidal.tsunami.client.render;

import cc.tidal.tsunami.mixin.GameRendererAccessorMixin;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;

public final class FrameGenTargetAccess {
   private FrameGenTargetAccess() {
   }

   public static RenderTarget mainTarget(Minecraft client) {
      return client.gameRenderer.mainRenderTarget();
   }

   public static void setMainTarget(Minecraft client, RenderTarget target) {
      ((GameRendererAccessorMixin)(Object)client.gameRenderer).tsunami$setMainRenderTarget(target);
   }

   public static Camera mainCamera(Minecraft client) {
      return client.gameRenderer.mainCamera();
   }
}
