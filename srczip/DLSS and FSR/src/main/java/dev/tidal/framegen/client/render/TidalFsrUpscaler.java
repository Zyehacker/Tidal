package dev.tidal.framegen.client.render;

import dev.tidal.framegen.TidalFrameGen;
import dev.tidal.framegen.client.render.gl.DepthTextureTarget;
import dev.tidal.framegen.client.render.gl.GlPostCore;
import dev.tidal.framegen.config.TidalFrameGenConfig;
import dev.tidal.framegen.mixin.TidalFrameGenMinecraftAccessorMixin;
import net.minecraft.class_276;
import net.minecraft.class_310;
import net.minecraft.class_6367;
import org.lwjgl.opengl.GL11;

public final class TidalFsrUpscaler {
   public static final TidalFsrUpscaler INSTANCE = new TidalFsrUpscaler();
   private DepthTextureTarget sceneTarget;
   private class_276 easuTarget;
   private GlPostCore core;
   private class_276 realMainTarget;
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

   private TidalFsrUpscaler() {
   }

   public void beginFrame(class_310 mc) {
      this.swapActive = false;
      this.compositeDone = false;
      if (this.disabledForSession) {
         this.lastInactiveReason = this.sessionDisableReason;
      } else if (!TidalFrameGenConfig.enabled()) {
         this.lastInactiveReason = "off in config";
      } else {
         int outW = mc.method_22683().method_4489();
         int outH = mc.method_22683().method_4506();
         if (outW > 0 && outH > 0 && mc.field_1687 != null) {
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
                  this.sceneTarget.method_1230(false);
               } catch (Throwable t) {
                  this.disable("clearing the FSR scene target failed", t);
                  this.lastInactiveReason = this.sessionDisableReason;
                  return;
               }

               this.curSceneW = sceneW;
               this.curSceneH = sceneH;
               class_276 main = mc.method_1522();
               this.curOutW = main != null ? main.field_1482 : outW;
               this.curOutH = main != null ? main.field_1481 : outH;
               this.lastInactiveReason = null;
               this.realMainTarget = main;
               ((TidalFrameGenMinecraftAccessorMixin)mc).tidal$setMainRenderTarget(this.sceneTarget);
               this.sceneTarget.method_1235(true);
               this.swapActive = true;
            }
         } else {
            this.lastInactiveReason = "no world or window";
         }
      }
   }

   public boolean endFrame(class_310 mc) {
      if (!this.swapActive) {
         return false;
      } else {
         this.swapActive = false;
         class_276 main = this.realMainTarget;
         this.realMainTarget = null;
         boolean composited = false;

         try {
            ((TidalFrameGenMinecraftAccessorMixin)mc).tidal$setMainRenderTarget(main);
            if (main != null) {
               main.method_1235(true);
               this.composite(main);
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
      return this.swapActive || this.compositeDone;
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

   public DepthTextureTarget sceneRenderTarget() {
      return this.sceneTarget;
   }

   public boolean isDisabledForSession() {
      return this.disabledForSession;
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
         this.easuTarget = new class_6367(outW, outH, false, false);
         this.logGpuInfo();
      } else if (this.lastSceneW != sceneW || this.lastSceneH != sceneH || this.lastOutW != outW || this.lastOutH != outH) {
         this.sceneTarget.method_1234(sceneW, sceneH, false);
         this.easuTarget.method_1234(outW, outH, false);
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

   private void composite(class_276 main) {
      this.uploadEasuUbo(this.curSceneW, this.curSceneH, this.curOutW, this.curOutH);
      int easu = this.core.program("fsr_easu");
      boolean sharpen = TidalFrameGenConfig.rcasSharpening() > (double)0.0F;
      if (sharpen) {
         this.uploadRcasUbo();
         this.core.runPass(easu, this.easuTarget.field_1476, this.easuTarget.field_1482, this.easuTarget.field_1481, new String[]{"InSampler"}, new int[]{this.sceneTarget.method_30277()}, true);
         int rcas = this.core.program("fsr_rcas");
         this.core.runPass(rcas, main.field_1476, main.field_1482, main.field_1481, new String[]{"InSampler"}, new int[]{this.easuTarget.method_30277()}, false);
      } else {
         this.core.runPass(easu, main.field_1476, main.field_1482, main.field_1481, new String[]{"InSampler"}, new int[]{this.sceneTarget.method_30277()}, true);
      }

      GL11.glFinish();
   }

   private void uploadEasuUbo(int sceneW, int sceneH, int outW, int outH) {
      float rcpOutW = 1.0F / (float)outW;
      float rcpOutH = 1.0F / (float)outH;
      this.core.uploadUbo(new float[]{(float)sceneW * rcpOutW, (float)sceneH * rcpOutH, 0.5F * (float)sceneW * rcpOutW - 0.5F, 0.5F * (float)sceneH * rcpOutH - 0.5F, (float)sceneW, (float)sceneH, 0.0F, 0.0F, (float)outW, (float)outH, 0.0F, 0.0F});
   }

   private void uploadRcasUbo() {
      float stops = (float)(((double)100.0F - TidalFrameGenConfig.rcasSharpening()) / (double)100.0F * (double)2.0F);
      this.core.uploadUbo(new float[]{stops, 0.0F, 0.0F, 0.0F});
   }
}
