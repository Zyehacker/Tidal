package dev.cloudmc.music;

import java.util.Locale;
import java.util.regex.Pattern;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public final class Track {
   private final String app;
   private final String title;
   private final String artist;
   private final String album;
   private final boolean playing;
   private final long positionMs;
   private final long durationMs;
   private final long readAt;
   private final String key;
   private final String searchTitle;
   private final String searchArtist;
   private static final Pattern NOISE = Pattern.compile(
      "\\s*[\\[(][^\\])]*\\b(official|video|audio|lyrics?|visuali[sz]er|remaster(?:ed)?|hd|hq|4k|mv|m/v|explicit|clean|live)\\b[^\\])]*[\\])]", 2
   );
   private static final Pattern FEAT = Pattern.compile("\\s+(?:feat\\.?|ft\\.?|featuring)\\s+.*$", 2);
   public static final Track NONE = new Track("", "", "", "", false, 0L, 0L, 0L);

   public Track(String var1, String var2, String var3, String var4, boolean var5, long var6, long var8, long var10) {
      this.app = clean(var1);
      this.title = clean(var2);
      this.artist = clean(var3);
      this.album = clean(var4);
      this.playing = var5;
      this.positionMs = Math.max(0L, var6);
      this.durationMs = Math.max(0L, var8);
      this.readAt = var10;
      this.key = (this.title + "|" + this.artist).toLowerCase(Locale.ROOT);
      String var12 = this.title;
      String var13 = this.artist;
      if (var13.isEmpty()) {
         int var14 = var12.indexOf(" - ");
         if (var14 > 0 && var14 + 3 < var12.length()) {
            var13 = var12.substring(0, var14).trim();
            var12 = var12.substring(var14 + 3).trim();
         }
      }

      String var15 = cleanForSearch(var12);
      this.searchTitle = var15.isEmpty() ? this.title : var15;
      this.searchArtist = cleanForSearch(var13);
   }

   public static String cleanForSearch(String var0) {
      if (var0 == null) {
         return "";
      } else {
         Pattern var1 = NOISE;
         Pattern var2 = FEAT;
         if (var1 != null && var2 != null) {
            String var3 = var1.matcher(var0).replaceAll("");
            var3 = var2.matcher(var3).replaceAll("");
            return var3.replaceAll("\\s+", " ").trim();
         } else {
            return var0.replaceAll("\\s+", " ").trim();
         }
      }
   }

   private static String clean(String var0) {
      return var0 == null ? "" : var0.replaceAll("\\s+", " ").trim();
   }

   public String app() {
      return this.app;
   }

   public String title() {
      return this.title;
   }

   public String artist() {
      return this.artist;
   }

   public String searchTitle() {
      return this.searchTitle;
   }

   public String searchArtist() {
      return this.searchArtist;
   }

   public String album() {
      return this.album;
   }

   public boolean playing() {
      return this.playing;
   }

   public long durationMs() {
      return this.durationMs;
   }

   public boolean hasTrack() {
      return !this.title.isEmpty();
   }

   public long positionMs() {
      long var1 = this.playing ? Math.max(0L, System.currentTimeMillis() - this.readAt) : 0L;
      long var3 = this.positionMs + var1;
      return this.durationMs > 0L && var3 > this.durationMs ? this.durationMs : Math.max(0L, var3);
   }

   public String key() {
      return this.key;
   }

   public String label() {
      return this.artist.isEmpty() ? this.title : this.title + " - " + this.artist;
   }
}
