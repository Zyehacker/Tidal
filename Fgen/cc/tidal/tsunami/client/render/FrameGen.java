package cc.tidal.tsunami.client.render;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice.MappedView;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.GpuSurface;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.SurfaceException;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import cc.tidal.tsunami.Tsunami;
import cc.tidal.tsunami.config.TsunamiConfig;
import java.util.Optional;
import java.util.Arrays;
import java.util.concurrent.locks.LockSupport;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.OptionsRenderState;
import net.minecraft.client.renderer.state.level.CameraEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

public final class FrameGen {
   public static final FrameGen INSTANCE = new FrameGen();
   private static final long UBO_SIZE = 128L;
   private static final int UBO_USAGE = 131;
   private static final double MIN_FRAME_SECONDS = 0.001;
   private static final double MAX_TRUSTED_FRAME_SECONDS = (double)0.5F;
   private boolean vsyncSuppressed;
   private double presentInterval = 0.004166666666666667;
   private long lastPresentNanos;
   private boolean pacingBehind;
   private long paceSleepNanos;
   private static final double MAX_PACING_SLEEP_RATIO = (double)0.5F;
   private static final double MIN_PRESENT_INTERVAL = 0.001;
   private static final boolean PERF_DEBUG = Boolean.getBoolean("tsunami.pacingDebug");
   private static final boolean SHADER_PIPELINE = FabricLoader.getInstance().isModLoaded("iris") || FabricLoader.getInstance().isModLoaded("oculus");
   private final Matrix4f prevViewRotation = new Matrix4f();
   private final Matrix4f currViewRotation = new Matrix4f();
   private final Matrix4f currProjection = new Matrix4f();
   private final Matrix4f prevProjection = new Matrix4f();
   private final Matrix4f prevBobPose = new Matrix4f();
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
   private final Matrix4f bobPose = new Matrix4f();
   private double realFrameSeconds = 0.016666666666666666;
   private long lastCaptureNanos;
   private boolean hasCameraDelta;
   private boolean hasPrevCamera;
   private GpuTexture[] worldSnapshots = new GpuTexture[2];
   private GpuTextureView[] worldSnapshotViews = new GpuTextureView[2];
   private final boolean[] worldSnapshotReady = new boolean[2];
   private int worldW = -1;
   private int worldH = -1;
   private GpuTexture[] hudSnapshots = new GpuTexture[2];
   private GpuTextureView[] hudSnapshotViews = new GpuTextureView[2];
   private final boolean[] hudSnapshotReady = new boolean[2];
   private int hudW = -1;
   private int hudH = -1;
   private GpuTexture[] handDepthSnapshots = new GpuTexture[2];
   private GpuTextureView[] handDepthSnapshotViews = new GpuTextureView[2];
   private final boolean[] handDepthSnapshotReady = new boolean[2];
   private int handDepthW = -1;
   private int handDepthH = -1;
   private GpuFormat handDepthFormat;
   private int depthW = -1;
   private int depthH = -1;
   private GpuFormat depthSnapshotFormat;
   private int captureParity;
   private GpuTexture[] depthSnapshots = new GpuTexture[2];
   private GpuTextureView[] depthSnapshotViews = new GpuTextureView[2];
   private final boolean[] depthSnapshotReady = new boolean[2];
   private TextureTarget[] mvTargets = new TextureTarget[2];
   private GpuBuffer mvUbo;
   private boolean mvFresh;
   private int bakeLogCount;
   private final GpuBuffer[] warpUbos = new GpuBuffer[5];
   private TextureTarget syntheticTarget;
   private boolean depthCaptured;
   private boolean colorCaptured;
   private boolean syntheticPending;
   private long syntheticFrames;
   private long performanceWindowStartNanos;
   private int performanceRealFrames;
   private int performanceGeneratedFrames;
   private int realFps;
   private int generatedFps;
   private boolean disabledForSession;
   private String disableReason;
   private String inactiveReason;

   private FrameGen() {
   }

   public void onWorldRenderEnd(Minecraft mc) {
      this.depthCaptured = false;
      this.colorCaptured = false;
      this.syntheticPending = false;
      this.mvFresh = false;
      this.inactiveReason = null;
      if (this.disabledForSession) {
         this.inactiveReason = this.disableReason;
      } else if (TsunamiConfig.frameGeneration()) {
         if (mc.level != null && !mc.getWindow().isMinimized()) {
            this.captureParity = 1 - this.captureParity;

            try {
               FrameGenDiag.onWorldFrame(mc);
               if (!this.captureCameraState(mc)) {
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

   public void onRenderLevelEnd(Minecraft mc) {
      if (!this.disabledForSession && this.depthCaptured) {
         try {
            this.captureWorldSnapshot(mc);
            this.captureHandDepthMask(mc);
            if (TsunamiConfig.frameGenMode() == TsunamiConfig.FrameGenMode.MOTION_VECTORS && this.hasCameraDelta && this.hasPrevCamera) {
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
   }

   public void onFrameStart(Minecraft mc) throws SurfaceException {
      this.updatePacingState(mc);
      this.configurePresentMode(mc);
   }

   public void onPreFlip(Minecraft mc) {
      if (PERF_DEBUG) {
         Tsunami.LOGGER.info("Tsunami PACING DEBUG: preFlip tick - disabled={} fg={} level={} screen={} minimized={} synth={} stall={}", new Object[]{this.disabledForSession, TsunamiConfig.frameGeneration(), TsunamiConfig.enabled(), mc.level != null, mc.gui.screen() != null, mc.getWindow().isMinimized(), this.syntheticFrames, this.realFrameSeconds > (double)0.5F});
      }

      this.updatePacingState(mc);
      if (!this.pacingActive()) {
         this.restoreVsync();
      } else {
         this.paceToInterval();
      }
   }

   private void configurePresentMode(Minecraft mc) throws SurfaceException {
      GpuSurface surface = mc.windowSurface();
      if (surface.isAcquired()) {
         return;
      }

      var current = surface.currentConfiguration();
      if (current.isEmpty()) {
         return;
      }

      GpuSurface.Configuration configuration = current.get();
      boolean useVsync = (Boolean)mc.options.enableVsync().get() && !this.vsyncSuppressed;
      GpuSurface.PresentMode mode = GpuSurface.PresentMode.getSupportedVsyncMode(surface.supportedPresentModes(), useVsync);
      if (configuration.presentMode() != mode) {
         surface.configure(new GpuSurface.Configuration(configuration.width(), configuration.height(), mode));
      }
   }

   private boolean pacingActive() {
      return this.vsyncSuppressed;
   }

   private void updatePacingState(Minecraft mc) {
      boolean wantPacing = !this.disabledForSession && TsunamiConfig.frameGeneration() && mc.level != null && mc.gui.screen() == null && !mc.getWindow().isMinimized() && this.syntheticFrames > 0L && this.realFrameSeconds <= (double)0.5F;
      if (wantPacing) {
         int cap = TsunamiConfig.fpsCap();
         if (!this.vsyncSuppressed) {
            Tsunami.LOGGER.info("Tsunami PACING DEBUG: activating - cap={} mult={} realFps={}", new Object[]{cap, TsunamiConfig.frameGenMultiplier(), Math.round((double)1.0F / Math.max(0.001, this.realFrameSeconds))});
         }

         double unpacedFps = (double)1.0F / Math.max(0.001, this.realFrameSeconds);
         double presentRate = Math.max((double)1.0F, unpacedFps * (double)TsunamiConfig.frameGenMultiplier());
         if (cap > 0) {
            presentRate = Math.min(presentRate, (double)cap);
         }

         this.presentInterval = (double)1.0F / presentRate;
         int presentsPerFrame = Math.max(1, TsunamiConfig.frameGenMultiplier());
         double maxInterval = Math.max(0.001, this.realFrameSeconds * (double)0.5F / (double)presentsPerFrame);
         if (this.presentInterval > maxInterval) {
            this.presentInterval = maxInterval;
         }

         if (this.presentInterval < 0.001) {
            this.presentInterval = 0.001;
         }

         if (!this.vsyncSuppressed) {
            this.vsyncSuppressed = true;
            this.lastPresentNanos = 0L;
            this.pacingBehind = false;
            Tsunami.LOGGER.info("Tsunami: frame gen pacing active (surface present mode adjusted, cap {} fps)", cap > 0 ? Integer.toString(cap) : "none");
         }
      } else {
         if (PERF_DEBUG && mc.level != null && mc.gui.screen() == null && !this.vsyncSuppressed) {
            Throwable where = new Throwable("wantPacing=false");
            StackTraceElement top = where.getStackTrace().length > 0 ? null : null;
            Tsunami.LOGGER.info("Tsunami PACING DEBUG: not pacing - disabled={} fg={} level={} screen={} minimized={} synth={} stall={}", new Object[]{this.disabledForSession, TsunamiConfig.frameGeneration(), mc.level != null, mc.gui.screen() != null, mc.getWindow().isMinimized(), this.syntheticFrames, this.realFrameSeconds > (double)0.5F});
         }

         this.restoreVsync();
      }

   }

   private void restoreVsync() {
      this.paceSleepNanos = 0L;
      if (this.vsyncSuppressed) {
         this.vsyncSuppressed = false;
         this.pacingBehind = false;
         Tsunami.LOGGER.info("Tsunami: frame gen pacing idle - surface present mode restored");
      }

   }

   private void paceToInterval() {
      long now = System.nanoTime();
      if (this.lastPresentNanos != 0L) {
         long deadline = this.lastPresentNanos + (long)(this.presentInterval * (double)1.0E9F);
         if (now < deadline) {
            long sleepStart = now;
            long parkNanos = deadline - now - 300000L;
            if (parkNanos > 0L) {
               LockSupport.parkNanos(parkNanos);
            }

            while((now = System.nanoTime()) < deadline) {
               Thread.onSpinWait();
            }

            this.paceSleepNanos += now - sleepStart;
         } else if (now - deadline > 2000000L) {
            this.pacingBehind = true;
         }
      }

      this.lastPresentNanos = System.nanoTime();
      if (this.pacingBehind) {
         this.pacingBehind = false;
         this.lastPresentNanos = System.nanoTime();
      }

   }

   private void paceSyntheticPresent() {
      if (this.vsyncSuppressed) {
         this.paceToInterval();
      }

   }

   private void generateSynthetics(Minecraft mc) {
      if (this.syntheticPending) {
         this.syntheticPending = false;
         this.depthCaptured = false;
         this.colorCaptured = false;
         if (!mc.getWindow().isMinimized()) {
            try {
               this.captureHudSnapshot(mc);
            } catch (Throwable t) {
               this.disable("copying the finished frame failed", t);
               this.inactiveReason = this.disableReason;
               return;
            }

            if (mc.gui.screen() == null) {
               if (!(this.realFrameSeconds > (double)0.5F)) {
                  boolean needsPrevSlot = true;
                  if (this.hasCameraDelta && this.worldSnapshots[this.captureParity] != null && this.depthSnapshots[this.captureParity] != null && this.worldSnapshotReady[this.captureParity] && this.depthSnapshotReady[this.captureParity] && this.handDepthSnapshotReady[this.captureParity] && this.hudSnapshotReady[this.captureParity] && (!needsPrevSlot || this.worldSnapshots[1 - this.captureParity] != null && this.depthSnapshots[1 - this.captureParity] != null && this.worldSnapshotReady[1 - this.captureParity] && this.depthSnapshotReady[1 - this.captureParity] && this.handDepthSnapshotReady[1 - this.captureParity] && this.hudSnapshotReady[1 - this.captureParity])) {
                     if (!needsPrevSlot || !this.mvFresh || !(Math.abs(this.prevProjection.m00() - 1.0F) < 1.0E-6F) || !(Math.abs(this.prevProjection.m11() - 1.0F) < 1.0E-6F) || !(Math.abs(this.prevProjection.m22() - 1.0F) < 1.0E-6F)) {
                        if (this.worldW == this.hudW && this.worldH == this.hudH) {
                           boolean mvec = TsunamiConfig.frameGenMode() == TsunamiConfig.FrameGenMode.MOTION_VECTORS;
                           if (!mvec || this.mvFresh) {
                              int count = mvec ? Math.max(1, TsunamiConfig.frameGenMultiplier() - 1) : 1;

                              try {
                                 for(int k = 1; k <= count; ++k) {
                                    float t = (float)k / (float)(count + 1);
                                    long passStart = FrameGenDiag.perfEnabled() ? System.nanoTime() : 0L;
                                    this.renderSyntheticFrame(mc, k - 1, t, mvec);
                                    FrameGenDiag.noteSyntheticT(t);
                                    FrameGenDiag.onSyntheticFrame(t, mvec);
                                    if (passStart != 0L) {
                                       FrameGenDiag.onPerfSynthetic((double)(System.nanoTime() - passStart) / (double)1.0E9F);
                                    }

                                    ++this.syntheticFrames;
                                 }

                                 if (this.syntheticFrames == (long)count) {
                                    Tsunami.LOGGER.debug("Tsunami: first synthetic frame sequence rendered ({}x{}, {} per real frame)", new Object[]{this.worldW, this.worldH, count});
                                 }
                              } catch (Throwable t) {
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
   }

   public void disable(String reason, Throwable error) {
      this.disabledForSession = true;
      this.disableReason = reason + (error != null ? ": " + String.valueOf(error) : "");
      this.syntheticPending = false;
      this.depthCaptured = false;
      this.colorCaptured = false;
      Tsunami.LOGGER.error("Tsunami: {} - frame generation is disabled for the rest of this session", reason, error);
   }

   int parityForDiag() {
      return this.captureParity;
   }

   GpuTexture worldSnapshotForDiag() {
      return this.worldSnapshots[this.captureParity];
   }

   GpuTexture hudSnapshotForDiag() {
      return this.hudSnapshots[this.captureParity];
   }

   GpuTexture depthSnapshotForDiag() {
      return this.depthSnapshots[this.captureParity];
   }

   GpuTexture handDepthSnapshotForDiag() {
      return this.handDepthSnapshots[this.captureParity];
   }

   private TextureTarget currentMvTarget() {
      return this.mvTargets[this.captureParity];
   }

   GpuTexture mvTextureForDiag() {
      TextureTarget target = this.currentMvTarget();
      return target != null ? target.getColorTexture() : null;
   }

   GpuTexture syntheticTargetTextureForDiag() {
      return this.syntheticTarget != null ? this.syntheticTarget.getColorTexture() : null;
   }

   private boolean captureCameraState(Minecraft mc) {
      CameraRenderState crs = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState;
      if (crs != null && crs.initialized && crs.projectionMatrix != null && crs.viewRotationMatrix != null && crs.pos != null) {
         Matrix4f newViewRotation = new Matrix4f(crs.viewRotationMatrix);
         Matrix4f newProjection = new Matrix4f(crs.projectionMatrix);
         Matrix4f newBobPose = buildBobPose(mc, crs);
         double newX = crs.pos.x;
         double newY = crs.pos.y;
         double newZ = crs.pos.z;
         if (newViewRotation.isFinite() && newProjection.isFinite() && newBobPose.isFinite() && Double.isFinite(newX) && Double.isFinite(newY) && Double.isFinite(newZ) && (!(Math.abs(newProjection.m00() - 1.0F) < 1.0E-6F) || !(Math.abs(newProjection.m11() - 1.0F) < 1.0E-6F) || !(Math.abs(newProjection.m22() - 1.0F) < 1.0E-6F))) {
            this.prevProjection.set(this.currProjection);
            this.prevBobPose.set(this.bobPose);
            this.prevViewRotation.set(this.currViewRotation);
            this.prevPosX = this.currPosX;
            this.prevPosY = this.currPosY;
            this.prevPosZ = this.currPosZ;
            this.currViewRotation.set(newViewRotation);
            this.currProjection.set(newProjection);
            this.bobPose.set(newBobPose);
            this.currPosX = newX;
            this.currPosY = newY;
            this.currPosZ = newZ;
            if (FrameGenDiag.active()) {
               double[] diagPos = new double[]{this.currPosX, this.currPosY, this.currPosZ};
               FrameGenDiag.freezeCapturedCameraIfNeeded(this.currViewRotation, this.currProjection, this.bobPose, diagPos);
               FrameGenDiag.spinCapturedCameraIfNeeded(this.currViewRotation);
               this.currPosX = diagPos[0];
               this.currPosY = diagPos[1];
               this.currPosZ = diagPos[2];
            }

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
               long busyNanos = now - this.lastCaptureNanos - this.paceSleepNanos;
               this.paceSleepNanos = 0L;
               if (busyNanos > 0L) {
                  this.realFrameSeconds = Mth.clamp((double)busyNanos / (double)1.0E9F, 0.001, (double)1.0F);
               }
            }

            this.lastCaptureNanos = now;
            return true;
         } else {
            return false;
         }
      } else {
         throw new IllegalStateException("camera render state not available");
      }
   }

   private void copyDepthSnapshot(Minecraft mc) {
      RenderTarget depthOwner = null;
      if (FsrUpscaler.INSTANCE.fsrFrameActive()) {
         depthOwner = FsrUpscaler.INSTANCE.sceneRenderTarget();
      }

      if (depthOwner == null) {
         depthOwner = FrameGenTargetAccess.mainTarget(mc);
      }

      if (depthOwner == null) {
         throw new IllegalStateException("no render target to read depth from");
      } else {
         GpuTexture depthTex = depthOwner.getDepthTexture();
         if (depthTex == null) {
            throw new IllegalStateException("depth owner target has no depth attachment");
         } else {
            this.ensureDepthResources(depthOwner.width, depthOwner.height, depthTex.getFormat());
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            encoder.copyTextureToTexture(depthTex, this.depthSnapshots[this.captureParity], 0, 0, 0, 0, 0, this.depthW, this.depthH);
            encoder.submit();
            this.depthSnapshotReady[this.captureParity] = true;
         }
      }
   }

   private void captureWorldSnapshot(Minecraft mc) {
      RenderTarget main = FrameGenTargetAccess.mainTarget(mc);
      if (main == null) {
         throw new IllegalStateException("main render target missing");
      } else {
         this.ensureWorldSnapshot(main.width, main.height);
         CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
         encoder.copyTextureToTexture(main.getColorTexture(), this.worldSnapshots[this.captureParity], 0, 0, 0, 0, 0, this.worldW, this.worldH);
         encoder.submit();
         this.worldSnapshotReady[this.captureParity] = true;
      }
   }

   private void captureHandDepthMask(Minecraft mc) {
      RenderTarget depthOwner = FrameGenTargetAccess.mainTarget(mc);
      if (depthOwner == null) {
         throw new IllegalStateException("no render target to read the hand depth from");
      } else {
         GpuTexture depthTex = depthOwner.getDepthTexture();
         if (depthTex == null) {
            throw new IllegalStateException("depth owner target has no depth attachment");
         } else {
            GpuFormat sourceFormat = depthTex.getFormat();
            if (!sourceFormat.hasDepthAspect()) {
               throw new IllegalStateException("main render target depth texture has a non-depth format");
            }
            if (this.handDepthSnapshots[this.captureParity] == null || this.handDepthW != depthOwner.width || this.handDepthH != depthOwner.height || !sourceFormat.equals(this.handDepthFormat)) {
               this.closeHandDepthSlots();
               GpuDevice device = RenderSystem.getDevice();

               for(int i = 0; i < this.handDepthSnapshots.length; ++i) {
                  this.handDepthSnapshots[i] = device.createTexture(() -> "Tsunami FG HandDepth", 7, sourceFormat, depthOwner.width, depthOwner.height, 1, 1);
                  this.handDepthSnapshotViews[i] = device.createTextureView(this.handDepthSnapshots[i]);
               }

               this.handDepthW = depthOwner.width;
               this.handDepthH = depthOwner.height;
               this.handDepthFormat = sourceFormat;
            }

            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            encoder.copyTextureToTexture(depthTex, this.handDepthSnapshots[this.captureParity], 0, 0, 0, 0, 0, depthOwner.width, depthOwner.height);
            encoder.submit();
            this.handDepthSnapshotReady[this.captureParity] = true;
         }
      }
   }

   private void closeHandDepthSlots() {
      for(int i = 0; i < this.handDepthSnapshots.length; ++i) {
         if (this.handDepthSnapshots[i] != null) {
            this.handDepthSnapshots[i].close();
            this.handDepthSnapshotViews[i].close();
            this.handDepthSnapshots[i] = null;
            this.handDepthSnapshotViews[i] = null;
            this.handDepthSnapshotReady[i] = false;
         }
      }

   }

   private void captureHudSnapshot(Minecraft mc) {
      FrameGenDiag.probeMainTargetAtHudCapture(mc);
      RenderTarget main = FrameGenTargetAccess.mainTarget(mc);
      if (main == null) {
         throw new IllegalStateException("main render target missing");
      } else {
         this.ensureHudSnapshot(main.width, main.height);
         CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
         encoder.copyTextureToTexture(main.getColorTexture(), this.hudSnapshots[this.captureParity], 0, 0, 0, 0, 0, this.hudW, this.hudH);
         encoder.submit();
         this.hudSnapshotReady[this.captureParity] = true;
         this.colorCaptured = true;
      }
   }

   private void ensureWorldSnapshot(int w, int h) {
      if (w > 0 && h > 0) {
         if (this.worldSnapshots[this.captureParity] == null || this.worldW != w || this.worldH != h) {
            Arrays.fill(this.worldSnapshotReady, false);

            for(int i = 0; i < this.worldSnapshots.length; ++i) {
               if (this.worldSnapshots[i] != null) {
                  this.worldSnapshots[i].close();
                  this.worldSnapshotViews[i].close();
               }
            }

            GpuDevice device = RenderSystem.getDevice();
            this.worldW = w;
            this.worldH = h;

            for(int i = 0; i < this.worldSnapshots.length; ++i) {
               this.worldSnapshots[i] = device.createTexture(() -> "Tsunami FG World", 7, GpuFormat.RGBA8_UNORM, w, h, 1, 1);
               this.worldSnapshotViews[i] = device.createTextureView(this.worldSnapshots[i]);
            }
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
                  this.hudSnapshots[i].close();
                  this.hudSnapshotViews[i].close();
               }
            }

            GpuDevice device = RenderSystem.getDevice();
            this.hudW = w;
            this.hudH = h;

            for(int i = 0; i < this.hudSnapshots.length; ++i) {
               this.hudSnapshots[i] = device.createTexture(() -> "Tsunami FG Hud", 7, GpuFormat.RGBA8_UNORM, w, h, 1, 1);
               this.hudSnapshotViews[i] = device.createTextureView(this.hudSnapshots[i]);
            }
         }

      } else {
         throw new IllegalStateException("main target has no size: " + w + "x" + h);
      }
   }

   private void ensureDepthResources(int w, int h, GpuFormat sourceFormat) {
      if (w > 0 && h > 0) {
         if (!sourceFormat.hasDepthAspect()) {
            throw new IllegalStateException("depth snapshot source format has no depth aspect: " + sourceFormat);
         }
         if (this.depthSnapshots[this.captureParity] == null || this.depthW != w || this.depthH != h || !sourceFormat.equals(this.depthSnapshotFormat)) {
            Arrays.fill(this.depthSnapshotReady, false);

            for(int i = 0; i < this.depthSnapshots.length; ++i) {
               if (this.depthSnapshots[i] != null) {
                  this.depthSnapshots[i].close();
                  this.depthSnapshotViews[i].close();
               }
            }

            for(int i = 0; i < this.mvTargets.length; ++i) {
               if (this.mvTargets[i] != null) {
                  this.mvTargets[i].destroyBuffers();
                  this.mvTargets[i] = null;
               }
            }

            GpuDevice device = RenderSystem.getDevice();
            this.depthW = w;
            this.depthH = h;
            this.depthSnapshotFormat = sourceFormat;

            for(int i = 0; i < this.depthSnapshots.length; ++i) {
               this.depthSnapshots[i] = device.createTexture(() -> "Tsunami FG Depth", 7, sourceFormat, w, h, 1, 1);
               this.depthSnapshotViews[i] = device.createTextureView(this.depthSnapshots[i]);
            }
         }

         if (this.warpUbos[0] == null) {
            for(int i = 0; i < this.warpUbos.length; ++i) {
               int slot = i;
               this.warpUbos[i] = RenderSystem.getDevice().createBuffer(() -> "Tsunami FG UBO " + slot, 131, 128L);
            }
         }

      } else {
         throw new IllegalStateException("depth owner has no size: " + w + "x" + h);
      }
   }

   private static Matrix4f buildBobPose(Minecraft mc, CameraRenderState crs) {
      PoseStack pose = new PoseStack();
      CameraEntityRenderState entity = crs.entityRenderState;
      OptionsRenderState options = mc.gameRenderer.gameRenderState().optionsRenderState;
      if (options == null) {
         return pose.last().pose();
      } else {
         if (entity != null && entity.isLiving) {
            float hurtTime = entity.hurtTime;
            if (entity.isDeadOrDying) {
               pose.mulPose(Axis.ZP.rotationDegrees(40.0F - 8000.0F / (Math.min(entity.deathTime, 20.0F) + 200.0F)));
            }

            if (hurtTime >= 0.0F && entity.hurtDuration != 0) {
               float f = hurtTime / (float)entity.hurtDuration;
               f = Mth.sin((double)(f * f * f * f * (float)Math.PI));
               float hurtDir = entity.hurtDir;
               pose.mulPose(Axis.YP.rotationDegrees(-hurtDir));
               float tilt = -f * 14.0F * (float)options.damageTiltStrength;
               pose.mulPose(Axis.ZP.rotationDegrees(tilt));
               pose.mulPose(Axis.YP.rotationDegrees(hurtDir));
            }
         }

         if (options.bobView && entity != null && entity.isPlayer) {
            float g = entity.backwardsInterpolatedWalkDistance;
            float h = entity.bob;
            pose.translate(Mth.sin((double)(g * (float)Math.PI)) * h * 0.5F, -Math.abs(Mth.cos((double)(g * (float)Math.PI)) * h), 0.0F);
            pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin((double)(g * (float)Math.PI)) * h * 3.0F));
            pose.mulPose(Axis.XP.rotationDegrees(Math.abs(Mth.cos((double)(g * (float)Math.PI - 0.2F)) * h) * 5.0F));
         }

         return pose.last().pose();
      }
   }

   private Matrix4f interpolatedVp(float t) {
      Quaternionf deltaQuat = this.rotDelta.getNormalizedRotation(new Quaternionf());
      Quaternionf quat = (new Quaternionf()).slerp(deltaQuat, t);
      Matrix4f rotation = (new Matrix4f(this.prevBobPose)).mul((new Matrix4f()).rotation(quat)).mul(this.prevViewRotation);
      double px = this.prevPosX + this.camDeltaX * (double)t;
      double py = this.prevPosY + this.camDeltaY * (double)t;
      double pz = this.prevPosZ + this.camDeltaZ * (double)t;
      return (new Matrix4f(this.prevProjection)).mul(rotation).translate((float)(-px), (float)(-py), (float)(-pz));
   }

   private Matrix4f anchoredVp(float t) {
      return this.interpolatedVp(t);
   }

   private void renderMotionVectorPass() {
      Matrix4f vpCaptured = this.interpolatedVp(0.0F);
      Matrix4f vpFinal = this.interpolatedVp(1.0F);
      GpuDevice device = RenderSystem.getDevice();
      CommandEncoder encoder = device.createCommandEncoder();
      if (this.mvUbo == null) {
         this.mvUbo = device.createBuffer(() -> "Tsunami FG MV UBO", 131, 128L);
      }

      try (MappedView view = this.mvUbo.map(true, true)) {
         Std140Builder.intoBuffer(view.data()).putMat4f((new Matrix4f(vpFinal)).invert()).putMat4f(vpCaptured);
      }

      if (this.bakeLogCount < 3 && Boolean.getBoolean("tsunami.bakeLog")) {
         ++this.bakeLogCount;
         int var10001 = this.bakeLogCount;
         Tsunami.LOGGER.info("Tsunami BAKE #" + var10001 + ": capt=\n" + String.valueOf(vpCaptured) + "\nfinal=\n" + String.valueOf(vpFinal) + "\nprevPos=" + this.prevPosX + "/" + this.prevPosY + "/" + this.prevPosZ + " currPos=" + this.currPosX + "/" + this.currPosY + "/" + this.currPosZ + " camDelta=" + this.camDeltaX + "/" + this.camDeltaY + "/" + this.camDeltaZ + " parity=" + this.captureParity);
      }

      TextureTarget mvTarget = this.mvTargets[this.captureParity];
      if (mvTarget == null) {
         mvTarget = new TextureTarget("Tsunami MV", this.depthW, this.depthH, false, GpuFormat.RGBA8_UNORM);
         this.mvTargets[this.captureParity] = mvTarget;
      } else if (mvTarget.width != this.depthW || mvTarget.height != this.depthH) {
         mvTarget.destroyBuffers();
         mvTarget = new TextureTarget("Tsunami MV", this.depthW, this.depthH, false, GpuFormat.RGBA8_UNORM);
         this.mvTargets[this.captureParity] = mvTarget;
      }

      RenderPass pass = encoder.createRenderPass(() -> "Tsunami FrameGen MV", mvTarget.getColorTextureView(), Optional.empty());

      try {
         pass.setPipeline(FsrPipelines.FRAME_GEN_MVEC);
         RenderSystem.bindDefaultUniforms(pass);
         pass.setUniform("FgConfig", this.mvUbo);
         pass.bindTexture("DepthSampler", this.depthSnapshotViews[this.captureParity], RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
         pass.draw(3, 1, 0, 0);
      } catch (Throwable var11) {
         if (pass != null) {
            try {
               pass.close();
            } catch (Throwable var9) {
               var11.addSuppressed(var9);
            }
         }

         throw var11;
      }

      if (pass != null) {
         pass.close();
      }

      encoder.submit();
      FrameGenDiag.probeMvTexture(mvTarget.getColorTexture(), this.captureParity);
   }

   private void renderSyntheticFrame(Minecraft mc, int index, float t, boolean mvec) throws SurfaceException {
      GpuDevice device = RenderSystem.getDevice();
      CommandEncoder encoder = device.createCommandEncoder();
      GpuBuffer warpUbo = this.warpUbos[index];
      if (warpUbo == null) {
         throw new IllegalStateException("warp UBO missing for slot " + index);
      } else {
         if (mvec) {
            try (MappedView view = warpUbo.map(true, true)) {
               Std140Builder.intoBuffer(view.data()).putVec4(t, 0.0F, 0.0F, 0.0F);
            }
         } else {
            Matrix4f vpSource = this.anchoredVp(0.0F);
            Matrix4f reproject = vpSource.mul((new Matrix4f(this.anchoredVp(t))).invert(), new Matrix4f());
            try (MappedView view = warpUbo.map(true, true)) {
               Std140Builder.intoBuffer(view.data()).putMat4f(reproject);
            }
         }

         int srcSlot = 1 - this.captureParity;
         FrameGenDiag.probeWarpInputs(this.worldSnapshots[srcSlot], this.hudSnapshots[srcSlot], this.hudSnapshots[1 - srcSlot], srcSlot);
         if (this.syntheticTarget == null || this.syntheticTarget.width != this.worldW || this.syntheticTarget.height != this.worldH) {
            if (this.syntheticTarget != null) {
               this.syntheticTarget.destroyBuffers();
            }

            this.syntheticTarget = new TextureTarget("Tsunami Synthetic", this.worldW, this.worldH, false, GpuFormat.RGBA8_UNORM);
         }

         RenderPass pass = encoder.createRenderPass(() -> "Tsunami FrameGen", this.syntheticTarget.getColorTextureView(), Optional.empty());

         try {
            pass.setPipeline(mvec ? FsrPipelines.FRAME_GEN_WARP_MV : FsrPipelines.FRAME_GEN_WARP);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("FgParams", warpUbo);
            pass.bindTexture("InSampler", this.worldSnapshotViews[srcSlot], RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.bindTexture("HudSampler", this.hudSnapshotViews[srcSlot], RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.bindTexture("PrevHudSampler", this.hudSnapshotViews[1 - srcSlot], RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.bindTexture("WorldDstSampler", this.worldSnapshotViews[1 - srcSlot], RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.bindTexture("HandDepthSampler", this.handDepthSnapshotViews[srcSlot], RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            if (mvec) {
               pass.bindTexture("CurrentHandDepthSampler", this.handDepthSnapshotViews[1 - srcSlot], RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
               TextureTarget mvTarget = this.currentMvTarget();
               if (mvTarget == null) {
                  throw new IllegalStateException("motion vector target missing");
               }

               pass.bindTexture("MvSampler", mvTarget.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            } else {
               pass.bindTexture("DepthSampler", this.depthSnapshotViews[srcSlot], RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            }

            pass.draw(3, 1, 0, 0);
         } catch (Throwable var15) {
            if (pass != null) {
               try {
                  pass.close();
               } catch (Throwable var12) {
                  var15.addSuppressed(var12);
               }
            }

            throw var15;
         }

         if (pass != null) {
            pass.close();
         }

         encoder.submit();
         GpuSurface surface = mc.windowSurface();
         CommandEncoder presentEncoder = device.createCommandEncoder();
         surface.blitFromTexture(presentEncoder, this.syntheticTarget.getColorTextureView());
         presentEncoder.submit();
         this.paceSyntheticPresent();
         surface.present();
         this.recordPresentedFrame(true);
         surface.acquireNextTexture();
      }
   }

   public String statusLine() {
      if (this.disabledForSession) {
         return "FG DISABLED - " + this.disableReason;
      } else if (!TsunamiConfig.frameGeneration()) {
         return null;
      } else if (this.inactiveReason != null) {
         return "FG INACTIVE - " + this.inactiveReason;
      } else if (this.syntheticFrames == 0L) {
         return "FG waiting for first world frames";
      } else {
         TsunamiConfig.FrameGenMode mode = TsunamiConfig.frameGenMode();
         String modeLabel = mode == TsunamiConfig.FrameGenMode.MOTION_VECTORS ? TsunamiConfig.frameGenMultiplier() + "x mvec" : "2x depth";
         modeLabel = modeLabel + " interp";
         if (SHADER_PIPELINE) {
            modeLabel = modeLabel + " | shaders: rotation-only";
         }

         return "FG " + modeLabel + ": +" + this.syntheticFrames + " (" + Math.round((double)1.0F / Math.max(0.001, this.realFrameSeconds)) + " fps real)";
      }
   }

   public boolean isActive() {
      return !this.disabledForSession && TsunamiConfig.frameGeneration() && this.syntheticFrames > 0L;
   }

   public boolean isDisabledForSession() {
      return this.disabledForSession;
   }

   public void close() {
      this.restoreVsync();
      this.closeTextureSlots(this.worldSnapshots, this.worldSnapshotViews);
      this.closeTextureSlots(this.hudSnapshots, this.hudSnapshotViews);
      this.closeTextureSlots(this.handDepthSnapshots, this.handDepthSnapshotViews);
      this.closeTextureSlots(this.depthSnapshots, this.depthSnapshotViews);
      Arrays.fill(this.worldSnapshotReady, false);
      Arrays.fill(this.hudSnapshotReady, false);
      Arrays.fill(this.handDepthSnapshotReady, false);
      Arrays.fill(this.depthSnapshotReady, false);
      this.closeHandDepthSlots();

      for (int i = 0; i < this.mvTargets.length; i++) {
         if (this.mvTargets[i] != null) {
            this.mvTargets[i].destroyBuffers();
            this.mvTargets[i] = null;
         }
      }
      if (this.syntheticTarget != null) {
         this.syntheticTarget.destroyBuffers();
         this.syntheticTarget = null;
      }
      if (this.mvUbo != null) {
         this.mvUbo.close();
         this.mvUbo = null;
      }
      for (int i = 0; i < this.warpUbos.length; i++) {
         if (this.warpUbos[i] != null) {
            this.warpUbos[i].close();
            this.warpUbos[i] = null;
         }
      }

      this.worldW = -1;
      this.worldH = -1;
      this.hudW = -1;
      this.hudH = -1;
      this.depthW = -1;
      this.depthH = -1;
      this.handDepthW = -1;
      this.handDepthH = -1;
      this.depthSnapshotFormat = null;
      this.handDepthFormat = null;
      this.hasCameraDelta = false;
      this.hasPrevCamera = false;
      this.syntheticPending = false;
      this.depthCaptured = false;
      this.colorCaptured = false;
      this.mvFresh = false;
   }

   private static void closeTextureSlots(GpuTexture[] textures, GpuTextureView[] views) {
      for (int i = 0; i < textures.length; i++) {
         if (views[i] != null) {
            views[i].close();
            views[i] = null;
         }
         if (textures[i] != null) {
            textures[i].close();
            textures[i] = null;
         }
      }
   }

   public long syntheticFrames() {
      return this.syntheticFrames;
   }

   public void onRealFramePresented() {
      this.recordPresentedFrame(false);
   }

   public String performanceLine() {
      return "FPS real: " + this.realFps + " | generated: " + this.generatedFps
            + " | displayed: " + (this.realFps + this.generatedFps);
   }

   private void recordPresentedFrame(boolean generated) {
      long now = System.nanoTime();
      if (this.performanceWindowStartNanos == 0L) {
         this.performanceWindowStartNanos = now;
      }
      if (generated) {
         ++this.performanceGeneratedFrames;
      } else {
         ++this.performanceRealFrames;
      }

      long elapsed = now - this.performanceWindowStartNanos;
      if (elapsed >= 1_000_000_000L) {
         double windowsPerSecond = 1_000_000_000.0 / elapsed;
         this.realFps = (int)Math.round(this.performanceRealFrames * windowsPerSecond);
         this.generatedFps = (int)Math.round(this.performanceGeneratedFrames * windowsPerSecond);
         this.performanceRealFrames = 0;
         this.performanceGeneratedFrames = 0;
         this.performanceWindowStartNanos = now;
      }
   }
}
