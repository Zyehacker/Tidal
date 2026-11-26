package dev.tidal.graphine.text

import dev.tidal.graphine.core.Graphine
import dev.tidal.graphine.draw.DrawContext
import dev.tidal.graphine.draw.GlyphLayout

/** Single-font MSDF text measurement and drawing. Sizes are in dp (em = size). */
object GraphineText {
    private const val ELLIPSIS = "\u2026"

    fun lineHeight(size: Float): Float = Graphine.glyphs.lineHeight * size

    fun measure(text: String, size: Float): Float {
        val src = Graphine.glyphs
        var width = 0f
        var prev = -1
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            val g = src.glyph(cp) ?: src.glyph('?'.code)
            if (prev >= 0) width += src.kerning(prev, cp) * size
            if (g != null) width += g.advance * size
            prev = cp
        }
        return width
    }

    /** Draws one line. [top] is the top of the line box; the baseline is derived from the font ascender. */
    fun draw(ctx: DrawContext, text: String, x: Float, top: Float, size: Float, color: Int) {
        val src = Graphine.glyphs
        val baseline = top + src.ascender * size
        var pen = x
        var prev = -1
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            val g = src.glyph(cp) ?: src.glyph('?'.code) ?: continue
            if (prev >= 0) pen += src.kerning(prev, cp) * size
            if (g.cellW > 0f && g.cellH > 0f) {
                ctx.glyph(
                    pen + g.planeLeft * size,
                    baseline + g.planeTop * size,
                    (g.planeRight - g.planeLeft) * size,
                    (g.planeBottom - g.planeTop) * size,
                    g.u0, g.v0, g.u1, g.v1,
                    color, GlyphLayout.ATLAS_FONT, 0,
                    src.pxRange, g.cellW, g.cellH,
                )
            }
            pen += g.advance * size
            prev = cp
        }
    }

    /** Shortens [text] with an ellipsis so it fits [maxWidth]. Returns the text unchanged if it fits. */
    fun ellipsize(text: String, size: Float, maxWidth: Float): String {
        if (measure(text, size) <= maxWidth) return text
        val ell = measure(ELLIPSIS, size)
        if (ell > maxWidth) return ""
        var end = text.length
        while (end > 0) {
            end = text.offsetByCodePoints(end, -1)
            if (measure(text.substring(0, end), size) + ell <= maxWidth) return text.substring(0, end).trimEnd() + ELLIPSIS
        }
        return ELLIPSIS
    }

    private fun withEllipsis(text: String, size: Float, maxWidth: Float): String {
        val full = text.trimEnd() + ELLIPSIS
        return if (measure(full, size) <= maxWidth) full else ellipsize(full, size, maxWidth)
    }

    /**
     * Greedy word wrap into at most [maxLines] lines. If text remains after the last allowed line,
     * that line is ellipsized. Always returns at least one line. A single word longer than the
     * line is broken by code point.
     */
    fun wrap(text: String, size: Float, maxWidth: Float, maxLines: Int): List<String> {
        if (!(maxWidth > 0f) || !maxWidth.isFinite()) return listOf(text)
        val limit = maxLines.coerceAtLeast(1)
        val lines = ArrayList<String>()
        val queue = ArrayList<String>(text.split(' '))
        var current = ""
        var truncated = false
        var wi = 0
        while (wi < queue.size) {
            val word = queue[wi]
            val candidate = if (current.isEmpty()) word else current + " " + word
            if (measure(candidate, size) <= maxWidth) {
                current = candidate
                wi++
                continue
            }
            if (current.isNotEmpty()) {
                if (lines.size + 1 >= limit) {
                    truncated = true
                    break
                }
                lines.add(current)
                current = ""
                continue
            }
            // The word alone does not fit on a line.
            if (lines.size + 1 >= limit) {
                current = word
                truncated = true
                break
            }
            var cut = word.length
            while (cut > 1 && measure(word.substring(0, cut), size) > maxWidth) cut = word.offsetByCodePoints(cut, -1)
            lines.add(word.substring(0, cut))
            val rest = word.substring(cut)
            if (rest.isEmpty()) {
                wi++
            } else {
                queue[wi] = rest
            }
        }
        if (truncated) {
            lines.add(withEllipsis(current, size, maxWidth))
        } else if (current.isNotEmpty() || lines.isEmpty()) {
            lines.add(current)
        }
        return lines
    }
}
