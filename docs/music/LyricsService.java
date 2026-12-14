package dev.cloudmc.music;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cloudmc.Limyrx;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;

@Environment(EnvType.CLIENT)
public final class LyricsService {
   private static final String API = "https://lrclib.net/api";

   private LyricsService() {
   }

   public static Path cacheFile(Track var0) {
      return FabricLoader.getInstance()
         .getConfigDir()
         .resolve("limyrx")
         .resolve("music")
         .resolve("lyrics")
         .resolve(CoverArt.hash(var0.key() + "|" + var0.durationMs() / 1000L) + ".json");
   }

   public static CompletableFuture<Lyrics> load(Track var0) {
      Lyrics var1 = readCache(var0);
      return var1 != null && !var1.isEmpty()
         ? CompletableFuture.completedFuture(var1)
         : exact(var0).thenCompose(var1x -> var1x != null && !var1x.isEmpty() ? CompletableFuture.completedFuture(var1x) : search(var0)).thenApply(var1x -> {
            if (var1x != null && !var1x.isEmpty()) {
               writeCache(var0, var1x);
            }

            return var1x == null ? Lyrics.EMPTY : var1x;
         });
   }

   private static CompletableFuture<Lyrics> exact(Track var0) {
      long var1 = Math.round(var0.durationMs() / 1000.0);
      StringBuilder var3 = new StringBuilder("https://lrclib.net/api")
         .append("/get?track_name=")
         .append(MusicHttp.encode(var0.searchTitle()))
         .append("&artist_name=")
         .append(MusicHttp.encode(var0.searchArtist()));
      if (!var0.album().isEmpty()) {
         var3.append("&album_name=").append(MusicHttp.encode(var0.album()));
      }

      if (var1 > 0L) {
         var3.append("&duration=").append(var1);
      }

      return MusicHttp.getText(var3.toString()).thenApply(var0x -> {
         if (var0x == null) {
            return null;
         }

         try {
            return fromEntry(JsonParser.parseString(var0x).getAsJsonObject());
         } catch (Throwable var2) {
            return null;
         }
      });
   }

   private static CompletableFuture<Lyrics> search(Track var0) {
      String var1 = "https://lrclib.net/api/search?track_name="
         + MusicHttp.encode(var0.searchTitle())
         + "&artist_name="
         + MusicHttp.encode(var0.searchArtist());
      return MusicHttp.getText(var1).thenApply(var1x -> {
         if (var1x == null) {
            return Lyrics.EMPTY;
         }

         try {
            JsonElement var2 = JsonParser.parseString(var1x);
            if (!var2.isJsonArray()) {
               return Lyrics.EMPTY;
            }

            JsonArray var3 = var2.getAsJsonArray();
            Lyrics var4 = Lyrics.EMPTY;
            int var5 = 0;

            for (JsonElement var7 : var3) {
               if (var7.isJsonObject()) {
                  JsonObject var8 = var7.getAsJsonObject();
                  Lyrics var9 = fromEntry(var8);
                  if (!var9.isEmpty()) {
                     int var10 = score(var0, var8, var9);
                     if (var10 > var5) {
                        var5 = var10;
                        var4 = var9;
                     }
                  }
               }
            }

            return var4;
         } catch (Throwable var11) {
            return Lyrics.EMPTY;
         }
      });
   }

   private static int score(Track var0, JsonObject var1, Lyrics var2) {
      int var3 = var2.synced() ? 4 : 0;
      String var4 = string(var1, "artistName");
      if (!var4.isEmpty() && !var0.searchArtist().isEmpty() && var4.toLowerCase(Locale.ROOT).contains(var0.searchArtist().toLowerCase(Locale.ROOT))) {
         var3 += 3;
      }

      long var5 = var1.has("duration") ? Math.round(var1.get("duration").getAsDouble() * 1000.0) : 0L;
      if (var5 > 0L && var0.durationMs() > 0L) {
         long var7 = Math.abs(var5 - var0.durationMs());
         if (var7 <= 2500L) {
            var3 += 3;
         } else if (var7 <= 9000L) {
            var3++;
         } else if (var7 > 30000L) {
            var3 -= 3;
         }
      }

      return var3;
   }

   private static Lyrics fromEntry(JsonObject var0) {
      String var1 = string(var0, "syncedLyrics");
      String var2 = string(var0, "plainLyrics");
      return Lyrics.parse(var1, var2);
   }

   private static String string(JsonObject var0, String var1) {
      try {
         return var0.has(var1) && !var0.get(var1).isJsonNull() ? var0.get(var1).getAsString() : "";
      } catch (Throwable var3) {
         return "";
      }
   }

   private static Lyrics readCache(Track var0) {
      Path var1 = cacheFile(var0);

      try {
         if (!Files.isRegularFile(var1)) {
            return null;
         }

         JsonObject var2 = JsonParser.parseString(Files.readString(var1, StandardCharsets.UTF_8)).getAsJsonObject();
         return Lyrics.parse(string(var2, "synced"), string(var2, "plain"));
      } catch (Throwable var3) {
         return null;
      }
   }

   private static void writeCache(Track var0, Lyrics var1) {
      Path var2 = cacheFile(var0);

      try {
         Files.createDirectories(var2.getParent());
         JsonObject var3 = new JsonObject();
         StringBuilder var4 = new StringBuilder();
         if (var1.synced()) {
            for (Lyrics.Line var6 : var1.lines()) {
               long var7 = Math.max(0L, var6.atMs());
               var4.append('[')
                  .append(String.format(Locale.ROOT, "%02d", var7 / 60000L))
                  .append(':')
                  .append(String.format(Locale.ROOT, "%02d", var7 / 1000L % 60L))
                  .append('.')
                  .append(String.format(Locale.ROOT, "%03d", var7 % 1000L))
                  .append("] ")
                  .append(var6.text())
                  .append('\n');
            }
         }

         var3.addProperty("synced", var4.toString());
         StringBuilder var10 = new StringBuilder();

         for (Lyrics.Line var12 : var1.lines()) {
            var10.append(var12.text()).append('\n');
         }

         var3.addProperty("plain", var10.toString());
         Files.writeString(var2, var3.toString(), StandardCharsets.UTF_8);
      } catch (Throwable var9) {
         Limyrx.LOGGER.debug("Could not cache lyrics: {}", var9.toString());
      }
   }
}
