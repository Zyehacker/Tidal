package dev.screamix.framegen.client;

public final class FramePacer {
   private static final long SECOND = 1000000000L;
   private static final double COST_SMOOTHING = 0.1;
   private static final double SLEEP_SMOOTHING = 0.05;
   private static boolean pacing;
   private static long period;
   private static long deadline;
   private static long frameStart;
   private static long lastRealPresent;
   private static double generatedCost = (double)2000000.0F;
   private static double realCost = (double)1.6E7F;
   private static double sleepMean = (double)1500000.0F;
   private static double sleepDeviation = (double)500000.0F;

   private FramePacer() {
   }

   static void frameStarted() {
      frameStart = System.nanoTime();
   }

   static boolean isBehind() {
      if (!pacing) {
         return false;
      } else {
         return System.nanoTime() + (long)generatedCost >= deadline;
      }
   }

   static boolean isRealFrameDue(int minRealFps) {
      if (minRealFps > 0 && lastRealPresent != 0L) {
         long latest = lastRealPresent + 1000000000L / (long)minRealFps;
         return System.nanoTime() + (long)(generatedCost + realCost) > latest;
      } else {
         return false;
      }
   }

   static boolean isPacing() {
      return pacing;
   }

   static void beforePresent(int targetFps, boolean holdForDeadline, boolean generated) {
      long now = System.nanoTime();
      boolean real = frameStart != 0L && !generated;
      if (frameStart != 0L) {
         double cost = (double)(now - frameStart);
         if (generated) {
            generatedCost += (cost - generatedCost) * 0.1;
         } else {
            realCost += (cost - realCost) * 0.1;
         }

         frameStart = 0L;
      }

      pace(now, targetFps, holdForDeadline);
      if (real) {
         lastRealPresent = System.nanoTime();
      }

   }

   private static void pace(long now, int targetFps, boolean holdForDeadline) {
      if (targetFps <= 0) {
         pacing = false;
      } else {
         long newPeriod = 1000000000L / (long)targetFps;
         if (pacing && newPeriod == period) {
            if (now < deadline) {
               if (holdForDeadline) {
                  waitUntil(deadline);
               }

               deadline += period;
            } else {
               if (now - deadline > maxLateness()) {
                  deadline = now + period;
               } else {
                  deadline += period;
               }

            }
         } else {
            pacing = true;
            period = newPeriod;
            deadline = now + period;
         }
      }
   }

   private static long maxLateness() {
      return Math.max(3L * period, (long)((double)2.0F * realCost));
   }

   private static void waitUntil(long target) {
      while(true) {
         long remaining = target - System.nanoTime();
         if (remaining <= 0L) {
            return;
         }

         if (!((double)remaining <= sleepMean + (double)2.0F * sleepDeviation)) {
            label34: {
               long before = System.nanoTime();

               try {
                  Thread.sleep(1L);
               } catch (InterruptedException var8) {
                  Thread.currentThread().interrupt();
                  break label34;
               }

               double error = (double)(System.nanoTime() - before) - sleepMean;
               sleepMean += error * 0.05;
               sleepDeviation += (Math.abs(error) - sleepDeviation) * 0.05;
               continue;
            }
         }

         while(System.nanoTime() < target) {
            Thread.onSpinWait();
         }

         return;
      }
   }
}
