package dev.cloudmc.music;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.cloudmc.Limyrx;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.text.Normalizer.Form;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;

@Environment(EnvType.CLIENT)
public final class CoverArt {
   private static final int MAX_SIZE = 512;

   private CoverArt() {
   }

   public static Path cacheFile(Track var0) {
      return FabricLoader.getInstance().getConfigDir().resolve("limyrx").resolve("music").resolve("covers").resolve("v2").resolve(hash(var0.key()) + ".png");
   }

   public static CompletableFuture<CoverArt.Cover> load(Track var0) {
      Path var1 = cacheFile(var0);

      try {
         if (Files.isRegularFile(var1)) {
            byte[] var2 = Files.readAllBytes(var1);
            CoverArt.Cover var3 = decode(var2);
            if (var3 != null) {
               return CompletableFuture.completedFuture(var3);
            }
         }
      } catch (Throwable var4) {
      }

      return lookupDeezer(var0).thenCompose(var1x -> var1x != null ? CompletableFuture.completedFuture(var1x) : lookupItunes(var0)).thenApply(var1x -> {
         if (var1x == null) {
            return null;
         }

         CoverArt.Cover var2x = decode(var1x);
         if (var2x == null) {
            return null;
         }

         try {
            Files.createDirectories(var1.getParent());
            Files.write(var1, var2x.png());
         } catch (Throwable var4x) {
            Limyrx.LOGGER.debug("Could not cache cover: {}", var4x.toString());
         }

         return var2x;
      });
   }

   private static CompletableFuture<byte[]> lookupDeezer(Track var0) {
      String var1 = var0.searchTitle() + " " + var0.searchArtist();
      String var2 = "https://api.deezer.com/search?limit=10&q=" + MusicHttp.encode(var1);
      return MusicHttp.getText(var2).thenCompose(var1x -> {
         if (var1x == null) {
            return CompletableFuture.completedFuture((byte[])null);
         }

         String var2x = null;

         try {
            JsonObject var3 = JsonParser.parseString(var1x).getAsJsonObject();
            JsonArray var4 = var3.has("data") ? var3.getAsJsonArray("data") : new JsonArray();
            int var5 = 0;

            for (JsonElement var7 : var4) {
               JsonObject var8 = var7.getAsJsonObject();
               String var9 = string(var8, "title");
               String var10 = var8.has("artist") && var8.get("artist").isJsonObject() ? string(var8.getAsJsonObject("artist"), "name") : "";
               long var11 = var8.has("duration") ? var8.get("duration").getAsLong() * 1000L : 0L;
               int var13 = score(var0, var9, var10, var11);
               if (var13 >= var5) {
                  String var14 = null;
                  if (var8.has("album") && var8.get("album").isJsonObject()) {
                     JsonObject var15 = var8.getAsJsonObject("album");
                     var14 = string(var15, "cover_big");
                     if (var14.isEmpty()) {
                        var14 = string(var15, "cover_medium");
                     }
                  }

                  if (!var14.isEmpty()) {
                     var5 = var13;
                     var2x = var14;
                  }
               }
            }
         } catch (Throwable var16) {
            return CompletableFuture.completedFuture((byte[])null);
         }

         return var2x == null ? CompletableFuture.completedFuture((byte[])null) : MusicHttp.get(var2x);
      });
   }

   private static CompletableFuture<byte[]> lookupItunes(Track var0) {
      String var1 = var0.searchTitle() + " " + var0.searchArtist();
      String var2 = "https://itunes.apple.com/search?entity=song&limit=10&term=" + MusicHttp.encode(var1);
      return MusicHttp.getText(var2).thenCompose(var1x -> {
         if (var1x == null) {
            return CompletableFuture.completedFuture((byte[])null);
         }

         String var2x = null;

         try {
            JsonObject var3 = JsonParser.parseString(var1x).getAsJsonObject();
            JsonArray var4 = var3.has("results") ? var3.getAsJsonArray("results") : new JsonArray();
            int var5 = 0;

            for (JsonElement var7 : var4) {
               JsonObject var8 = var7.getAsJsonObject();
               String var9 = string(var8, "trackName");
               String var10 = string(var8, "artistName");
               long var11 = var8.has("trackTimeMillis") ? var8.get("trackTimeMillis").getAsLong() : 0L;
               int var13 = score(var0, var9, var10, var11);
               if (var13 >= var5) {
                  String var14 = string(var8, "artworkUrl100");
                  if (!var14.isEmpty()) {
                     var5 = var13;
                     var2x = var14.replace("100x100bb", "600x600bb").replace("100x100", "600x600");
                  }
               }
            }
         } catch (Throwable var15) {
            return CompletableFuture.completedFuture((byte[])null);
         }

         return var2x == null ? CompletableFuture.completedFuture((byte[])null) : MusicHttp.get(var2x);
      });
   }

   private static int score(Track var0, String var1, String var2, long var3) {
      String var5 = normalise(var0.searchTitle());
      String var6 = normalise(Track.cleanForSearch(var1));
      if (!var5.isEmpty() && !var6.isEmpty()) {
         int var7 = 0;
         if (var6.equals(var5)) {
            var7 += 4;
         } else {
            if (!var6.contains(var5) && !var5.contains(var6)) {
               return 0;
            }

            var7 += 2;
         }

         String var8 = normalise(var0.searchArtist());
         String var9 = normalise(Track.cleanForSearch(var2));
         if (!var8.isEmpty() && !var9.isEmpty()) {
            if (!var9.contains(var8) && !var8.contains(var9)) {
               var7 -= 2;
            } else {
               var7 += 3;
            }
         }

         long var10 = var0.durationMs();
         if (var10 > 0L && var3 > 0L) {
            long var12 = Math.abs(var10 - var3);
            if (var12 <= 2000L) {
               var7 += 3;
            } else if (var12 <= 8000L) {
               var7++;
            } else if (var12 > 25000L) {
               var7 -= 2;
            }
         }

         return var7;
      } else {
         return 0;
      }
   }

   private static String normalise(String var0) {
      if (var0 == null) {
         return "";
      }

      String var1 = Normalizer.normalize(var0, Form.NFD).replaceAll("\\p{M}+", "");
      StringBuilder var2 = new StringBuilder();

      for (char var6 : var1.toLowerCase(Locale.ROOT).toCharArray()) {
         if (Character.isLetterOrDigit(var6)) {
            var2.append(var6);
         }
      }

      return var2.toString();
   }

   private static String string(JsonObject var0, String var1) {
      try {
         return var0.has(var1) && !var0.get(var1).isJsonNull() ? var0.get(var1).getAsString() : "";
      } catch (Throwable var3) {
         return "";
      }
   }

   public static CoverArt.Cover decode(byte[] var0) {
      try {
         BufferedImage var1 = ImageIO.read(new ByteArrayInputStream(var0));
         if (var1 == null) {
            return null;
         }

         BufferedImage var2 = scale(var1, 512);
         int[] var3 = palette(var2);
         byte[] var4 = roundCorners(var2, Math.max(10, var2.getWidth() / 7));
         return new CoverArt.Cover(var4, var3[0], var3[1], var2.getWidth(), var2.getHeight());
      } catch (Throwable var5) {
         Limyrx.LOGGER.debug("Could not decode cover: {}", var5.toString());
         return null;
      }
   }

   private static BufferedImage scale(BufferedImage var0, int var1) {
      int var2 = var0.getWidth();
      int var3 = var0.getHeight();
      if (var2 <= var1 && var3 <= var1) {
         BufferedImage var9 = new BufferedImage(var2, var3, 2);
         Graphics2D var10 = var9.createGraphics();
         var10.drawImage(var0, 0, 0, null);
         var10.dispose();
         return var9;
      } else {
         float var4 = Math.min((float)var1 / var2, (float)var1 / var3);
         int var5 = Math.max(1, Math.round(var2 * var4));
         int var6 = Math.max(1, Math.round(var3 * var4));
         BufferedImage var7 = new BufferedImage(var5, var6, 2);
         Graphics2D var8 = var7.createGraphics();
         var8.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         var8.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
         var8.drawImage(var0, 0, 0, var5, var6, null);
         var8.dispose();
         return var7;
      }
   }

   private static byte[] roundCorners(BufferedImage var0, int var1) throws Exception {
      int var2 = var0.getWidth();
      int var3 = var0.getHeight();
      BufferedImage var4 = new BufferedImage(var2, var3, 2);
      Graphics2D var5 = var4.createGraphics();
      var5.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      var5.drawImage(var0, 0, 0, null);
      var5.setComposite(AlphaComposite.DstIn);
      var5.setColor(Color.WHITE);
      var5.fillRoundRect(0, 0, var2, var3, var1 * 2, var1 * 2);
      var5.dispose();
      ByteArrayOutputStream var6 = new ByteArrayOutputStream();
      ImageIO.write(var4, "png", var6);
      return var6.toByteArray();
   }

   public static int[] palette(BufferedImage var0) {
      byte var1 = 32;
      BufferedImage var2 = new BufferedImage(var1, var1, 2);
      Graphics2D var3 = var2.createGraphics();
      var3.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      var3.drawImage(var0, 0, 0, var1, var1, null);
      var3.dispose();
      int[] var4 = new int[4096];
      int[] var5 = new int[4096];
      int[] var6 = new int[4096];
      int[] var7 = new int[4096];
      float[] var8 = new float[4096];

      for (int var9 = 0; var9 < var1; var9++) {
         for (int var10 = 0; var10 < var1; var10++) {
            int var11 = var2.getRGB(var10, var9);
            int var12 = var11 >>> 24 & 0xFF;
            if (var12 >= 40) {
               int var13 = var11 >> 16 & 0xFF;
               int var14 = var11 >> 8 & 0xFF;
               int var15 = var11 & 0xFF;
               int var16 = var13 >> 4 << 8 | var14 >> 4 << 4 | var15 >> 4;
               var4[var16]++;
               var5[var16] += var13;
               var6[var16] += var14;
               var7[var16] += var15;
               var8[var16] += saturation(var13, var14, var15);
            }
         }
      }

      int var21 = bestBucket(var4, var8);
      if (var21 < 0) {
         return new int[]{3158074, 1842210};
      }

      int[] var22 = average(var4, var5, var6, var7, var21);
      int var23 = key(var22);
      int var24 = -1;
      double var25 = -1.0;

      for (int var26 = 0; var26 < var4.length; var26++) {
         if (var4[var26] != 0 && var26 != var21) {
            int[] var28 = average(var4, var5, var6, var7, var26);
            double var17 = distance(var23, key(var28));
            if (!(var17 < 70.0)) {
               double var19 = Math.sqrt(var4[var26]) * var17 * (0.35 + var8[var26] / var4[var26]);
               if (var19 > var25) {
                  var25 = var19;
                  var24 = var26;
               }
            }
         }
      }

      int[] var27;
      if (var24 < 0) {
         var27 = new int[]{shift(var22)};
      } else {
         var27 = average(var4, var5, var6, var7, var24);
      }

      return new int[]{forTint(var22), forTint(var27)};
   }

   private static int bestBucket(int[] var0, float[] var1) {
      int var2 = -1;
      double var3 = -1.0;

      for (int var5 = 0; var5 < var0.length; var5++) {
         if (var0[var5] >= 3) {
            int var6 = var5;
            int var7 = (var6 >> 8 & 15) * 17;
            int var8 = (var6 >> 4 & 15) * 17;
            int var9 = (var6 & 15) * 17;
            double var10 = var1[var5] / var0[var5];
            double var12 = (var7 + var8 + var9) / 765.0;
            double var14 = var0[var5] * (0.25 + var10 * 2.2) * (0.4 + Math.min(var12, 0.9));
            if (var14 > var3) {
               var3 = var14;
               var2 = var5;
            }
         }
      }

      return var2;
   }

   private static int[] average(int[] var0, int[] var1, int[] var2, int[] var3, int var4) {
      int var5 = Math.max(1, var0[var4]);
      return new int[]{var1[var4] / var5, var2[var4] / var5, var3[var4] / var5};
   }

   private static int key(int[] var0) {
      int var1 = var0[0] >> 2;
      int var2 = var0[1] >> 2;
      int var3 = var0[2] >> 2;
      return var1 << 12 | var2 << 6 | var3;
   }

   private static double distance(int var0, int var1) {
      int var2 = var0 >> 12 & 63;
      int var3 = var0 >> 6 & 63;
      int var4 = var0 & 63;
      int var5 = var1 >> 12 & 63;
      int var6 = var1 >> 6 & 63;
      int var7 = var1 & 63;
      return Math.sqrt((var2 - var5) * (var2 - var5) + (var3 - var6) * (var3 - var6) + (var4 - var7) * (var4 - var7));
   }

   private static float saturation(int var0, int var1, int var2) {
      int var3 = Math.max(var0, Math.max(var1, var2));
      int var4 = Math.min(var0, Math.min(var1, var2));
      return var3 == 0 ? 0.0F : (float)(var3 - var4) / var3;
   }

   private static int forTint(int[] var0) {
      float[] var1 = Color.RGBtoHSB(var0[0], var0[1], var0[2], null);
      float var2 = Math.max(0.42F, Math.min(1.0F, var1[1] * 1.25F));
      float var3 = Math.max(0.34F, Math.min(0.72F, var1[2] * 1.05F));
      return Color.HSBtoRGB(var1[0], var2, var3) & 16777215;
   }

   private static int shift(int[] var0) {
      float[] var1 = Color.RGBtoHSB(var0[0], var0[1], var0[2], null);
      float var2 = (var1[0] + 0.42F) % 1.0F;
      return Color.HSBtoRGB(var2, Math.min(1.0F, var1[1] * 0.9F + 0.15F), Math.max(0.3F, var1[2] * 0.85F)) & 16777215;
   }

   static String hash(String var0) {
      try {
         byte[] var1 = MessageDigest.getInstance("SHA-1").digest(var0.getBytes(StandardCharsets.UTF_8));
         StringBuilder var2 = new StringBuilder();

         for (int var3 = 0; var3 < 10 && var3 < var1.length; var3++) {
            var2.append(String.format("%02x", var1[var3]));
         }

         return var2.toString();
      } catch (Throwable var4) {
         return Integer.toHexString(var0.hashCode());
      }
   }

   @Environment(EnvType.CLIENT)
   public record Cover(byte[] png, int primary, int secondary, int width, int height) {
   }
}
