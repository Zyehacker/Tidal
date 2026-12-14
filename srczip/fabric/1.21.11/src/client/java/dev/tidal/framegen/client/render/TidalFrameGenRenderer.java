package dev.tidal.framegen.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.client.Camera;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.glfw.GLFW;

public final class TidalFrameGenRenderer {
   public static final TidalFrameGenRenderer INSTANCE = new TidalFrameGenRenderer();
   private static final double MIN_FRAME_SECONDS = 0.001;
   private static final double MAX_TRUSTED_FRAME_SECONDS = (double)0.5F;
   private static final boolean SHADER_PIPELINE = FabricLoader.getInstance().isModLoaded("iris") || FabricLoader.getInstance().isModLoaded("oculus");
   private final Matrix4f prevViewRotation = new Matrix4f();
   private final Matrix4f currViewRotation = new Matrix4f();
   private final Matrix4f currProjection = new Matrix4f();
   private final Matrix4f prevProjection = new Matrix4f();
   private final Matrix4f rotDelta = new Matrix4f();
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
   private GlTarget syntheticTarget;
   private final float[][] warpParams = new float[5][];
   private boolean mvFresh;
   private boolean depthCaptured;
   private boolean syntheticPending;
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
   private GpuTexture depthFormatSource;
   private int depthFormatValue = GlPostCore.DEFAULT_DEPTH_FORMAT;

   /** Internal depth format of the target we blit depth from; snapshots must match it exactly. */
   private int depthFormatOf(RenderTarget src) {
      GpuTexture depth = src.getDepthTexture();
      if (depth != this.depthFormatSource) {
         this.depthFormatSource = depth;
         int format = GlPostCore.textureInternalFormat(FrameGenRenderTargets.textureId(depth));
         if (format != this.depthFormatValue) {
            TidalFrameGen.LOGGER.info("TidalFrameGen: source depth internal format 0x{}", Integer.toHexString(format));
         }
         this.depthFormatValue = format;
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
               this.close();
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

               this.copyDepthSnapshot(mc);
               this.depthCaptured = true;
            } catch (Throwable t) {
               this.disable("capturing the world depth failed", t);
               this.inactiveReason = this.disableReason;
            }

         }
      }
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
            if (TidalFrameGenConfig.frameGenMode() == TidalFrameGenConfig.FrameGenMode.MOTION_VECTORS && this.hasCameraDelta && this.hasPrevCamera) {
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
            "Runtime diagnostics: game-rendered {} FPS, generated-only {} FPS, input {}x{}, output {}x{}, mode {}, multiplier {}, FrameGen CPU+present wall {} ms, FSR composite CPU wall {} ms, GPU timings unavailable, generation errors {}",
            Math.round(this.diagnosticsRenderedFrames / seconds),
            Math.round(this.diagnosticsGeneratedFrames / seconds),
            inputWidth, inputHeight, outputWidth, outputHeight,
            TidalFrameGenConfig.frameGenMode(), TidalFrameGenConfig.frameGenMultiplier(),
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

            if (mc.screen == null) {
               if (!(this.realFrameSeconds > (double)0.5F)) {
                  if (this.hasCameraDelta && this.worldSnapshotReady[this.captureParity] && this.depthSnapshotReady[this.captureParity] && this.handDepthSnapshotReady[this.captureParity] && this.hudSnapshotReady[this.captureParity] && this.worldSnapshotReady[1 - this.captureParity] && this.depthSnapshotReady[1 - this.captureParity] && this.handDepthSnapshotReady[1 - this.captureParity] && this.hudSnapshotReady[1 - this.captureParity]) {
                     if (this.worldW == this.hudW && this.worldH == this.hudH) {
                        boolean mvec = TidalFrameGenConfig.frameGenMode() == TidalFrameGenConfig.FrameGenMode.MOTION_VECTORS;
                        if (!mvec || this.mvFresh) {
                           int count = mvec ? Math.max(1, TidalFrameGenConfig.frameGenMultiplier() - 1) : 1;

                           try {
                              for(int k = 1; k <= count; ++k) {
                                 float t = (float)k / (float)(count + 1);
                                 this.renderSyntheticFrame(mc, k - 1, t, mvec);

                                 ++this.syntheticFrames;
                              }

                              if (this.syntheticFrames == (long)count) {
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
   }

   public void disable(String reason, Throwable error) {
      this.disabledForSession = true;
      this.disableReason = reason + (error != null ? ": " + String.valueOf(error) : "");
      this.close();
      TidalFrameGen.LOGGER.error("TidalFrameGen: {} - frame generation is disabled for the rest of this session", reason, error);
   }

   public String statusLine() {
      if (this.disabledForSession) {
         return "Unavailable: " + this.disableReason;
      }
      if (!TidalFrameGenConfig.frameGeneration()) {
         return "Disabled";
      }
      if (this.inactiveReason != null) {
         return "Unavailable: " + this.inactiveReason;
      }
      return this.syntheticFrames == 0L ? "Initializing" : "Active";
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
         this.syntheticTarget.destroy();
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

   public boolean isDisabledForSession() {
      return this.disabledForSession;
   }

   private static boolean minimized(Minecraft mc) {
      return mc.getWindow().isMinimized();
   }

   private GlTarget currentMvTarget() {
      return this.mvTargets[this.captureParity];
   }

   private boolean captureCameraState(Minecraft mc) {
      Matrix4f projection = mc.gameRenderer.getProjectionMatrix(mc.options.fov().get());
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
         this.ensureDepthResources(scene.width, scene.height, this.depthFormatOf(scene));
         GlPostCore.blitDepth(FrameGenRenderTargets.framebuffer(scene), this.depthSnapshots[this.captureParity].fbo(), this.depthW, this.depthH);
         this.depthSnapshotReady[this.captureParity] = true;
      } else {
         RenderTarget depthOwner = FrameGenTargetAccess.getMainTarget(mc);
         if (depthOwner != null && depthOwner.getDepthTexture() != null) {
            this.ensureDepthResources(depthOwner.width, depthOwner.height, this.depthFormatOf(depthOwner));
            GlPostCore.blitDepth(FrameGenRenderTargets.framebuffer(depthOwner), this.depthSnapshots[this.captureParity].fbo(), this.depthW, this.depthH);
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
         this.ensureWorldSnapshot(main.width, main.height);
         if (TidalFsrUpscaler.INSTANCE.fsrFrameActive()
               && TidalFsrUpscaler.INSTANCE.sceneRenderTarget() != null
               && TidalFsrUpscaler.INSTANCE.sceneRenderTarget().width == this.worldW
               && TidalFsrUpscaler.INSTANCE.sceneRenderTarget().height == this.worldH) {
            this.copyMainColorInto(TidalFsrUpscaler.INSTANCE.sceneRenderTarget(), this.worldSnapshots[this.captureParity], TidalFsrUpscaler.INSTANCE.sceneRenderTarget().width, TidalFsrUpscaler.INSTANCE.sceneRenderTarget().height);
         } else {
            this.copyMainColorInto(main, this.worldSnapshots[this.captureParity], main.width, main.height);
         }

         this.worldSnapshotReady[this.captureParity] = true;
      }
   }

   private void copyMainColorInto(RenderTarget src, GlTarget dst, int w, int h) {
      GlPostCore.blitColor(FrameGenRenderTargets.framebuffer(src), dst.fbo(),
            Math.min(w, dst.width()), Math.min(h, dst.height()));
   }

   private void captureHandDepthMask(Minecraft mc) {
      RenderTarget depthOwner = TidalFsrUpscaler.INSTANCE.fsrFrameActive()
            && TidalFsrUpscaler.INSTANCE.sceneRenderTarget() != null
            ? TidalFsrUpscaler.INSTANCE.sceneRenderTarget()
            : FrameGenTargetAccess.getMainTarget(mc);
      if (depthOwner != null && depthOwner.getDepthTexture() != null) {
         int handFormat = this.depthFormatOf(depthOwner);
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

         GlPostCore.blitDepth(FrameGenRenderTargets.framebuffer(depthOwner), this.handDepthSnapshots[this.captureParity].fbo(), this.handDepthW, this.handDepthH);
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

   private void ensureDepthResources(int w, int h, int depthFormat) {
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

   private void renderSyntheticFrame(Minecraft mc, int index, float t, boolean mvec) {
      long cpuStartNanos = System.nanoTime();
      GlPostCore core = GlPostCore.get();
      int srcSlot = 1 - this.captureParity;
      if (mvec) {
         this.warpParams[index] = new float[]{t, 0.0F, 0.0F, 0.0F};
      } else {
         Matrix4f vpSource = this.anchoredVp(0.0F);
         Matrix4f reproject = vpSource.mul((new Matrix4f(this.anchoredVp(t))).invert(), new Matrix4f());
         this.warpParams[index] = new float[]{reproject.m00(), reproject.m01(), reproject.m02(), reproject.m03(), reproject.m10(), reproject.m11(), reproject.m12(), reproject.m13(), reproject.m20(), reproject.m21(), reproject.m22(), reproject.m23(), reproject.m30(), reproject.m31(), reproject.m32(), reproject.m33()};
      }

      core.uploadUbo(this.warpParams[index]);
      if (this.syntheticTarget == null || this.syntheticTarget.width() != this.worldW || this.syntheticTarget.height() != this.worldH) {
         if (this.syntheticTarget != null) {
            this.syntheticTarget.destroy();
         }

         this.syntheticTarget = new GlTarget("TidalFrameGen Synthetic", this.worldW, this.worldH, false);
      }

      int program = core.program(mvec ? "fg_warp_mv" : "fg_warp");
      String[] samplers = mvec ? new String[]{"InSampler", "HudSampler", "PrevHudSampler", "WorldDstSampler", "HandDepthSampler", "CurrentHandDepthSampler", "MvSampler"} : new String[]{"InSampler", "HudSampler", "PrevHudSampler", "WorldDstSampler", "HandDepthSampler", "DepthSampler"};
      int[] textures = mvec ? new int[]{this.worldSnapshots[srcSlot].colorTexture(), this.hudSnapshots[srcSlot].colorTexture(), this.hudSnapshots[1 - srcSlot].colorTexture(), this.worldSnapshots[1 - srcSlot].colorTexture(), this.handDepthSnapshots[srcSlot].depthTexture(), this.handDepthSnapshots[1 - srcSlot].depthTexture(), this.currentMvTarget().colorTexture()} : new int[]{this.worldSnapshots[srcSlot].colorTexture(), this.hudSnapshots[srcSlot].colorTexture(), this.hudSnapshots[1 - srcSlot].colorTexture(), this.worldSnapshots[1 - srcSlot].colorTexture(), this.handDepthSnapshots[srcSlot].depthTexture(), this.depthSnapshots[srcSlot].depthTexture()};
      core.runPass(program, this.syntheticTarget.fbo(), this.worldW, this.worldH, samplers, textures, false);
      this.present(mc, core);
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

   private void present(Minecraft mc, GlPostCore core) {
      int windowW = mc.getWindow().getWidth();
      int windowH = mc.getWindow().getHeight();
      int blit = core.program("tidal_present");
      core.runPass(blit, 0, windowW, windowH, new String[]{"InSampler"}, new int[]{this.syntheticTarget.colorTexture()}, true);
      org.lwjgl.glfw.GLFW.glfwSwapBuffers(mc.getWindow().handle());
      GlPostCore.checkGlError("present");
      ++this.diagnosticsGeneratedFrames;
   }
}
