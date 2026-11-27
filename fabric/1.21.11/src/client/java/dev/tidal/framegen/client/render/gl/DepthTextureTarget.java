package dev.tidal.framegen.client.render.gl;

import com.mojang.blaze3d.pipeline.TextureTarget;

public final class DepthTextureTarget extends TextureTarget {
    public DepthTextureTarget(int width, int height, boolean useDepth) {
        super("Tidal FrameGen FSR scene", width, height, useDepth);
    }
}
