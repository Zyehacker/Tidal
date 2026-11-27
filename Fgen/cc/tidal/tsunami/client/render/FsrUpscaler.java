package cc.tidal.tsunami.client.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.buffers.GpuBufferSlice.MappedView;
import cc.tidal.tsunami.Tsunami;
import cc.tidal.tsunami.config.TsunamiConfig;
import cc.tidal.tsunami.client.render.FrameGenTargetAccess;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import org.joml.Vector4f;

public final class FsrUpscaler {
   public static final FsrUpscaler INSTANCE = new FsrUpscaler();
   private static final boolean ENABLED = false;
   private static final long EASU_UBO_SIZE = 32L;
   private static final long RCAS_UBO_SIZE = 16L;
   private static final int UBO_USAGE = 131;
   private TextureTarget sceneTarget;
   private TextureTarget easuTarget;
   private GpuBuffer easuUbo;
   private GpuBuffer rcasUbo;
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

   private FsrUpscaler() {
   }

   public void beginFrame(Minecraft mc) {
      this.swapActive = false;
      this.compositeDone = false;
      if (!ENABLED) {
         this.lastInactiveReason = "temporarily disabled";
      } else if (this.disabledForSession) {
         this.lastInactiveReason = this.sessionDisableReason;
      } else if (!TsunamiConfig.enabled()) {
         this.lastInactiveReason = "off in config";
      } else {
         RenderTarget main = FrameGenTargetAccess.mainTarget(mc);
         if (main != null && main.width > 0 && main.height > 0 && mc.level != null && !mc.getWindow().isMinimized()) {
            int outW = main.width;
            int outH = main.height;
            int sceneW = TsunamiConfig.nativeWidth(outW, outH);
            int sceneH = TsunamiConfig.nativeHeight(outW, outH);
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
                  CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
                  encoder.clearColorAndDepthTextures(this.sceneTarget.getColorTexture(), new Vector4f(0.0F, 0.0F, 0.0F, 1.0F), this.sceneTarget.getDepthTexture(), (double)1.0F);
                  encoder.submit();
               } catch (Throwable t) {
                  this.disable("clearing the FSR scene target failed", t);
                  this.lastInactiveReason = this.sessionDisableReason;
                  return;
               }

               this.curSceneW = sceneW;
               this.curSceneH = sceneH;
               this.curOutW = outW;
               this.curOutH = outH;
               this.lastInactiveReason = null;
               this.realMainTarget = main;
               FrameGenTargetAccess.setMainTarget(mc, this.sceneTarget);
               this.swapActive = true;
            }
         } else {
            this.lastInactiveReason = "no world, render target, or visible window";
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
      Tsunami.LOGGER.error("Tsunami: {} - FSR is disabled for the rest of this session (vanilla rendering continues)", reason, error);
   }

   public boolean fsrFrameActive() {
      return this.swapActive || this.compositeDone;
   }

   public boolean isActive() {
      return ENABLED && !this.disabledForSession && TsunamiConfig.enabled() && this.lastInactiveReason == null;
   }

   public String statusLine() {
      if (!ENABLED) {
         return null;
      } else if (this.disabledForSession) {
         return "DISABLED - " + this.sessionDisableReason;
      } else if (!TsunamiConfig.enabled()) {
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

   public TextureTarget sceneRenderTarget() {
      return this.sceneTarget;
   }

   public boolean isDisabledForSession() {
      return this.disabledForSession;
   }

   public void close() {
      Minecraft mc = Minecraft.getInstance();
      if (this.realMainTarget != null) {
         FrameGenTargetAccess.setMainTarget(mc, this.realMainTarget);
      }
      this.realMainTarget = null;

      if (this.sceneTarget != null) {
         this.sceneTarget.destroyBuffers();
         this.sceneTarget = null;
      }
      if (this.easuTarget != null) {
         this.easuTarget.destroyBuffers();
         this.easuTarget = null;
      }
      if (this.easuUbo != null) {
         this.easuUbo.close();
         this.easuUbo = null;
      }
      if (this.rcasUbo != null) {
         this.rcasUbo.close();
         this.rcasUbo = null;
      }

      this.lastSceneW = -1;
      this.lastSceneH = -1;
      this.lastOutW = -1;
      this.lastOutH = -1;
      this.swapActive = false;
      this.compositeDone = false;
   }

   private void ensureTargets(int outW, int outH, int sceneW, int sceneH) {
      GpuDevice device = RenderSystem.getDevice();
      if (this.sceneTarget == null) {
         this.sceneTarget = new TextureTarget("Tsunami Scene", sceneW, sceneH, true, GpuFormat.RGBA8_UNORM);
         this.easuTarget = new TextureTarget("Tsunami EASU", outW, outH, false, GpuFormat.RGBA8_UNORM);
         this.easuUbo = device.createBuffer(() -> "Tsunami EASU UBO", 131, 32L);
         this.rcasUbo = device.createBuffer(() -> "Tsunami RCAS UBO", 131, 16L);
         this.logGpuInfo(device);
      } else if (this.lastSceneW != sceneW || this.lastSceneH != sceneH || this.lastOutW != outW || this.lastOutH != outH) {
         this.sceneTarget.resize(sceneW, sceneH);
         this.easuTarget.resize(outW, outH);
      }

      this.lastSceneW = sceneW;
      this.lastSceneH = sceneH;
      this.lastOutW = outW;
      this.lastOutH = outH;
   }

   private void logGpuInfo(GpuDevice device) {
      if (!this.loggedGpuInfo) {
         this.loggedGpuInfo = true;

         try {
            var info = device.getDeviceInfo();
            this.gpuDescription = info.vendorName() + " / " + info.name() + " (" + info.backendName() + " " + info.driverInfo() + ")";
            Tsunami.LOGGER.info("Tsunami: FSR1 pipeline active on GPU: {}", this.gpuDescription);
         } catch (Throwable var3) {
            this.gpuDescription = "<unknown>";
         }

      }
   }

   public String gpuDescription() {
      return this.gpuDescription;
   }

   private void uploadEasuUbo(CommandEncoder encoder, int sceneW, int sceneH, int outW, int outH) {
      float rcpOutW = 1.0F / (float)outW;
      float rcpOutH = 1.0F / (float)outH;
      try (MappedView view = this.easuUbo.map(true, true)) {
         Std140Builder.intoBuffer(view.data()).putVec4((float)sceneW * rcpOutW, (float)sceneH * rcpOutH, 0.5F * (float)sceneW * rcpOutW - 0.5F, 0.5F * (float)sceneH * rcpOutH - 0.5F).putVec2((float)sceneW, (float)sceneH).putVec2((float)outW, (float)outH);
      }

   }

   private void uploadRcasUbo(CommandEncoder encoder) {
      float stops = (float)(((double)100.0F - TsunamiConfig.rcasSharpening()) / (double)100.0F * (double)2.0F);
      try (MappedView view = this.rcasUbo.map(true, true)) {
         Std140Builder.intoBuffer(view.data()).putFloat(stops).putFloat(0.0F).putFloat(0.0F).putFloat(0.0F);
      }

   }

   private void composite(RenderTarget main) {
      GpuDevice device = RenderSystem.getDevice();
      CommandEncoder encoder = device.createCommandEncoder();
      this.uploadEasuUbo(encoder, this.curSceneW, this.curSceneH, this.curOutW, this.curOutH);
      boolean sharpen = TsunamiConfig.rcasSharpening() > (double)0.0F;
      if (sharpen) {
         this.uploadRcasUbo(encoder);
         RenderPass pass = encoder.createRenderPass(() -> "Tsunami EASU", this.easuTarget.getColorTextureView(), Optional.empty());

         try {
            pass.setPipeline(FsrPipelines.EASU);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("FsrConfig", this.easuUbo);
            pass.bindTexture("InSampler", this.sceneTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3, 1, 0, 0);
         } catch (Throwable var13) {
            if (pass != null) {
               try {
                  pass.close();
               } catch (Throwable var10) {
                  var13.addSuppressed(var10);
               }
            }

            throw var13;
         }

         if (pass != null) {
            pass.close();
         }

         pass = encoder.createRenderPass(() -> "Tsunami RCAS", main.getColorTextureView(), Optional.empty());

         try {
            pass.setPipeline(FsrPipelines.RCAS);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("FsrConfig", this.rcasUbo);
            pass.bindTexture("InSampler", this.easuTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.draw(3, 1, 0, 0);
         } catch (Throwable var12) {
            if (pass != null) {
               try {
                  pass.close();
               } catch (Throwable var9) {
                  var12.addSuppressed(var9);
               }
            }

            throw var12;
         }

         if (pass != null) {
            pass.close();
         }
      } else {
         RenderPass pass = encoder.createRenderPass(() -> "Tsunami EASU", main.getColorTextureView(), Optional.empty());

         try {
            pass.setPipeline(FsrPipelines.EASU);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("FsrConfig", this.easuUbo);
            pass.bindTexture("InSampler", this.sceneTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3, 1, 0, 0);
         } catch (Throwable var11) {
            if (pass != null) {
               try {
                  pass.close();
               } catch (Throwable var8) {
                  var11.addSuppressed(var8);
               }
            }

            throw var11;
         }

         if (pass != null) {
            pass.close();
         }
      }

      encoder.submit();
   }
}
