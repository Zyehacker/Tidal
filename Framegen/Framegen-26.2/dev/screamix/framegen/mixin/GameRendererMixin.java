package dev.screamix.framegen.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import dev.screamix.framegen.client.FrameGenRuntime;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({GameRenderer.class})
abstract class GameRendererMixin {
   @WrapOperation(
      method = {"renderLevel"},
      at = {@At(
   value = "INVOKE",
   target = "Lnet/minecraft/client/renderer/LevelRenderer;render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lorg/joml/Matrix4fc;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V"
)}
   )
   private void framegen$renderWorld(LevelRenderer renderer, GraphicsResourceAllocator allocator, DeltaTracker deltaTracker, boolean renderOutline, CameraRenderState camera, Matrix4fc view, GpuBufferSlice fog, Vector4f fogColor, boolean renderSky, Operation<Void> original, @Local(ordinal = 0) Matrix4f projection) {
      LevelRenderState level = ((GameRenderer)this).gameRenderState().levelRenderState;
      if (!FrameGenRuntime.tryGenerateFrame(camera, view, projection, level)) {
         original.call(new Object[]{renderer, allocator, deltaTracker, renderOutline, camera, view, fog, fogColor, renderSky});
         FrameGenRuntime.captureFrame(camera, view, projection);
      }
   }

   @WrapOperation(
      method = {"render"},
      at = {@At(
   value = "INVOKE",
   target = "Lnet/minecraft/client/renderer/LevelRenderer;doEntityOutline()V"
)}
   )
   private void framegen$drawFreshOutlines(LevelRenderer renderer, Operation<Void> original) {
      if (!FrameGenRuntime.isSynthesisedFrame()) {
         original.call(new Object[]{renderer});
      }

   }
}
