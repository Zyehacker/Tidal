package dev.tidal.graphine.ui

import kotlin.math.max
import kotlin.math.min

class GraphineWindowSize(val width: Float, val height: Float)

/** Compact desktop defaults (dp). The window shrinks to fit small viewports instead of overflowing. */
data class GraphineWindowMetrics(
    val preferredWidth: Float = 780f,
    val preferredHeight: Float = 500f,
    val minWidth: Float = 640f,
    val minHeight: Float = 400f,
    val maxWidth: Float = 860f,
    val maxHeight: Float = 580f,
    val sidebarWidth: Float = 154f,
    val headerHeight: Float = 48f,
) {
    init {
        require(minWidth <= preferredWidth && preferredWidth <= maxWidth)
        require(minHeight <= preferredHeight && preferredHeight <= maxHeight)
    }

    /** Preferred size, capped by max and by the viewport minus [margin] on every side. */
    fun resolve(viewportWidthDp: Float, viewportHeightDp: Float, margin: Float = 12f): GraphineWindowSize {
        val availW = max(1f, viewportWidthDp - margin * 2f)
        val availH = max(1f, viewportHeightDp - margin * 2f)
        return GraphineWindowSize(
            min(min(preferredWidth, maxWidth), availW),
            min(min(preferredHeight, maxHeight), availH),
        )
    }

    companion object {
        val Compact = GraphineWindowMetrics()
    }
}
