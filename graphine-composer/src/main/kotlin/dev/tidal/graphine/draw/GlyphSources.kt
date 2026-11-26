package dev.tidal.graphine.draw

/**
 * One glyph in a pre-baked MSDF font atlas, already converted by the host loader:
 *  - plane bounds are in em, y DOWN, relative to the baseline (a glyph above the baseline has a negative top)
 *  - uv is normalised with a TOP-LEFT origin
 *  - cellW/cellH is the glyph cell size in atlas pixels (0 for glyphs that draw nothing, e.g. space)
 */
class Glyph(
    val advance: Float,
    val planeLeft: Float,
    val planeTop: Float,
    val planeRight: Float,
    val planeBottom: Float,
    val u0: Float,
    val v0: Float,
    val u1: Float,
    val v1: Float,
    val cellW: Float,
    val cellH: Float,
)

/** Font metrics and glyph lookup. Implemented by Tidal's atlas loader (see docs/ATLAS_FORMAT.md). */
interface GlyphSource {
    /** Distance range (in atlas pixels) the font atlas was baked with. */
    val pxRange: Float

    /** Em-relative metrics. ascender is positive (above baseline), descender is negative. */
    val lineHeight: Float
    val ascender: Float
    val descender: Float

    /** Null when the font has no such glyph; callers fall back to '?' and then skip it. */
    fun glyph(codePoint: Int): Glyph?

    /** Extra advance in em between two code points. */
    fun kerning(left: Int, right: Int): Float
}

/** Icon cell in the icon atlas. mode 0 = MSDF (tinted), 1 = RGBA bitmap (drawn as baked). */
class IconGlyph(
    val u0: Float,
    val v0: Float,
    val u1: Float,
    val v1: Float,
    val cellW: Float,
    val cellH: Float,
    val mode: Int = MODE_MSDF,
) {
    companion object {
        const val MODE_MSDF = 0
        const val MODE_BITMAP = 1
    }
}

interface IconSource {
    val pxRange: Float

    /** Null for unknown ids. Implementations should log once; the UI stays usable without the icon. */
    fun icon(id: String): IconGlyph?
}

/** Inert default so layout and tests work before the host installs real atlases. Draws nothing. */
object FallbackGlyphSource : GlyphSource {
    private val blank = Glyph(0.55f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
    override val pxRange: Float = 4f
    override val lineHeight: Float = 1.2f
    override val ascender: Float = 0.95f
    override val descender: Float = -0.25f
    override fun glyph(codePoint: Int): Glyph = blank
    override fun kerning(left: Int, right: Int): Float = 0f
}

object NullIconSource : IconSource {
    override val pxRange: Float = 4f
    override fun icon(id: String): IconGlyph? = null
}
