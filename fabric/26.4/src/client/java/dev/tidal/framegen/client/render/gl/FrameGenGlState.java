package dev.tidal.framegen.client.render.gl;

import com.mojang.renderpearl.backend.opengl.GlStateManager;

public final class FrameGenGlState {
    private FrameGenGlState() {}

    public static void enableBlend() {
        GlStateManager._enableBlend(0);
    }

    public static void disableBlend() {
        GlStateManager._disableBlend(0);
    }
}
