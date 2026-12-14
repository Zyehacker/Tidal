package dev.cloudmc.music;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import javax.imageio.ImageIO;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public final class LyricsImage {
   public static final int SUPERSAMPLE = 2;
   public static final int LINE_HEIGHT = 16;
   public static final int NEIGHBOURS = 3;
   public static final int SHEET_LINES = 5;
   private static final float FONT_SIZE = 10.5F;
   private static final float BOLD_SIZE = 11.0F;
   private static final FontRenderContext FRC = new FontRenderContext(null, true, false);

   private LyricsImage() {
   }

   public static byte[] render(Lyrics var0, int var1, int var2, int var3, int var4) {
      if (var0 != null && !var0.isEmpty() && var2 > 0 && var3 > 0) {
         List var5 = var0.lines();
         int var6 = var2 * 2;
         int var7 = var3 * 2;

         try {
            BufferedImage var8 = new BufferedImage(var6, var7, 2);
            Graphics2D var9 = var8.createGraphics();

            try {
               var9.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
               var9.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
               var9.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
               var9.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
               Font var10 = new Font(fontFamily(), 0, Math.round(21.0F));
               Font var11 = new Font(fontFamily(), 1, Math.round(22.0F));
               byte var12 = 32;
               int var13 = var7 / 2;

               for (int var14 = 0; var14 < var5.size(); var14++) {
                  int var15 = var14 - var1;
                  if (Math.abs(var15) <= 4) {
                     int var16 = var13 + var15 * var12 - var12 / 2;
                     if (var16 > -var12 && var16 < var7) {
                        String var17 = ((Lyrics.Line)var5.get(var14)).text();
                        if (!var17.isBlank()) {
                           boolean var18 = var15 == 0;
                           float var19 = var18 ? 1.0F : Math.max(0.14F, 0.58F - 0.13F * (Math.abs(var15) - 1));
                           drawLine(var9, var17, var16, var12, var6, var18 ? var11 : var10, var4, var19);
                        }
                     }
                  }
               }
            } finally {
               var9.dispose();
            }

            fade(var8);
            ByteArrayOutputStream var25 = new ByteArrayOutputStream();
            ImageIO.write(var8, "png", var25);
            return var25.toByteArray();
         } catch (Throwable var24) {
            return null;
         }
      } else {
         return null;
      }
   }

   private static void drawLine(Graphics2D var0, String var1, int var2, int var3, int var4, Font var5, int var6, float var7) {
      TextLayout var8 = new TextLayout(var1, var5, FRC);
      float var9 = var8.getAdvance();
      if (!(var9 <= 0.0F)) {
         float var10 = var4 - 12.0F;
         float var11 = Math.min(1.0F, var10 / var9);
         FontMetrics var12 = var0.getFontMetrics(var5);
         float var13 = var2 + (var3 - (var12.getAscent() + var12.getDescent())) / 2.0F + var12.getAscent();
         float var14 = (var4 - var9 * var11) / 2.0F;
         paint(var0, var8, var14, var13 + 1.0F, var11, new Color(0, 0, 0, Math.round(80.0F * var7)));
         paint(var0, var8, var14, var13, var11, new Color(var6 >> 16 & 0xFF, var6 >> 8 & 0xFF, var6 & 0xFF, Math.round(255.0F * var7)));
      }
   }

   private static void paint(Graphics2D var0, TextLayout var1, float var2, float var3, float var4, Color var5) {
      AffineTransform var6 = var0.getTransform();

      try {
         var0.translate(var2, var3);
         if (var4 < 1.0F) {
            var0.scale(var4, 1.0);
         }

         var0.setColor(var5);
         var1.draw(var0, 0.0F, 0.0F);
      } finally {
         var0.setTransform(var6);
      }
   }

   private static void fade(BufferedImage var0) {
      int var1 = var0.getWidth();
      int var2 = var0.getHeight();
      int var3 = Math.max(2, Math.round(var2 * 0.17F));

      for (int var4 = 0; var4 < var2; var4++) {
         float var5 = 1.0F;
         if (var4 < var3) {
            var5 = smoothstep((float)var4 / var3);
         } else if (var4 >= var2 - var3) {
            var5 = smoothstep((float)(var2 - 1 - var4) / var3);
         }

         if (!(var5 >= 0.999F)) {
            for (int var6 = 0; var6 < var1; var6++) {
               int var7 = var0.getRGB(var6, var4);
               int var8 = var7 >>> 24 & 0xFF;
               if (var8 != 0) {
                  var0.setRGB(var6, var4, Math.round(var8 * var5) << 24 | var7 & 16777215);
               }
            }
         }
      }
   }

   private static float smoothstep(float var0) {
      var0 = Math.max(0.0F, Math.min(1.0F, var0));
      return var0 * var0 * (3.0F - 2.0F * var0);
   }

   private static String fontFamily() {
      try {
         if ("Segoe UI".equalsIgnoreCase(new Font("Segoe UI", 0, 12).getFamily())) {
            return "Segoe UI";
         }
      } catch (Throwable var1) {
      }

      return "SansSerif";
   }
}
