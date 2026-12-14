package dev.cloudmc.music;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
public final class Lyrics {
   private static final Pattern STAMP = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]");
   private final List<Lyrics.Line> lines;
   private final boolean synced;
   private final String plain;
   public static final Lyrics EMPTY = new Lyrics(Collections.emptyList(), false, "");

   private Lyrics(List<Lyrics.Line> var1, boolean var2, String var3) {
      this.lines = var1;
      this.synced = var2;
      this.plain = var3;
   }

   public List<Lyrics.Line> lines() {
      return this.lines;
   }

   public boolean synced() {
      return this.synced;
   }

   public boolean isEmpty() {
      return this.lines.isEmpty();
   }

   public int indexAt(long var1) {
      if (this.synced && !this.lines.isEmpty()) {
         int var3 = 0;
         int var4 = this.lines.size() - 1;
         int var5 = -1;

         while (var3 <= var4) {
            int var6 = var3 + var4 >>> 1;
            if (this.lines.get(var6).atMs() <= var1) {
               var5 = var6;
               var3 = var6 + 1;
            } else {
               var4 = var6 - 1;
            }
         }

         return var5;
      } else {
         return -1;
      }
   }

   public static Lyrics parse(String var0, String var1) {
      List var2 = parseLrc(var0);
      if (!var2.isEmpty()) {
         return new Lyrics(var2, true, var1 == null ? "" : var1);
      }

      ArrayList var3 = new ArrayList();
      if (var1 != null && !var1.isBlank()) {
         for (String var7 : var1.split("\\R")) {
            String var8 = clean(var7);
            if (!var8.isEmpty()) {
               var3.add(new Lyrics.Line(-1L, var8));
            }
         }
      }

      return new Lyrics(var3, false, var1 == null ? "" : var1);
   }

   public static List<Lyrics.Line> parseLrc(String var0) {
      ArrayList<Lyrics.Line> var1 = new ArrayList<>();
      if (var0 != null && !var0.isBlank()) {
         long var2 = 0L;
         ArrayList<Lyrics.Line> var4 = new ArrayList<>();

         for (String var8 : var0.split("\\R")) {
            String var9 = var8.trim();
            if (!var9.isEmpty()) {
               Matcher var10 = STAMP.matcher(var9);
               ArrayList<Long> var11 = new ArrayList<>();

               int var12;
               for (var12 = 0; var10.find(); var12 = var10.end()) {
                  long var13 = Long.parseLong(var10.group(1));
                  long var15 = Long.parseLong(var10.group(2));
                  String var17 = var10.group(3);
                  long var18 = 0L;
                  if (var17 != null) {
                     long var20 = Long.parseLong(var17);
                     var18 = var17.length() == 1 ? var20 * 100L : (var17.length() == 2 ? var20 * 10L : var20);
                  }

                  var11.add(var13 * 60000L + var15 * 1000L + var18);
               }

               String var26 = clean(var9.substring(var12));
               if (var11.isEmpty()) {
                  int var27 = var9.indexOf(58);
                  if (var9.startsWith("[") && var27 > 1) {
                     String var29 = var9.substring(1, var27).toLowerCase(Locale.ROOT);
                     if (var29.equals("offset")) {
                        try {
                           var2 = Long.parseLong(var9.substring(var27 + 1, var9.length() - 1).trim());
                        } catch (Throwable var22) {
                        }
                     }
                  }
               } else if (!var26.isEmpty()) {
                  for (long var28 : var11) {
                     var4.add(new Lyrics.Line(var28, var26));
                  }
               }
            }
         }

         var4.sort(Comparator.comparingLong(Lyrics.Line::atMs));

         for (Lyrics.Line var24 : var4) {
            long var25 = Math.max(0L, var24.atMs() - var2);
            if (var1.isEmpty()
               || ((Lyrics.Line)var1.get(var1.size() - 1)).atMs() != var25
               || !((Lyrics.Line)var1.get(var1.size() - 1)).text().equals(var24.text())) {
               var1.add(new Lyrics.Line(var25, var24.text()));
            }
         }

         return var1;
      } else {
         return var1;
      }
   }

   private static String clean(String var0) {
      return var0 == null ? "" : var0.replaceAll("\\s+", " ").trim();
   }

   @Environment(EnvType.CLIENT)
   public record Line(long atMs, String text) {
   }
}
