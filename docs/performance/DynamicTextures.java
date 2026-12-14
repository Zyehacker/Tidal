package dev.cloudmc.performance;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.class_1011;
import net.minecraft.class_1043;
import net.minecraft.class_1044;
import net.minecraft.class_2960;
import net.minecraft.class_1011.class_1012;

@Environment(EnvType.CLIENT)
public final class DynamicTextures {
   private static class_1044 placeholder;

   private DynamicTextures() {
   }

   public static boolean isDynamic(class_2960 var0) {
      if (var0 != null && "limyrx".equals(var0.method_12836())) {
         String var1 = var0.method_12832();
         return var1.startsWith("capes/")
            || var1.startsWith("avatars/")
            || var1.startsWith("discord/")
            || var1.startsWith("ui/")
            || var1.startsWith("music/")
            || var1.startsWith("skins/")
            || var1.startsWith("finisher/")
            || var1.startsWith("textures/prometheus/")
            || var1.startsWith("textures/skin_mask/");
      } else {
         return false;
      }
   }

   public static class_1044 placeholder() {
      class_1044 var0 = placeholder;
      if (var0 != null) {
         return var0;
      }

      class_1011 var1 = new class_1011(class_1012.field_4997, 1, 1, false);

      try {
         var1.method_61941(0, 0, 0);
      } catch (Throwable var3) {
      }

      class_1043 var2 = new class_1043(() -> "limyrx placeholder", var1);
      placeholder = var2;
      return var2;
   }

   public static void reset() {
      class_1044 var0 = placeholder;
      placeholder = null;
      if (var0 != null) {
         try {
            var0.close();
         } catch (Throwable var2) {
         }
      }
   }
}
