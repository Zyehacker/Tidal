package dev.cloudmc.music;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cloudmc.Limyrx;
import java.io.InputStream;
import java.lang.ProcessBuilder.Redirect;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;

@Environment(EnvType.CLIENT)
public final class MusicBridge {
   private static final MusicBridge INSTANCE = new MusicBridge();
   private static final long RESTART_DELAY_MS = 5000L;
   private static final long STATE_STALE_MS = 4000L;
   private final boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
   private final boolean linux = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux");
   private volatile Process process;
   private volatile boolean shutdownHook;
   private volatile Path dir;
   private volatile Path stateFile;
   private volatile Path commandFile;
   private volatile Path stopFile;
   private final AtomicBoolean starting = new AtomicBoolean(false);
   private volatile long lastModified;
   private volatile long lastRestart;
   private volatile long lastStateRead;
   private volatile Track track = Track.NONE;
   private volatile boolean available;
   private final AtomicBoolean polling = new AtomicBoolean(false);
   private static final long POLL_MS = 125L;

   private MusicBridge() {
   }

   public static MusicBridge get() {
      return INSTANCE;
   }

   public boolean isSupported() {
      return this.windows || this.linux;
   }

   public boolean isAvailable() {
      return this.available;
   }

   public Track track() {
      return this.track;
   }

   private boolean hostBridge() {
      return this.linux && this.dir != null && Files.isRegularFile(this.dir.resolve("host-bridge"));
   }

   public void start() {
      if ((this.windows || this.linux) && this.process == null) {
         try {
            this.dir = FabricLoader.getInstance().getConfigDir().resolve("limyrx").resolve("music").resolve("bridge");
            Files.createDirectories(this.dir);
            this.stateFile = this.dir.resolve("state.json");
            this.commandFile = this.dir.resolve("commands.txt");
            this.stopFile = this.dir.resolve("stop");
            this.lastModified = 0L;
            this.lastStateRead = 0L;
         } catch (Throwable var4) {
            Limyrx.LOGGER.warn("Music bridge setup failed: {}", var4.toString());
            return;
         }

         if (this.hostBridge()) {
            this.available = false;
            this.track = Track.NONE;
            this.ensurePoller();
            Limyrx.LOGGER.info("Music bridge using host-provided state (Flatpak)");
            return;
         }

         try {
            Files.deleteIfExists(this.stopFile);
            Files.deleteIfExists(this.stateFile);
            ProcessBuilder var2;
            if (this.windows) {
               Path var1 = this.dir.resolve("nowplaying.ps1");
               this.extractScript(var1, "/assets/limyrx/music/nowplaying.ps1");
               var2 = new ProcessBuilder(
                  "powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-File", var1.toString(), "-Dir", this.dir.toString()
               );
            } else {
               Path var1 = this.dir.resolve("nowplaying.py");
               this.extractScript(var1, "/assets/limyrx/music/nowplaying.py");
               var2 = new ProcessBuilder(
                  "python3", var1.toString(), "--dir", this.dir.toString()
               );
            }
            var2.redirectErrorStream(true);
            var2.redirectOutput(Redirect.appendTo(this.dir.resolve("bridge.log").toFile()));
            this.process = var2.start();
            this.installShutdownHook();
            this.ensurePoller();
            Limyrx.LOGGER.info("Music bridge started (pid {})", this.process.pid());
         } catch (Throwable var3) {
            Limyrx.LOGGER.warn("Music bridge could not start: {}", var3.toString());
            this.stopQuietly();
         }
      }
   }

   public synchronized void stop() {
      if (this.process != null) {
         try {
            if (this.stopFile != null) {
               Files.writeString(this.stopFile, "1", StandardCharsets.US_ASCII);
            }
         } catch (Throwable var3) {
         }

         try {
            if (this.process.isAlive()) {
               this.process.destroyForcibly();
            }
         } catch (Throwable var2) {
         }

         this.process = null;
      }

      this.available = false;
      this.track = Track.NONE;
   }

   public void tick() {
      if (this.windows || this.linux) {
         if (this.hostBridge()) {
            this.ensurePoller();
            return;
         }

         if (this.process != null && this.process.isAlive()) {
            this.ensurePoller();
         } else {
            if (this.process != null) {
               this.process = null;
               this.track = Track.NONE;
            }

            long var1 = System.currentTimeMillis();
            if (var1 - this.lastRestart > 5000L) {
               this.lastRestart = var1;
               this.startInBackground();
            }
         }
      }
   }

   private void ensurePoller() {
      if (this.polling.compareAndSet(false, true)) {
         Thread var1 = new Thread(() -> {
            while (true) {
               try {
                  Thread.sleep(125L);
               } catch (InterruptedException var2) {
                  this.polling.set(false);
                  return;
               }

               Process var1x = this.process;
               if (((var1x != null && var1x.isAlive()) || this.hostBridge()) && this.stateFile != null) {
                  this.readState();
               }
            }
         }, "Limyrx-MusicPoll");
         var1.setDaemon(true);
         var1.setPriority(1);
         var1.start();
      }
   }

   public void startInBackground() {
      if (this.starting.compareAndSet(false, true)) {
         Thread var1 = new Thread(() -> {
            try {
               this.start();
            } catch (Throwable var5) {
               Limyrx.LOGGER.warn("Music bridge could not start: {}", var5.toString());
            } finally {
               this.starting.set(false);
            }
         }, "Limyrx-MusicBridge");
         var1.setDaemon(true);
         var1.start();
      }
   }

   private void readState() {
      Process var1 = this.process;
      if (((var1 != null && var1.isAlive()) || this.hostBridge()) && this.stateFile != null && Files.isRegularFile(this.stateFile)) {
         try {
            long var2 = Files.getLastModifiedTime(this.stateFile).toMillis();
            if (var2 == this.lastModified) {
               return;
            }

            this.lastModified = var2;
            String var4 = Files.readString(this.stateFile, StandardCharsets.UTF_8);
            JsonObject var5 = JsonParser.parseString(var4).getAsJsonObject();
            if (!var5.has("ok") || !var5.get("ok").getAsBoolean()) {
               return;
            }

            this.lastStateRead = System.currentTimeMillis();
            this.available = true;
            if (var5.has("none")) {
               this.track = Track.NONE;
               return;
            }

            String var6 = string(var5, "title");
            if (var6.isEmpty()) {
               this.track = Track.NONE;
               return;
            }

            this.track = new Track(
               string(var5, "app"),
               var6,
               string(var5, "artist"),
               string(var5, "album"),
               var5.has("playing") && var5.get("playing").getAsBoolean(),
               number(var5, "pos"),
               number(var5, "dur"),
               this.lastStateRead
            );
         } catch (Throwable var7) {
         }
      }
   }

   private static String string(JsonObject var0, String var1) {
      try {
         return var0.has(var1) && !var0.get(var1).isJsonNull() ? var0.get(var1).getAsString() : "";
      } catch (Throwable var3) {
         return "";
      }
   }

   private static long number(JsonObject var0, String var1) {
      try {
         return var0.has(var1) ? var0.get(var1).getAsLong() : 0L;
      } catch (Throwable var3) {
         return 0L;
      }
   }

   public void send(String var1) {
      if (this.commandFile != null && this.isAvailable()) {
         try {
            Path var2 = this.commandFile.resolveSibling("commands.tmp");
            Files.writeString(var2, var1 + System.lineSeparator(), StandardCharsets.US_ASCII);
            Files.move(var2, this.commandFile, StandardCopyOption.REPLACE_EXISTING);
         } catch (Throwable var3) {
            Limyrx.LOGGER.debug("Music command failed: {}", var3.toString());
         }
      }
   }

   public void playPause() {
      this.send("playpause");
   }

   public void next() {
      this.send("next");
   }

   public void previous() {
      this.send("prev");
   }

   public void seek(long var1) {
      this.send("seek:" + Math.max(0L, var1));
   }

   public boolean isStale() {
      return this.available && System.currentTimeMillis() - this.lastStateRead > 4000L && !this.track.playing();
   }

   private void extractScript(Path var1, String varResource) throws Exception {
      try (InputStream var2 = MusicBridge.class.getResourceAsStream(varResource)) {
         if (var2 == null) {
            throw new IllegalStateException(varResource + " missing from the jar");
         }

         byte[] var3 = var2.readAllBytes();
         if (Files.isRegularFile(var1) && Files.size(var1) == var3.length) {
            byte[] var4 = Files.readAllBytes(var1);
            if (Arrays.equals(var4, var3)) {
               return;
            }
         }

         Files.write(var1, var3);
         try {
            var1.toFile().setExecutable(true, false);
         } catch (Throwable ignored) {
         }
      }
   }

   private void installShutdownHook() {
      if (!this.shutdownHook) {
         this.shutdownHook = true;

         try {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
               try {
                  get().stop();
               } catch (Throwable var1) {
               }
            }, "limyrx-music-stop"));
         } catch (Throwable var2) {
         }
      }
   }

   private void stopQuietly() {
      try {
         if (this.process != null && this.process.isAlive()) {
            this.process.destroyForcibly();
         }
      } catch (Throwable var2) {
      }

      this.process = null;
   }

   public List<String> debugInfo() {
      return List.of(
         "supported=" + (this.windows || this.linux),
         "os=" + (this.windows ? "windows" : this.linux ? "linux" : "other"),
         "running=" + (this.process != null && this.process.isAlive()),
         "available=" + this.available,
         "track=" + this.track.label()
      );
   }
}
