package dev.tidal.graphine.ui

import dev.tidal.graphine.draw.DrawContext
import dev.tidal.graphine.motion.Motion
import dev.tidal.graphine.motion.MotionClock
import dev.tidal.graphine.motion.SpringSpec
import dev.tidal.graphine.motion.SpringValue

/** Size spec: a non-negative value is fixed dp. */
const val SIZE_WRAP = -1f
const val SIZE_FILL = -2f

class Constraints(val minW: Float, val maxW: Float, val minH: Float, val maxH: Float) {
    fun constrainW(w: Float): Float = if (w < minW) minW else if (w > maxW) maxW else w
    fun constrainH(h: Float): Float = if (h < minH) minH else if (h > maxH) maxH else h

    companion object {
        fun tight(w: Float, h: Float): Constraints = Constraints(w, w, h, h)
        fun loose(maxW: Float, maxH: Float): Constraints = Constraints(0f, maxW, 0f, maxH)
    }
}

enum class Align { Start, Center, End }

/** Implemented by [UiRoot]. Gives nodes the frame clock without any global state. */
interface GraphineHost {
    val clock: MotionClock
    val nowNanos: Long
    fun requestLayout()
}

/**
 * Retained-mode UI node. Layout is two-pass (measure with [Constraints], then layout positions
 * children). Coordinates are dp, local to the parent. Drawing happens with the origin at the node's
 * top-left corner. A node is only a few fields: no reflection, no per-frame allocation.
 */
abstract class GraphineNode {
    var parent: GraphineNode? = null
    var x: Float = 0f
    var y: Float = 0f
    var width: Float = 0f
    var height: Float = 0f
    var widthSpec: Float = SIZE_WRAP
    var heightSpec: Float = SIZE_WRAP

    /** Share of leftover main-axis space inside a Row/Column. */
    var weight: Float = 0f

    /** Used when this node is a child of a [GraphineBox]. */
    var boxAlignX: Align = Align.Start
    var boxAlignY: Align = Align.Start

    var visible: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidateLayout()
            }
        }

    var enabled: Boolean = true

    /** Set only on the root node by [UiRoot]. */
    var host: GraphineHost? = null

    /** Nodes that react to the pointer return true so hit testing stops at them. */
    open val hitTestable: Boolean get() = false

    open fun childCount(): Int = 0
    open fun childAt(index: Int): GraphineNode = throw IndexOutOfBoundsException("no children")

    /** Offset added to children positions (scroll containers). */
    open fun contentOffsetX(): Float = 0f
    open fun contentOffsetY(): Float = 0f

    abstract fun measure(c: Constraints)
    open fun layout() {}
    abstract fun draw(ctx: DrawContext)

    /** Per-frame hook before layout: time-based state, navigation sync. */
    open fun update(nowNanos: Long) {
        for (i in 0 until childCount()) {
            val ch = childAt(i)
            if (ch.visible) ch.update(nowNanos)
        }
    }

    // ---- input (local coordinates, dp) ----
    open fun onHoverChanged(hovered: Boolean) {}
    open fun onPressChanged(pressed: Boolean) {}
    open fun onClick() {}
    open fun onDrag(localX: Float, localY: Float) {}
    open fun onScroll(dx: Float, dy: Float): Boolean = false
    open fun onKeyDown(key: Int, modifiers: Int): Boolean = false
    open fun onCharTyped(codePoint: Int): Boolean = false
    open fun onFocusChanged(focused: Boolean) {}

    open fun hitTest(px: Float, py: Float): GraphineNode? {
        if (!visible || px < 0f || py < 0f || px > width || py > height) return null
        var i = childCount() - 1
        while (i >= 0) {
            val ch = childAt(i)
            val hit = ch.hitTest(px - ch.x - contentOffsetX(), py - ch.y - contentOffsetY())
            if (hit != null) return hit
            i--
        }
        return if (hitTestable) this else null
    }

    /** Position of this node's top-left corner in root space (dp). Result is returned via [out] (x, y). */
    fun absoluteOrigin(out: FloatArray) {
        var ax = 0f
        var ay = 0f
        var n: GraphineNode? = this
        while (n != null) {
            ax += n.x
            ay += n.y
            val p = n.parent
            if (p != null) {
                ax += p.contentOffsetX()
                ay += p.contentOffsetY()
            }
            n = p
        }
        out[0] = ax
        out[1] = ay
    }

    fun findHost(): GraphineHost? {
        var n: GraphineNode? = this
        while (n != null) {
            val h = n.host
            if (h != null) return h
            n = n.parent
        }
        return null
    }

    fun invalidateLayout() {
        findHost()?.requestLayout()
    }

    /** Retargets a spring on the UI clock. Detached nodes snap, so state is never stuck mid-animation. */
    protected fun animate(value: SpringValue, target: Float, spec: SpringSpec = Motion.Responsive) {
        val clock = findHost()?.clock
        if (clock != null) clock.animate(value, target, spec) else value.snapTo(target)
    }

    protected fun snap(value: SpringValue, target: Float) {
        val clock = findHost()?.clock
        if (clock != null) clock.snap(value, target) else value.snapTo(target)
    }

    // ---- sizing helpers ----

    protected fun resolveWidth(c: Constraints, intrinsic: Float): Float {
        val w = if (widthSpec >= 0f) widthSpec
        else if (widthSpec == SIZE_FILL && c.maxW.isFinite()) c.maxW
        else intrinsic
        return c.constrainW(w)
    }

    protected fun resolveHeight(c: Constraints, intrinsic: Float): Float {
        val h = if (heightSpec >= 0f) heightSpec
        else if (heightSpec == SIZE_FILL && c.maxH.isFinite()) c.maxH
        else intrinsic
        return c.constrainH(h)
    }

    /** Width children may use: this node's fixed width if it has one, else the incoming maximum. */
    protected fun innerLimitW(c: Constraints): Float = if (widthSpec >= 0f) c.constrainW(widthSpec) else c.maxW
    protected fun innerLimitH(c: Constraints): Float = if (heightSpec >= 0f) c.constrainH(heightSpec) else c.maxH

    protected fun drawChildren(ctx: DrawContext) {
        for (i in 0 until childCount()) {
            val ch = childAt(i)
            if (!ch.visible) continue
            ctx.push()
            ctx.translate(ch.x + contentOffsetX(), ch.y + contentOffsetY())
            ch.draw(ctx)
            ctx.pop()
        }
    }
}
