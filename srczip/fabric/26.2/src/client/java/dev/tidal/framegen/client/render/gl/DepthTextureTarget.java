package dev.tidal.framegen.client.render.gl;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.GpuFormat;

public final class DepthTextureTarget extends TextureTarget {
    public DepthTextureTarget(int width, int height, boolean useDepth) {
        super("Tidal FrameGen FSR scene", width, height, useDepth,
                GpuFormat.RGBA8_UNORM);
    }
}
