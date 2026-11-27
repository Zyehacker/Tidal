package cc.tidal.tsunami.mixin;

import cc.tidal.tsunami.Tsunami;
import cc.tidal.tsunami.client.render.FrameGen;
import cc.tidal.tsunami.client.render.FsrUpscaler;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.systems.GpuSurface;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Minecraft.class})
public abstract class MinecraftMixin {
   @Inject(
      method = {"renderFrame"},
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/GpuSurface;acquireNextTexture()V"
      )}
   )
   private void tsunami$beforeSurfaceAcquire(boolean renderLevel, CallbackInfo ci) {
      try {
         FrameGen.INSTANCE.onFrameStart(Minecraft.getInstance());
      } catch (Throwable t) {
         Tsunami.LOGGER.error("Tsunami: error configuring frame pacing", t);
         FrameGen.INSTANCE.disable("error configuring frame pacing", t);
      }
   }

   @Inject(
      method = {"renderFrame"},
      at = {@At(
   value = "INVOKE",
   target = "Lcom/mojang/blaze3d/systems/GpuSurface;blitFromTexture(Lcom/mojang/blaze3d/systems/CommandEncoder;Lcom/mojang/blaze3d/textures/GpuTextureView;)V"
)}
   )
   private void tsunami$prePresent(boolean renderLevel, CallbackInfo ci) {
      try {
         FrameGen.INSTANCE.onPrePresent(Minecraft.getInstance());
      } catch (Throwable t) {
         Tsunami.LOGGER.error("Tsunami: error in the synthetic frame, disabling frame generation", t);
         FrameGen.INSTANCE.disable("error in the synthetic frame", t);
      }

   }

   @Inject(
      method = {"renderFrame"},
      at = {@At(
   value = "INVOKE",
   target = "Lcom/mojang/blaze3d/systems/GpuSurface;present()V"
)}
   )
   private void tsunami$preFlip(boolean renderLevel, CallbackInfo ci) {
      try {
         FrameGen.INSTANCE.onPreFlip(Minecraft.getInstance());
      } catch (Throwable t) {
         Tsunami.LOGGER.error("Tsunami: error pacing the presentation, disabling frame generation", t);
         FrameGen.INSTANCE.disable("error pacing the presentation", t);
      }

   }

   @Inject(
      method = {"renderFrame"},
      at = {@At(
         value = "INVOKE",
         target = "Lcom/mojang/blaze3d/systems/GpuSurface;present()V",
         shift = At.Shift.AFTER
      )}
   )
   private void tsunami$afterRealPresent(boolean renderLevel, CallbackInfo ci) {
      FrameGen.INSTANCE.onRealFramePresented();
   }

   @Inject(method = {"close"}, at = {@At("HEAD")})
   private void tsunami$releaseResources(CallbackInfo ci) {
      FrameGen.INSTANCE.close();
      FsrUpscaler.INSTANCE.close();
   }
}
