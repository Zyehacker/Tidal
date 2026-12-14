package dev.cloudmc.voice;

import dev.cloudmc.Limyrx;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.class_10799;
import net.minecraft.class_2960;
import net.minecraft.class_332;

@Environment(EnvType.CLIENT)
public final class VoiceIcons {
   public static final int FRAME_COUNT = 18;
   public static final int FRAME_PX = 96;
   private static final int[] FRAME_MS = new int[]{500, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100, 100};
   private static final int CYCLE_MS;
   private static final class_2960 SPEAKING;
   private static final class_2960 MUTED;
   private static final class_2960 DEAFENED;

   private VoiceIcons() {
   }

   public static int frame() {
      int var0 = (int)(System.currentTimeMillis() % CYCLE_MS);
      int var1 = 0;

      for (int var2 = 0; var2 < FRAME_MS.length; var2++) {
         var1 += FRAME_MS[var2];
         if (var0 < var1) {
            return var2;
         }
      }

      return 17;
   }

   public static void draw(class_332 var0, VoiceIcons.State var1, int var2, int var3, int var4) {
      if (var1 == VoiceIcons.State.DEAFENED) {
         var0.method_25293(class_10799.field_56883, DEAFENED, var2, var3, 0.0F, 0.0F, var4, var4, 96, 96, 96, 96, -1);
      } else {
         class_2960 var5 = var1 == VoiceIcons.State.MUTED ? MUTED : SPEAKING;
         int var6 = frame();
         var0.method_25293(class_10799.field_56883, var5, var2, var3, var6 * 96, 0.0F, var4, var4, 96, 96, 1728, 96, -1);
      }
   }

   static {
      int var0 = 0;

      for (int var4 : FRAME_MS) {
         var0 += var4;
      }

      CYCLE_MS = var0;
      SPEAKING = Limyrx.id("textures/voice/speaking.png");
      MUTED = Limyrx.id("textures/voice/muted.png");
      DEAFENED = Limyrx.id("textures/voice/deafen.png");
   }

   @Environment(EnvType.CLIENT)
   public enum State {
      SPEAKING,
      MUTED,
      DEAFENED;
   }
}
