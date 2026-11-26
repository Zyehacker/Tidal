package dev.tidal.graphine

import dev.tidal.graphine.core.Graphine
import dev.tidal.graphine.core.GraphineConfiguration
import dev.tidal.graphine.draw.DrawContext
import dev.tidal.graphine.draw.FallbackGlyphSource
import dev.tidal.graphine.draw.Glyph
import dev.tidal.graphine.draw.GlyphSource
import dev.tidal.graphine.ui.Constraints
import dev.tidal.graphine.ui.GraphineNode

/** Every letter is 0.5 em wide and visible; space is 0.5 em and invisible. Line height 1.2 em. */
object FixedGlyphSource : GlyphSource {
    private val visible = Glyph(0.5f, 0f, -0.7f, 0.5f, 0f, 0f, 0f, 0.1f, 0.1f, 8f, 8f)
    private val space = Glyph(0.5f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
    override val pxRange: Float = 4f
    override val lineHeight: Float = 1.2f
    override val ascender: Float = 0.95f
    override val descender: Float = -0.25f
    override fun glyph(codePoint: Int): Glyph = if (codePoint == ' '.code) space else visible
    override fun kerning(left: Int, right: Int): Float = 0f
}

fun installTestGlyphs() {
    Graphine.glyphs = FixedGlyphSource
}

fun resetGraphine() {
    Graphine.updateConfiguration { GraphineConfiguration() }
    Graphine.glyphs = FallbackGlyphSource
}

/** Fixed-size leaf for layout tests. Records the constraints it was measured with. */
class TestBox(private val w: Float, private val h: Float) : GraphineNode() {
    var lastConstraints: Constraints? = null

    override fun measure(c: Constraints) {
        lastConstraints = c
        width = resolveWidth(c, w)
        height = resolveHeight(c, h)
    }

    override fun draw(ctx: DrawContext) {}
}
