package dev.cloudmc.performance;

import dev.cloudmc.Limyrx;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.class_124;
import net.minecraft.class_2561;
import net.minecraft.class_310;

@Environment(EnvType.CLIENT)
public final class HeapGuard {
   public static final int THRASHING_MB = 3072;
   public static final int RECOMMENDED_MB = 4096;
   private static final long STALL_NANOS = 250000000L;
   private static final long STALL_LOG_INTERVAL_MS = 5000L;
   private static boolean announcedInChat;
   private static boolean warnedInLog;
   private static long lastStallLog;
   private static long lastFrameNanos;

   private HeapGuard() {
   }

   public static int maxMb() {
      return (int)(Runtime.getRuntime().maxMemory() >> 20);
   }

   public static boolean low() {
      return maxMb() < 3072;
   }

   public static void check() {
      if (!warnedInLog) {
         warnedInLog = true;
         if (low()) {
            Limyrx.LOGGER
               .warn(
                  "Only {} MB of heap. This client needs {} MB; at {} MB the heap stays almost full and the game runs full garbage collections every few frames (that is the frame rate sawing up and down). Raise 'Memory allocated' to {} MB in the launcher.",
                  new Object[]{maxMb(), 4096, maxMb(), 4096}
               );
         } else {
            Limyrx.LOGGER.info("Heap {} MB (used {} MB) - enough to avoid GC thrash.", maxMb(), usedMb());
         }
      }
   }

   public static int usedMb() {
      Runtime var0 = Runtime.getRuntime();
      return (int)(var0.totalMemory() - var0.freeMemory() >> 20);
   }

   public static void tick() {
      if (!announcedInChat && low()) {
         class_310 var0 = class_310.method_1551();
         if (var0.field_1724 != null) {
            announcedInChat = true;
            var0.field_1724
               .method_7353(
                  class_2561.method_43470(
                        "Limyrx: only "
                           + maxMb()
                           + " MB of memory allocated. This causes the FPS drops you see - set 'Memory allocated' to 4096 MB in the launcher, then restart the game."
                     )
                     .method_27692(class_124.field_1054),
                  false
               );
         }
      }
   }

   public static void frame() {
      MainThreadProfiler.beat();
      MainThreadProfiler.context("game");
      long var0 = System.nanoTime();
      long var2 = lastFrameNanos;
      lastFrameNanos = var0;
      if (var2 != 0L) {
         long var4 = var0 - var2;
         if (var4 >= 250000000L) {
            long var6 = System.currentTimeMillis();
            if (var6 - lastStallLog >= 5000L) {
               lastStallLog = var6;
               Limyrx.LOGGER
                  .warn(
                     "Frame stalled for {} ms - heap {}/{} MB, {} MB free.",
                     new Object[]{
                        var4 / 1000000L,
                        usedMb(),
                        maxMb(),
                        Runtime.getRuntime().maxMemory() - (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20
                     }
                  );
            }
         }
      }
   }
}
