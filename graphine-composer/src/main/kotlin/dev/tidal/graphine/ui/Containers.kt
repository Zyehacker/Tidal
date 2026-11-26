package dev.tidal.graphine.ui

import dev.tidal.graphine.draw.DrawContext
import kotlin.math.max

abstract class GraphineContainer : GraphineNode() {
    protected val kids: ArrayList<GraphineNode> = ArrayList()

    var padLeft: Float = 0f
    var padTop: Float = 0f
    var padRight: Float = 0f
    var padBottom: Float = 0f

    val children: List<GraphineNode> get() = kids

    fun padding(all: Float) {
        padding(all, all)
    }

    fun padding(horizontal: Float, vertical: Float) {
        padLeft = horizontal
        padRight = horizontal
        padTop = vertical
        padBottom = vertical
        invalidateLayout()
    }

    fun <T : GraphineNode> add(child: T): T {
        kids.add(child)
        child.parent = this
        invalidateLayout()
        return child
    }

    fun remove(child: GraphineNode): Boolean {
        val removed = kids.remove(child)
        if (removed) {
            child.parent = null
            invalidateLayout()
        }
        return removed
    }

    fun clearChildren() {
        for (k in kids) k.parent = null
        kids.clear()
        invalidateLayout()
    }

    override fun childCount(): Int = kids.size
    override fun childAt(index: Int): GraphineNode = kids[index]

    protected val padH: Float get() = padLeft + padRight
    protected val padV: Float get() = padTop + padBottom
}

enum class CrossAlign { Start, Center, End, Stretch }
enum class MainAlign { Start, Center, End, SpaceBetween }

/**
 * Row (horizontal) or Column (vertical). A child with [GraphineNode.weight] > 0, or one whose
 * main-axis spec is [SIZE_FILL], shares the space left over after fixed children and gaps.
 */
open class GraphineLinear(private val horizontal: Boolean) : GraphineContainer() {
    var gap: Float = 0f
    var crossAlign: CrossAlign = CrossAlign.Start
    var mainAlign: MainAlign = MainAlign.Start

    private fun mainOf(w: Float, h: Float): Float = if (horizontal) w else h
    private fun crossOf(w: Float, h: Float): Float = if (horizontal) h else w
    private fun padMain(): Float = if (horizontal) padH else padV
    private fun padCross(): Float = if (horizontal) padV else padH
    private fun padMainStart(): Float = if (horizontal) padLeft else padTop
    private fun padCrossStart(): Float = if (horizontal) padTop else padLeft

    private fun make(mainMin: Float, mainMax: Float, crossMin: Float, crossMax: Float): Constraints =
        if (horizontal) Constraints(mainMin, mainMax, crossMin, crossMax) else Constraints(crossMin, crossMax, mainMin, mainMax)

    private fun weightOf(ch: GraphineNode): Float {
        if (ch.weight > 0f) return ch.weight
        val spec = if (horizontal) ch.widthSpec else ch.heightSpec
        return if (spec == SIZE_FILL) 1f else 0f
    }

    private fun crossFills(ch: GraphineNode): Boolean {
        if (crossAlign == CrossAlign.Stretch) return true
        val spec = if (horizontal) ch.heightSpec else ch.widthSpec
        return spec == SIZE_FILL
    }

    override fun measure(c: Constraints) {
        val limitW = innerLimitW(c)
        val limitH = innerLimitH(c)
        val innerMainMax = mainOf(limitW, limitH) - padMain()
        val innerCrossMax = max(0f, crossOf(limitW, limitH) - padCross())
        val bounded = innerMainMax.isFinite()

        var visibleCount = 0
        for (k in kids) if (k.visible) visibleCount++
        val gaps = if (visibleCount > 1) gap * (visibleCount - 1) else 0f

        var fixedMain = 0f
        var totalWeight = 0f
        var crossUsed = 0f
        for (ch in kids) {
            if (!ch.visible) continue
            val w = weightOf(ch)
            if (w > 0f && bounded) {
                totalWeight += w
                continue
            }
            val remaining = if (bounded) max(0f, innerMainMax - fixedMain - gaps) else Float.POSITIVE_INFINITY
            ch.measure(make(0f, remaining, 0f, innerCrossMax))
            fixedMain += mainOf(ch.width, ch.height)
            crossUsed = max(crossUsed, crossOf(ch.width, ch.height))
        }

        var weightedMain = 0f
        if (totalWeight > 0f) {
            val remaining = max(0f, innerMainMax - fixedMain - gaps)
            for (ch in kids) {
                if (!ch.visible) continue
                val w = weightOf(ch)
                if (w <= 0f) continue
                val alloc = remaining * w / totalWeight
                ch.measure(make(alloc, alloc, 0f, innerCrossMax))
                weightedMain += alloc
                crossUsed = max(crossUsed, crossOf(ch.width, ch.height))
            }
        }

        val contentMain = fixedMain + weightedMain + gaps
        val intrinsicW = if (horizontal) contentMain + padMain() else crossUsed + padCross()
        val intrinsicH = if (horizontal) crossUsed + padCross() else contentMain + padMain()
        width = resolveWidth(c, intrinsicW)
        height = resolveHeight(c, intrinsicH)

        val innerCross = max(0f, crossOf(width, height) - padCross())
        for (ch in kids) {
            if (!ch.visible || !crossFills(ch)) continue
            val m = mainOf(ch.width, ch.height)
            ch.measure(make(m, m, innerCross, innerCross))
        }
    }

    override fun layout() {
        val innerMain = mainOf(width, height) - padMain()
        val innerCross = crossOf(width, height) - padCross()
        var used = 0f
        var count = 0
        for (ch in kids) {
            if (!ch.visible) continue
            used += mainOf(ch.width, ch.height)
            count++
        }
        val gaps = if (count > 1) gap * (count - 1) else 0f
        val free = max(0f, innerMain - used - gaps)
        var offset = padMainStart() + when (mainAlign) {
            MainAlign.Start, MainAlign.SpaceBetween -> 0f
            MainAlign.Center -> free / 2f
            MainAlign.End -> free
        }
        val extraGap = if (mainAlign == MainAlign.SpaceBetween && count > 1) free / (count - 1) else 0f
        for (ch in kids) {
            if (!ch.visible) continue
            val cross = crossOf(ch.width, ch.height)
            val crossOffset = padCrossStart() + when (crossAlign) {
                CrossAlign.Start, CrossAlign.Stretch -> 0f
                CrossAlign.Center -> (innerCross - cross) / 2f
                CrossAlign.End -> innerCross - cross
            }
            if (horizontal) {
                ch.x = offset
                ch.y = crossOffset
            } else {
                ch.x = crossOffset
                ch.y = offset
            }
            offset += mainOf(ch.width, ch.height) + gap + extraGap
            ch.layout()
        }
    }

    override fun draw(ctx: DrawContext) {
        drawChildren(ctx)
    }
}

open class GraphineRow : GraphineLinear(true)
open class GraphineColumn : GraphineLinear(false)

/** Overlay container: children are stacked and aligned by their boxAlignX / boxAlignY. */
open class GraphineBox : GraphineContainer() {
    override fun measure(c: Constraints) {
        val innerW = max(0f, innerLimitW(c) - padH)
        val innerH = max(0f, innerLimitH(c) - padV)
        val inner = Constraints(0f, innerW, 0f, innerH)
        var iw = 0f
        var ih = 0f
        for (ch in kids) {
            if (!ch.visible) continue
            ch.measure(inner)
            iw = max(iw, ch.width)
            ih = max(ih, ch.height)
        }
        width = resolveWidth(c, iw + padH)
        height = resolveHeight(c, ih + padV)
    }

    override fun layout() {
        val innerW = max(0f, width - padH)
        val innerH = max(0f, height - padV)
        for (ch in kids) {
            if (!ch.visible) continue
            ch.x = padLeft + when (ch.boxAlignX) {
                Align.Start -> 0f
                Align.Center -> (innerW - ch.width) / 2f
                Align.End -> innerW - ch.width
            }
            ch.y = padTop + when (ch.boxAlignY) {
                Align.Start -> 0f
                Align.Center -> (innerH - ch.height) / 2f
                Align.End -> innerH - ch.height
            }
            ch.layout()
        }
    }

    override fun draw(ctx: DrawContext) {
        drawChildren(ctx)
    }
}

/** Empty space. Give it a weight to push siblings apart. */
class GraphineSpacer(private val w: Float = 0f, private val h: Float = 0f) : GraphineNode() {
    override fun measure(c: Constraints) {
        width = resolveWidth(c, w)
        height = resolveHeight(c, h)
    }

    override fun draw(ctx: DrawContext) {}
}
