package dev.tidal.framegen.client.render.gl;

import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.tidal.framegen.client.render.FrameGenRenderTargets;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

public final class GlTarget {
   private int fbo;
   private GpuTexture colorTex;
   private GpuTexture depthTex;
   private int width;
   private int height;
   private final boolean hasColor;
   private final boolean hasDepth;
   private final GpuFormat depthFormat;
   private final String label;

   public GlTarget(String label, int width, int height, boolean hasDepth) {
      this(label, width, height, true, hasDepth, GlPostCore.DEFAULT_DEPTH_FORMAT);
   }

   public GlTarget(String label, int width, int height, boolean hasDepth, GpuFormat depthFormat) {
      this(label, width, height, true, hasDepth, depthFormat);
   }

   public static GlTarget depthOnly(String label, int width, int height, GpuFormat depthFormat) {
      return new GlTarget(label, width, height, false, true, depthFormat);
   }

   private GlTarget(String label, int width, int height, boolean hasColor, boolean hasDepth,
                    GpuFormat depthFormat) {
      this.label = label;
      this.hasColor = hasColor;
      this.hasDepth = hasDepth;
      this.depthFormat = depthFormat;
      this.width = Math.max(1, width);
      this.height = Math.max(1, height);
      this.create();
   }

   private void create() {
      RenderSystem.assertOnRenderThread();
      int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
      int previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
      try {
         int usage = GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST
               | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT;
         if (this.hasColor) {
            this.colorTex = RenderSystem.getDevice().createTexture(
                  this.label + " Color", usage, GpuFormat.RGBA8_UNORM,
                  this.width, this.height, 1, 1);
         }
         if (this.hasDepth) {
            if (!this.depthFormat.hasDepthAspect()) {
               throw new IllegalArgumentException("Depth target requires a depth-capable GpuFormat: "
                     + this.depthFormat);
            }
            this.depthTex = RenderSystem.getDevice().createTexture(
                  this.label + " Depth", usage, this.depthFormat,
                  this.width, this.height, 1, 1);
         }

         if (this.hasColor) {
            this.fbo = GL30.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.fbo);
            if (this.colorTex != null) {
               GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                     GL11.GL_TEXTURE_2D, FrameGenRenderTargets.textureId(this.colorTex), 0);
            }
            if (this.depthTex != null) {
               GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER,
                     GlPostCore.depthAttachmentPoint(this.depthFormat), GL11.GL_TEXTURE_2D,
                     FrameGenRenderTargets.textureId(this.depthTex), 0);
            }
            if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
               throw new IllegalStateException("TidalFrameGen: " + this.label
                     + " framebuffer incomplete (" + this.width + "x" + this.height + ")");
            }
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
      return this.colorTex == null ? 0 : FrameGenRenderTargets.textureId(this.colorTex);
   }

   public int depthTexture() {
      return this.depthTex == null ? 0 : FrameGenRenderTargets.textureId(this.depthTex);
   }

   public GpuTexture colorGpuTexture() {
      return this.colorTex;
   }

   public GpuTexture depthGpuTexture() {
      return this.depthTex;
   }

   public int width() {
      return this.width;
   }

   public int height() {
      return this.height;
   }

   public GpuFormat depthFormat() {
      return this.depthFormat;
   }

   public boolean hasDepth() {
      return this.hasDepth;
   }

   public void copyDepthInto(GlTarget dst) {
      copyTexture(this.depthTex, dst.depthTex, this.width, this.height);
   }

   public void copyColorInto(GlTarget dst) {
      copyTexture(this.colorTex, dst.colorTex, this.width, this.height);
   }

   public void destroy() {
      RenderSystem.assertOnRenderThread();
      if (this.fbo != 0) {
         GL30.glDeleteFramebuffers(this.fbo);
         this.fbo = 0;
      }

      if (this.colorTex != null) {
         this.colorTex.close();
         this.colorTex = null;
      }

      if (this.depthTex != null) {
         this.depthTex.close();
         this.depthTex = null;
      }

   }

   private static void copyTexture(GpuTexture source, GpuTexture destination,
                                   int width, int height) {
      if (source == null || destination == null) {
         throw new IllegalStateException("Cannot copy an absent frame-generation texture");
      }
      if (source.getFormat() != destination.getFormat()
            || source.getWidth(0) != width || source.getHeight(0) != height
            || destination.getWidth(0) != width || destination.getHeight(0) != height
            || source.getMipLevels() != 1 || destination.getMipLevels() != 1
            || source.getDepthOrLayers() != 1 || destination.getDepthOrLayers() != 1) {
         throw new IllegalStateException("Incompatible frame-generation texture copy: "
               + source.getFormat() + " " + source.getWidth(0) + "x" + source.getHeight(0)
               + " -> " + destination.getFormat() + " " + destination.getWidth(0) + "x"
               + destination.getHeight(0));
      }
      if ((source.usage() & GpuTexture.USAGE_COPY_SRC) == 0
            || (destination.usage() & GpuTexture.USAGE_COPY_DST) == 0) {
         throw new IllegalStateException("Frame-generation texture copy usage flags are missing");
      }
      RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
            source, destination, 0, 0, 0, 0, 0, width, height);
   }

   public void copyColorFrom(GpuTexture source, int width, int height) {
      copyTexture(source, this.colorTex, width, height);
   }

   public void copyDepthFrom(GpuTexture source, int width, int height) {
      copyTexture(source, this.depthTex, width, height);
   }
}
