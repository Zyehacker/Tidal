package dev.tidal.framegen.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.tidal.framegen.TidalFrameGen;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

public final class TidalFrameGenConfig {
   public static final int MIN_DIMENSION = 240;
   public static final int MAX_DIMENSION = 7680;
   public static final double MIN_SCALE_PERCENT = (double)25.0F;
   public static final double MAX_SCALE_PERCENT = (double)100.0F;
   public static final double FSR1_MIN_RECOMMENDED_SCALE_PERCENT = (double)50.0F;
   private static final Gson GSON = (new GsonBuilder()).setPrettyPrinting().create();
   private static boolean enabled = false;
   private static boolean frameGeneration = false;
   private static FrameGenMode frameGenMode;
   private static int frameGenMultiplier;
   private static double scalePercent;
   private static int overrideWidth;
   private static int overrideHeight;
   private static boolean lockAspectRatio;
   private static double rcasSharpening;

   private TidalFrameGenConfig() {
   }

   private static Path filePath() {
      return FabricLoader.getInstance().getConfigDir().resolve("tidal-framegen.json");
   }

   public static void load() {
      Path path = filePath();
      if (Files.exists(path, new LinkOption[0])) {
         try {
            String json = Files.readString(path);
            Data data = (Data)GSON.fromJson(json, Data.class);
            if (data != null) {
               enabled = data.enabled;
               frameGeneration = data.frameGeneration;
               frameGenMode = TidalFrameGenConfig.FrameGenMode.byName(data.frameGenMode);
               frameGenMultiplier = clamp(data.frameGenMultiplier, 2, 6);
               scalePercent = clamp(data.renderScalePercent, (double)25.0F, (double)100.0F);
               overrideWidth = clamp(data.overrideWidth, 0, 7680);
               overrideHeight = clamp(data.overrideHeight, 0, 7680);
               lockAspectRatio = data.lockAspectRatio;
               rcasSharpening = clamp(data.rcasSharpening, (double)0.0F, (double)100.0F);
            }
         } catch (Exception e) {
            TidalFrameGen.LOGGER.error("Failed to read TidalFrameGen configuration, using defaults", e);
         }

      }
   }

   public static void save() {
      Data data = new Data();
      data.enabled = enabled;
      data.frameGeneration = frameGeneration;
      data.frameGenMode = frameGenMode.name();
      data.frameGenMultiplier = frameGenMultiplier;
      data.renderScalePercent = scalePercent;
      data.overrideWidth = overrideWidth;
      data.overrideHeight = overrideHeight;
      data.lockAspectRatio = lockAspectRatio;
      data.rcasSharpening = rcasSharpening;

      try {
         Path path = filePath();
         Files.createDirectories(path.getParent());
         Files.writeString(path, GSON.toJson(data));
      } catch (IOException e) {
         TidalFrameGen.LOGGER.error("Failed to save TidalFrameGen configuration", e);
      }

   }

   public static boolean enabled() {
      return enabled;
   }

   public static boolean frameGeneration() {
      return frameGeneration;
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

   public static void setEnabled(boolean value) {
      enabled = value;
   }

   public static void setFrameGeneration(boolean value) {
      frameGeneration = value;
   }

   public static void setFrameGenMode(FrameGenMode mode) {
      frameGenMode = mode != null ? mode : TidalFrameGenConfig.FrameGenMode.DEPTH_REPROJECT;
   }

   public static void setFrameGenMultiplier(int multiplier) {
      frameGenMultiplier = clamp(multiplier, 2, 6);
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

   private static double clamp(double value, double min, double max) {
      return Math.max(min, Math.min(max, value));
   }

   private static int clamp(int value, int min, int max) {
      return Math.max(min, Math.min(max, value));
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
      frameGenMode = TidalFrameGenConfig.FrameGenMode.DEPTH_REPROJECT;
      frameGenMultiplier = 2;
      scalePercent = (double)75.0F;
      overrideWidth = 0;
      overrideHeight = 0;
      lockAspectRatio = true;
      rcasSharpening = (double)80.0F;
   }

   private static final class Data {
      boolean enabled;
      boolean frameGeneration;
      String frameGenMode;
      int frameGenMultiplier;
      double renderScalePercent;
      int overrideWidth;
      int overrideHeight;
      boolean lockAspectRatio;
      double rcasSharpening;

      private Data() {
         this.enabled = TidalFrameGenConfig.enabled;
         this.frameGeneration = TidalFrameGenConfig.frameGeneration;
         this.frameGenMode = TidalFrameGenConfig.frameGenMode.name();
         this.frameGenMultiplier = TidalFrameGenConfig.frameGenMultiplier;
         this.renderScalePercent = TidalFrameGenConfig.scalePercent;
         this.overrideWidth = TidalFrameGenConfig.overrideWidth;
         this.overrideHeight = TidalFrameGenConfig.overrideHeight;
         this.lockAspectRatio = TidalFrameGenConfig.lockAspectRatio;
         this.rcasSharpening = TidalFrameGenConfig.rcasSharpening;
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
