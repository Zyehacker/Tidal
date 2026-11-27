package cc.tidal.tsunami.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import cc.tidal.tsunami.Tsunami;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class TsunamiConfig {
   public static final int MIN_DIMENSION = 240;
   public static final int MAX_DIMENSION = 7680;
   public static final double MIN_SCALE_PERCENT = (double)25.0F;
   public static final double MAX_SCALE_PERCENT = (double)100.0F;
   public static final double FSR1_MIN_RECOMMENDED_SCALE_PERCENT = (double)50.0F;
   public static final int MIN_FPS_CAP = 30;
   public static final int MAX_FPS_CAP = 1000;
   public static final int FPS_CAP_UNLIMITED = 0;
   private static final Gson GSON = (new GsonBuilder()).setPrettyPrinting().create();
   private static boolean enabled = false;
   private static boolean frameGeneration = false;
   private static boolean showPerformanceStats = false;
   private static FrameGenMode frameGenMode;
   private static int frameGenMultiplier;
   private static double scalePercent;
   private static int overrideWidth;
   private static int overrideHeight;
   private static boolean lockAspectRatio;
   private static double rcasSharpening;
   private static int fpsCap;

   private TsunamiConfig() {
   }

   private static Path filePath() {
      return FabricLoader.getInstance().getConfigDir().resolve("tsunami.json");
   }

   private static Path legacyFilePath() {
      return FabricLoader.getInstance().getConfigDir().resolve("pfg.json");
   }

   public static void load() {
      Path path = filePath();
      boolean migrateLegacyConfig = false;
      if (!Files.exists(path, new LinkOption[0])) {
         path = legacyFilePath();
         migrateLegacyConfig = Files.exists(path, new LinkOption[0]);
      }

      if (Files.exists(path, new LinkOption[0])) {
         try {
            String json = Files.readString(path);
            Data data = (Data)GSON.fromJson(json, Data.class);
            if (data != null) {
               enabled = data.enabled;
               frameGeneration = data.frameGeneration;
               showPerformanceStats = data.showPerformanceStats;
               frameGenMode = TsunamiConfig.FrameGenMode.byName(data.frameGenMode);
               frameGenMultiplier = normalizeFrameGenMultiplier(data.frameGenMultiplier);
               scalePercent = clamp(data.renderScalePercent, (double)25.0F, (double)100.0F);
               overrideWidth = clamp(data.overrideWidth, 0, 7680);
               overrideHeight = clamp(data.overrideHeight, 0, 7680);
               lockAspectRatio = data.lockAspectRatio;
               rcasSharpening = clamp(data.rcasSharpening, (double)0.0F, (double)100.0F);
               fpsCap = clamp(data.fpsCap, 0, 1000);
               if (migrateLegacyConfig) {
                  save();
               }
            }
         } catch (Exception e) {
            Tsunami.LOGGER.error("Failed to read Tsunami configuration, using defaults", e);
         }

      }
   }

   public static void save() {
      Data data = new Data();
      data.enabled = enabled;
      data.frameGeneration = frameGeneration;
      data.showPerformanceStats = showPerformanceStats;
      data.frameGenMode = frameGenMode.name();
      data.frameGenMultiplier = frameGenMultiplier;
      data.renderScalePercent = scalePercent;
      data.overrideWidth = overrideWidth;
      data.overrideHeight = overrideHeight;
      data.lockAspectRatio = lockAspectRatio;
      data.rcasSharpening = rcasSharpening;
      data.fpsCap = fpsCap;

      try {
         Path path = filePath();
         Files.createDirectories(path.getParent());
         Files.writeString(path, GSON.toJson(data));
      } catch (IOException e) {
         Tsunami.LOGGER.error("Failed to save Tsunami configuration", e);
      }

   }

   public static boolean enabled() {
      return enabled;
   }

   public static boolean frameGeneration() {
      return frameGeneration;
   }

   public static boolean showPerformanceStats() {
      return showPerformanceStats;
   }

   public static FrameGenMode frameGenMode() {
      return frameGenMode;
   }

   public static int frameGenMultiplier() {
      return frameGenMultiplier;
   }

   public static double scalePercent() {
      return scalePercent;
   }

   public static int overrideWidth() {
      return overrideWidth;
   }

   public static int overrideHeight() {
      return overrideHeight;
   }

   public static boolean lockAspectRatio() {
      return lockAspectRatio;
   }

   public static double rcasSharpening() {
      return rcasSharpening;
   }

   public static int fpsCap() {
      return fpsCap;
   }

   public static void setEnabled(boolean value) {
      enabled = value;
   }

   public static void setFrameGeneration(boolean value) {
      frameGeneration = value;
   }

   public static void setShowPerformanceStats(boolean value) {
      showPerformanceStats = value;
   }

   public static void setFrameGenMode(FrameGenMode mode) {
      frameGenMode = mode != null ? mode : TsunamiConfig.FrameGenMode.DEPTH_REPROJECT;
   }

   public static void setFrameGenMultiplier(int multiplier) {
      frameGenMultiplier = normalizeFrameGenMultiplier(multiplier);
   }

   public static void setScalePercent(double percent) {
      scalePercent = clamp(percent, (double)25.0F, (double)100.0F);
   }

   public static void setOverrideWidth(int width) {
      overrideWidth = clamp(width, 0, 7680);
   }

   public static void setOverrideHeight(int height) {
      overrideHeight = clamp(height, 0, 7680);
   }

   public static void setLockAspectRatio(boolean lock) {
      lockAspectRatio = lock;
   }

   public static void setRcasSharpening(double percent) {
      rcasSharpening = clamp(percent, (double)0.0F, (double)100.0F);
   }

   public static void setFpsCap(int fps) {
      fpsCap = clamp(fps, 0, 1000);
   }

   private static double clamp(double value, double min, double max) {
      return Math.max(min, Math.min(max, value));
   }

   private static int clamp(int value, int min, int max) {
      return Math.max(min, Math.min(max, value));
   }

   private static int normalizeFrameGenMultiplier(int multiplier) {
      if (multiplier <= 3) {
         return 2;
      }
      return multiplier <= 5 ? 4 : 6;
   }

   private static int clampDim(int value, int windowLimit) {
      int min = Math.min(240, Math.max(1, windowLimit));
      return clamp(value, min, windowLimit);
   }

   public static int nativeWidth(int windowWidth, int windowHeight) {
      int width;
      if (overrideWidth > 0) {
         width = overrideWidth;
      } else if (lockAspectRatio && overrideHeight > 0) {
         width = (int)Math.round((double)overrideHeight * (double)windowWidth / (double)windowHeight);
      } else {
         width = (int)Math.round((double)windowWidth * scalePercent / (double)100.0F);
      }

      return clampDim(width, windowWidth);
   }

   public static int nativeHeight(int windowWidth, int windowHeight) {
      int height;
      if (lockAspectRatio) {
         height = (int)Math.round((double)nativeWidth(windowWidth, windowHeight) * (double)windowHeight / (double)windowWidth);
      } else if (overrideHeight > 0) {
         height = overrideHeight;
      } else {
         height = (int)Math.round((double)windowHeight * scalePercent / (double)100.0F);
      }

      return clampDim(height, windowHeight);
   }

   static {
      frameGenMode = TsunamiConfig.FrameGenMode.DEPTH_REPROJECT;
      frameGenMultiplier = 2;
      scalePercent = (double)75.0F;
      overrideWidth = 0;
      overrideHeight = 0;
      lockAspectRatio = true;
      rcasSharpening = (double)80.0F;
      fpsCap = 240;
   }

   private static final class Data {
      boolean enabled;
      boolean frameGeneration;
      boolean showPerformanceStats;
      String frameGenMode;
      int frameGenMultiplier;
      double renderScalePercent;
      int overrideWidth;
      int overrideHeight;
      boolean lockAspectRatio;
      double rcasSharpening;
      int fpsCap;

      private Data() {
         this.enabled = TsunamiConfig.enabled;
         this.frameGeneration = TsunamiConfig.frameGeneration;
         this.frameGenMode = TsunamiConfig.frameGenMode.name();
         this.frameGenMultiplier = TsunamiConfig.frameGenMultiplier;
         this.renderScalePercent = TsunamiConfig.scalePercent;
         this.overrideWidth = TsunamiConfig.overrideWidth;
         this.overrideHeight = TsunamiConfig.overrideHeight;
         this.lockAspectRatio = TsunamiConfig.lockAspectRatio;
         this.rcasSharpening = TsunamiConfig.rcasSharpening;
         this.fpsCap = TsunamiConfig.fpsCap;
      }
   }

   public static enum FrameGenMode {
      DEPTH_REPROJECT,
      MOTION_VECTORS;

      public static final int MAX_MULTIPLIER = 6;

      static FrameGenMode byName(String name) {
         if (name != null) {
            for(FrameGenMode mode : values()) {
               if (mode.name().equals(name)) {
                  return mode;
               }
            }
         }

         return DEPTH_REPROJECT;
      }

      // $FF: synthetic method
      private static FrameGenMode[] $values() {
         return new FrameGenMode[]{DEPTH_REPROJECT, MOTION_VECTORS};
      }
   }
}
