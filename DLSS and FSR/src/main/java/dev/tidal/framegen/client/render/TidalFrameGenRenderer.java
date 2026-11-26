package dev.tidal.framegen.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.tidal.framegen.TidalFrameGen;
import dev.tidal.framegen.client.render.gl.DepthTextureTarget;
import dev.tidal.framegen.client.render.gl.GlPostCore;
import dev.tidal.framegen.client.render.gl.GlTarget;
import dev.tidal.framegen.config.TidalFrameGenConfig;
import java.util.Arrays;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.class_243;
import net.minecraft.class_276;
import net.minecraft.class_310;
import net.minecraft.class_3532;
import net.minecraft.class_4184;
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

   private TidalFrameGenRenderer() {
   }

   public void onWorldRenderEnd(class_310 mc) {
      this.depthCaptured = false;
      this.syntheticPending = false;
      this.mvFresh = false;
      this.inactiveReason = null;
      if (this.disabledForSession) {
         this.inactiveReason = this.disableReason;
      } else if (TidalFrameGenConfig.frameGeneration()) {
         if (mc.field_1687 != null && !minimized(mc)) {
            this.captureParity = 1 - this.captureParity;

            try {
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

   public void onRenderLevelEnd(class_310 mc) {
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

   public void onPrePresent(class_310 mc) {
      this.generateSynthetics(mc);
   }

   private void generateSynthetics(class_310 mc) {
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

            if (mc.field_1755 == null) {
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
      this.syntheticPending = false;
      this.depthCaptured = false;
      TidalFrameGen.LOGGER.error("TidalFrameGen: {} - frame generation is disabled for the rest of this session", reason, error);
   }

   public String statusLine() {
      return this.disabledForSession ? this.disableReason : this.inactiveReason;
   }

   public boolean isDisabledForSession() {
      return this.disabledForSession;
   }

   private static boolean minimized(class_310 mc) {
      return GLFW.glfwGetWindowAttrib(mc.method_22683().method_4490(), 131074) != 0;
   }

   private GlTarget currentMvTarget() {
      return this.mvTargets[this.captureParity];
   }

   GlTarget mvTextureForDiag() {
      return this.currentMvTarget();
   }

   GlTarget otherWorldSnapshotForDiag() {
      return this.worldSnapshots[1 - this.captureParity];
   }

   int captureSlotForDiag() {
      return this.captureParity;
   }

   int lastSrcSlotForDiag() {
      return this.lastSrcSlot;
   }

   GlTarget syntheticTargetForDiag() {
      return this.syntheticTarget;
   }

   private boolean captureCameraState(class_310 mc) {
      Matrix4f projection = RenderSystem.getProjectionMatrix();
      class_4184 camera = mc.field_1773.method_19418();
      if (projection != null && camera != null) {
         Quaternionf conj = (new Quaternionf(camera.method_23767())).conjugate();
         Matrix4f newViewRotation = (new Matrix4f()).rotation(conj);
         Matrix4f newProjection = new Matrix4f(projection);
         class_243 pos = camera.method_19326();
         double newX = pos.field_1352;
         double newY = pos.field_1351;
         double newZ = pos.field_1350;
         if (newViewRotation.isFinite() && newProjection.isFinite() && Double.isFinite(newX) && Double.isFinite(newY) && Double.isFinite(newZ) && (!(Math.abs(newProjection.m00() - 1.0F) < 1.0E-6F) || !(Math.abs(newProjection.m11() - 1.0F) < 1.0E-6F) || !(Math.abs(newProjection.m22() - 1.0F) < 1.0E-6F))) {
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
               this.realFrameSeconds = class_3532.method_15350(measured, 0.001, (double)1.0F);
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

   private void copyDepthSnapshot(class_310 mc) {
      if (TidalFsrUpscaler.INSTANCE.fsrFrameActive() && TidalFsrUpscaler.INSTANCE.sceneRenderTarget() != null) {
         this.ensureDepthResources(TidalFsrUpscaler.INSTANCE.sceneRenderTarget().field_1482, TidalFsrUpscaler.INSTANCE.sceneRenderTarget().field_1481);
         DepthTextureTarget scene = TidalFsrUpscaler.INSTANCE.sceneRenderTarget();
         GlPostCore.blitDepth(scene.field_1476, this.depthSnapshots[this.captureParity].fbo(), this.depthW, this.depthH);
         this.depthSnapshotReady[this.captureParity] = true;
      } else {
         class_276 depthOwner = mc.method_1522();
         if (depthOwner != null && depthOwner.method_30278() != 0) {
            this.ensureDepthResources(depthOwner.field_1482, depthOwner.field_1481);
            GlPostCore.blitDepth(depthOwner.field_1476, this.depthSnapshots[this.captureParity].fbo(), this.depthW, this.depthH);
            this.depthSnapshotReady[this.captureParity] = true;
         } else {
            throw new IllegalStateException("no depth attachment to copy");
         }
      }
   }

   private void captureWorldSnapshot(class_310 mc) {
      class_276 main = mc.method_1522();
      if (main == null) {
         throw new IllegalStateException("main render target missing");
      } else {
         this.ensureWorldSnapshot(main.field_1482, main.field_1481);
         if (TidalFsrUpscaler.INSTANCE.fsrFrameActive() && TidalFsrUpscaler.INSTANCE.sceneRenderTarget() != null && TidalFsrUpscaler.INSTANCE.sceneRenderTarget().field_1482 == this.worldW) {
            this.copyMainColorInto(TidalFsrUpscaler.INSTANCE.sceneRenderTarget(), this.worldSnapshots[this.captureParity], TidalFsrUpscaler.INSTANCE.sceneRenderTarget().field_1482, TidalFsrUpscaler.INSTANCE.sceneRenderTarget().field_1481);
         } else {
            this.copyMainColorInto(main, this.worldSnapshots[this.captureParity], main.field_1482, main.field_1481);
         }

         this.worldSnapshotReady[this.captureParity] = true;
      }
   }

   private void copyMainColorInto(class_276 src, GlTarget dst, int w, int h) {
      int tempFbo = GlPostCore.tempColorFbo(src.method_30277());

      try {
         GlPostCore.blitColor(tempFbo, dst.fbo(), Math.min(w, dst.width()), Math.min(h, dst.height()));
      } finally {
         GlPostCore.releaseTempFbo(tempFbo);
      }

   }

   private void captureHandDepthMask(class_310 mc) {
      class_276 depthOwner = mc.method_1522();
      if (depthOwner != null && depthOwner.method_30278() != 0) {
         if (this.handDepthSnapshots[this.captureParity] == null || this.handDepthW != depthOwner.field_1482 || this.handDepthH != depthOwner.field_1481) {
            this.closeHandDepthSlots();

            for(int i = 0; i < this.handDepthSnapshots.length; ++i) {
               this.handDepthSnapshots[i] = new GlTarget("TidalFrameGen FG HandDepth", depthOwner.field_1482, depthOwner.field_1481, true);
            }

            this.handDepthW = depthOwner.field_1482;
            this.handDepthH = depthOwner.field_1481;
         }

         GlPostCore.blitDepth(depthOwner.field_1476, this.handDepthSnapshots[this.captureParity].fbo(), this.handDepthW, this.handDepthH);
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

   private void captureHudSnapshot(class_310 mc) {
      class_276 main = mc.method_1522();
      if (main == null) {
         throw new IllegalStateException("main render target missing");
      } else {
         this.ensureHudSnapshot(main.field_1482, main.field_1481);
         this.copyMainColorInto(main, this.hudSnapshots[this.captureParity], main.field_1482, main.field_1481);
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

   private void ensureDepthResources(int w, int h) {
      if (w > 0 && h > 0) {
         if (this.depthSnapshots[this.captureParity] == null || this.depthW != w || this.depthH != h) {
            Arrays.fill(this.depthSnapshotReady, false);

            for(int i = 0; i < this.depthSnapshots.length; ++i) {
               if (this.depthSnapshots[i] != null) {
                  this.depthSnapshots[i].destroy();
               }

               this.depthSnapshots[i] = new GlTarget("TidalFrameGen FG Depth", w, h, true);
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

   private void renderSyntheticFrame(class_310 mc, int index, float t, boolean mvec) {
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
   }

   private void present(class_310 mc, GlPostCore core) {
      int windowW = mc.method_22683().method_4489();
      int windowH = mc.method_22683().method_4506();
      int blit = core.program("tidal_present");
      core.runPass(blit, 0, windowW, windowH, new String[]{"InSampler"}, new int[]{this.syntheticTarget.colorTexture()}, true);
      mc.method_22683().method_15998();
   }
}
