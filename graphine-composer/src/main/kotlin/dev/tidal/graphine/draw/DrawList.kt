package dev.tidal.graphine.draw

object DrawKind {
    const val RECT = 0
    const val GLYPH = 1
    const val IMAGE = 2
}

/** Float/int record layout of a RECT command. This is the contract the render backend reads. */
object RectLayout {
    const val FLOATS = 24
    const val INTS = 4

    // floats
    const val X = 0
    const val Y = 1
    const val W = 2
    const val H = 3
    const val R_TL = 4
    const val R_TR = 5
    const val R_BR = 6
    const val R_BL = 7
    const val BORDER_W = 8
    const val SHADOW_BLUR = 9
    const val RIM = 10
    const val ALPHA = 11
    const val SHADOW_DX = 12
    const val SHADOW_DY = 13
    const val BACKDROP_BLUR = 14
    const val SATURATION = 15
    const val GRAD_X = 16
    const val GRAD_Y = 17
    const val CLIP_RADIUS = 18
    const val CLIP_X = 20
    const val CLIP_Y = 21
    const val CLIP_W = 22
    const val CLIP_H = 23

    // ints (packed ARGB, straight alpha)
    const val FILL_A = 0
    const val FILL_B = 1
    const val BORDER = 2
    const val SHADOW = 3
}

/** Float/int record layout of a GLYPH command (text glyph or icon quad). */
object GlyphLayout {
    const val FLOATS = 20
    const val INTS = 4

    // floats
    const val X = 0
    const val Y = 1
    const val W = 2
    const val H = 3
    const val U0 = 4
    const val V0 = 5
    const val U1 = 6
    const val V1 = 7
    const val PX_RANGE = 8
    const val ALPHA = 9
    const val CLIP_RADIUS = 10
    const val CELL_W = 11
    const val CELL_H = 12
    const val CLIP_X = 16
    const val CLIP_Y = 17
    const val CLIP_W = 18
    const val CLIP_H = 19

    // ints
    const val COLOR = 0
    const val ATLAS = 1 // 0 = font atlas, 1 = icon atlas
    const val MODE = 2 // 0 = MSDF, 1 = bitmap

    const val ATLAS_FONT = 0
    const val ATLAS_ICONS = 1
}

/** Float/int record layout of an IMAGE command referencing a packaged SVG asset. */
object ImageLayout {
    const val FLOATS = 9
    const val INTS = 2

    const val X = 0
    const val Y = 1
    const val W = 2
    const val H = 3
    const val ALPHA = 4
    const val CLIP_X = 5
    const val CLIP_Y = 6
    const val CLIP_W = 7
    const val CLIP_H = 8

    const val PATH = 0
    const val COLOR = 1
}

interface DrawListVisitor {
    fun rect(floats: FloatArray, f: Int, ints: IntArray, i: Int)
    fun glyph(floats: FloatArray, f: Int, ints: IntArray, i: Int)
    fun image(floats: FloatArray, f: Int, ints: IntArray, i: Int, assetPath: String)
}

/**
 * Flat, reusable, allocation-free command buffer. All coordinates are final screen pixels in
 * draw order. The UI root clears and refills one instance every frame.
 */
class DrawList(initialCommands: Int = 256) {
    var count: Int = 0
        private set
    var floatLength: Int = 0
        private set
    var intLength: Int = 0
        private set

    @JvmField
    var kinds: ByteArray = ByteArray(initialCommands)

    @JvmField
    var floats: FloatArray = FloatArray(initialCommands * GlyphLayout.FLOATS)

    @JvmField
    var ints: IntArray = IntArray(initialCommands * 4)

    /** Largest backdrop blur radius (screen px) requested this frame. 0 means no blur pass is needed. */
    @JvmField
    var maxBackdropBlurPx: Float = 0f

    var rectCount: Int = 0
        private set
    var glyphCount: Int = 0
        private set
    var imageCount: Int = 0
        private set

    private val imagePaths = ArrayList<String>()
    private val imagePathIndices = HashMap<String, Int>()

    fun clear() {
        count = 0
        floatLength = 0
        intLength = 0
        rectCount = 0
        glyphCount = 0
        imageCount = 0
        maxBackdropBlurPx = 0f
    }

    /** Reserves a RECT record. Returns its float base; the int base is [lastIntBase]. */
    fun reserveRect(): Int {
        val fb = reserve(DrawKind.RECT, RectLayout.FLOATS, RectLayout.INTS)
        rectCount++
        return fb
    }

    fun reserveGlyph(): Int {
        val fb = reserve(DrawKind.GLYPH, GlyphLayout.FLOATS, GlyphLayout.INTS)
        glyphCount++
        return fb
    }

    fun reserveImage(assetPath: String): Int {
        require(assetPath.isNotBlank()) { "Image asset path must not be blank" }
        val fb = reserve(DrawKind.IMAGE, ImageLayout.FLOATS, ImageLayout.INTS)
        val pathIndex = imagePathIndices.getOrPut(assetPath) {
            imagePaths.add(assetPath)
            imagePaths.lastIndex
        }
        ints[lastIntBase + ImageLayout.PATH] = pathIndex
        imageCount++
        return fb
    }

    /** Int base of the record that was reserved last. */
    val lastIntBase: Int get() = intLength - lastIntStride

    private var lastIntStride = 0

    private fun reserve(kind: Int, floatStride: Int, intStride: Int): Int {
        if (count == kinds.size) kinds = kinds.copyOf(kinds.size * 2)
        if (floatLength + floatStride > floats.size) floats = floats.copyOf(maxOf(floats.size * 2, floatLength + floatStride))
        if (intLength + intStride > ints.size) ints = ints.copyOf(maxOf(ints.size * 2, intLength + intStride))
        kinds[count] = kind.toByte()
        val fb = floatLength
        floatLength += floatStride
        intLength += intStride
        lastIntStride = intStride
        count++
        return fb
    }

    fun kindAt(index: Int): Int = kinds[index].toInt()

    fun imagePath(index: Int): String = imagePaths[index]

    /** Walks the list in order. Backends batch consecutive records of the same kind. */
    fun accept(visitor: DrawListVisitor) {
        var f = 0
        var i = 0
        for (c in 0 until count) {
            when (val kind = kinds[c].toInt()) {
                DrawKind.RECT -> {
                    visitor.rect(floats, f, ints, i)
                    f += RectLayout.FLOATS
                    i += RectLayout.INTS
                }
                DrawKind.GLYPH -> {
                    visitor.glyph(floats, f, ints, i)
                    f += GlyphLayout.FLOATS
                    i += GlyphLayout.INTS
                }
                DrawKind.IMAGE -> {
                    visitor.image(floats, f, ints, i, imagePath(ints[i + ImageLayout.PATH]))
                    f += ImageLayout.FLOATS
                    i += ImageLayout.INTS
                }
                else -> error("Unknown draw command kind $kind at index $c")
            }
        }
    }
}
