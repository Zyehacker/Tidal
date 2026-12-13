package dev.tidal.framegen.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.tidal.framegen.AdaptiveFramePacer;
import dev.tidal.framegen.TidalFrameGen;
import dev.tidal.framegen.client.render.gl.DepthTextureTarget;
import dev.tidal.framegen.client.render.gl.GlPostCore;
import dev.tidal.framegen.client.render.gl.GlTarget;
import dev.tidal.framegen.config.TidalFrameGenConfig;
import java.util.Arrays;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.phys.Vec3;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.GpuFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.client.Camera;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuSurface;
import com.mojang.blaze3d.systems.SurfaceException;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;

public final class TidalFrameGenRenderer {
   public static final TidalFrameGenRenderer INSTANCE = new TidalFrameGenRenderer();
   private static final double MIN_FRAME_SECONDS = 0.001;
   private static final boolean SHADER_PIPELINE = FabricLoader.getInstance().isModLoaded("iris") || FabricLoader.getInstance().isModLoaded("oculus");
   private final Matrix4f prevViewRotation = new Matrix4f();
   private final Matrix4f currViewRotation = new Matrix4f();
   private final Matrix4f currProjection = new Matrix4f();
   private final Matrix4f prevProjection = new Matrix4f();
   private final Matrix4f rotDelta = new Matrix4f();
   private final AdaptiveFramePacer framePacer = new AdaptiveFramePacer();
   private double prevPosX;
   private double prevPosY;
   private double prevPosZ;
   private double currPosX;
   private double currPosY;
   private double currPosZ;
   private double camDeltaX;
   private double camDeltaY;
   private double camDeltaZ;
   private double realFrameSeconds = 0.016666666666666666;
   private long lastCaptureNanos;
   private boolean hasCameraDelta;
   private boolean hasPrevCamera;
   private GlTarget[] worldSnapshots = new GlTarget[2];
   private final boolean[] worldSnapshotReady = new boolean[2];
   private int worldW = -1;
   private int worldH = -1;
   private GlTarget[] hudSnapshots = new GlTarget[2];
   private final boolean[] hudSnapshotReady = new boolean[2];
   private int hudW = -1;
   private int hudH = -1;
   private GlTarget[] handDepthSnapshots = new GlTarget[2];
   private final boolean[] handDepthSnapshotReady = new boolean[2];
   private int handDepthW = -1;
   private int handDepthH = -1;
   private int depthW = -1;
   private int depthH = -1;
   private int captureParity;
   private GlTarget[] depthSnapshots = new GlTarget[2];
   private final boolean[] depthSnapshotReady = new boolean[2];
   private GlTarget[] mvTargets = new GlTarget[2];
   private RenderTarget syntheticTarget;
   private boolean mvFresh;
   private boolean depthCaptured;
   private boolean syntheticPending;
   private int pendingSyntheticCount;
   private long syntheticFrames;
   private boolean disabledForSession;
   private String disableReason;
   private String inactiveReason;
   private ClientLevel lastLevel;
   private boolean frameGenerationWasEnabled;
   private long diagnosticsStartedNanos;
   private int diagnosticsRenderedFrames;
   private int diagnosticsGeneratedFrames;
   private int diagnosticsErrors;
   private long diagnosticsFrameGenCpuNanos;
   private int diagnosticsFrameGenSamples;
   private boolean diagnosticsEnabled;
   private int historyRenderWidth = -1;
   private int historyRenderHeight = -1;
   private int historyOutputWidth = -1;
   private int historyOutputHeight = -1;
   private long overBudgetSinceNanos;
   private GpuFormat depthFormatValue = GlPostCore.DEFAULT_DEPTH_FORMAT;

   private GpuFormat depthFormatOf(RenderTarget src) {
      GpuTexture depth = src.getDepthTexture();
      if (depth == null || !depth.getFormat().hasDepthAspect()) {
         throw new IllegalStateException("Frame-generation source has no depth-capable texture");
      }
      if (depth.getFormat() != this.depthFormatValue) {
         this.depthFormatValue = depth.getFormat();
         TidalFrameGen.LOGGER.info("TidalFrameGen: source depth format {}", this.depthFormatValue);
      }
      return this.depthFormatValue;
   }

   private TidalFrameGenRenderer() {
   }

   public void onWorldRenderEnd(Minecraft mc) {
      boolean incompleteCapture = this.depthCaptured || this.syntheticPending;
      this.depthCaptured = false;
      this.syntheticPending = false;
      this.mvFresh = false;
      this.pendingSyntheticCount = 0;
      this.inactiveReason = null;
      if (incompleteCapture) {
         this.resetFrameHistory();
      }
      if (mc.level != this.lastLevel) {
         this.lastLevel = mc.level;
         if (mc.level == null) {
            this.close();
         } else {
            this.resetFrameHistory();
         }
      }
      if (this.disabledForSession) {
         this.inactiveReason = this.disableReason;
      } else if (!TidalFrameGenConfig.frameGeneration()) {
         if (this.frameGenerationWasEnabled) {
            this.close();
         }
         this.frameGenerationWasEnabled = false;
      } else {
         if (!this.frameGenerationWasEnabled) {
            this.resetFrameHistory();
         }
         this.frameGenerationWasEnabled = true;
         if (mc.level != null && !minimized(mc)) {
            RenderTarget main = FrameGenTargetAccess.getMainTarget(mc);
            if (!FrameGenRenderTargets.supports(main)) {
               this.resetFrameHistory();
               this.inactiveReason = "unsupported graphics backend (OpenGL required)";
               return;
            }
            this.updateHistoryDimensions(mc);
            this.captureParity = 1 - this.captureParity;

            try {
               if (!this.captureCameraState(mc)) {
                  this.resetFrameHistory();
                  return;
               }

               int refreshRate = displayRefreshRate(mc);
               // Cap synthetic frames: more than one at low FPS costs more than it gains.
               this.pendingSyntheticCount = Math.min(1, this.framePacer.framesToGenerate(
                     this.realFrameSeconds, refreshRate));
               if (!hasOutputDemand(this.realFrameSeconds, refreshRate)) {
                  this.invalidateSnapshots();
                  return;
               }

               this.copyDepthSnapshot(mc);
               this.depthCaptured = true;
            } catch (Throwable t) {
               this.disable("capturing the world depth failed", t);
               this.inactiveReason = this.disableReason;
            }

         }
      }
   }

   private void invalidateSnapshots() {
      Arrays.fill(this.worldSnapshotReady, false);
      Arrays.fill(this.hudSnapshotReady, false);
      Arrays.fill(this.depthSnapshotReady, false);
      Arrays.fill(this.handDepthSnapshotReady, false);
      this.mvFresh = false;
      this.depthCaptured = false;
      this.syntheticPending = false;
   }

   private static boolean hasOutputDemand(double frameSeconds, int refreshRate) {
      return frameSeconds > 1.0 / refreshRate
            && frameSeconds <= AdaptiveFramePacer.MAX_SOURCE_FRAME_SECONDS;
   }

   private static int displayRefreshRate(Minecraft mc) {
      long monitor = GLFW.glfwGetWindowMonitor(mc.getWindow().handle());
      if (monitor == 0L) {
         monitor = GLFW.glfwGetPrimaryMonitor();
      }
      GLFWVidMode mode = monitor == 0L ? null : GLFW.glfwGetVideoMode(monitor);
      return mode == null || mode.refreshRate() <= 0 ? 60 : mode.refreshRate();
   }

   private void resetFrameHistory() {
      Arrays.fill(this.worldSnapshotReady, false);
      Arrays.fill(this.hudSnapshotReady, false);
      Arrays.fill(this.depthSnapshotReady, false);
      Arrays.fill(this.handDepthSnapshotReady, false);
      this.captureParity = 0;
      this.hasCameraDelta = false;
      this.hasPrevCamera = false;
      this.lastCaptureNanos = 0L;
      this.realFrameSeconds = 1.0 / 60.0;
      this.syntheticPending = false;
      this.depthCaptured = false;
      this.pendingSyntheticCount = 0;
      this.framePacer.reset();
      this.mvFresh = false;
   }

   private void updateHistoryDimensions(Minecraft mc) {
      RenderTarget renderTarget = FrameGenTargetAccess.getMainTarget(mc);
      if (renderTarget == null) {
         return;
      }
      int renderWidth = renderTarget.width;
      int renderHeight = renderTarget.height;
      int outputWidth = mc.getWindow().getWidth();
      int outputHeight = mc.getWindow().getHeight();
      if (renderWidth <= 0 || renderHeight <= 0 || outputWidth <= 0 || outputHeight <= 0) {
         return;
      }
      if (this.historyRenderWidth > 0
            && (this.historyRenderWidth != renderWidth
                  || this.historyRenderHeight != renderHeight
                  || this.historyOutputWidth != outputWidth
                  || this.historyOutputHeight != outputHeight)) {
         this.resetFrameHistory();
      }
      this.historyRenderWidth = renderWidth;
      this.historyRenderHeight = renderHeight;
      this.historyOutputWidth = outputWidth;
      this.historyOutputHeight = outputHeight;
   }

   public void onRenderLevelEnd(Minecraft mc) {
      if (!this.disabledForSession && this.depthCaptured) {
         try {
            this.captureWorldSnapshot(mc);
            this.captureHandDepthMask(mc);
            if (this.pendingSyntheticCount > 0
                  && TidalFrameGenConfig.frameGenMode()
                        == TidalFrameGenConfig.FrameGenMode.MOTION_VECTORS
                  && this.hasCameraDelta && this.hasPrevCamera) {
               this.renderMotionVectorPass();
               this.mvFresh = true;
            }

            this.syntheticPending = true;
         } catch (Throwable t) {
            this.disable("capturing the world frame failed", t);
            this.inactiveReason = this.disableReason;
         }

      }
   }

   public void onPrePresent(Minecraft mc) {
      this.generateSynthetics(mc);
      this.recordDiagnostics(mc);
   }

   private void recordDiagnostics(Minecraft mc) {
      if (!TidalFrameGenConfig.enabled() && !TidalFrameGenConfig.frameGeneration()) {
         if (this.diagnosticsEnabled) {
            this.diagnosticsStartedNanos = 0L;
            this.diagnosticsRenderedFrames = 0;
            this.diagnosticsGeneratedFrames = 0;
            this.diagnosticsErrors = 0;
            this.diagnosticsFrameGenCpuNanos = 0L;
            this.diagnosticsFrameGenSamples = 0;
            this.diagnosticsEnabled = false;
         }
         return;
      }

      this.diagnosticsEnabled = true;
      long now = System.nanoTime();
      if (this.diagnosticsStartedNanos == 0L) {
         this.diagnosticsStartedNanos = now;
      }
      ++this.diagnosticsRenderedFrames;
      long elapsedNanos = now - this.diagnosticsStartedNanos;
      if (elapsedNanos < 5_000_000_000L) {
         return;
      }

      double seconds = elapsedNanos / 1_000_000_000.0;
      RenderTarget output = FrameGenTargetAccess.getMainTarget(mc);
      DepthTextureTarget scene = TidalFsrUpscaler.INSTANCE.sceneRenderTarget();
      boolean fsrActive = TidalFsrUpscaler.INSTANCE.fsrFrameActive() && scene != null;
      int inputWidth = fsrActive ? scene.width
            : Math.max(0, this.worldW);
      int inputHeight = fsrActive ? scene.height
            : Math.max(0, this.worldH);
      int outputWidth = output == null ? 0 : output.width;
      int outputHeight = output == null ? 0 : output.height;
      double frameGenCpuMillis = this.diagnosticsFrameGenSamples == 0 ? -1.0
            : this.diagnosticsFrameGenCpuNanos
                  / (double)this.diagnosticsFrameGenSamples / 1_000_000.0;
      long fsrCpuNanos = TidalFsrUpscaler.INSTANCE.lastCompositeCpuNanos();
      double fsrCpuMillis = fsrCpuNanos < 0L ? -1.0
            : fsrCpuNanos / 1_000_000.0;
      TidalFrameGen.LOGGER.info(
            "Runtime diagnostics: game-rendered {} FPS, generated-only {} FPS, input {}x{}, output {}x{}, mode {}, display refresh {} Hz, FSR {}, FrameGen CPU+present wall {} ms, FSR composite CPU wall {} ms, GPU timings unavailable, generation errors {}",
            Math.round(this.diagnosticsRenderedFrames / seconds),
            Math.round(this.diagnosticsGeneratedFrames / seconds),
            inputWidth, inputHeight, outputWidth, outputHeight,
            TidalFrameGenConfig.frameGenMode(), displayRefreshRate(mc),
            TidalFrameGenConfig.enabled(),
            frameGenCpuMillis < 0.0 ? "n/a" : Math.round(frameGenCpuMillis * 10.0) / 10.0,
            fsrCpuMillis < 0.0 ? "n/a" : Math.round(fsrCpuMillis * 10.0) / 10.0,
            this.diagnosticsErrors);
      this.diagnosticsStartedNanos = now;
      this.diagnosticsRenderedFrames = 0;
      this.diagnosticsGeneratedFrames = 0;
      this.diagnosticsErrors = 0;
      this.diagnosticsFrameGenCpuNanos = 0L;
      this.diagnosticsFrameGenSamples = 0;
   }

   private void generateSynthetics(Minecraft mc) {
      if (this.syntheticPending) {
         this.syntheticPending = false;
         this.depthCaptured = false;
         if (!minimized(mc)) {
            try {
               this.captureHudSnapshot(mc);
            } catch (Throwable t) {
               this.disable("copying the finished frame failed", t);
               this.inactiveReason = this.disableReason;
               return;
            }

            if (mc.gui.screen() == null) {
               if (this.realFrameSeconds <= AdaptiveFramePacer.MAX_SOURCE_FRAME_SECONDS) {
                  if (this.hasCameraDelta && this.worldSnapshotReady[this.captureParity] && this.depthSnapshotReady[this.captureParity] && this.handDepthSnapshotReady[this.captureParity] && this.hudSnapshotReady[this.captureParity] && this.worldSnapshotReady[1 - this.captureParity] && this.depthSnapshotReady[1 - this.captureParity] && this.handDepthSnapshotReady[1 - this.captureParity] && this.hudSnapshotReady[1 - this.captureParity]) {
                     boolean mvec = TidalFrameGenConfig.frameGenMode() == TidalFrameGenConfig.FrameGenMode.MOTION_VECTORS;
                     int count = this.pendingSyntheticCount;
                     this.pendingSyntheticCount = 0;
                     if (count > 0 && (!mvec || this.mvFresh)) {
                        boolean firstSequence = this.syntheticFrames == 0L;

                        try {
                           for(int k = 1; k <= count; ++k) {
                              if (this.disabledForSession) break;
                              float t = (float)k / (float)(count + 1);
                              this.renderSyntheticFrame(mc, t, mvec);

                              ++this.syntheticFrames;
                           }

                           if (firstSequence && this.syntheticFrames > 0L) {
                              TidalFrameGen.LOGGER.info("TidalFrameGen: first synthetic frame sequence rendered ({}x{}, {} per real frame)", new Object[]{this.worldW, this.worldH, count});
                           }
                        } catch (Throwable t) {
                           ++this.diagnosticsErrors;
                           this.disable("rendering the synthetic frame failed", t);
                           this.inactiveReason = this.disableReason;
                        }
                     }
                  }
               }
            }
         }
      }
   }

   public void disable(String reason, Throwable error) {
      this.disabledForSession = true;
      this.disableReason = reason + (error != null ? ": " + String.valueOf(error) : "");
      this.syntheticPending = false;
      this.depthCaptured = false;
      this.close();
      TidalFrameGen.LOGGER.error("TidalFrameGen: {} - frame generation is disabled for the rest of this session", reason, error);
   }

   public String statusLine() {
      if (this.disabledForSession) {
         return "Disabled";
      }
      if (!TidalFrameGenConfig.frameGeneration()) {
         return "Disabled";
      }
      if (this.inactiveReason != null) {
         return "Inactive";
      }
      return this.syntheticFrames == 0L ? "Adaptive" : "Active";
   }

   public boolean isDisabledForSession() {
      return this.disabledForSession;
   }

   public void close() {
      for (GlTarget[] targets : new GlTarget[][] {
            this.worldSnapshots, this.hudSnapshots, this.handDepthSnapshots,
            this.depthSnapshots, this.mvTargets
      }) {
         for (int i = 0; i < targets.length; i++) {
            if (targets[i] != null) {
               targets[i].destroy();
               targets[i] = null;
            }
         }
      }
      if (this.syntheticTarget != null) {
         this.syntheticTarget.destroyBuffers();
         this.syntheticTarget = null;
      }
      GlPostCore.destroyInstance();
      FrameGenRenderTargets.destroyAll();
      this.resetFrameHistory();
      this.syntheticFrames = 0L;
      this.overBudgetSinceNanos = 0L;
      this.worldW = this.worldH = this.hudW = this.hudH = -1;
      this.handDepthW = this.handDepthH = this.depthW = this.depthH = -1;
      this.historyRenderWidth = this.historyRenderHeight = -1;
      this.historyOutputWidth = this.historyOutputHeight = -1;
   }

   private static boolean minimized(Minecraft mc) {
      return mc.getWindow().isMinimized();
   }

   private GlTarget currentMvTarget() {
      return this.mvTargets[this.captureParity];
   }

   private boolean captureCameraState(Minecraft mc) {
      Matrix4f projection = mc.gameRenderer.gameRenderState().levelRenderState
            .cameraRenderState.projectionMatrix;
      Camera camera = FrameGenTargetAccess.mainCamera(mc);
      if (projection != null && camera != null) {
         Quaternionf conj = (new Quaternionf(camera.rotation())).conjugate();
         Matrix4f newViewRotation = (new Matrix4f()).rotation(conj);
         Matrix4f newProjection = new Matrix4f(projection);
         Vec3 pos = camera.position();
         double newX = pos.x;
         double newY = pos.y;
         double newZ = pos.z;
         if (newViewRotation.isFinite() && newProjection.isFinite() && Double.isFinite(newX) && Double.isFinite(newY) && Double.isFinite(newZ) && (!(Math.abs(newProjection.m00() - 1.0F) < 1.0E-6F) || !(Math.abs(newProjection.m11() - 1.0F) < 1.0E-6F) || !(Math.abs(newProjection.m22() - 1.0F) < 1.0E-6F))) {
            if (this.hasCameraDelta) {
               Matrix4f cameraRotationDelta = new Matrix4f(newViewRotation)
                     .mul(new Matrix4f(this.currViewRotation).invert());
               Quaternionf deltaRotation = cameraRotationDelta
                     .getNormalizedRotation(new Quaternionf());
               double dx = newX - this.currPosX;
               double dy = newY - this.currPosY;
               double dz = newZ - this.currPosZ;
               boolean cameraCut = !newProjection.equals(this.currProjection, 1.0E-5F)
                     || dx * dx + dy * dy + dz * dz > 64.0
                     || Math.abs(deltaRotation.w) < 0.70710677F;
               if (cameraCut) {
                  this.resetFrameHistory();
               }
            }
            this.prevProjection.set(this.currProjection);
            this.prevViewRotation.set(this.currViewRotation);
            this.prevPosX = this.currPosX;
            this.prevPosY = this.currPosY;
            this.prevPosZ = this.currPosZ;
            this.currViewRotation.set(newViewRotation);
            this.currProjection.set(newProjection);
            this.currPosX = newX;
            this.currPosY = newY;
            this.currPosZ = newZ;
            if (this.hasCameraDelta) {
               this.rotDelta.set(this.currViewRotation).mul((new Matrix4f(this.prevViewRotation)).invert());
               this.camDeltaX = this.currPosX - this.prevPosX;
               this.camDeltaY = this.currPosY - this.prevPosY;
               this.camDeltaZ = this.currPosZ - this.prevPosZ;
            } else {
               this.rotDelta.identity();
               this.camDeltaX = (double)0.0F;
               this.camDeltaY = (double)0.0F;
               this.camDeltaZ = (double)0.0F;
            }

            this.hasPrevCamera = this.hasCameraDelta;
            this.hasCameraDelta = true;
            long now = System.nanoTime();
            if (this.lastCaptureNanos != 0L) {
               double measured = (double)(now - this.lastCaptureNanos) / (double)1.0E9F;
               this.realFrameSeconds = net.minecraft.util.Mth.clamp(measured, 0.001, (double)1.0F);
            }

            this.lastCaptureNanos = now;
            return true;
         } else {
            return false;
         }
      } else {
         throw new IllegalStateException("camera state not available");
      }
   }

   private void copyDepthSnapshot(Minecraft mc) {
      if (TidalFsrUpscaler.INSTANCE.fsrFrameActive() && TidalFsrUpscaler.INSTANCE.sceneRenderTarget() != null) {
         DepthTextureTarget scene = TidalFsrUpscaler.INSTANCE.sceneRenderTarget();
         GpuTexture depth = scene.getDepthTexture();
         this.ensureDepthResources(scene.width, scene.height, this.depthFormatOf(scene));
         this.depthSnapshots[this.captureParity].copyDepthFrom(depth, this.depthW, this.depthH);
         this.depthSnapshotReady[this.captureParity] = true;
      } else {
         RenderTarget depthOwner = FrameGenTargetAccess.getMainTarget(mc);
         if (depthOwner != null && depthOwner.getDepthTexture() != null) {
            GpuTexture depth = depthOwner.getDepthTexture();
            this.ensureDepthResources(depthOwner.width, depthOwner.height, this.depthFormatOf(depthOwner));
            this.depthSnapshots[this.captureParity].copyDepthFrom(depth, this.depthW, this.depthH);
            this.depthSnapshotReady[this.captureParity] = true;
         } else {
            throw new IllegalStateException("no depth attachment to copy");
         }
      }
   }

   private void captureWorldSnapshot(Minecraft mc) {
      RenderTarget main = FrameGenTargetAccess.getMainTarget(mc);
      if (main == null) {
         throw new IllegalStateException("main render target missing");
      } else {
         RenderTarget source = TidalFsrUpscaler.INSTANCE.fsrFrameActive()
               && TidalFsrUpscaler.INSTANCE.sceneRenderTarget() != null
               ? TidalFsrUpscaler.INSTANCE.sceneRenderTarget() : main;
         this.ensureWorldSnapshot(source.width, source.height);
         this.copyMainColorInto(source, this.worldSnapshots[this.captureParity],
               source.width, source.height);

         this.worldSnapshotReady[this.captureParity] = true;
      }
   }

   private void copyMainColorInto(RenderTarget src, GlTarget dst, int w, int h) {
      GpuTexture color = src.getColorTexture();
      if (color == null) {
         throw new IllegalStateException("Frame-generation source has no color texture");
      }
      dst.copyColorFrom(color, w, h);
   }

   private void captureHandDepthMask(Minecraft mc) {
      RenderTarget depthOwner = TidalFsrUpscaler.INSTANCE.fsrFrameActive()
            && TidalFsrUpscaler.INSTANCE.sceneRenderTarget() != null
            ? TidalFsrUpscaler.INSTANCE.sceneRenderTarget()
            : FrameGenTargetAccess.getMainTarget(mc);
      if (depthOwner != null && depthOwner.getDepthTexture() != null) {
         GpuTexture depth = depthOwner.getDepthTexture();
         GpuFormat handFormat = this.depthFormatOf(depthOwner);
         if (this.handDepthSnapshots[this.captureParity] == null || this.handDepthW != depthOwner.width || this.handDepthH != depthOwner.height || this.handDepthSnapshots[this.captureParity].depthFormat() != handFormat) {
            this.closeHandDepthSlots();

            for(int i = 0; i < this.handDepthSnapshots.length; ++i) {
               this.handDepthSnapshots[i] = GlTarget.depthOnly(
                     "TidalFrameGen FG HandDepth", depthOwner.width, depthOwner.height,
                     handFormat);
            }

            this.handDepthW = depthOwner.width;
            this.handDepthH = depthOwner.height;
         }

         this.handDepthSnapshots[this.captureParity].copyDepthFrom(
               depth, this.handDepthW, this.handDepthH);
         this.handDepthSnapshotReady[this.captureParity] = true;
      } else {
         throw new IllegalStateException("no depth to read the hand mask from");
      }
   }

   private void closeHandDepthSlots() {
      for(int i = 0; i < this.handDepthSnapshots.length; ++i) {
         if (this.handDepthSnapshots[i] != null) {
            this.handDepthSnapshots[i].destroy();
            this.handDepthSnapshots[i] = null;
            this.handDepthSnapshotReady[i] = false;
         }
      }

   }

   private void captureHudSnapshot(Minecraft mc) {
      RenderTarget main = FrameGenTargetAccess.getMainTarget(mc);
      if (main == null) {
         throw new IllegalStateException("main render target missing");
      } else {
         this.ensureHudSnapshot(main.width, main.height);
         this.copyMainColorInto(main, this.hudSnapshots[this.captureParity], main.width, main.height);
         this.hudSnapshotReady[this.captureParity] = true;
      }
   }

   private void ensureWorldSnapshot(int w, int h) {
      if (w > 0 && h > 0) {
         if (this.worldSnapshots[this.captureParity] == null || this.worldW != w || this.worldH != h) {
            Arrays.fill(this.worldSnapshotReady, false);

            for(int i = 0; i < this.worldSnapshots.length; ++i) {
               if (this.worldSnapshots[i] != null) {
                  this.worldSnapshots[i].destroy();
               }

               this.worldSnapshots[i] = new GlTarget("TidalFrameGen FG World", w, h, false);
            }

            this.worldW = w;
            this.worldH = h;
         }

      } else {
         throw new IllegalStateException("main target has no size: " + w + "x" + h);
      }
   }

   private void ensureHudSnapshot(int w, int h) {
      if (w > 0 && h > 0) {
         if (this.hudSnapshots[this.captureParity] == null || this.hudW != w || this.hudH != h) {
            Arrays.fill(this.hudSnapshotReady, false);

            for(int i = 0; i < this.hudSnapshots.length; ++i) {
               if (this.hudSnapshots[i] != null) {
                  this.hudSnapshots[i].destroy();
               }

               this.hudSnapshots[i] = new GlTarget("TidalFrameGen FG Hud", w, h, false);
            }

            this.hudW = w;
            this.hudH = h;
         }

      } else {
         throw new IllegalStateException("main target has no size: " + w + "x" + h);
      }
   }

   private void ensureDepthResources(int w, int h, GpuFormat depthFormat) {
      if (w > 0 && h > 0) {
         if (this.depthSnapshots[this.captureParity] == null || this.depthW != w || this.depthH != h || this.depthSnapshots[this.captureParity].depthFormat() != depthFormat) {
            Arrays.fill(this.depthSnapshotReady, false);

            for(int i = 0; i < this.depthSnapshots.length; ++i) {
               if (this.depthSnapshots[i] != null) {
                  this.depthSnapshots[i].destroy();
               }

               this.depthSnapshots[i] = GlTarget.depthOnly(
                     "TidalFrameGen FG Depth", w, h, depthFormat);
            }

            for(int i = 0; i < this.mvTargets.length; ++i) {
               if (this.mvTargets[i] != null) {
                  this.mvTargets[i].destroy();
                  this.mvTargets[i] = null;
               }
            }

            this.depthW = w;
            this.depthH = h;
         }

      } else {
         throw new IllegalStateException("depth owner has no size: " + w + "x" + h);
      }
   }

   private Matrix4f interpolatedVp(float t) {
      Quaternionf deltaQuat = this.rotDelta.getNormalizedRotation(new Quaternionf());
      Quaternionf quat = (new Quaternionf()).slerp(deltaQuat, t);
      Matrix4f rotation = (new Matrix4f()).rotation(quat).mul(this.prevViewRotation);
      double px = this.prevPosX + this.camDeltaX * (double)t;
      double py = this.prevPosY + this.camDeltaY * (double)t;
      double pz = this.prevPosZ + this.camDeltaZ * (double)t;
      if (SHADER_PIPELINE) {
         px = this.prevPosX;
         py = this.prevPosY;
         pz = this.prevPosZ;
      }

      return (new Matrix4f(this.prevProjection)).mul(rotation).translate((float)(-px), (float)(-py), (float)(-pz));
   }

   private Matrix4f anchoredVp(float t) {
      return this.interpolatedVp(t);
   }

   private void renderMotionVectorPass() {
      Matrix4f vpCaptured = this.interpolatedVp(0.0F);
      Matrix4f vpFinal = this.interpolatedVp(1.0F);


      GlPostCore core = GlPostCore.get();
      Matrix4f invFinal = (new Matrix4f(vpFinal)).invert();
      core.uploadUbo(new float[]{invFinal.m00(), invFinal.m01(), invFinal.m02(), invFinal.m03(), invFinal.m10(), invFinal.m11(), invFinal.m12(), invFinal.m13(), invFinal.m20(), invFinal.m21(), invFinal.m22(), invFinal.m23(), invFinal.m30(), invFinal.m31(), invFinal.m32(), invFinal.m33(), vpCaptured.m00(), vpCaptured.m01(), vpCaptured.m02(), vpCaptured.m03(), vpCaptured.m10(), vpCaptured.m11(), vpCaptured.m12(), vpCaptured.m13(), vpCaptured.m20(), vpCaptured.m21(), vpCaptured.m22(), vpCaptured.m23(), vpCaptured.m30(), vpCaptured.m31(), vpCaptured.m32(), vpCaptured.m33()});
      if (this.mvTargets[this.captureParity] == null || this.mvTargets[this.captureParity].width() != this.depthW || this.mvTargets[this.captureParity].height() != this.depthH) {
         if (this.mvTargets[this.captureParity] != null) {
            this.mvTargets[this.captureParity].destroy();
         }

         this.mvTargets[this.captureParity] = new GlTarget("TidalFrameGen MV", this.depthW, this.depthH, false);
      }

      GlTarget mvTarget = this.mvTargets[this.captureParity];
      int mvec = core.program("fg_mvec");
      core.runPass(mvec, mvTarget.fbo(), this.depthW, this.depthH, new String[]{"DepthSampler"}, new int[]{this.depthSnapshots[this.captureParity].depthTexture()}, false);
   }

   private void renderSyntheticFrame(Minecraft mc, float t, boolean mvec)
         throws SurfaceException {
      long cpuStartNanos = System.nanoTime();
      GlPostCore core = GlPostCore.get();
      int srcSlot = 1 - this.captureParity;
      float[] warpParams;
      if (mvec) {
         warpParams = new float[]{t, 0.0F, 0.0F, 0.0F};
      } else {
         Matrix4f vpSource = this.anchoredVp(0.0F);
         Matrix4f reproject = vpSource.mul((new Matrix4f(this.anchoredVp(t))).invert(), new Matrix4f());
         warpParams = new float[]{reproject.m00(), reproject.m01(), reproject.m02(), reproject.m03(), reproject.m10(), reproject.m11(), reproject.m12(), reproject.m13(), reproject.m20(), reproject.m21(), reproject.m22(), reproject.m23(), reproject.m30(), reproject.m31(), reproject.m32(), reproject.m33()};
      }

      core.uploadUbo(warpParams);
      if (this.syntheticTarget == null) {
         this.syntheticTarget = new TextureTarget("TidalFrameGen Synthetic", this.worldW,
               this.worldH, false, GpuFormat.RGBA8_UNORM);
      } else if (this.syntheticTarget.width != this.worldW
            || this.syntheticTarget.height != this.worldH) {
         this.syntheticTarget.resize(this.worldW, this.worldH);
      }

      int program = core.program(mvec ? "fg_warp_mv" : "fg_warp");
      String[] samplers = mvec ? new String[]{"InSampler", "HudSampler", "PrevHudSampler", "WorldDstSampler", "HandDepthSampler", "CurrentHandDepthSampler", "MvSampler"} : new String[]{"InSampler", "HudSampler", "PrevHudSampler", "WorldDstSampler", "HandDepthSampler", "DepthSampler"};
      int[] textures = mvec ? new int[]{this.worldSnapshots[srcSlot].colorTexture(), this.hudSnapshots[srcSlot].colorTexture(), this.hudSnapshots[1 - srcSlot].colorTexture(), this.worldSnapshots[1 - srcSlot].colorTexture(), this.handDepthSnapshots[srcSlot].depthTexture(), this.handDepthSnapshots[1 - srcSlot].depthTexture(), this.currentMvTarget().colorTexture()} : new int[]{this.worldSnapshots[srcSlot].colorTexture(), this.hudSnapshots[srcSlot].colorTexture(), this.hudSnapshots[1 - srcSlot].colorTexture(), this.worldSnapshots[1 - srcSlot].colorTexture(), this.handDepthSnapshots[srcSlot].depthTexture(), this.depthSnapshots[srcSlot].depthTexture()};
      core.runPass(program, FrameGenRenderTargets.framebuffer(this.syntheticTarget),
            this.worldW, this.worldH, samplers, textures, false);
      this.present(mc);
      long finishedNanos = System.nanoTime();
      long passNanos = finishedNanos - cpuStartNanos;
      this.diagnosticsFrameGenCpuNanos += passNanos;
      ++this.diagnosticsFrameGenSamples;
      long frameBudgetNanos = Math.max(1_000_000L,
            (long)(Math.max(MIN_FRAME_SECONDS, this.realFrameSeconds) * 1_000_000_000.0));
      if (passNanos > frameBudgetNanos) {
         if (this.overBudgetSinceNanos == 0L) {
            this.overBudgetSinceNanos = cpuStartNanos;
         } else if (finishedNanos - this.overBudgetSinceNanos >= 3_000_000_000L) {
            this.disable("FrameGen pass exceeded the frame budget for 3 seconds ("
                  + (passNanos / 1_000_000L) + " ms > "
                  + (frameBudgetNanos / 1_000_000L) + " ms)", null);
         }
      } else {
         this.overBudgetSinceNanos = 0L;
      }
   }

   private void present(Minecraft mc) throws SurfaceException {
      GpuSurface surface = mc.windowSurface();
      if (!surface.isAcquired()) {
         throw new IllegalStateException("FrameGen presentation requires an acquired window surface");
      }

      CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
      surface.blitFromTexture(encoder, this.syntheticTarget.getColorTextureView());
      encoder.submit();
      surface.present();
      ++this.diagnosticsGeneratedFrames;
      surface.acquireNextTexture();
   }
}
