package cc.tidal.tsunami.client.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice.MappedView;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import cc.tidal.tsunami.Tsunami;
import cc.tidal.tsunami.client.ClientSetup;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;

public final class FrameGenDiag {
   private static final String DUMP_PROP = System.getProperty("tsunami.dumpFrames", "");
   private static final boolean DUMP;
   private static final boolean DUMP_AUTO;
   private static final boolean FREEZE_CAMERA;
   private static final int AUTO_QUIT_SECONDS;
   private static final boolean ACTIVE;
   private static final int MAX_AUTO_DUMPS = 5;
   private static final int AUTO_DUMP_START_FRAME = 400;
   private static final int AUTO_DUMP_INTERVAL = 200;
   private static final AtomicInteger counter;
   private static final ArrayDeque<PendingDump> pendingDumps;
   private static int mvProbes;
   private static int warpProbes;
   private static final boolean WARP_LOG;
   private static int worldFrame;
   private static float lastSyntheticT;
   private static int autoDumpCount;
   private static int framesUntilAutoDump;
   private static final boolean PERF;
   private static long lastWorldNanos;
   private static double worldGapSec;
   private static double worldGapMax;
   private static double synthCostMax;
   private static double synthCostAvg;
   private static int synthCount;
   private static int worldCount;
   private static int overCount;
   private static long perfWindowStart;
   private static int dumpBurst;
   private static long firstFrameNanos;
   private static final Matrix4f frozenProjection;
   private static final Matrix4f frozenViewRotation;
   private static final Matrix4f frozenBob;
   private static double frozenX;
   private static double frozenY;
   private static double frozenZ;
   private static boolean frozenValid;
   private static final boolean SPIN_CAMERA;
   private static int spinFrames;
   private static final float SPIN_STEP_RAD = 0.1F;
   private static final boolean SPIN_PLAYER;
   private static final ExecutorService PNG_POOL;
   private static boolean mainTargetProbed;

   public static void probeMvTexture(GpuTexture mvColor, int parity) {
      if (Boolean.getBoolean("tsunami.bakeLog") && mvProbes < 2 && mvColor != null) {
         try {
            ++mvProbes;
            dumpColorTexture("MVPROBE" + mvProbes + "_p" + parity, mvColor);
         } catch (Throwable t) {
            Tsunami.LOGGER.error("Tsunami DIAG: mv probe failed", t);
         }

      }
   }

   public static void probeWarpInputs(GpuTexture srcWorld, GpuTexture srcHud, GpuTexture prevHud, int srcSlot) {
      if (WARP_LOG && warpProbes < 2 && ACTIVE && dumpBurst > 0) {
         ++warpProbes;
         Tsunami.LOGGER.info("Tsunami WARP: srcSlot={} parity={} burst={}", new Object[]{srcSlot, FrameGen.INSTANCE.parityForDiag(), dumpBurst});

         try {
            inlineDump("INLINE_srcWorld", srcWorld);
            inlineDump("INLINE_srcHud", srcHud);
            inlineDump("INLINE_prevHud", prevHud);
            GpuTexture synthetic = FrameGen.INSTANCE.syntheticTargetTextureForDiag();
            if (synthetic != null) {
               Locale var10000 = Locale.ROOT;
               inlineDump("INLINE_synth_t" + String.format(var10000, "%.2f", lastSyntheticT), synthetic);
            }
         } catch (Throwable t) {
            Tsunami.LOGGER.error("Tsunami DIAG: warp probe failed", t);
         }

      }
   }

   static void noteSyntheticT(float t) {
      lastSyntheticT = t;
   }

   public static boolean perfEnabled() {
      return PERF;
   }

   public static void onPerfWorldFrame() {
      if (PERF) {
         long now = System.nanoTime();
         if (lastWorldNanos != 0L) {
            double gap = (double)(now - lastWorldNanos) / (double)1.0E9F;
            worldGapSec = gap;
            if (gap > worldGapMax) {
               worldGapMax = gap;
            }

            if (gap > 0.05) {
               ++overCount;
            }
         }

         lastWorldNanos = now;
         ++worldCount;
         if (perfWindowStart == 0L) {
            perfWindowStart = now;
         } else if (now - perfWindowStart >= 1000000000L) {
            double heapUsed = (double)(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (double)1048576.0F;
            Tsunami.LOGGER.info(String.format("Tsunami PERF: wf/s=%d gap=%.1fms gapMax=%.0fms synth=%d synthCost avg=%.2fms max=%.2fms over50ms/s=%d heap=%.0fMB", worldCount, worldGapSec * (double)1000.0F, worldGapMax * (double)1000.0F, synthCount, synthCostAvg, synthCostMax, overCount, heapUsed));
            worldGapMax = (double)0.0F;
            synthCostMax = (double)0.0F;
            synthCostAvg = (double)0.0F;
            synthCount = 0;
            worldCount = 0;
            overCount = 0;
            perfWindowStart = now;
         }

      }
   }

   public static void onPerfSynthetic(double costSeconds) {
      if (PERF) {
         ++synthCount;
         if (costSeconds > synthCostMax) {
            synthCostMax = costSeconds;
         }

         synthCostAvg += (costSeconds - synthCostAvg) / (double)synthCount;
      }
   }

   private FrameGenDiag() {
   }

   public static boolean active() {
      return ACTIVE;
   }

   static void freezeCapturedCameraIfNeeded(Matrix4f viewRotation, Matrix4f projection, Matrix4f bob, double[] pos) {
      if (FREEZE_CAMERA) {
         if (!frozenValid) {
            if (Math.abs(projection.m00() - 1.0F) < 1.0E-6F && Math.abs(projection.m11() - 1.0F) < 1.0E-6F && Math.abs(projection.m22() - 1.0F) < 1.0E-6F) {
               return;
            }

            frozenValid = true;
            frozenProjection.set(projection);
            frozenViewRotation.set(viewRotation);
            frozenBob.set(bob);
            frozenX = pos[0];
            frozenY = pos[1];
            frozenZ = pos[2];
            Tsunami.LOGGER.info("Tsunami DIAG: camera frozen at {} / {} / {}", new Object[]{frozenX, frozenY, frozenZ});
         }

         projection.set(frozenProjection);
         viewRotation.set(frozenViewRotation);
         bob.set(frozenBob);
         pos[0] = frozenX;
         pos[1] = frozenY;
         pos[2] = frozenZ;
      }
   }

   static void spinCapturedCameraIfNeeded(Matrix4f viewRotation) {
      if (SPIN_CAMERA) {
         ++spinFrames;
         viewRotation.rotationY(-0.1F * (float)spinFrames);
      }
   }

   private static void spinPlayerIfNeeded(Minecraft mc) {
      if (SPIN_PLAYER && mc.player != null) {
         mc.player.setYRot(mc.player.getYRot() + 5.7F);
         mc.player.setXRot(0.0F);
      }
   }

   public static void requestDumpBurst() {
      if (DUMP) {
         dumpBurst = 6;
         Tsunami.LOGGER.info("Tsunami DIAG: dump burst requested");
      }

   }

   public static void onWorldFrame(Minecraft mc) {
      if (AUTO_QUIT_SECONDS > 0) {
         if (firstFrameNanos == 0L) {
            firstFrameNanos = System.nanoTime();
         } else if (System.nanoTime() - firstFrameNanos > (long)AUTO_QUIT_SECONDS * 1000000000L) {
            Tsunami.LOGGER.info("Tsunami DIAG: auto-quit after {} s ({} world frames)", AUTO_QUIT_SECONDS, worldFrame);
            Objects.requireNonNull(mc);
            mc.schedule(mc::stop);
         }
      }

      onPerfWorldFrame();
      spinPlayerIfNeeded(mc);
      if (ACTIVE) {
         flushPendingDumps();
         ++worldFrame;

         try {
            if (DUMP && dumpBurst == 0 && (ClientSetup.isDiagDumpPressed() || DUMP_AUTO && autoDumpCount < 5 && --framesUntilAutoDump <= 0)) {
               if (DUMP_AUTO) {
                  ++autoDumpCount;
                  framesUntilAutoDump = 200;
               }

               dumpBurst = 12;
               Tsunami.LOGGER.info("Tsunami DIAG: dump burst starting at world frame {}", worldFrame);
            }

            if (dumpBurst > 0) {
               --dumpBurst;
               Object[] var10001 = new Object[]{counter.incrementAndGet()};
               String tag = "f" + String.format("%03d", var10001);
               dumpWorldFrame(mc, tag);
            }
         } catch (Throwable t) {
            Tsunami.LOGGER.error("Tsunami DIAG: dump failed", t);
            dumpBurst = 0;
         }

      }
   }

   public static void onSyntheticFrame(float t, boolean mvec) {
      if (DUMP) {
         if (dumpBurst > 0) {
            try {
               String var10000 = String.format("%03d", counter.incrementAndGet());
               String tag = "s" + var10000 + "_t" + String.format("%.2f", t) + (mvec ? "_mv" : "_dp");
               dumpColorTexture("synthetic_" + tag, FrameGen.INSTANCE.syntheticTargetTextureForDiag());
            } catch (Throwable t2) {
               Tsunami.LOGGER.error("Tsunami DIAG: synthetic dump failed", t2);
               dumpBurst = 0;
            }

         }
      }
   }

   private static void dumpWorldFrame(Minecraft mc, String tag) {
      dumpRenderState(mc, tag);
      dumpColorTexture("world_" + tag, FrameGen.INSTANCE.worldSnapshotForDiag());
      dumpColorTexture("hud_" + tag, FrameGen.INSTANCE.hudSnapshotForDiag());
      dumpColorTexture("mv_" + tag, FrameGen.INSTANCE.mvTextureForDiag());
      Tsunami.LOGGER.info("Tsunami DIAG: dumped frame set {}", tag);
   }

   private static void dumpRenderState(Minecraft mc, String tag) {
      try {
         CameraRenderState crs = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState;
         Path path = Paths.get("tsunami-dumps", "state_" + tag + ".txt");
         Files.createDirectories(path.getParent());
         StringBuilder sb = new StringBuilder();
         sb.append("worldFrame=").append(worldFrame).append('\n');
         if (crs == null) {
            sb.append("crs=null\n");
         } else {
            sb.append("initialized=").append(crs.initialized).append('\n');
            sb.append("pos=").append(crs.pos).append('\n');
            sb.append("viewRotationMatrix=").append(crs.viewRotationMatrix).append('\n');
            sb.append("projectionMatrix=").append(crs.projectionMatrix).append('\n');
         }

         sb.append("fgStatus=").append(FrameGen.INSTANCE.statusLine()).append('\n');
         sb.append("fsrStatus=").append(FsrUpscaler.INSTANCE.statusLine()).append('\n');
         sb.append("window=").append(mc.getWindow().getWidth()).append('x').append(mc.getWindow().getHeight()).append('\n');
         Files.writeString(path, sb.toString(), StandardCharsets.UTF_8);
      } catch (Throwable t) {
         Tsunami.LOGGER.error("Tsunami DIAG: state dump failed", t);
      }

   }

   private static void dumpColorTexture(String name, GpuTexture tex) {
      if (tex != null) {
         try {
            int w = tex.getWidth(0);
            int h = tex.getHeight(0);
            GpuDevice device = RenderSystem.getDevice();
            CommandEncoder encoder = device.createCommandEncoder();
            GpuTexture snap = device.createTexture(() -> "Tsunami DIAG snap " + name, 7, GpuFormat.RGBA8_UNORM, w, h, 1, 1);
            encoder.copyTextureToTexture(tex, snap, 0, 0, 0, 0, 0, w, h);
            GpuBuffer buf = device.createBuffer(() -> "Tsunami DIAG dump", 25, (long)w * (long)h * 4L);
            CompletableFuture<Void> done = new CompletableFuture();
            encoder.copyTextureToBuffer(snap, buf, 0L, () -> done.complete(null), 0);
            encoder.submit();
            pendingDumps.add(new PendingDump(name, w, h, buf, done, snap));
         } catch (Throwable t) {
            Tsunami.LOGGER.error("Tsunami DIAG: color dump of {} failed", name, t);
         }

      }
   }

   public static void probeMainTargetAtHudCapture(Minecraft mc) {
      if (WARP_LOG && !mainTargetProbed && mc != null) {
         mainTargetProbed = true;

         try {
            RenderTarget main = FrameGenTargetAccess.mainTarget(mc);
            if (main != null && main.getColorTexture() != null) {
               inlineDump("INLINE_mainTarget_atHudCapture", main.getColorTexture());
               Tsunami.LOGGER.info("Tsunami MAINPROBE: dumped main target {}x{} at HUD capture time", main.width, main.height);
            }
         } catch (Throwable t) {
            Tsunami.LOGGER.error("Tsunami DIAG: main target probe failed", t);
         }

      }
   }

   private static void inlineDump(String name, GpuTexture tex) {
      if (tex != null) {
         try {
            int w = tex.getWidth(0);
            int h = tex.getHeight(0);
            GpuDevice device = RenderSystem.getDevice();
            CommandEncoder encoder = device.createCommandEncoder();
            GpuBuffer buf = device.createBuffer(() -> "Tsunami DIAG inline", 25, (long)w * (long)h * 4L);
            encoder.copyTextureToBuffer(tex, buf, 0L, () -> {
            }, 0);
            encoder.submit();
            ByteBuffer data = readBuffer(buf);
            ByteBuffer copy = ByteBuffer.allocate(data.capacity());
            copy.put(data);
            copy.flip();
            buf.close();
            PNG_POOL.submit(() -> {
               try {
                  writePng(name, w, h, copy, false);
               } catch (Throwable t2) {
                  Tsunami.LOGGER.error("Tsunami DIAG: inline dump of {} failed", name, t2);
               }

            });
         } catch (Throwable t) {
            Tsunami.LOGGER.error("Tsunami DIAG: inline readback of {} failed", name, t);
         }

      }
   }

   private static void flushPendingDumps() {
      PendingDump p;
      while((p = (PendingDump)pendingDumps.peek()) != null && p.done().isDone()) {
         pendingDumps.poll();

         try {
            ByteBuffer data = readBuffer(p.buf());
            ByteBuffer copy = ByteBuffer.allocate(data.capacity());
            copy.put(data);
            copy.flip();
            int w = p.w();
            int h = p.h();
            String name = p.name();
            PNG_POOL.submit(() -> {
               try {
                  writePng(name, w, h, copy, false);
               } catch (Throwable t2) {
                  Tsunami.LOGGER.error("Tsunami DIAG: async dump of {} failed", name, t2);
               }

            });
         } catch (Throwable t) {
            Tsunami.LOGGER.error("Tsunami DIAG: deferred dump of {} failed", p.name(), t);
         } finally {
            p.buf().close();
            p.snapshot().close();
         }
      }

   }

   private static ByteBuffer readBuffer(GpuBuffer buf) {
      try (MappedView view = buf.map(true, false)) {
         ByteBuffer data = view.data().duplicate();
         data.rewind();
         ByteBuffer copy = ByteBuffer.allocate(data.remaining());
         copy.put(data);
         copy.flip();
         return copy;
      }
   }

   private static void writePng(String name, int w, int h, ByteBuffer rgba, boolean depth) throws Exception {
      int[] pixels = new int[w * h];

      for(int i = 0; i < w * h; ++i) {
         int r = rgba.get(i * 4) & 255;
         int g = rgba.get(i * 4 + 1) & 255;
         int b = rgba.get(i * 4 + 2) & 255;
         int a = rgba.get(i * 4 + 3) & 255;
         if (depth) {
            b = r;
            g = r;
            r = r;
            a = 255;
         }

         pixels[i] = a << 24 | r << 16 | g << 8 | b;
      }

      BufferedImage img = new BufferedImage(w, h, 2);
      img.setRGB(0, 0, w, h, pixels, 0, w);
      Path path = Paths.get("tsunami-dumps", name + ".png");
      Files.createDirectories(path.getParent());
      ImageIO.write(img, "png", path.toFile());
   }

   static {
      DUMP = !DUMP_PROP.isEmpty() && !"false".equalsIgnoreCase(DUMP_PROP);
      DUMP_AUTO = "auto".equalsIgnoreCase(DUMP_PROP);
      FREEZE_CAMERA = Boolean.getBoolean("tsunami.stillCam");
      AUTO_QUIT_SECONDS = Integer.getInteger("tsunami.autoQuitSeconds", 0);
      ACTIVE = DUMP || FREEZE_CAMERA;
      counter = new AtomicInteger();
      pendingDumps = new ArrayDeque();
      WARP_LOG = Boolean.getBoolean("tsunami.warpLog");
      framesUntilAutoDump = 400;
      PERF = Boolean.getBoolean("tsunami.fpsLog");
      frozenProjection = new Matrix4f();
      frozenViewRotation = new Matrix4f();
      frozenBob = new Matrix4f();
      SPIN_CAMERA = Boolean.getBoolean("tsunami.spinCam");
      SPIN_PLAYER = Boolean.getBoolean("tsunami.spinPlayer");
      PNG_POOL = Executors.newSingleThreadExecutor((r) -> {
         Thread t = new Thread(r, "Tsunami-Diag-PNG");
         t.setDaemon(true);
         return t;
      });
   }

   private static record PendingDump(String name, int w, int h, GpuBuffer buf, CompletableFuture<Void> done, GpuTexture snapshot) {
   }
}
