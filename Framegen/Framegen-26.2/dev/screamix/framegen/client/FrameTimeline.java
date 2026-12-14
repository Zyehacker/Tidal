package dev.screamix.framegen.client;

import java.util.Arrays;

public final class FrameTimeline {
   public static final int CAPACITY = 256;
   private static final long BREAK_NANOS = 2000000000L;
   private static final float[] intervals = new float[256];
   private static final boolean[] generated = new boolean[256];
   private static final float[] scratch = new float[256];
   private static int newest = -1;
   private static int size;
   private static long lastPresent;

   private FrameTimeline() {
   }

   static void record(long presentNanos, boolean wasGenerated) {
      long previous = lastPresent;
      lastPresent = presentNanos;
      if (previous != 0L) {
         long interval = presentNanos - previous;
         if (interval > 2000000000L) {
            size = 0;
         } else {
            newest = (newest + 1) % 256;
            intervals[newest] = (float)interval / 1000000.0F;
            generated[newest] = wasGenerated;
            if (size < 256) {
               ++size;
            }

         }
      }
   }

   public static int size() {
      return size;
   }

   public static float intervalMillis(int age) {
      return intervals[Math.floorMod(newest - age, 256)];
   }

   public static boolean isGenerated(int age) {
      return generated[Math.floorMod(newest - age, 256)];
   }

   public static float percentileMillis(double fraction) {
      if (size == 0) {
         return 0.0F;
      } else {
         for(int age = 0; age < size; ++age) {
            scratch[age] = intervalMillis(age);
         }

         Arrays.sort(scratch, 0, size);
         int index = (int)Math.ceil(fraction * (double)size) - 1;
         return scratch[Math.max(0, Math.min(size - 1, index))];
      }
   }
}
