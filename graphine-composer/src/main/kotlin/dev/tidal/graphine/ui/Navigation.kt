package dev.tidal.graphine.ui

import dev.tidal.graphine.core.Graphine
import dev.tidal.graphine.draw.DrawContext
import dev.tidal.graphine.motion.Motion
import dev.tidal.graphine.motion.SpringValue
import dev.tidal.graphine.nav.GraphineNavigationState
import dev.tidal.graphine.nav.GraphineRoute

class GraphineNavEntry(val id: String, val title: String, val iconId: String?)

/** Sidebar entry. The selection highlight is drawn by [GraphineNavList] so it can glide between items. */
class GraphineNavItem(
    val id: String,
    title: String,
    iconId: String?,
    private val onPick: (String) -> Unit,
) : GraphineBox() {
    private val hover = SpringValue(0f)
    private val label = GraphineLabel(title, 11f, TextTone.Muted)
    private val icon: GraphineIconView? = if (iconId != null) GraphineIconView(iconId, 16f, TextTone.Muted) else null

    var selected: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                val tone = if (value) TextTone.Primary else TextTone.Muted
                label.tone = tone
                icon?.tone = if (value) TextTone.Accent else TextTone.Muted
            }
        }

    init {
        val row = GraphineRow()
        row.gap = 9f
        row.crossAlign = CrossAlign.Center
        row.boxAlignY = Align.Center
        if (icon != null) row.add(icon)
        row.add(label)
        add(row)
        padding(10f, 7f)
        widthSpec = SIZE_FILL
        heightSpec = 30f
    }

    override val hitTestable: Boolean get() = true

    override fun onHoverChanged(hovered: Boolean) {
        animate(hover, if (hovered) 1f else 0f, Motion.Responsive)
    }

    override fun onClick() {
        if (enabled) onPick(id)
    }

    override fun draw(ctx: DrawContext) {
        val theme = Graphine.theme
        val h = hover.value.coerceIn(0f, 1f)
        if (!selected && h > 0.001f) {
            ctx.materialMix(theme.flat, theme.flatHover, h, 0f, 0f, width, height)
        }
        drawChildren(ctx)
    }
}

/** Vertical list with one selection highlight that springs between rows (velocity preserved). */
class GraphineNavList(
    entries: List<GraphineNavEntry>,
    selectedId: String,
    var onSelect: ((String) -> Unit)? = null,
) : GraphineColumn() {
    private val items = ArrayList<GraphineNavItem>()
    private val indicatorY = SpringValue(0f)
    private val indicatorH = SpringValue(0f)
    private val indicatorA = SpringValue(0f)
    private var initialized = false

    var selectedId: String = selectedId
        private set

    init {
        gap = 2f
        for (e in entries) {
            val item = GraphineNavItem(e.id, e.title, e.iconId) { id -> pick(id) }
            item.selected = e.id == selectedId
            items.add(item)
            add(item)
        }
    }

    private fun pick(id: String) {
        select(id)
        onSelect?.invoke(id)
    }

    /** Selects without firing [onSelect] (use to mirror navigation changes). */
    fun select(id: String) {
        if (id == selectedId && initialized) return
        selectedId = id
        for (item in items) item.selected = item.id == id
        invalidateLayout()
    }

    override fun layout() {
        super.layout()
        var target: GraphineNavItem? = null
        for (item in items) if (item.id == selectedId) target = item
        if (target == null) {
            animate(indicatorA, 0f, Motion.Responsive)
            return
        }
        if (!initialized) {
            snap(indicatorY, target.y)
            snap(indicatorH, target.height)
            snap(indicatorA, 1f)
            initialized = true
        } else {
            animate(indicatorY, target.y, Motion.Standard)
            animate(indicatorH, target.height, Motion.Standard)
            animate(indicatorA, 1f, Motion.Responsive)
        }
    }

    override fun draw(ctx: DrawContext) {
        val a = indicatorA.value.coerceIn(0f, 1f)
        if (a > 0.001f && indicatorH.value > 0f) {
            ctx.push()
            ctx.multiplyAlpha(a)
            if (indicatorY.isRunning || indicatorH.isRunning) ctx.snapPixels = false
            ctx.material(Graphine.theme.selected, padLeft, indicatorY.value, width - padH, indicatorH.value)
            ctx.pop()
        }
        drawChildren(ctx)
    }
}

/** Back / forward / title / actions. Height 48 dp. Buttons reflect real navigation history. */
class GraphinePageHeader(
    private val nav: GraphineNavigationState,
    private val onNavigated: (() -> Unit)? = null,
) : GraphineRow() {
    private val back = GraphineIconButton("chevron-left", "\u2039", { if (nav.back()) onNavigated?.invoke() })
    private val forward = GraphineIconButton("chevron-right", "\u203A", { if (nav.forward()) onNavigated?.invoke() })
    private val title = GraphineLabel(nav.current.title, 14f, TextTone.Primary)
    private val actions = GraphineRow()

    init {
        widthSpec = SIZE_FILL
        heightSpec = 48f
        padding(10f, 0f)
        gap = 6f
        crossAlign = CrossAlign.Center
        add(back)
        add(forward)
        val titleBox = GraphineBox()
        titleBox.weight = 1f
        title.boxAlignY = Align.Center
        titleBox.padLeft = 6f
        titleBox.add(title)
        titleBox.heightSpec = SIZE_FILL
        add(titleBox)
        actions.gap = 6f
        actions.crossAlign = CrossAlign.Center
        add(actions)
    }

    fun addAction(node: GraphineNode) {
        actions.add(node)
    }

    override fun update(nowNanos: Long) {
        back.enabled = nav.canGoBack
        forward.enabled = nav.canGoForward
        title.text = nav.current.title
        super.update(nowNanos)
    }
}

/**
 * Hosts the current page and cross-moves between pages: low-distance directional slide, subtle scale
 * and fade, driven by critically damped springs. Input only ever reaches the incoming page, so
 * navigation is never gated by the animation. A new navigation mid-transition continues from the
 * current progress instead of restarting.
 */
class GraphinePageHost(
    private val nav: GraphineNavigationState,
    private val factory: (GraphineRoute) -> GraphineNode,
) : GraphineNode() {
    private var current: GraphineNode? = null
    private var currentId: String? = null
    private var outgoing: GraphineNode? = null
    private val inProgress = SpringValue(1f)
    private val outProgress = SpringValue(0f)
    private var forward = true

    init {
        switchTo(nav.current, true)
    }

    private fun switchTo(route: GraphineRoute, fwd: Boolean) {
        val cfg = Graphine.configuration()
        val animated = cfg.pageTransitionsEnabled && !cfg.reduceMotion && cfg.motionDurationScale > 0f
        val incoming = factory(route)
        incoming.parent = this
        outgoing?.parent = null
        outgoing = null
        val old = current
        current = incoming
        currentId = route.id
        forward = fwd
        invalidateLayout()
        if (old != null && animated) {
            outgoing = old
            snap(outProgress, inProgress.value.coerceIn(0f, 1f))
            animate(outProgress, 0f, Motion.Page)
            snap(inProgress, 0f)
            animate(inProgress, 1f, Motion.Page)
        } else {
            old?.parent = null
            snap(inProgress, 1f)
            snap(outProgress, 0f)
        }
    }

    override fun update(nowNanos: Long) {
        if (nav.current.id != currentId) switchTo(nav.current, nav.lastMoveForward)
        val out = outgoing
        if (out != null && !outProgress.isRunning && outProgress.value <= 0.01f) {
            out.parent = null
            outgoing = null
        }
        super.update(nowNanos)
    }

    override fun childCount(): Int = (if (current != null) 1 else 0) + (if (outgoing != null) 1 else 0)

    override fun childAt(index: Int): GraphineNode {
        val out = outgoing
        val cur = current
        return if (out != null && index == 0) out else (cur ?: throw IndexOutOfBoundsException())
    }

    override fun measure(c: Constraints) {
        val cur = current
        if (cur != null) {
            cur.measure(Constraints(0f, innerLimitW(c), 0f, innerLimitH(c)))
            width = resolveWidth(c, cur.width)
            height = resolveHeight(c, cur.height)
        } else {
            width = resolveWidth(c, 0f)
            height = resolveHeight(c, 0f)
        }
        val tight = Constraints.tight(width, height)
        for (i in 0 until childCount()) childAt(i).measure(tight)
    }

    override fun layout() {
        for (i in 0 until childCount()) {
            val ch = childAt(i)
            ch.x = 0f
            ch.y = 0f
            ch.layout()
        }
    }

    override fun hitTest(px: Float, py: Float): GraphineNode? {
        if (!visible || px < 0f || py < 0f || px > width || py > height) return null
        return current?.hitTest(px, py)
    }

    override fun draw(ctx: DrawContext) {
        val dir = if (forward) 1f else -1f
        val out = outgoing
        if (out != null) {
            val o = outProgress.value.coerceIn(0f, 1f)
            val q = 1f - o
            drawPage(ctx, out, o, -dir * width / 28f * q, 1f - 0.005f * q)
        }
        val cur = current ?: return
        val a = inProgress.value.coerceIn(0f, 1f)
        drawPage(ctx, cur, a, dir * width / 18f * (1f - a), 0.988f + 0.012f * a)
    }

    private fun drawPage(ctx: DrawContext, page: GraphineNode, alpha: Float, dx: Float, scale: Float) {
        ctx.push()
        ctx.clipRoundRect(0f, 0f, width, height, 0f)
        if (inProgress.isRunning || outgoing != null) ctx.snapPixels = false
        ctx.translate(dx, 0f)
        ctx.scaleAbout(width / 2f, height / 2f, scale)
        ctx.multiplyAlpha(alpha)
        page.draw(ctx)
        ctx.pop()
    }
}
