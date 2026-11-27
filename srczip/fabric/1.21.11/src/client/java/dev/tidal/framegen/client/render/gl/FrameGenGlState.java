package dev.tidal.framegen.client.render.gl;

import com.mojang.blaze3d.opengl.GlStateManager;

public final class FrameGenGlState {
    private FrameGenGlState() {}

    public static void enableBlend() {
        GlStateManager._enableBlend();
    }

    public static void disableBlend() {
        GlStateManager._disableBlend();
    }
}
