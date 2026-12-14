package dev.cloudmc.performance;

import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;

@Environment(EnvType.CLIENT)
public final class PerfFlags {
   public static boolean nameTags = true;
   public static boolean cosmetics = true;
   public static boolean animatedCapes = true;
   public static boolean presence = true;
   public static boolean discordRpc = true;
   public static boolean notifiers = true;
   public static boolean waveyCapes = true;
   private static Path file;
   private static boolean loaded;

   private PerfFlags() {
   }

   private static Path file() {
      if (file == null) {
         file = dev.cloudmc.helpers.AccountPaths.base().resolve("perf.json");
      }

      return file;
   }

   public static void load() {
      Class<PerfFlags> var1 = PerfFlags.class;
      synchronized (PerfFlags.class) {
         if (!loaded) {
            loaded = true;

            try {
               Path var2 = file();
               if (!Files.isRegularFile(var2)) {
                  return;
               }

               String var3 = new String(Files.readAllBytes(var2), StandardCharsets.UTF_8);
               PerfFlags.State var4 = (PerfFlags.State)new GsonBuilder().create().fromJson(var3, PerfFlags.State.class);
               if (var4 != null) {
                  nameTags = var4.nameTags;
                  // Cosmetic models and capes are core visuals.  An old
                  // perf.json with these disabled used to make every cosmetic
                  // vanish with no way to tell why, so always restore them.
                  cosmetics = true;
                  animatedCapes = true;
                  presence = var4.presence;
                  discordRpc = var4.discordRpc;
                  notifiers = var4.notifiers;
                  waveyCapes = var4.waveyCapes;
               }
            } catch (IOException | RuntimeException var6) {
            }
         }
      }
   }

   public static void save() {
      try {
         PerfFlags.State var0 = new PerfFlags.State();
         var0.nameTags = nameTags;
         var0.cosmetics = cosmetics;
         var0.animatedCapes = animatedCapes;
         var0.presence = presence;
         var0.discordRpc = discordRpc;
         var0.notifiers = notifiers;
         var0.waveyCapes = waveyCapes;
         Path var1 = file();
         Files.createDirectories(var1.getParent());
         Files.write(var1, new GsonBuilder().setPrettyPrinting().create().toJson(var0).getBytes(StandardCharsets.UTF_8));
      } catch (IOException | RuntimeException var2) {
      }
   }

   public static boolean isPerformanceMode() {
      return !nameTags && !cosmetics && !animatedCapes && !presence && !discordRpc && !notifiers && !waveyCapes;
   }

   public static void setPerformanceMode(boolean var0) {
      nameTags = !var0;
      // Never let performance mode hide cosmetic models or capes.
      cosmetics = true;
      animatedCapes = true;
      presence = !var0;
      discordRpc = !var0;
      notifiers = !var0;
      waveyCapes = !var0;
      save();
   }

   @Environment(EnvType.CLIENT)
   private static final class State {
      boolean nameTags = true;
      boolean cosmetics = true;
      boolean animatedCapes = true;
      boolean presence = true;
      boolean discordRpc = true;
      boolean notifiers = true;
      boolean waveyCapes = true;
   }
}
