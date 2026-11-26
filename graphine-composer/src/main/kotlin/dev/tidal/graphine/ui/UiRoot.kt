package dev.tidal.graphine.ui

import dev.tidal.graphine.core.Graphine
import dev.tidal.graphine.draw.DrawContext
import dev.tidal.graphine.draw.DrawList
import dev.tidal.graphine.motion.MotionClock
import dev.tidal.graphine.motion.SpringSpec
import dev.tidal.graphine.motion.SpringValue

/**
 * Owns one UI tree, its frame clock and its [DrawList]. The host (Tidal's screen) calls:
 *  - [setViewport] when the window or UI scale changes,
 *  - [setVisible] to open or close the menu (spring-driven, interruptible),
 *  - [frame] once per rendered frame, then hands the list to the render backend,
 *  - the pointer / key methods from its input callbacks (pixel coordinates, top-left origin).
 *
 * No threads, timers or coroutines: everything advances inside [frame].
 */
class UiRoot(
    val content: GraphineNode,
    var metrics: GraphineWindowMetrics = GraphineWindowMetrics.Compact,
) : GraphineHost {
    override val clock: MotionClock = MotionClock()
    override var nowNanos: Long = 0L
        private set

    val list: DrawList = DrawList()
    private val ctx = DrawContext(list)
    val toasts: GraphineToastHost = GraphineToastHost(this)

    private val open = SpringValue(0f)
    private var visible = false
    private var lastFrameNanos = -1L
    private var viewportWidthPx = 0
    private var viewportHeightPx = 0
    private var density = 1f
    private var layoutDirty = true

    private var hovered: GraphineNode? = null
    private var pressed: GraphineNode? = null
    private var focused: GraphineNode? = null
    private val origin = FloatArray(2)

    init {
        content.host = this
    }

    val isVisible: Boolean get() = visible

    /** True when closed and the close animation has finished: skip rendering and input entirely. */
    val isHidden: Boolean get() = !visible && !open.isRunning && open.value <= 0.002f

    /** Device pixels per dp including the user's UI scale. [basePixelsPerDp] is chosen by the host. */
    fun setViewport(widthPx: Int, heightPx: Int, basePixelsPerDp: Float) {
        viewportWidthPx = widthPx
        viewportHeightPx = heightPx
        density = basePixelsPerDp * Graphine.configuration().uiScale
        layoutDirty = true
    }

    override fun requestLayout() {
        layoutDirty = true
    }

    fun setVisible(value: Boolean) {
        visible = value
        val cfg = Graphine.configuration()
        val target = if (value) 1f else 0f
        if (!cfg.windowAnimationsEnabled) {
            clock.snap(open, target)
        } else {
            clock.animate(open, target, SpringSpec.fromSettle(0.88f, cfg.windowAnimationDurationMillis / 1000f))
        }
    }

    /** Builds this frame's draw list. Returns an empty list while hidden. */
    fun frame(nowNanos: Long): DrawList {
        val dt = if (lastFrameNanos < 0L) 0L else nowNanos - lastFrameNanos
        lastFrameNanos = nowNanos
        this.nowNanos = nowNanos
        clock.advance(dt)

        if (isHidden || viewportWidthPx <= 0 || viewportHeightPx <= 0) {
            ctx.begin(density)
            return list
        }

        content.update(nowNanos)
        toasts.update(nowNanos)

        val vw = viewportWidthPx / density
        val vh = viewportHeightPx / density
        if (layoutDirty) {
            val size = metrics.resolve(vw, vh)
            content.measure(Constraints.tight(size.width, size.height))
            content.layout()
            content.x = (vw - content.width) / 2f
            content.y = (vh - content.height) / 2f
            layoutDirty = false
        }

        ctx.begin(density)
        val o = open.value.coerceIn(0f, 1f)
        ctx.push()
        ctx.translate(content.x, content.y)
        if (open.isRunning) {
            ctx.snapPixels = false
            ctx.translate(0f, (1f - o) * content.height / 34f)
            ctx.scaleAbout(content.width / 2f, content.height / 2f, 0.97f + 0.03f * o)
            ctx.multiplyAlpha(o)
        }
        content.draw(ctx)
        ctx.pop()
        toasts.draw(ctx, vw, vh)
        return list
    }

    // ---- input ----

    private fun hit(xPx: Float, yPx: Float): GraphineNode? =
        content.hitTest(xPx / density - content.x, yPx / density - content.y)

    private fun insideWindow(xPx: Float, yPx: Float): Boolean {
        val x = xPx / density - content.x
        val y = yPx / density - content.y
        return x >= 0f && y >= 0f && x <= content.width && y <= content.height
    }

    private fun localX(node: GraphineNode, xPx: Float): Float {
        node.absoluteOrigin(origin)
        return xPx / density - origin[0]
    }

    private fun localY(node: GraphineNode, yPx: Float): Float {
        node.absoluteOrigin(origin)
        return yPx / density - origin[1]
    }

    fun pointerMove(xPx: Float, yPx: Float) {
        if (isHidden) return
        val target = hit(xPx, yPx)
        if (target !== hovered) {
            hovered?.onHoverChanged(false)
            hovered = target
            target?.onHoverChanged(true)
        }
        val p = pressed
        if (p != null) p.onDrag(localX(p, xPx), localY(p, yPx))
    }

    /** Returns true when the event landed on the window (the host should then swallow it). */
    fun pointerDown(xPx: Float, yPx: Float, button: Int): Boolean {
        if (isHidden) return false
        if (button != 0) return insideWindow(xPx, yPx)
        val target = hit(xPx, yPx)
        if (target !== focused) {
            focused?.onFocusChanged(false)
            focused = target
            target?.onFocusChanged(true)
        }
        if (target != null) {
            pressed = target
            target.onPressChanged(true)
            target.onDrag(localX(target, xPx), localY(target, yPx))
        }
        return target != null || insideWindow(xPx, yPx)
    }

    fun pointerUp(xPx: Float, yPx: Float, button: Int): Boolean {
        if (isHidden) return false
        if (button != 0) return insideWindow(xPx, yPx)
        val p = pressed
        pressed = null
        if (p != null) {
            p.onPressChanged(false)
            if (hit(xPx, yPx) === p && p.enabled) p.onClick()
        }
        return p != null || insideWindow(xPx, yPx)
    }

    fun scroll(xPx: Float, yPx: Float, dx: Float, dy: Float): Boolean {
        if (isHidden) return false
        var n: GraphineNode? = hit(xPx, yPx)
        while (n != null) {
            if (n.onScroll(dx, dy)) return true
            n = n.parent
        }
        return insideWindow(xPx, yPx)
    }

    fun keyDown(key: Int, modifiers: Int): Boolean = !isHidden && (focused?.onKeyDown(key, modifiers) ?: false)

    fun charTyped(codePoint: Int): Boolean = !isHidden && (focused?.onCharTyped(codePoint) ?: false)

    fun toast(message: String, kind: ToastKind = ToastKind.Info) {
        toasts.post(message, kind)
    }

    /** Drop transient state when the screen closes or resources reload. Does not touch the backend. */
    fun release() {
        hovered = null
        pressed = null
        focused = null
        toasts.clear()
        clock.clear()
        list.clear()
    }
}
