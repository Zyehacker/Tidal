package dev.cloudmc.voice;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

@Environment(EnvType.CLIENT)
final class VoiceCodec {
   private VoiceCodec() {
   }

   static byte encode(short var0) {
      int var1 = var0;
      int var2 = var1 >> 8 & 128;
      if (var2 != 0) {
         var1 = -var1;
      }

      if (var1 > 32635) {
         var1 = 32635;
      }

      var1 += 132;
      int var3 = 7;

      for (short var4 = 16384; (var1 & var4) == 0 && var3 > 0; var4 >>= 1) {
         var3--;
      }

      int var6 = var1 >> var3 + 3 & 15;
      return (byte)(~(var2 | var3 << 4 | var6));
   }

   static short decode(byte var0) {
      int var1 = ~var0 & 0xFF;
      int var2 = var1 & 128;
      int var3 = var1 >> 4 & 7;
      int var4 = var1 & 15;
      int var5 = (var4 << 3) + 132 << var3;
      var5 -= 132;
      return (short)(var2 != 0 ? -var5 : var5);
   }

   static byte[] encodeFrame(short[] var0) {
      byte[] var1 = new byte[var0.length];

      for (int var2 = 0; var2 < var0.length; var2++) {
         var1[var2] = encode(var0[var2]);
      }

      return var1;
   }

   static void decodeFrame(byte[] var0, int var1, int var2, short[] var3) {
      int var4 = Math.min(var2, var3.length);

      for (int var5 = 0; var5 < var4; var5++) {
         var3[var5] = decode(var0[var1 + var5]);
      }

      for (int var6 = var4; var6 < var3.length; var6++) {
         var3[var6] = 0;
      }
   }
}
