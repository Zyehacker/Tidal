package dev.tidal.graphine.ui

import dev.tidal.graphine.draw.DrawContext
import dev.tidal.graphine.motion.Motion
import dev.tidal.graphine.motion.SpringValue
import dev.tidal.graphine.theme.Colors
import kotlin.math.max
import kotlin.math.min

/**
 * Vertical scroll viewport around one content node. Wheel input retargets a critically damped
 * spring (smooth, interruptible, velocity preserved); the scrollbar fades in while scrolling.
 */
class GraphineScrollColumn(val content: GraphineNode) : GraphineNode() {
    private val scroll = SpringValue(0f)
    private val barAlpha = SpringValue(0f)
    private var targetScroll = 0f
    private var contentHeight = 0f
    private var barVisible = false
    private var lastScrollNanos = 0L

    var wheelStep: Float = 44f

    init {
        content.parent = this
    }

    override fun childCount(): Int = 1
    override fun childAt(index: Int): GraphineNode = content
    override fun contentOffsetY(): Float = -scroll.value

    private fun maxScroll(): Float = max(0f, contentHeight - height)

    override fun measure(c: Constraints) {
        content.measure(Constraints(0f, innerLimitW(c), 0f, Float.POSITIVE_INFINITY))
        width = resolveWidth(c, content.width)
        height = resolveHeight(c, content.height)
        content.measure(Constraints(width, width, 0f, Float.POSITIVE_INFINITY))
        contentHeight = content.height
        targetScroll = min(max(targetScroll, 0f), maxScroll())
        if (scroll.value > maxScroll()) snap(scroll, maxScroll())
    }

    override fun layout() {
        content.x = 0f
        content.y = 0f
        content.layout()
    }

    override fun onScroll(dx: Float, dy: Float): Boolean {
        val limit = maxScroll()
        if (limit <= 0f) return false
        targetScroll = min(max(targetScroll - dy * wheelStep, 0f), limit)
        animate(scroll, targetScroll, Motion.Scroll)
        barVisible = true
        animate(barAlpha, 1f, Motion.Responsive)
        lastScrollNanos = findHost()?.nowNanos ?: 0L
        return true
    }

    override fun update(nowNanos: Long) {
        if (barVisible && nowNanos - lastScrollNanos > 900_000_000L) {
            barVisible = false
            animate(barAlpha, 0f, Motion.Responsive)
        }
        super.update(nowNanos)
    }

    override fun draw(ctx: DrawContext) {
        ctx.push()
        ctx.clipRoundRect(0f, 0f, width, height, 0f)
        if (scroll.isRunning) ctx.snapPixels = false
        ctx.translate(0f, -scroll.value)
        content.draw(ctx)
        ctx.pop()
        val limit = maxScroll()
        val a = barAlpha.value.coerceIn(0f, 1f)
        if (limit > 0f && a > 0.01f) {
            val thumbH = max(24f, height * height / contentHeight)
            val thumbY = (scroll.value / limit).coerceIn(0f, 1f) * (height - thumbH)
            ctx.fillRoundRect(width - 5f, thumbY, 3f, thumbH, 1.5f, Colors.white(0.45f * a))
        }
    }
}
