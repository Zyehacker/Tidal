package dev.tidal.framegen.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import dev.tidal.framegen.mixin.TidalFrameGenMinecraftAccessor;

public final class FrameGenTargetAccess {
    private FrameGenTargetAccess() {}

    public static RenderTarget getMainTarget(Minecraft client) {
        return client.getMainRenderTarget();
    }

    public static void setMainTarget(Minecraft client, RenderTarget target) {
        ((TidalFrameGenMinecraftAccessor) (Object) client)
                .tidal$setMainRenderTarget(target);
    }

    public static Camera mainCamera(Minecraft client) {
        return client.gameRenderer.getMainCamera();
    }
}
