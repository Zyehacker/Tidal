package dev.screamix.framegen.mixin;

import dev.screamix.framegen.FrameGen;
import dev.screamix.framegen.client.FrameGenRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Minecraft.class})
abstract class MinecraftMixin {
   @Inject(
      method = {"<init>"},
      at = {@At("RETURN")}
   )
   private void framegen$initialize(CallbackInfo ci) {
      FrameGen.initializeClient();
   }

   @Inject(
      method = {"updateLevelInEngines(Lnet/minecraft/client/multiplayer/ClientLevel;Z)V"},
      at = {@At("HEAD")}
   )
   private void framegen$resetHistory(ClientLevel level, boolean stopSound, CallbackInfo ci) {
      FrameGenRuntime.invalidate();
   }

   @Inject(
      method = {"renderFrame"},
      at = {@At(
   value = "INVOKE",
   target = "Lcom/mojang/blaze3d/systems/GpuSurface;present()V"
)}
   )
   private void framegen$beforePresent(CallbackInfo ci) {
      FrameGenRuntime.beforePresent();
   }

   @Inject(
      method = {"close"},
      at = {@At("HEAD")}
   )
   private void framegen$releaseGlResources(CallbackInfo ci) {
      FrameGenRuntime.shutdown();
   }
}
