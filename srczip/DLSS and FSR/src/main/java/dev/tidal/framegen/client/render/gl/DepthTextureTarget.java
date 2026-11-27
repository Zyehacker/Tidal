package dev.tidal.framegen.client.render.gl;

import net.minecraft.class_6367;
import org.lwjgl.opengl.GL11;

public final class DepthTextureTarget extends class_6367 {
   private boolean depthAttached;

   public DepthTextureTarget(int width, int height, boolean useDepth) {
      super(width, height, useDepth, false);
      if (useDepth) {
         this.attachDepthTexture();
      }

   }

   private void attachDepthTexture() {
      if (this.field_1474 == 0) {
         this.field_1474 = GlPostCore.createDepthTexture(this.field_1482, this.field_1481);
      }

      GlPostCore.attachDepthTexture(this.field_1476, this.field_1474);
      this.depthAttached = true;
   }

   public void method_1234(int width, int height, boolean clearError) {
      boolean wasAttached = this.depthAttached;
      super.method_1234(width, height, clearError);
      if (this.field_1478 && wasAttached) {
         if (this.field_1474 != 0) {
            GL11.glDeleteTextures(this.field_1474);
         }

         this.field_1474 = 0;
         this.attachDepthTexture();
      }

   }

   public void method_1238() {
      if (this.depthAttached) {
         GlPostCore.detachDepthTexture(this.field_1476);
         this.depthAttached = false;
      }

      super.method_1238();
      if (this.field_1474 != 0) {
         GL11.glDeleteTextures(this.field_1474);
         this.field_1474 = 0;
      }

   }
}
