package dev.cloudmc.music;

import dev.cloudmc.Limyrx;
import dev.cloudmc.feature.mod.impl.MusicPlayerMod;
import dev.cloudmc.gui.hudeditor.HudMoveMode;
import java.io.ByteArrayInputStream;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.class_1011;
import net.minecraft.class_1043;
import net.minecraft.class_1044;
import net.minecraft.class_2960;
import net.minecraft.class_310;
import org.lwjgl.glfw.GLFW;

@Environment(EnvType.CLIENT)
public final class MusicService {
   private static final MusicService INSTANCE = new MusicService();
   private static final class_2960 COVER_ID = Limyrx.id("music/cover");
   private static final class_2960 LYRICS_ID = Limyrx.id("music/lyrics");
   private static final ExecutorService WORKER = worker("limyrx-music-lyrics");
   private static final ExecutorService COVER_WORKER = worker("limyrx-music-cover");
   private static final ExecutorService RENDER_WORKER = worker("limyrx-music-render");
   private static final int POLL_TICKS = 3;
   private volatile Track track = Track.NONE;
   private String identity = "";
   private volatile long refreshVersion;
   private String refreshIdentity = "";
   private long lastRefreshMs;
   private int ticks;
   private long generation;
   private class_2960 coverTexture;
   private int tintPrimary;
   private int tintSecondary;
   private boolean hasCover;
   private volatile MusicService.LoadedCover pendingCover;
   private String coverIdentity = "";
   private volatile Lyrics lyrics = Lyrics.EMPTY;
   private String lyricsIdentity = "";
   private volatile MusicService.LoadedLyrics pendingLyrics;
   private class_2960 lyricsTexture;
   private String lyricsTextureIdentity = "";
   private int lyricsTextureIndex = Integer.MIN_VALUE;
   private int lyricsTextureWidth;
   private int lyricsTextureHeight;
   private int lyricsTextureColor = Integer.MIN_VALUE;
   private boolean lyricsBuilding;
   private int lyricsBuildingIndex = Integer.MIN_VALUE;
   private int lyricsBuildingWidth;
   private int lyricsBuildingHeight;
   private int lyricsBuildingColor;
   private volatile MusicService.RenderedLyrics pendingLyricsImage;
   private volatile boolean lyricsBuildFailed;
   private static final class_2960 LYRICS_PREV_ID = Limyrx.id("music/lyrics-prev");
   private static final long LYRICS_FADE_MS = 260L;
   private class_2960 lyricsPrevTexture;
   private int lyricsPrevWidth;
   private int lyricsPrevHeight;
   private long lyricsFadeAt;
   private byte[] lyricsCurrentPng;
   private int lyricsCurrentWidth;
   private int lyricsCurrentHeight;
   private int lyricOffset = Integer.MIN_VALUE;
   private class_2960 currentLyricsId = LYRICS_ID;
   private class_2960 previousLyricsId;
   private static final long LYRICS_DEBOUNCE_NANOS = 45000000L;
   private int lyricsWantedIndex = Integer.MIN_VALUE;
   private int lyricsWantedWidth;
   private int lyricsWantedHeight;
   private int lyricsWantedColor;
   private long lyricsWantedAt;
   private double shownPositionMs;
   private long shownAtNanos;
   private String shownIdentity = "";
   private static final long COVER_RETRY_MS = 12000L;
   private static final int COVER_ATTEMPTS = 4;
   private long coverRetryAt;
   private int coverAttempt;
   private int coverWidth = 60;
   private int coverHeight = 60;
   private boolean cursorMode;
   private boolean rightAltDown;
   private boolean leftDown;
   private float[] cardBounds;
   private float[] previousBounds;
   private float[] playBounds;
   private float[] nextBounds;
   private float[] barBounds;
   private float[] lyricsBounds;
   private float[] followBounds;

   private static ExecutorService worker(String var0) {
      return Executors.newSingleThreadExecutor(var1 -> {
         Thread var2 = new Thread(var1, var0);
         var2.setDaemon(true);
         return var2;
      });
   }

   private MusicService() {
   }

   public static MusicService get() {
      return INSTANCE;
   }

   public void onEnable() {
      MusicBridge.get().startInBackground();
   }

   public void onDisable() {
      MusicBridge.get().stop();
      this.leaveCursorMode();
      this.clearTrack();
   }

   public void tick() {
      class_310 var1 = class_310.method_1551();
      if (var1 != null) {
         this.handleCursorMode(var1);
         this.handleClicks(var1);
         this.processPending();
         this.retryCover();
         if (++this.ticks % 3 == 0) {
            MusicBridge.get().tick();
            Track var2 = MusicBridge.get().track();
            this.track = var2;
            String var3 = var2.hasTrack() ? identityOf(var2) : "";
            if (!var3.equals(this.identity)) {
               this.identity = var3;
               this.onTrackChanged(var2);
            }

            String var4x = var3 + "|" + var2.playing();
            long var5x = System.currentTimeMillis();
            if (!var4x.equals(this.refreshIdentity) || var2.playing() && var5x - this.lastRefreshMs >= 1000L) {
               this.refreshIdentity = var4x;
               this.lastRefreshMs = var5x;
               this.refreshVersion++;
            }
         }
      }
   }

   public long refreshVersion() {
      return this.refreshVersion;
   }

   private static String identityOf(Track var0) {
      return var0.key() + "#" + Math.round(var0.durationMs() / 1000.0);
   }

   private void onTrackChanged(Track var1) {
      this.generation++;
      this.lyrics = Lyrics.EMPTY;
      this.lyricsIdentity = "";
      this.lyricsTextureIndex = Integer.MIN_VALUE;
      this.lyricsBuilding = false;
      this.lyricsBuildingIndex = Integer.MIN_VALUE;
      this.lyricsWantedIndex = Integer.MIN_VALUE;
      this.coverAttempt = 0;
      this.coverRetryAt = 0L;
      this.clearLyricsTexture();
      this.clearCover();
      if (var1.hasTrack()) {
         this.requestCover(var1);
         this.requestLyrics(var1);
      }
   }

   private void clearTrack() {
      this.identity = "";
      this.track = Track.NONE;
      this.lyrics = Lyrics.EMPTY;
      this.lyricsIdentity = "";
      this.lyricsTextureIndex = Integer.MIN_VALUE;
      this.clearLyricsTexture();
      this.clearCover();
   }

   private void clearCover() {
      this.coverTexture = null;
      this.hasCover = false;
      this.coverIdentity = "";
      change(COVER_ID, null);
   }

   private void clearLyricsTexture() {
      this.lyricsTexture = null;
      this.lyricsTextureIdentity = "";
      this.lyricsPrevTexture = null;
      this.previousLyricsId = null;
      this.currentLyricsId = LYRICS_ID;
      this.lyricsCurrentPng = null;
      this.lyricOffset = Integer.MIN_VALUE;
      change(LYRICS_ID, null);
      change(LYRICS_PREV_ID, null);
   }

   private void retryCover() {
      if (!this.hasCover && this.coverRetryAt != 0L && this.track.hasTrack()) {
         if (System.currentTimeMillis() >= this.coverRetryAt) {
            this.coverRetryAt = 0L;
            this.requestCover(this.track);
         }
      }
   }

   private void requestCover(Track var1) {
      String var2 = this.identity;
      this.coverIdentity = var2;
      long var3 = this.generation;
      int var5 = ++this.coverAttempt;
      CompletableFuture.<CoverArt.Cover>supplyAsync(() -> CoverArt.load(var1).join(), COVER_WORKER).thenAccept(var5x -> {
         if (var3 == this.generation) {
            if (var5x != null) {
               this.pendingCover = new MusicService.LoadedCover(var2, var5x);
            } else if (var5 < 4) {
               this.coverRetryAt = System.currentTimeMillis() + 12000L;
            }
         }
      });
   }

   private void requestLyrics(Track var1) {
      String var2 = this.identity;
      this.lyricsIdentity = var2;
      long var3 = this.generation;
      CompletableFuture.<Lyrics>supplyAsync(() -> LyricsService.load(var1).join(), WORKER).thenAccept(var4 -> {
         if (var4 != null && var3 == this.generation) {
            this.pendingLyrics = new MusicService.LoadedLyrics(var2, var4);
         }
      });
   }

   private void processPending() {
      MusicService.LoadedCover var1 = this.pendingCover;
      if (var1 != null) {
         this.pendingCover = null;
         if (var1.identity().equals(this.identity)) {
            this.uploadCover(var1.cover());
         }
      }

      MusicService.LoadedLyrics var2 = this.pendingLyrics;
      if (var2 != null) {
         this.pendingLyrics = null;
         if (var2.identity().equals(this.identity)) {
            this.lyrics = var2.lyrics();
         }
      }

      MusicService.RenderedLyrics var3 = this.pendingLyricsImage;
      if (var3 != null) {
         this.pendingLyricsImage = null;
         this.lyricsBuilding = false;
         if (var3.identity().equals(this.identity)) {
            this.uploadLyrics(var3);
         }
      }

      if (this.lyricsBuildFailed) {
         this.lyricsBuildFailed = false;
         this.lyricsBuilding = false;
         this.lyricsWantedIndex = Integer.MIN_VALUE;
      }
   }

   private void uploadCover(CoverArt.Cover var1) {
      class_1044 var2 = textureOf(var1.png(), "limyrx music cover");
      if (var2 != null) {
         change(COVER_ID, var2);
         this.coverTexture = COVER_ID;
         this.tintPrimary = var1.primary();
         this.tintSecondary = var1.secondary();
         this.coverWidth = Math.max(1, var1.width());
         this.coverHeight = Math.max(1, var1.height());
         this.hasCover = true;
         this.coverRetryAt = 0L;
      }
   }

   private void uploadLyrics(MusicService.RenderedLyrics var1) {
      if (this.lyricsTexture == null || !var1.identity().equals(this.lyricsTextureIdentity) || var1.index() >= this.lyricsTextureIndex) {
         class_1044 var2 = textureOf(var1.png(), "limyrx music lyrics");
         if (var2 != null) {
            boolean var3 = this.lyricsTexture != null && var1.identity().equals(this.lyricsTextureIdentity) && var1.index() != this.lyricsTextureIndex;
            class_2960 var4 = LYRICS_ID.equals(this.currentLyricsId) ? LYRICS_PREV_ID : LYRICS_ID;
            if (var3) {
               this.lyricsPrevWidth = this.lyricsTextureWidth;
               this.lyricsPrevHeight = this.lyricsTextureHeight;
               this.previousLyricsId = this.currentLyricsId;
            }

            change(var4, var2);
            this.currentLyricsId = var4;
            this.lyricsTexture = var4;
            this.lyricsTextureIdentity = var1.identity();
            this.lyricsTextureIndex = var1.index();
            this.lyricsTextureWidth = var1.width();
            this.lyricsTextureHeight = var1.height();
            this.lyricsTextureColor = var1.color();
            this.lyricsCurrentPng = var1.png();
            this.lyricsCurrentWidth = var1.width();
            this.lyricsCurrentHeight = var1.height();
            if (var3) {
               this.lyricsPrevTexture = this.previousLyricsId;
               this.lyricsFadeAt = System.currentTimeMillis();
            } else {
               this.previousLyricsId = null;
               this.lyricsPrevTexture = null;
            }
         }
      }
   }

   private static class_1044 textureOf(byte[] var0, String var1) {
      if (var0 == null) {
         return null;
      }

      try {
         class_1011 var2 = class_1011.method_4309(new ByteArrayInputStream(var0));
         return new class_1043(() -> var1, var2);
      } catch (Throwable var3) {
         Limyrx.LOGGER.debug("Could not build {} texture: {}", var1, var3.toString());
         return null;
      }
   }

   private static void change(class_2960 var0, class_1044 var1) {
      class_310 var2 = class_310.method_1551();
      if (var2 != null) {
         try {
            var2.method_1531().method_4615(var0);
         } catch (Throwable var5) {
         }

         if (var1 != null) {
            try {
               var2.method_1531().method_4616(var0, var1);
            } catch (Throwable var4) {
               Limyrx.LOGGER.debug("Could not register {}: {}", var0, var4.toString());
            }
         }
      }
   }

   public Track track() {
      return this.track;
   }

   public class_2960 cover() {
      return this.hasCover ? this.coverTexture : null;
   }

   public int[] coverSize() {
      return new int[]{this.coverWidth, this.coverHeight};
   }

   public long displayPositionMs() {
      Track var1 = this.track;
      long var2 = var1.positionMs();
      long var4 = var1.durationMs();
      long var6 = System.nanoTime();
      if (!var1.hasTrack()) {
         this.shownPositionMs = 0.0;
         this.shownAtNanos = var6;
         this.shownIdentity = "";
         return 0L;
      }

      if (var1.playing() && this.identity.equals(this.shownIdentity)) {
         double var8 = Math.max(0.0, (var6 - this.shownAtNanos) / 1000000.0);
         this.shownAtNanos = var6;
         this.shownPositionMs += var8;
         double var10 = var2 - this.shownPositionMs;
         if (var10 > 1200.0 || var10 < -1200.0) {
            this.shownPositionMs = var2;
         } else if (var10 > 40.0) {
            this.shownPositionMs += var10 * 0.25;
         }

         if (var4 > 0L) {
            this.shownPositionMs = Math.min(this.shownPositionMs, var4);
         }

         this.shownPositionMs = Math.max(0.0, this.shownPositionMs);
         return Math.round(this.shownPositionMs);
      } else {
         this.shownIdentity = this.identity;
         this.shownPositionMs = var2;
         this.shownAtNanos = var6;
         return var2;
      }
   }

   public int tintPrimary() {
      return this.tintPrimary;
   }

   public int tintSecondary() {
      return this.tintSecondary;
   }

   public Lyrics lyrics() {
      return this.lyrics;
   }

   public boolean hasLyrics() {
      return !this.lyrics.isEmpty();
   }

   public int lyricIndex() {
      if (this.lyrics.isEmpty()) {
         return -1;
      }

      int var1 = this.lyrics.indexAt(this.track.positionMs());
      return Math.max(0, var1);
   }

   public int displayLyricIndex() {
      Lyrics var1 = this.lyrics;
      if (var1.isEmpty()) {
         return -1;
      }

      int var2 = var1.lines().size() - 1;
      return this.lyricOffset != Integer.MIN_VALUE
         ? Math.max(0, Math.min(var2, this.lyricOffset))
         : Math.max(0, Math.min(var2, var1.indexAt(this.track.positionMs())));
   }

   public int lyricCount() {
      return this.lyrics.isEmpty() ? 0 : this.lyrics.lines().size();
   }

   public boolean lyricsFollowing() {
      return this.lyricOffset == Integer.MIN_VALUE;
   }

   public boolean handleScroll(double var1) {
      if (var1 != 0.0 && this.hasLyrics() && this.lyricCount() > 1) {
         class_310 var3 = class_310.method_1551();
         if (var3 != null && this.cursorMode && var3.field_1755 == null) {
            double var4;
            double var6;
            try {
               var4 = var3.field_1729.method_68879(var3.method_22683());
               var6 = var3.field_1729.method_68883(var3.method_22683());
            } catch (Throwable var9) {
               return false;
            }

            if (!inside(this.lyricsBounds, var4, var6)) {
               return false;
            }

            int var8 = (int)Math.round(var1);
            if (var8 == 0) {
               var8 = var1 > 0.0 ? 1 : -1;
            }

            this.scrollLyrics(-var8);
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public void scrollLyrics(int var1) {
      int var2 = this.lyricCount();
      if (var2 > 0 && var1 != 0) {
         int var3 = this.displayLyricIndex();
         if (var3 < 0) {
            var3 = 0;
         }

         this.lyricOffset = Math.max(0, Math.min(var2 - 1, var3 + var1));
      }
   }

   public float lyricsFade() {
      if (this.lyricsPrevTexture == null) {
         return 1.0F;
      }

      float var1 = (float)(System.currentTimeMillis() - this.lyricsFadeAt) / 260.0F;
      var1 = Math.max(0.0F, Math.min(1.0F, var1));
      return var1 * var1 * (3.0F - 2.0F * var1);
   }

   public class_2960 lyricsPreviousTexture() {
      return this.lyricsFade() >= 1.0F ? null : this.lyricsPrevTexture;
   }

   public int lyricsPreviousWidth() {
      return this.lyricsPrevWidth;
   }

   public int lyricsPreviousHeight() {
      return this.lyricsPrevHeight;
   }

   public class_2960 lyricsTexture(int var1, int var2, int var3) {
      Lyrics var4 = this.lyrics;
      if (!var4.isEmpty() && var1 > 0 && var2 > 0) {
         int var5 = this.displayLyricIndex();
         boolean var6 = this.lyricsTexture != null
            && this.identity.equals(this.lyricsTextureIdentity)
            && this.lyricsTextureIndex == var5
            && this.lyricsTextureWidth == var1
            && this.lyricsTextureHeight == var2
            && this.lyricsTextureColor == var3;
         if (var6) {
            return this.lyricsTexture;
         }

         boolean var7 = this.lyricsBuilding
            && this.lyricsBuildingIndex == var5
            && this.lyricsBuildingWidth == var1
            && this.lyricsBuildingHeight == var2
            && this.lyricsBuildingColor == var3;
         if (!var7) {
            long var8 = System.nanoTime();
            if (this.lyricsWantedIndex == var5 && this.lyricsWantedWidth == var1 && this.lyricsWantedHeight == var2 && this.lyricsWantedColor == var3) {
               if (var8 - this.lyricsWantedAt >= 45000000L) {
                  this.lyricsWantedAt = var8;
                  this.requestLyricsImage(var4, var5, var1, var2, var3);
               }
            } else {
               this.lyricsWantedIndex = var5;
               this.lyricsWantedWidth = var1;
               this.lyricsWantedHeight = var2;
               this.lyricsWantedColor = var3;
               this.lyricsWantedAt = var8;
            }
         }

         return this.lyricsTexture;
      } else {
         return null;
      }
   }

   private void requestLyricsImage(Lyrics var1, int var2, int var3, int var4, int var5) {
      this.lyricsBuilding = true;
      this.lyricsBuildingIndex = var2;
      this.lyricsBuildingWidth = var3;
      this.lyricsBuildingHeight = var4;
      this.lyricsBuildingColor = var5;
      String var6 = this.identity;
      CompletableFuture.<byte[]>supplyAsync(() -> LyricsImage.render(var1, var2, var3, var4, var5), WORKER).thenAccept(var6x -> {
         if (var6x != null) {
            this.pendingLyricsImage = new MusicService.RenderedLyrics(var6, var2, var3, var4, var5, var6x);
         } else {
            this.lyricsBuildFailed = true;
         }
      });
   }

   public void playPause() {
      MusicBridge.get().playPause();
   }

   public void next() {
      MusicBridge.get().next();
   }

   public void previous() {
      MusicBridge.get().previous();
   }

   public boolean isCursorMode() {
      return this.cursorMode || HudMoveMode.isCursorMode();
   }

   private void handleCursorMode(class_310 var1) {
      this.cursorMode = HudMoveMode.isCursorMode();
      if (this.cursorMode && var1.field_1755 != null) {
         this.cursorMode = false;
      }
   }

   private void handleClicks(class_310 var1) {
      boolean var2 = false;
      double var3 = 0.0;
      double var5 = 0.0;

      try {
         var2 = GLFW.glfwGetMouseButton(var1.method_22683().method_4490(), 0) == 1;
         if (var2) {
            var3 = var1.field_1729.method_68879(var1.method_22683());
            var5 = var1.field_1729.method_68883(var1.method_22683());
         }
      } catch (Throwable var8) {
      }

      if (this.cursorMode && var1.field_1755 == null && var2 && !this.leftDown) {
         this.handlePress(var3, var5);
      }

      this.leftDown = var2;
   }

   private void enterCursorMode(class_310 var1) {
      try {
         var1.field_1729.method_1610();
         this.cursorMode = true;
      } catch (Throwable var3) {
         this.cursorMode = false;
      }
   }

   public void leaveCursorMode() {
      this.cursorMode = false;
      if (!HudMoveMode.isCursorMode()) {
         try {
            class_310 var1 = class_310.method_1551();
            if (var1 != null && var1.field_1755 == null) {
               var1.field_1729.method_1612();
            }
         } catch (Throwable var2) {
         }
      }
   }

   public void setLayout(float[] var1, float[] var2, float[] var3, float[] var4, float[] var5, float[] var6, float[] var7) {
      this.cardBounds = var1;
      this.previousBounds = var2;
      this.playBounds = var3;
      this.nextBounds = var4;
      this.barBounds = var5;
      this.lyricsBounds = var6;
      this.followBounds = var7;
   }

   public void handleClick(double var1, double var3) {
      this.handlePress(var1, var3);
   }

   public boolean wantsClickAt(double var1, double var3) {
      if (!this.isCursorMode()) {
         return false;
      } else {
         return !MusicPlayerMod.isEnabled() ? false : inside(this.cardBounds, var1, var3);
      }
   }

   private void handlePress(double var1, double var3) {
      if (inside(this.followBounds, var1, var3)) {
         this.releaseLyrics();
      } else if (inside(this.playBounds, var1, var3)) {
         this.playPause();
      } else if (inside(this.previousBounds, var1, var3)) {
         this.previous();
      } else if (inside(this.nextBounds, var1, var3)) {
         this.next();
      } else if (inside(this.barBounds, var1, var3) && this.track.durationMs() > 0L) {
         float var5 = (float)((var1 - this.barBounds[0]) / Math.max(1.0F, this.barBounds[2]));
         long var6 = Math.round(Math.max(0.0F, Math.min(1.0F, var5)) * (float)this.track.durationMs());
         MusicBridge.get().seek(var6);
      } else if (inside(this.cardBounds, var1, var3)) {
         ;
      }
   }

   public void releaseLyrics() {
      this.lyricOffset = Integer.MIN_VALUE;
   }

   private static boolean inside(float[] var0, double var1, double var3) {
      return var0 != null && var1 >= var0[0] && var1 <= var0[0] + var0[2] && var3 >= var0[1] && var3 <= var0[1] + var0[3];
   }

   @Environment(EnvType.CLIENT)
   private record LoadedCover(String identity, CoverArt.Cover cover) {
   }

   @Environment(EnvType.CLIENT)
   private record LoadedLyrics(String identity, Lyrics lyrics) {
   }

   @Environment(EnvType.CLIENT)
   private record RenderedLyrics(String identity, int index, int width, int height, int color, byte[] png) {
   }
}
