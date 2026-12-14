package dev.screamix.framegen.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.Lighting.Entry;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.screamix.framegen.FrameGenConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.ChunkLoadingRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.PointerBuffer;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWVidMode;

public final class FrameGenRuntime {
   private static final FrameGenRenderer RENDERER = new FrameGenRenderer();
   private static final int MAX_GENERATED_IN_A_ROW = 15;
   private static final Matrix4f prevViewProjection = new Matrix4f();
   private static final Matrix4f prevInvViewProjection = new Matrix4f();
   private static final Matrix4f scratchViewProjection = new Matrix4f();
   private static final Matrix4f scratchInvViewProjection = new Matrix4f();
   private static final float[] matrixA = new float[16];
   private static final float[] matrixB = new float[16];
   private static boolean historyValid = false;
   private static boolean currentFrameGenerated = false;
   private static int consecutiveGenerated = 0;
   private static double prevCamX;
   private static double prevCamY;
   private static double prevCamZ;
   private static long prevCaptureNanos;
   private static float prevNear;
   private static float prevFar;
   private static boolean prevZeroToOne;
   private static float prevYaw;
   private static float prevPitch;
   private static float prevRideX;
   private static float prevRideY;
   private static float prevRideZ;
   private static float prevRideRadius;
   private static Object historyLevel;
   private static long statWindowStart;
   private static int realFramesInWindow;
   private static int generatedFramesInWindow;
   private static int realFps;
   private static int generatedFps;
   private static int stillInWindow;
   private static int outOfReachInWindow;
   private static int turningInWindow;
   private static Shortfall shortfall;
   private static boolean worldDrawnThisFrame;
   private static int pacedTarget;
   private static boolean targetCappedByVsync;
   private static int cachedRefreshRate;
   private static long refreshRateCheckedAt;

   private FrameGenRuntime() {
   }

   public static boolean tryGenerateFrame(CameraRenderState camera, Matrix4fc modelView, Matrix4f projection, LevelRenderState level) {
      currentFrameGenerated = false;
      worldDrawnThisFrame = true;
      FramePacer.frameStarted();
      if (isEnabled() && !isSuppressedByShaders()) {
         Minecraft mc = Minecraft.getInstance();
         if (historyValid && !camera.isPanoramicMode) {
            if (historyLevel != mc.level) {
               historyValid = false;
               return false;
            } else if (FrameGenConfig.pauseWithScreen() && mc.gui.screen() != null) {
               return false;
            } else if (!FramePacer.isBehind()) {
               return false;
            } else {
               ChunkLoadingRenderState chunks = level.chunkLoadingRenderState;
               if (level.sectionUpdateRenderStates.isEmpty() && chunks.addedLoadedChunks.isEmpty() && chunks.removedLoadedChunks.isEmpty() && chunks.addedEmptySections.isEmpty() && chunks.removedEmptySections.isEmpty() && !level.shouldResetChunkLayerSampler && !level.shouldResetSkyRenderer && level.playerCompiledSectionCallback == null && !level.entityRenderStates.stream().anyMatch(EntityRenderState::appearsGlowing)) {
                  if (!FramePacer.isRealFrameDue(FrameGenConfig.minRealFps()) && consecutiveGenerated < 15) {
                     RenderTarget target = mc.gameRenderer.mainRenderTarget();
                     if (!FrameGenRenderer.supports(target)) {
                        return false;
                     } else if (target.width == RENDERER.getWidth() && target.height == RENDERER.getHeight()) {
                        if (!RENDERER.ensureReady(target.width, target.height)) {
                           return false;
                        } else {
                           Vec3 camPos = camera.pos;
                           double dx = prevCamX - camPos.x;
                           double dy = prevCamY - camPos.y;
                           double dz = prevCamZ - camPos.z;
                           double jump = Math.sqrt(dx * dx + dy * dy + dz * dz);
                           if (jump > FrameGenConfig.maxCameraJump()) {
                              historyValid = false;
                              return false;
                           } else {
                              double pauseSpeed = FrameGenConfig.pauseAboveSpeed();
                              if (pauseSpeed > (double)0.0F && prevCaptureNanos != 0L) {
                                 double seconds = (double)(System.nanoTime() - prevCaptureNanos) / (double)1.0E9F;
                                 if (seconds > 1.0E-6 && jump / seconds > pauseSpeed) {
                                    return false;
                                 }
                              }

                              double maxTurn = FrameGenConfig.maxCameraTurn();
                              if (maxTurn > (double)0.0F) {
                                 float yawDelta = Math.abs(Mth.wrapDegrees(camera.yRot - prevYaw));
                                 float pitchDelta = Math.abs(camera.xRot - prevPitch);
                                 if ((double)Math.max(yawDelta, pitchDelta) > maxTurn) {
                                    ++turningInWindow;
                                    return false;
                                 }
                              }

                              scratchViewProjection.set(projection).mul(modelView);
                              scratchInvViewProjection.set(scratchViewProjection).invert();
                              boolean still = jump == (double)0.0F && sameTransform(prevViewProjection, scratchViewProjection);
                              if (still && FrameGenConfig.skipWhenCameraStill()) {
                                 ++stillInWindow;
                                 return false;
                              } else if (!RENDERER.warp(target, prevViewProjection, prevInvViewProjection, scratchViewProjection, scratchInvViewProjection, (float)dx, (float)dy, (float)dz, FrameGenConfig.gridStep(), (float)FrameGenConfig.edgeThreshold(), IrisCompat.isShaderPackActive() ? (float)FrameGenConfig.screenLockDistance() : 0.0F, prevRideX, prevRideY, prevRideZ, prevRideRadius, prevNear, prevFar, prevZeroToOne, (float)FrameGenConfig.sharpness(), still, FrameGenConfig.debugTint(), FrameGenConfig.debugDepth())) {
                                 return false;
                              } else {
                                 mc.gameRenderer.lighting().setupFor(Entry.LEVEL);
                                 currentFrameGenerated = true;
                                 ++consecutiveGenerated;
                                 ++generatedFramesInWindow;
                                 tickStats();
                                 return true;
                              }
                           }
                        }
                     } else {
                        historyValid = false;
                        RENDERER.ensureReady(target.width, target.height);
                        return false;
                     }
                  } else {
                     ++outOfReachInWindow;
                     return false;
                  }
               } else {
                  return false;
               }
            }
         } else {
            return false;
         }
      } else {
         historyValid = false;
         return false;
      }
   }

   public static void captureFrame(CameraRenderState camera, Matrix4fc modelView, Matrix4f projection) {
      ++realFramesInWindow;
      tickStats();
      if (isEnabled() && !isSuppressedByShaders()) {
         Minecraft mc = Minecraft.getInstance();
         RenderTarget target = mc.gameRenderer.mainRenderTarget();
         if (FrameGenRenderer.supports(target) && RENDERER.ensureReady(target.width, target.height)) {
            if (!RENDERER.capture(target)) {
               historyValid = false;
            } else {
               prevZeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
               Matrix4f cameraProjection = camera.projectionMatrix;
               prevNear = cameraProjection.m32() / (cameraProjection.m22() + 1.0F);
               prevFar = camera.depthFar;
               prevViewProjection.set(projection).mul(modelView);
               prevInvViewProjection.set(prevViewProjection).invert();
               Vec3 camPos = camera.pos;
               prevCamX = camPos.x;
               prevCamY = camPos.y;
               prevCamZ = camPos.z;
               prevCaptureNanos = System.nanoTime();
               prevYaw = camera.yRot;
               prevPitch = camera.xRot;
               captureRideVolume(mc, camPos);
               historyLevel = mc.level;
               historyValid = true;
               consecutiveGenerated = 0;
            }
         } else {
            historyValid = false;
         }
      } else {
         historyValid = false;
      }
   }

   private static void captureRideVolume(Minecraft mc, Vec3 camPos) {
      prevRideRadius = 0.0F;
      if (FrameGenConfig.lockRiddenEntity() && mc.player != null) {
         Entity vehicle = mc.player.getVehicle();
         if (vehicle != null) {
            AABB box = vehicle.getBoundingBox().minmax(mc.player.getBoundingBox());
            Vec3 centre = box.getCenter();
            double half = Math.max(Math.max(box.getXsize(), box.getYsize()), box.getZsize()) * (double)0.5F;
            prevRideX = (float)(centre.x - camPos.x);
            prevRideY = (float)(centre.y - camPos.y);
            prevRideZ = (float)(centre.z - camPos.z);
            prevRideRadius = (float)(half + FrameGenConfig.rideLockMargin());
         }
      }
   }

   private static boolean sameTransform(Matrix4f a, Matrix4f b) {
      a.get(matrixA);
      b.get(matrixB);

      for(int i = 0; i < 16; ++i) {
         if (Math.abs(matrixA[i] - matrixB[i]) > 1.0E-6F) {
            return false;
         }
      }

      return true;
   }

   public static void beforePresent() {
      boolean generated = worldDrawnThisFrame && currentFrameGenerated;
      worldDrawnThisFrame = false;
      int target = 0;
      boolean hold = true;
      boolean cappedByVsync = false;
      if (isEnabled() && !isSuppressedByShaders()) {
         Minecraft mc = Minecraft.getInstance();
         if (mc.level != null && FrameGenRenderer.supports(mc.gameRenderer.mainRenderTarget())) {
            int requested = FrameGenConfig.targetFps();
            int refresh = refreshRate(mc);
            int monitor = refresh > 0 ? refresh : 60;
            target = requested == 0 ? monitor : requested;
            if ((Boolean)mc.options.enableVsync().get() && target >= monitor) {
               cappedByVsync = target > monitor;
               target = monitor;
               hold = false;
            }
         }
      }

      pacedTarget = target;
      targetCappedByVsync = cappedByVsync;
      FramePacer.beforePresent(target, hold, generated);
      FrameTimeline.record(System.nanoTime(), generated);
   }

   public static boolean isPacingFrames() {
      return FramePacer.isPacing();
   }

   public static int getPacedTarget() {
      return FramePacer.isPacing() ? pacedTarget : 0;
   }

   public static boolean isTargetCappedByVsync() {
      return targetCappedByVsync;
   }

   public static Shortfall getShortfall() {
      return shortfall;
   }

   public static int monitorRefreshRate() {
      return refreshRate(Minecraft.getInstance());
   }

   private static int refreshRate(Minecraft mc) {
      long now = System.nanoTime();
      if (refreshRateCheckedAt != 0L && now - refreshRateCheckedAt < 1000000000L) {
         return cachedRefreshRate;
      } else {
         refreshRateCheckedAt = now;
         long window = mc.getWindow().handle();
         long monitor = GLFW.glfwGetWindowMonitor(window);
         if (monitor == 0L) {
            monitor = monitorAtWindowCentre(window);
         }

         if (monitor == 0L) {
            monitor = GLFW.glfwGetPrimaryMonitor();
         }

         GLFWVidMode mode = monitor == 0L ? null : GLFW.glfwGetVideoMode(monitor);
         cachedRefreshRate = mode == null ? 0 : mode.refreshRate();
         return cachedRefreshRate;
      }
   }

   private static long monitorAtWindowCentre(long window) {
      PointerBuffer monitors = GLFW.glfwGetMonitors();
      if (monitors == null) {
         return 0L;
      } else {
         int[] x = new int[1];
         int[] y = new int[1];
         int[] width = new int[1];
         int[] height = new int[1];
         GLFW.glfwGetWindowPos(window, x, y);
         GLFW.glfwGetWindowSize(window, width, height);
         int centreX = x[0] + width[0] / 2;
         int centreY = y[0] + height[0] / 2;

         for(int i = 0; i < monitors.limit(); ++i) {
            long monitor = monitors.get(i);
            GLFWVidMode mode = GLFW.glfwGetVideoMode(monitor);
            if (mode != null) {
               GLFW.glfwGetMonitorPos(monitor, x, y);
               if (centreX >= x[0] && centreX < x[0] + mode.width() && centreY >= y[0] && centreY < y[0] + mode.height()) {
                  return monitor;
               }
            }
         }

         return 0L;
      }
   }

   public static boolean isEnabled() {
      return FrameGenConfig.enabled();
   }

   public static boolean isSuppressedByShaders() {
      return FrameGenConfig.shaderMode() == FrameGenConfig.ShaderMode.DISABLE && IrisCompat.isShaderPackActive();
   }

   public static void setEnabled(boolean value) {
      if (FrameGenConfig.enabled() != value) {
         FrameGenConfig.setEnabled(value);
         invalidate();
      }
   }

   public static void toggle() {
      setEnabled(!FrameGenConfig.enabled());
   }

   public static void invalidate() {
      historyValid = false;
      consecutiveGenerated = 0;
      historyLevel = null;
      prevCaptureNanos = 0L;
   }

   public static void shutdown() {
      historyValid = false;
      RENDERER.dispose();
   }

   private static void tickStats() {
      long now = System.currentTimeMillis();
      if (statWindowStart == 0L) {
         statWindowStart = now;
      } else {
         if (now - statWindowStart >= 1000L) {
            realFps = realFramesInWindow;
            generatedFps = generatedFramesInWindow;
            shortfall = shortfall(realFps + generatedFps);
            stillInWindow = 0;
            outOfReachInWindow = 0;
            turningInWindow = 0;
            realFramesInWindow = 0;
            generatedFramesInWindow = 0;
            statWindowStart = now;
         }

      }
   }

   private static Shortfall shortfall(int shown) {
      int target = getPacedTarget();
      if (target > 0 && shown < target - Math.max(2, target / 50)) {
         int most = Math.max(stillInWindow, Math.max(outOfReachInWindow, turningInWindow));
         if (most == 0) {
            return FrameGenRuntime.Shortfall.NONE;
         } else if (most == stillInWindow) {
            return FrameGenRuntime.Shortfall.CAMERA_STILL;
         } else {
            return most == outOfReachInWindow ? FrameGenRuntime.Shortfall.OUT_OF_REACH : FrameGenRuntime.Shortfall.FAST_TURN;
         }
      } else {
         return FrameGenRuntime.Shortfall.NONE;
      }
   }

   public static boolean isSynthesisedFrame() {
      return currentFrameGenerated && isEnabled();
   }

   public static double getWarpMillis() {
      return RENDERER.getLastWarpMillis();
   }

   public static int getRealFps() {
      return realFps;
   }

   public static int getGeneratedFps() {
      return generatedFps;
   }

   static {
      shortfall = FrameGenRuntime.Shortfall.NONE;
   }

   public static enum Shortfall {
      NONE,
      CAMERA_STILL,
      OUT_OF_REACH,
      FAST_TURN;

      // $FF: synthetic method
      private static Shortfall[] $values() {
         return new Shortfall[]{NONE, CAMERA_STILL, OUT_OF_REACH, FAST_TURN};
      }
   }
}
