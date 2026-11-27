package dev.tidal.framegen.client.render.gl;

import com.mojang.blaze3d.opengl.GlStateManager;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

public final class GlTarget {
   private int fbo;
   private int colorTex;
   private int depthTex;
   private int width;
   private int height;
   private final boolean hasDepth;
   private final String label;

   public GlTarget(String label, int width, int height, boolean hasDepth) {
      this.label = label;
      this.hasDepth = hasDepth;
      this.width = Math.max(1, width);
      this.height = Math.max(1, height);
      this.create();
   }

   private void create() {
      int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
      int previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
      this.fbo = GL30.glGenFramebuffers();
      try {
         this.colorTex = GlPostCore.createColorTexture(this.width, this.height, true);
         GlStateManager._glBindFramebuffer(36160, this.fbo);
         GL30.glFramebufferTexture2D(36160, 36064, 3553, this.colorTex, 0);
         if (this.hasDepth) {
            this.depthTex = GlPostCore.createDepthTexture(this.width, this.height);
            GL30.glFramebufferTexture2D(36160, 36096, 3553, this.depthTex, 0);
         }

         if (GL30.glCheckFramebufferStatus(36160) != 36053) {
            throw new IllegalStateException("TidalFrameGen: " + this.label
                  + " framebuffer incomplete (" + this.width + "x" + this.height + ")");
         }
      } catch (RuntimeException exception) {
         this.destroy();
         throw exception;
      } finally {
         GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
         GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
      }
   }

   public void resize(int newWidth, int newHeight) {
      newWidth = Math.max(1, newWidth);
      newHeight = Math.max(1, newHeight);
      if (newWidth != this.width || newHeight != this.height) {
         this.destroy();
         this.width = newWidth;
         this.height = newHeight;
         this.create();
      }
   }

   public void clear() {
      GlPostCore.clearColorAndDepth(this.fbo, this.hasDepth);
   }

   public int fbo() {
      return this.fbo;
   }

   public int colorTexture() {
      return this.colorTex;
   }

   public int depthTexture() {
      return this.depthTex;
   }

   public int width() {
      return this.width;
   }

   public int height() {
      return this.height;
   }

   public boolean hasDepth() {
      return this.hasDepth;
   }

   public void copyDepthInto(GlTarget dst) {
      GlPostCore.blitDepth(this.fbo, dst.fbo, this.width, this.height);
   }

   public void copyColorInto(GlTarget dst) {
      GlPostCore.blitColor(this.fbo, dst.fbo, this.width, this.height);
   }

   public void readColorRgba(ByteBuffer rgba) {
      GlPostCore.readColor(this.fbo, this.width, this.height, rgba);
   }

   public void destroy() {
      if (this.fbo != 0) {
         GL30.glDeleteFramebuffers(this.fbo);
         this.fbo = 0;
      }

      if (this.colorTex != 0) {
         GL11.glDeleteTextures(this.colorTex);
         this.colorTex = 0;
      }

      if (this.depthTex != 0) {
         GL11.glDeleteTextures(this.depthTex);
         this.depthTex = 0;
      }

   }
}
