package dev.screamix.framegen;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.minecraft.client.Minecraft;

public final class FrameGenConfig {
   public static final int MIN_TARGET_FPS = 30;
   public static final int MAX_TARGET_FPS = 500;
   public static final int LOWEST_MIN_REAL_FPS = 10;
   public static final int HIGHEST_MIN_REAL_FPS = 120;
   private static final String FILE_NAME = "framegen.properties";
   private static final String HEADER = String.join(System.lineSeparator(),
      "FrameGen settings (edit, then restart the game).",
      "",
      "targetFps     frames per second to show. 0 = monitor refresh rate, else 30-500.",
      "              Missing frames are generated, above it the frame rate is capped.",
      "              Turn VSync off, or the rate stops at the refresh rate.",
      "minRealFps    when frame generation starts, 10-120. Generation runs while real",
      "              frames stay at or above this. Below it as a base rate, nothing is generated.",
      "");

   private static boolean loaded;
   private static boolean enabled = true;
   private static int targetFps = 0;
   private static int minRealFps = 30;

   private FrameGenConfig() {
   }

   private static Path file() {
      return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(FILE_NAME);
   }

   public static void load() {
      if (loaded) {
         return;
      }
      loaded = true;
      Path path = file();
      if (!Files.exists(path)) {
         flush();
         return;
      }
      Properties p = new Properties();
      try (BufferedReader in = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
         p.load(in);
      } catch (Exception e) {
         FrameGen.LOGGER.warn("FrameGen: could not read {}, using defaults", path, e);
         return;
      }
      targetFps = normaliseTarget(integer(p, "targetFps", targetFps));
      minRealFps = clamp(integer(p, "minRealFps", minRealFps), LOWEST_MIN_REAL_FPS, HIGHEST_MIN_REAL_FPS);
   }

   public static void flush() {
      Properties p = new Properties();
      p.setProperty("targetFps", Integer.toString(targetFps));
      p.setProperty("minRealFps", Integer.toString(minRealFps));
      Path path = file();
      try {
         Files.createDirectories(path.getParent());
         try (BufferedWriter out = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            p.store(out, HEADER);
         }
      } catch (Exception e) {
         FrameGen.LOGGER.warn("FrameGen: could not write {}", path, e);
      }
   }

   private static int integer(Properties p, String key, int fallback) {
      try {
         String raw = p.getProperty(key);
         return raw == null ? fallback : Integer.parseInt(raw.trim());
      } catch (NumberFormatException e) {
         return fallback;
      }
   }

   private static int clamp(int value, int min, int max) {
      return Math.max(min, Math.min(max, value));
   }

   private static int normaliseTarget(int value) {
      return value <= 0 ? 0 : clamp(value, MIN_TARGET_FPS, MAX_TARGET_FPS);
   }

   // user settings
   public static int targetFps() { load(); return targetFps; }
   public static int minRealFps() { load(); return minRealFps; }

   // runtime toggle only, not persisted
   public static boolean enabled() { return enabled; }
   public static void setEnabled(boolean value) { enabled = value; }

   // fixed defaults (original FrameGen defaults)
   public static boolean pauseWithScreen() { return true; }
   public static double maxCameraJump() { return 4.0; }
   public static ShaderMode shaderMode() { return ShaderMode.EXPERIMENTAL; }
   public static double pauseAboveSpeed() { return 0.0; }
   public static double maxCameraTurn() { return 4.0; }
   public static boolean skipWhenCameraStill() { return true; }
   public static boolean lockRiddenEntity() { return true; }
   public static double rideLockMargin() { return 1.5; }
   public static int gridStep() { return 3; }
   public static double edgeThreshold() { return 0.15; }
   public static double screenLockDistance() { return 0.8; }
   public static double sharpness() { return 0.3; }
   public static boolean debugTint() { return false; }
   public static boolean debugDepth() { return false; }
   public static boolean diagnostics() { return false; }

   public static enum ShaderMode {
      DISABLE,
      EXPERIMENTAL
   }
}
