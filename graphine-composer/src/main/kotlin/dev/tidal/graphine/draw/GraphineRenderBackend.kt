package dev.tidal.graphine.draw

/**
 * Implemented once per Minecraft target (1.21.11, 26.2) in Tidal's version-specific source sets.
 * It turns a finished [DrawList] into draw calls through Minecraft's own GUI render path. The
 * composer never touches OpenGL, Vulkan or LWJGL.
 */
interface GraphineRenderBackend {
    /**
     * Called once per frame on the render thread. If [DrawList.maxBackdropBlurPx] is 0 the backend
     * must not run any blur pass or allocate blur targets for this frame.
     */
    fun submit(list: DrawList, viewportWidthPx: Int, viewportHeightPx: Int)

    /** Release backend-owned GPU resources. Safe to call during shutdown and more than once. */
    fun release()
}
