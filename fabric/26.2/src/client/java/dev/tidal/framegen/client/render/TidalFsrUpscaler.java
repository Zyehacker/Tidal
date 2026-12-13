package dev.tidal.framegen.client.render;

import dev.tidal.framegen.TidalFrameGen;
import dev.tidal.framegen.client.render.gl.DepthTextureTarget;
import dev.tidal.framegen.client.render.gl.GlPostCore;
import dev.tidal.framegen.config.TidalFrameGenConfig;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.GpuFormat;
import org.lwjgl.opengl.GL11;
import org.lwjgl.glfw.GLFW;

public final class TidalFsrUpscaler {
   public static final TidalFsrUpscaler INSTANCE = new TidalFsrUpscaler();
   private DepthTextureTarget sceneTarget;
   private RenderTarget easuTarget;
   private GlPostCore core;
   private RenderTarget realMainTarget;
   private int lastSceneW = -1;
   private int lastSceneH = -1;
   private int lastOutW = -1;
   private int lastOutH = -1;
   private int curSceneW;
   private int curSceneH;
   private int curOutW;
   private int curOutH;
   private boolean swapActive;
   private boolean compositeDone;
   private String lastInactiveReason;
   private boolean disabledForSession;
   private String sessionDisableReason;
   private boolean loggedGpuInfo;
   private String gpuDescription;
   private long framesComposited;
   private long lastCompositeCpuNanos = -1L;

   private TidalFsrUpscaler() {
   }

   public void beginFrame(Minecraft mc) {
      this.swapActive = false;
      this.compositeDone = false;
      this.lastCompositeCpuNanos = -1L;
      if (this.disabledForSession) {
         this.lastInactiveReason = this.sessionDisableReason;
      } else if (!TidalFrameGenConfig.enabled()) {
         this.lastInactiveReason = "off in config";
      } else {
         RenderTarget main = FrameGenTargetAccess.getMainTarget(mc);
         if (!FrameGenRenderTargets.supports(main)) {
            this.lastInactiveReason = "unsupported graphics backend (OpenGL textures required)";
            return;
         }
         int outW = main.width;
         int outH = main.height;
         if (outW > 0 && outH > 0 && mc.level != null) {
            int sceneW = TidalFrameGenConfig.nativeWidth(outW, outH);
            int sceneH = TidalFrameGenConfig.nativeHeight(outW, outH);
            if (sceneW >= outW && sceneH >= outH) {
               this.lastInactiveReason = "internal resolution >= window resolution (nothing to upscale)";
            } else {
               try {
                  this.ensureTargets(outW, outH, sceneW, sceneH);
               } catch (Throwable t) {
                  this.disable("creating FSR render targets failed", t);
                  this.lastInactiveReason = this.sessionDisableReason;
                  return;
               }

               try {
                  FrameGenRenderTargets.clear(this.sceneTarget);
               } catch (Throwable t) {
                  this.disable("clearing the FSR scene target failed", t);
                  this.lastInactiveReason = this.sessionDisableReason;
                  return;
               }

               this.curSceneW = sceneW;
               this.curSceneH = sceneH;
               this.curOutW = main.width;
               this.curOutH = main.height;
               this.lastInactiveReason = null;
               this.realMainTarget = main;
               FrameGenTargetAccess.setMainTarget(mc, this.sceneTarget);
               
               this.swapActive = true;
            }
         } else {
            this.lastInactiveReason = "no world or window";
         }
      }
   }

   public boolean endFrame(Minecraft mc) {
      if (!this.swapActive) {
         return false;
      } else {
         this.swapActive = false;
         RenderTarget main = this.realMainTarget;
         this.realMainTarget = null;
         boolean composited = false;

         try {
            FrameGenTargetAccess.setMainTarget(mc, main);
            if (main != null) {
               long startNanos = System.nanoTime();
               this.composite(main);
               this.lastCompositeCpuNanos = System.nanoTime() - startNanos;
               this.compositeDone = true;
               ++this.framesComposited;
               composited = true;
            }
         } catch (Throwable t) {
            this.disable("FSR composite failed", t);
         }

         return composited;
      }
   }

   public void disable(String reason, Throwable error) {
      this.disabledForSession = true;
      this.sessionDisableReason = reason + (error != null ? ": " + String.valueOf(error) : "");
      this.swapActive = false;
      this.compositeDone = false;
      this.realMainTarget = null;
      TidalFrameGen.LOGGER.error("TidalFrameGen: {} - FSR is disabled for the rest of this session (vanilla rendering continues)", reason, error);
   }

   public boolean fsrFrameActive() {
      return TidalFrameGenConfig.enabled() && (this.swapActive || this.compositeDone);
   }

   public boolean isActive() {
      return !this.disabledForSession && TidalFrameGenConfig.enabled() && this.lastInactiveReason == null;
   }

   public String statusLine() {
      if (this.disabledForSession) {
         return "DISABLED - " + this.sessionDisableReason;
      } else if (!TidalFrameGenConfig.enabled()) {
         return null;
      } else if (this.lastInactiveReason != null) {
         return "INACTIVE - " + this.lastInactiveReason;
      } else {
         int var10000 = this.curSceneW;
         return var10000 + "x" + this.curSceneH + " -> " + this.curOutW + "x" + this.curOutH + " (" + Math.round((double)100.0F * (double)this.curSceneW / (double)Math.max(1, this.curOutW)) + "%)";
      }
   }

   public long framesComposited() {
      return this.framesComposited;
   }

   public long lastCompositeCpuNanos() {
      return this.lastCompositeCpuNanos;
   }

   public DepthTextureTarget sceneRenderTarget() {
      return this.sceneTarget;
   }

   public boolean isDisabledForSession() {
      return this.disabledForSession;
   }

   public void close() {
      if (this.sceneTarget != null) {
         this.sceneTarget.destroyBuffers();
         this.sceneTarget = null;
      }
      if (this.easuTarget != null) {
         this.easuTarget.destroyBuffers();
         this.easuTarget = null;
      }
      this.realMainTarget = null;
      this.swapActive = false;
      this.compositeDone = false;
   }

   public String gpuDescription() {
      return this.gpuDescription;
   }

   private void ensureTargets(int outW, int outH, int sceneW, int sceneH) {
      if (this.core == null) {
         this.core = GlPostCore.get();
      }

      if (this.sceneTarget == null) {
         this.sceneTarget = new DepthTextureTarget(sceneW, sceneH, true);
         this.logGpuInfo();
      } else if (this.lastSceneW != sceneW || this.lastSceneH != sceneH || this.lastOutW != outW || this.lastOutH != outH) {
         this.sceneTarget.resize(sceneW, sceneH);
         if (this.easuTarget != null) {
            this.easuTarget.resize(outW, outH);
         }
      }

      if (TidalFrameGenConfig.rcasSharpening() > 0.0F && this.easuTarget == null) {
         this.easuTarget = new TextureTarget("TidalFrameGen FSR EASU", outW, outH,
               false, GpuFormat.RGBA8_UNORM);
      }

      this.lastSceneW = sceneW;
      this.lastSceneH = sceneH;
      this.lastOutW = outW;
      this.lastOutH = outH;
   }

   private void logGpuInfo() {
      if (!this.loggedGpuInfo) {
         this.loggedGpuInfo = true;

         try {
            String var10001 = GL11.glGetString(7936);
            this.gpuDescription = var10001 + " / " + GL11.glGetString(7937) + " (" + GL11.glGetString(7938) + ")";
            TidalFrameGen.LOGGER.info("TidalFrameGen: FSR1 pipeline active on GPU: {}", this.gpuDescription);
         } catch (Throwable var2) {
            this.gpuDescription = "<unknown>";
         }

      }
   }

   private void composite(RenderTarget main) {
      this.core = GlPostCore.get();
      this.uploadEasuUbo(this.curSceneW, this.curSceneH, this.curOutW, this.curOutH);
      int easu = this.core.program("fsr_easu");
      boolean sharpen = TidalFrameGenConfig.rcasSharpening() > (double)0.0F;
      if (sharpen) {
         this.uploadRcasUbo();
         this.core.runPass(easu, FrameGenRenderTargets.framebuffer(this.easuTarget), this.easuTarget.width, this.easuTarget.height, new String[]{"InSampler"}, new int[]{FrameGenRenderTargets.textureId(this.sceneTarget.getColorTexture())}, true);
         int rcas = this.core.program("fsr_rcas");
         this.core.runPass(rcas, FrameGenRenderTargets.framebuffer(main), main.width, main.height, new String[]{"InSampler"}, new int[]{FrameGenRenderTargets.textureId(this.easuTarget.getColorTexture())}, false);
      } else {
         this.core.runPass(easu, FrameGenRenderTargets.framebuffer(main), main.width, main.height, new String[]{"InSampler"}, new int[]{FrameGenRenderTargets.textureId(this.sceneTarget.getColorTexture())}, true);
      }

      
   }

   private void uploadEasuUbo(int sceneW, int sceneH, int outW, int outH) {
      float rcpOutW = 1.0F / (float)outW;
      float rcpOutH = 1.0F / (float)outH;
      this.core.uploadUbo(new float[]{(float)sceneW * rcpOutW, (float)sceneH * rcpOutH, 0.5F * (float)sceneW * rcpOutW - 0.5F, 0.5F * (float)sceneH * rcpOutH - 0.5F, (float)sceneW, (float)sceneH, (float)outW, (float)outH});
   }

   private void uploadRcasUbo() {
      float stops = (float)(((double)100.0F - TidalFrameGenConfig.rcasSharpening()) / (double)100.0F * (double)2.0F);
      this.core.uploadUbo(new float[]{stops, 0.0F, 0.0F, 0.0F});
   }
}
