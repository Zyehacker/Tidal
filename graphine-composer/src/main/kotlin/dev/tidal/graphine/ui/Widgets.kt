package dev.tidal.graphine.ui

import dev.tidal.graphine.core.Graphine
import dev.tidal.graphine.draw.DrawContext
import dev.tidal.graphine.draw.GlyphLayout
import dev.tidal.graphine.draw.IconGlyph
import dev.tidal.graphine.motion.Motion
import dev.tidal.graphine.motion.SpringValue
import dev.tidal.graphine.text.GraphineText
import dev.tidal.graphine.theme.Colors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

enum class TextTone { Primary, Muted, Disabled, Accent, Success, Warning, Danger }

internal fun toneColor(tone: TextTone): Int {
    val c = Graphine.theme.colors
    return when (tone) {
        TextTone.Primary -> c.text
        TextTone.Muted -> c.textMuted
        TextTone.Disabled -> c.textDisabled
        TextTone.Accent -> c.accent
        TextTone.Success -> c.success
        TextTone.Warning -> c.warning
        TextTone.Danger -> c.danger
    }
}

/** Single- or multi-line text. Ellipsizes at the last allowed line. */
class GraphineLabel(
    text: String,
    var size: Float = 12f,
    var tone: TextTone = TextTone.Primary,
) : GraphineNode() {
    var text: String = text
        set(value) {
            if (field != value) {
                field = value
                invalidateLayout()
            }
        }

    var maxLines: Int = 1
    var textAlign: Align = Align.Start
    var colorOverride: Int? = null

    private var lines: List<String> = emptyList()

    override fun measure(c: Constraints) {
        val avail = innerLimitW(c)
        lines = if (maxLines <= 1) {
            listOf(GraphineText.ellipsize(text, size, avail))
        } else {
            GraphineText.wrap(text, size, avail, maxLines)
        }
        var iw = 0f
        for (l in lines) iw = max(iw, GraphineText.measure(l, size))
        width = resolveWidth(c, iw)
        height = resolveHeight(c, lines.size * GraphineText.lineHeight(size))
    }

    override fun draw(ctx: DrawContext) {
        val color = colorOverride ?: toneColor(if (enabled) tone else TextTone.Disabled)
        val lh = GraphineText.lineHeight(size)
        for (i in lines.indices) {
            val lw = GraphineText.measure(lines[i], size)
            val lx = when (textAlign) {
                Align.Start -> 0f
                Align.Center -> (width - lw) / 2f
                Align.End -> width - lw
            }
            GraphineText.draw(ctx, lines[i], lx, i * lh, size, color)
        }
    }
}

/** Atlas icon (MSDF, tinted). Falls back to [fallbackText] if the icon id is unknown, so UI stays usable. */
class GraphineIconView(
    var iconId: String,
    var size: Float = 16f,
    var tone: TextTone = TextTone.Muted,
    var fallbackText: String? = null,
) : GraphineNode() {
    var colorOverride: Int? = null

    override fun measure(c: Constraints) {
        width = resolveWidth(c, size)
        height = resolveHeight(c, size)
    }

    override fun draw(ctx: DrawContext) {
        val color = colorOverride ?: toneColor(if (enabled) tone else TextTone.Disabled)
        val icons = Graphine.icons
        val icon: IconGlyph? = icons.icon(iconId)
        if (icon != null) {
            ctx.glyph(
                0f, 0f, width, height,
                icon.u0, icon.v0, icon.u1, icon.v1,
                color, GlyphLayout.ATLAS_ICONS, icon.mode,
                icons.pxRange, icon.cellW, icon.cellH,
            )
            return
        }
        val fb = fallbackText ?: return
        val fs = size * 1.1f
        val tw = GraphineText.measure(fb, fs)
        GraphineText.draw(ctx, fb, (width - tw) / 2f, (height - GraphineText.lineHeight(fs)) / 2f, fs, color)
    }
}

enum class SurfaceRole { Window, Panel, Raised, Selected, Control, Flat }

/** Glass container. Draws the theme material for [role], then its children. */
open class GraphineSurface(var role: SurfaceRole = SurfaceRole.Panel) : GraphineBox() {
    /** Clip children to the rounded shape (the window frame turns this on). */
    var clipChildren: Boolean = false

    protected fun materialFor(r: SurfaceRole) = Graphine.theme.let { t ->
        when (r) {
            SurfaceRole.Window -> t.window
            SurfaceRole.Panel -> t.panel
            SurfaceRole.Raised -> t.raised
            SurfaceRole.Selected -> t.selected
            SurfaceRole.Control -> t.control
            SurfaceRole.Flat -> t.flat
        }
    }

    override fun draw(ctx: DrawContext) {
        val m = materialFor(role)
        ctx.material(m, 0f, 0f, width, height)
        if (clipChildren) {
            ctx.push()
            ctx.clipRoundRect(0f, 0f, width, height, m.radius)
            drawChildren(ctx)
            ctx.pop()
        } else {
            drawChildren(ctx)
        }
    }
}

/** The menu shell. [UiRoot] sizes it from [dev.tidal.graphine.layout.GraphineWindowMetrics]. */
class GraphineWindowFrame : GraphineSurface(SurfaceRole.Window) {
    init {
        clipChildren = true
    }
}

/**
 * Glass button. Hover and press are springs: hover lifts the material, press scales to ~97.5% and
 * both stay continuous when interrupted. [flat] buttons only show a surface on hover.
 */
open class GraphineButton(
    label: String?,
    iconId: String? = null,
    iconFallback: String? = null,
    var onClickListener: (() -> Unit)? = null,
) : GraphineBox() {
    protected val hover = SpringValue(0f)
    protected val press = SpringValue(0f)
    var accent: Boolean = false
    var flat: Boolean = false
    var minHeight: Float = 30f
    val labelNode: GraphineLabel?
    val iconNode: GraphineIconView?

    init {
        val row = GraphineRow()
        row.gap = 6f
        row.crossAlign = CrossAlign.Center
        row.boxAlignX = Align.Center
        row.boxAlignY = Align.Center
        var icon: GraphineIconView? = null
        if (iconId != null) {
            icon = GraphineIconView(iconId, 14f, TextTone.Primary, iconFallback)
            row.add(icon)
        }
        var text: GraphineLabel? = null
        if (label != null) {
            text = GraphineLabel(label, 12f, TextTone.Primary)
            row.add(text)
        }
        iconNode = icon
        labelNode = text
        add(row)
        padding(12f, 6f)
    }

    override val hitTestable: Boolean get() = true

    override fun measure(c: Constraints) {
        super.measure(c)
        if (heightSpec == SIZE_WRAP && height < minHeight) height = c.constrainH(minHeight)
    }

    override fun onHoverChanged(hovered: Boolean) {
        animate(hover, if (hovered) 1f else 0f, Motion.Responsive)
    }

    override fun onPressChanged(pressed: Boolean) {
        animate(press, if (pressed && enabled) 1f else 0f, Motion.Micro)
    }

    override fun onClick() {
        if (enabled) onClickListener?.invoke()
    }

    override fun draw(ctx: DrawContext) {
        val theme = Graphine.theme
        val p = press.value.coerceIn(0f, 1f)
        val h = hover.value.coerceIn(0f, 1f)
        ctx.push()
        if (p > 0.001f || press.isRunning) {
            ctx.snapPixels = false
            ctx.scaleAbout(width / 2f, height / 2f, 1f - 0.025f * p)
        }
        if (!enabled) ctx.multiplyAlpha(0.5f)
        if (accent) {
            val accentColor = theme.colors.accent
            val paint = ctx.paint
            paint.reset()
            paint.radius(theme.shapes.controlRadius)
            val fill = Colors.lerp(Colors.mulAlpha(accentColor, 0.94f), Colors.white(1f), h * 0.12f)
            paint.fillA = fill
            paint.fillB = fill
            paint.border = Colors.white(0.22f)
            paint.borderWidth = 1f
            paint.rim = 0.6f
            ctx.rect(0f, 0f, width, height)
        } else {
            val base = if (flat) theme.flat else theme.control
            val top = if (p > h) (if (flat) theme.flatHover else theme.controlPressed) else (if (flat) theme.flatHover else theme.controlHover)
            ctx.materialMix(base, top, max(h, p), 0f, 0f, width, height)
        }
        drawChildren(ctx)
        ctx.pop()
    }
}

/** Square icon-only button, flat until hovered. */
class GraphineIconButton(
    iconId: String,
    iconFallback: String? = null,
    onClickListener: (() -> Unit)? = null,
    size: Float = 30f,
) : GraphineButton(null, iconId, iconFallback, onClickListener) {
    init {
        flat = true
        widthSpec = size
        heightSpec = size
        padding(0f)
        iconNode?.size = 16f
    }
}

/** Rounded-rect (not pill) switch with a spring thumb that squeezes while pressed. */
class GraphineSwitch(
    checked: Boolean = false,
    var onChange: ((Boolean) -> Unit)? = null,
) : GraphineNode() {
    private val progress = SpringValue(if (checked) 1f else 0f)
    private val press = SpringValue(0f)

    var checked: Boolean = checked
        set(value) {
            if (field != value) {
                field = value
                animate(progress, if (value) 1f else 0f, Motion.Responsive)
            }
        }

    override val hitTestable: Boolean get() = true

    override fun measure(c: Constraints) {
        width = resolveWidth(c, 34f)
        height = resolveHeight(c, 20f)
    }

    override fun onPressChanged(pressed: Boolean) {
        animate(press, if (pressed && enabled) 1f else 0f, Motion.Micro)
    }

    override fun onClick() {
        if (!enabled) return
        checked = !checked
        onChange?.invoke(checked)
    }

    override fun draw(ctx: DrawContext) {
        val theme = Graphine.theme
        val t = progress.value.coerceIn(0f, 1f)
        val pr = press.value.coerceIn(0f, 1f)
        if (!enabled) ctx.multiplyAlpha(0.5f)
        val off = Colors.withAlpha(theme.colors.textMuted, 0.28f)
        val fill = Colors.lerp(off, theme.colors.accent, t)
        val paint = ctx.paint
        paint.reset()
        paint.radius(6f)
        paint.fillA = fill
        paint.fillB = fill
        paint.border = Colors.lerp(theme.control.border, Colors.white(0.30f), t)
        paint.borderWidth = 1f
        paint.rim = 0.5f
        ctx.rect(0f, 0f, width, height)

        val inset = 3f
        val thumbH = height - inset * 2f
        val thumbW = thumbH + 3f * pr
        val travel = width - inset * 2f - thumbW
        val thumbX = inset + travel * t
        if (progress.isRunning || press.isRunning) ctx.snapPixels = false
        ctx.fillRoundRect(thumbX, inset, thumbW, thumbH, 4f, if (enabled) Colors.white(1f) else Colors.white(0.65f))
    }
}

/** Horizontal slider with rounded-rect track and thumb. Dragging follows the pointer exactly. */
class GraphineSlider(
    var minValue: Float = 0f,
    var maxValue: Float = 1f,
    value: Float = 0f,
    var step: Float = 0f,
    var onChange: ((Float) -> Unit)? = null,
) : GraphineNode() {
    private val display = SpringValue(0f)
    private val grab = SpringValue(0f)
    private var dragging = false

    var value: Float = value.coerceIn(minValue, maxValue)
        set(v) {
            val clamped = v.coerceIn(minValue, maxValue)
            if (clamped != field) {
                field = clamped
                if (!dragging) animate(display, normalized(clamped), Motion.Responsive)
            }
        }

    init {
        display.snapTo(normalized(this.value))
    }

    private fun normalized(v: Float): Float = if (maxValue > minValue) (v - minValue) / (maxValue - minValue) else 0f

    override val hitTestable: Boolean get() = true

    override fun measure(c: Constraints) {
        width = resolveWidth(c, 160f)
        height = resolveHeight(c, 20f)
    }

    override fun onPressChanged(pressed: Boolean) {
        dragging = pressed && enabled
        animate(grab, if (dragging) 1f else 0f, Motion.Micro)
        if (!pressed) animate(display, normalized(value), Motion.Responsive)
    }

    override fun onDrag(localX: Float, localY: Float) {
        if (!dragging) return
        val thumbW = THUMB_W
        val span = max(1f, width - thumbW)
        val t = ((localX - thumbW / 2f) / span).coerceIn(0f, 1f)
        var v = minValue + t * (maxValue - minValue)
        if (step > 0f) v = (minValue + round((v - minValue) / step) * step).coerceIn(minValue, maxValue)
        if (abs(v - value) > 1e-6f) {
            value = v
            snap(display, normalized(v))
            onChange?.invoke(v)
        } else {
            snap(display, normalized(v))
        }
    }

    override fun draw(ctx: DrawContext) {
        val theme = Graphine.theme
        if (!enabled) ctx.multiplyAlpha(0.5f)
        val trackH = 4f
        val trackY = (height - trackH) / 2f
        val t = display.value.coerceIn(0f, 1f)
        val thumbX = (width - THUMB_W) * t
        ctx.fillRoundRect(0f, trackY, width, trackH, 2f, Colors.white(0.22f))
        ctx.fillRoundRect(0f, trackY, thumbX + THUMB_W / 2f, trackH, 2f, theme.colors.accent)
        val g = grab.value.coerceIn(0f, 1f)
        val paint = ctx.paint
        paint.reset()
        paint.radius(4f)
        paint.fillA = Colors.white(1f)
        paint.fillB = Colors.white(1f)
        paint.shadowBlur = 6f + 2f * g
        paint.shadowDy = 2f
        paint.shadowColor = Colors.black(0.25f)
        if (grab.isRunning || display.isRunning) ctx.snapPixels = false
        ctx.rect(thumbX, (height - THUMB_H) / 2f, THUMB_W, THUMB_H)
    }

    private companion object {
        const val THUMB_W = 14f
        const val THUMB_H = 14f
    }
}

/** Single-line text input for search and keybind filtering. */
class GraphineTextField(
    text: String = "",
    var placeholder: String = "",
    var maxLength: Int = 128,
    var onChange: ((String) -> Unit)? = null,
) : GraphineNode() {
    var text: String = limit(text)
        set(value) {
            val next = limit(value)
            if (field != next) {
                field = next
                cursor = next.length
                onChange?.invoke(next)
                invalidateLayout()
            }
        }

    private var cursor = this.text.length
    private var focused = false

    override val hitTestable: Boolean get() = true

    override fun measure(c: Constraints) {
        width = resolveWidth(c, 210f)
        height = resolveHeight(c, 32f)
    }

    override fun onFocusChanged(focused: Boolean) {
        this.focused = focused
    }

    override fun onDrag(localX: Float, localY: Float) {
        val target = (localX - TEXT_INSET).coerceAtLeast(0f)
        var index = 0
        var previousWidth = 0f
        while (index < text.length) {
            val next = text.offsetByCodePoints(index, 1)
            val nextWidth = GraphineText.measure(text.substring(0, next), TEXT_SIZE)
            cursor = if (target - previousWidth < nextWidth - target) index else next
            if (target <= nextWidth) return
            index = next
            previousWidth = nextWidth
        }
        cursor = text.length
    }

    override fun onCharTyped(codePoint: Int): Boolean {
        if (!focused || !Character.isValidCodePoint(codePoint) || Character.isISOControl(codePoint)) {
            return false
        }
        val inserted = String(Character.toChars(codePoint))
        if (text.codePointCount(0, text.length) >= maxLength.coerceAtLeast(0)) return true
        val insertionPoint = cursor
        text = text.substring(0, insertionPoint) + inserted + text.substring(insertionPoint)
        cursor = insertionPoint + inserted.length
        return true
    }

    override fun onKeyDown(key: Int, modifiers: Int): Boolean {
        if (!focused) return false
        when (key) {
            KEY_BACKSPACE -> {
                if (cursor > 0) {
                    val start = text.offsetByCodePoints(cursor, -1)
                    text = text.removeRange(start, cursor)
                    cursor = start
                }
            }
            KEY_DELETE -> {
                if (cursor < text.length) {
                    val oldCursor = cursor
                    val end = text.offsetByCodePoints(cursor, 1)
                    text = text.removeRange(cursor, end)
                    cursor = oldCursor
                }
            }
            KEY_LEFT -> if (cursor > 0) cursor = text.offsetByCodePoints(cursor, -1)
            KEY_RIGHT -> if (cursor < text.length) cursor = text.offsetByCodePoints(cursor, 1)
            KEY_HOME -> cursor = 0
            KEY_END -> cursor = text.length
            KEY_ENTER, KEY_ESCAPE -> return true
            else -> return false
        }
        return true
    }

    override fun draw(ctx: DrawContext) {
        val theme = Graphine.theme
        val material = if (focused) theme.selected else theme.control
        ctx.material(material, 0f, 0f, width, height)
        ctx.push()
        ctx.clipRoundRect(7f, 0f, width - 14f, height, theme.shapes.controlRadius)
        val shown = if (text.isEmpty()) placeholder else text
        val color = if (text.isEmpty()) theme.colors.textMuted else theme.colors.text
        val size = 11f
        val textX = TEXT_INSET
        val textY = (height - GraphineText.lineHeight(size)) / 2f
        val availableWidth = width - textX - TEXT_INSET
        var start = 0
        if (text.isNotEmpty()) {
            while (start < cursor && GraphineText.measure(text.substring(start, cursor), size) > availableWidth) {
                start = text.offsetByCodePoints(start, 1)
            }
        }
        val visible = if (text.isEmpty()) GraphineText.ellipsize(shown, size, availableWidth)
        else GraphineText.ellipsize(text.substring(start), size, availableWidth)
        GraphineText.draw(ctx, visible, textX, textY, size, color)
        if (focused && text.isNotEmpty()) {
            val caretX = textX + GraphineText.measure(text.substring(start, cursor), size)
            ctx.fillRoundRect(caretX, (height - 14f) / 2f, 1f, 14f, 0.5f, theme.colors.accent)
        }
        ctx.pop()
    }

    private fun limit(value: String): String {
        val count = value.codePointCount(0, value.length)
        val limit = maxLength.coerceAtLeast(0)
        return if (count <= limit) value else value.substring(0, value.offsetByCodePoints(0, limit))
    }

    private companion object {
        const val KEY_BACKSPACE = 259
        const val KEY_DELETE = 261
        const val KEY_RIGHT = 262
        const val KEY_LEFT = 263
        const val KEY_HOME = 268
        const val KEY_END = 269
        const val KEY_ENTER = 257
        const val KEY_ESCAPE = 256
        const val TEXT_INSET = 10f
        const val TEXT_SIZE = 11f
    }
}

/** Title, optional wrapped description and a trailing control. No nested card. */
class GraphineSettingRow(
    title: String,
    description: String? = null,
    trailing: GraphineNode? = null,
) : GraphineRow() {
    val titleLabel = GraphineLabel(title, 12f, TextTone.Primary)
    val descriptionLabel: GraphineLabel? = if (description != null) GraphineLabel(description, 10f, TextTone.Muted) else null

    init {
        widthSpec = SIZE_FILL
        padding(12f, 9f)
        gap = 18f
        crossAlign = CrossAlign.Center
        val textColumn = GraphineColumn()
        textColumn.weight = 1f
        textColumn.gap = 3f
        textColumn.add(titleLabel)
        if (descriptionLabel != null) {
            descriptionLabel.maxLines = 3
            descriptionLabel.widthSpec = SIZE_FILL
            textColumn.add(descriptionLabel)
        }
        add(textColumn)
        if (trailing != null) add(trailing)
    }
}
