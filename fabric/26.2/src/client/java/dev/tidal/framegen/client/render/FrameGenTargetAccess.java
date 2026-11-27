package dev.tidal.framegen.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import dev.tidal.framegen.mixin.TidalFrameGenGameRendererAccessor;

public final class FrameGenTargetAccess {
    private FrameGenTargetAccess() {}

    public static RenderTarget getMainTarget(Minecraft client) {
        return client.gameRenderer.mainRenderTarget();
    }

    public static void setMainTarget(Minecraft client, RenderTarget target) {
        ((TidalFrameGenGameRendererAccessor) (Object) client.gameRenderer)
                .tidal$setMainRenderTarget(target);
    }

    public static Camera mainCamera(Minecraft client) {
        return client.gameRenderer.mainCamera();
    }
}
