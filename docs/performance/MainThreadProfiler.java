package dev.cloudmc.performance;

import dev.cloudmc.Limyrx;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public final class MainThreadProfiler {
   private static final long SLOW_MS = 70L;
   private static final long SAMPLE_SLEEP_MS = 5L;
   private static final long REPORT_EVERY_MS = 10000L;
   private static final int MAX_KEYS = 512;
   private static final int TOP = 6;
   private static final int FRAMES_PER_KEY = 6;
   private static final int WORST_STACK_FRAMES = 12;
   private static final AtomicBoolean STARTED = new AtomicBoolean(false);
   private static volatile long beatNanos = System.nanoTime();
   private static volatile Thread observed;
   private static volatile String context = "";
   private static final Map<String, int[]> SAMPLES = new HashMap<>();
   private static long longestIdleNanos;
   private static long lastReport;
   private static String worstStack = "";

   private MainThreadProfiler() {
   }

   public static void beat() {
      beatNanos = System.nanoTime();
      if (observed == null) {
         observed = Thread.currentThread();
         start();
      }
   }

   public static void context(String var0) {
      context = var0 == null ? "" : var0;
   }

   private static void start() {
      if (STARTED.compareAndSet(false, true)) {
         Thread var0 = new Thread(MainThreadProfiler::watch, "Limyrx-StallWatch");
         var0.setDaemon(true);
         var0.setPriority(1);
         var0.start();
      }
   }

   private static void watch() {
      lastReport = System.currentTimeMillis();

      while (true) {
         try {
            Thread.sleep(5L);
         } catch (InterruptedException var8) {
            return;
         }

         Thread var0 = observed;
         if (var0 != null) {
            long var1 = System.nanoTime();
            long var3 = var1 - beatNanos;
            if (var3 >= 70000000L) {
               try {
                  StackTraceElement[] var5 = var0.getStackTrace();
                  sample(var5);
                  if (var3 > longestIdleNanos) {
                     longestIdleNanos = var3;
                     worstStack = formatStack(var5);
                  }
               } catch (Throwable var7) {
               }
            }

            long var9 = System.currentTimeMillis();
            if (var9 - lastReport >= 10000L) {
               lastReport = var9;
               report();
            }
         }
      }
   }

   private static void sample(StackTraceElement[] var0) {
      if (var0 != null && var0.length != 0) {
         StringBuilder var1 = new StringBuilder(240);
         int var2 = 0;
         boolean var3 = true;

         for (StackTraceElement var7 : var0) {
            String var8 = var7.getClassName();
            if (!var8.startsWith("dev.cloudmc.performance.MainThreadProfiler") && !var8.startsWith("java.lang.Thread") && (var3 || !isPlumbing(var8))) {
               if (var2 > 0) {
                  var1.append(" <- ");
               }

               var1.append(shortName(var8)).append('.').append(var7.getMethodName());
               if (++var2 >= 6) {
                  break;
               }

               var3 = false;
            }
         }

         if (var2 != 0) {
            if (SAMPLES.size() > 512 && !SAMPLES.containsKey(var1.toString())) {
               SAMPLES.clear();
            }

            SAMPLES.computeIfAbsent(var1.toString(), var0x -> new int[1])[0]++;
         }
      }
   }

   private static boolean isPlumbing(String var0) {
      return var0.startsWith("java.")
         || var0.startsWith("javax.")
         || var0.startsWith("jdk.")
         || var0.startsWith("sun.")
         || var0.startsWith("com.sun.")
         || var0.startsWith("org.lwjgl.")
         || var0.startsWith("it.unimi.");
   }

   private static String formatStack(StackTraceElement[] var0) {
      if (var0 == null) {
         return "";
      }

      StringBuilder var1 = new StringBuilder();
      int var2 = 0;

      for (StackTraceElement var6 : var0) {
         String var7 = var6.getClassName();
         if (!var7.startsWith("dev.cloudmc.performance.MainThreadProfiler") && !var7.startsWith("java.lang.Thread")) {
            var1.append("    ").append(shortName(var7)).append('.').append(var6.getMethodName());
            if (var6.getFileName() != null) {
               var1.append(" (").append(var6.getFileName()).append(':').append(var6.getLineNumber()).append(')');
            }

            var1.append('\n');
            if (++var2 >= 12) {
               break;
            }
         }
      }

      return var1.toString();
   }

   private static String shortName(String var0) {
      int var1 = var0.lastIndexOf(46);
      return var1 >= 0 && var1 != var0.length() - 1 ? var0.substring(var1 + 1) : var0;
   }

   private static void report() {
      if (SAMPLES.isEmpty()) {
         longestIdleNanos = 0L;
      } else {
         long var0 = longestIdleNanos / 1000000L;
         longestIdleNanos = 0L;
         ArrayList<Entry<String, int[]>> var2 = new ArrayList<>(SAMPLES.entrySet());
         SAMPLES.clear();
         var2.sort((var0x, var1) -> Integer.compare(((int[])var1.getValue())[0], ((int[])var0x.getValue())[0]));
         StringBuilder var3 = new StringBuilder();
         var3.append("[Lag] main thread stalled for up to ").append(var0).append(" ms");
         if (!context.isEmpty()) {
            var3.append(" (in ").append(context).append(')');
         }

         var3.append("; it was inside:");
         int var4 = 0;
         long var5 = 0L;

         for (Entry var8 : var2) {
            var5 += ((int[])var8.getValue())[0];
            if (var4++ < 6) {
               var3.append("\n    ").append(((int[])var8.getValue())[0]).append("x ").append((String)var8.getKey());
            }
         }

         var3.append("\n    (").append(var5).append(" samples of ~").append(5L).append(" ms)");
         if (!worstStack.isEmpty()) {
            var3.append("\n  worst beat stack:\n").append(worstStack);
         }

         Limyrx.LOGGER.warn(var3.toString());
         worstStack = "";
      }
   }
}
