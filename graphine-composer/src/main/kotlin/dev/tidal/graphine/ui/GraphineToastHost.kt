package dev.tidal.graphine.ui

import dev.tidal.graphine.core.Graphine
import dev.tidal.graphine.draw.DrawContext
import dev.tidal.graphine.motion.Motion
import dev.tidal.graphine.motion.SpringValue
import dev.tidal.graphine.text.GraphineText
import dev.tidal.graphine.theme.Colors

enum class ToastKind { Info, Success, Warning, Error }

/** Small stack of transient messages (profile switched, keybind conflict, missing resource). */
class GraphineToastHost(private val host: GraphineHost) {
    private class Entry(val message: String, val kind: ToastKind, val durationNanos: Long) {
        val show = SpringValue(0f)
        var born = -1L
        var leaving = false
    }

    private val entries = ArrayList<Entry>()

    val activeCount: Int get() = entries.size

    fun post(message: String, kind: ToastKind = ToastKind.Info, durationMillis: Long = 2600L) {
        if (entries.size >= MAX) {
            val oldest = entries[0]
            host.clock.snap(oldest.show, 0f)
            entries.removeAt(0)
        }
        val e = Entry(message, kind, durationMillis * 1_000_000L)
        entries.add(e)
        host.clock.animate(e.show, 1f, Motion.Standard)
    }

    fun update(nowNanos: Long) {
        var i = 0
        while (i < entries.size) {
            val e = entries[i]
            if (e.born < 0L) e.born = nowNanos
            if (!e.leaving && nowNanos - e.born >= e.durationNanos) {
                e.leaving = true
                host.clock.animate(e.show, 0f, Motion.Responsive)
            }
            if (e.leaving && !e.show.isRunning && e.show.value <= 0.01f) {
                entries.removeAt(i)
            } else {
                i++
            }
        }
    }

    /** Draws bottom-centre in root space (dp). */
    fun draw(ctx: DrawContext, viewportWidth: Float, viewportHeight: Float) {
        val theme = Graphine.theme
        for (i in entries.indices) {
            val e = entries[i]
            val s = e.show.value.coerceIn(0f, 1f)
            if (s <= 0.001f) continue
            val textW = GraphineText.measure(e.message, 11f)
            val w = textW + 34f
            val h = 30f
            val slot = (entries.size - 1 - i)
            val x = (viewportWidth - w) / 2f
            val y = viewportHeight - 26f - h - slot * (h + 6f) + (1f - s) * 10f
            ctx.push()
            ctx.snapPixels = !e.show.isRunning
            ctx.multiplyAlpha(s)
            ctx.material(theme.raised, x, y, w, h)
            val dot = when (e.kind) {
                ToastKind.Info -> theme.colors.accent
                ToastKind.Success -> theme.colors.success
                ToastKind.Warning -> theme.colors.warning
                ToastKind.Error -> theme.colors.danger
            }
            ctx.fillRoundRect(x + 11f, y + (h - 6f) / 2f, 6f, 6f, 2f, dot)
            GraphineText.draw(ctx, e.message, x + 23f, y + (h - GraphineText.lineHeight(11f)) / 2f, 11f, Colors.mulAlpha(theme.colors.text, 1f))
            ctx.pop()
        }
    }

    fun clear() {
        for (e in entries) host.clock.snap(e.show, 0f)
        entries.clear()
    }

    private companion object {
        const val MAX = 3
    }
}
