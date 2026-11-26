package dev.tidal.graphine.core

import dev.tidal.graphine.draw.DrawList
import dev.tidal.graphine.draw.FallbackGlyphSource
import dev.tidal.graphine.draw.GlyphSource
import dev.tidal.graphine.draw.GraphineRenderBackend
import dev.tidal.graphine.draw.IconSource
import dev.tidal.graphine.draw.NullIconSource
import dev.tidal.graphine.theme.GraphineTheme
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Process-wide integration point. Nothing here allocates GPU resources, parses assets or starts
 * threads: the host installs a backend, a glyph source and an icon source when the client UI is
 * first opened and calls [shutdown] on orderly client shutdown.
 *
 * Threading: all UI work happens on Minecraft's render thread. Fields are volatile so settings
 * written from other threads become visible, but the UI tree itself is single-threaded.
 */
object Graphine {
    @Volatile
    private var config: GraphineConfiguration = GraphineConfiguration()

    @Volatile
    var theme: GraphineTheme = GraphineTheme.Frost

    @Volatile
    var glyphs: GlyphSource = FallbackGlyphSource

    @Volatile
    var icons: IconSource = NullIconSource

    @Volatile
    private var backend: GraphineRenderBackend? = null

    private val listeners = CopyOnWriteArrayList<Runnable>()

    fun configuration(): GraphineConfiguration = config

    fun updateConfiguration(transform: (GraphineConfiguration) -> GraphineConfiguration) {
        config = transform(config)
        for (listener in listeners) listener.run()
    }

    fun addConfigurationListener(listener: Runnable) {
        listeners.add(listener)
    }

    fun removeConfigurationListener(listener: Runnable) {
        listeners.remove(listener)
    }

    fun installRenderBackend(newBackend: GraphineRenderBackend) {
        val previous = backend
        backend = newBackend
        if (previous != null && previous !== newBackend) previous.release()
    }

    fun renderBackend(): GraphineRenderBackend? = backend

    /** Convenience for hosts: hand a finished frame to the installed backend, if any. */
    fun submit(list: DrawList, viewportWidthPx: Int, viewportHeightPx: Int) {
        backend?.submit(list, viewportWidthPx, viewportHeightPx)
    }

    /** Releases the backend and restores inert defaults. Safe to call more than once. */
    fun shutdown() {
        val previous = backend
        backend = null
        previous?.release()
        glyphs = FallbackGlyphSource
        icons = NullIconSource
        listeners.clear()
    }
}
