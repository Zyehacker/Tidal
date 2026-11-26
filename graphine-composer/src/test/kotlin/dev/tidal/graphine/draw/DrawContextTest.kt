package dev.tidal.graphine.draw

import dev.tidal.graphine.core.Graphine
import dev.tidal.graphine.resetGraphine
import dev.tidal.graphine.theme.GraphineTheme
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DrawContextTest {
    @AfterTest
    fun tearDown() = resetGraphine()

    @Test
    fun translateAndScaleProduceScreenPixels() {
        val list = DrawList(4)
        val ctx = DrawContext(list)
        ctx.begin(2f)
        ctx.push()
        ctx.translate(10f, 5f)
        ctx.fillRoundRect(0f, 0f, 20f, 10f, 4f, 0x11223344)
        ctx.pop()
        val f = list.floats
        assertEquals(20f, f[RectLayout.X])
        assertEquals(10f, f[RectLayout.Y])
        assertEquals(40f, f[RectLayout.W])
        assertEquals(20f, f[RectLayout.H])
        assertEquals(8f, f[RectLayout.R_TL])
        assertEquals(0x11223344, list.ints[RectLayout.FILL_A])
    }

    @Test
    fun scaleAboutKeepsPivotFixed() {
        val list = DrawList(4)
        val ctx = DrawContext(list)
        ctx.begin(1f)
        ctx.snapPixels = false
        ctx.push()
        ctx.scaleAbout(50f, 50f, 0.5f)
        ctx.fillRoundRect(40f, 40f, 20f, 20f, 0f, 0xFF000000.toInt())
        ctx.pop()
        // rect centre (50,50) must stay at (50,50); size halves
        val f = list.floats
        assertEquals(45f, f[RectLayout.X], absoluteTolerance = 0.001f)
        assertEquals(10f, f[RectLayout.W], absoluteTolerance = 0.001f)
    }

    @Test
    fun alphaAndClipStackRestoreOnPop() {
        val list = DrawList(8)
        val ctx = DrawContext(list)
        ctx.begin(1f)
        ctx.push()
        ctx.multiplyAlpha(0.5f)
        ctx.clipRoundRect(0f, 0f, 100f, 100f, 8f)
        ctx.fillRoundRect(0f, 0f, 10f, 10f, 0f, 1)
        ctx.pop()
        ctx.fillRoundRect(0f, 0f, 10f, 10f, 0f, 1)
        val rec = RectLayout.FLOATS
        assertEquals(0.5f, list.floats[RectLayout.ALPHA])
        assertEquals(100f, list.floats[RectLayout.CLIP_W])
        assertEquals(1f, list.floats[rec + RectLayout.ALPHA])
        assertEquals(0f, list.floats[rec + RectLayout.CLIP_W])
    }

    @Test
    fun nestedClipsIntersect() {
        val list = DrawList(4)
        val ctx = DrawContext(list)
        ctx.begin(1f)
        ctx.clipRoundRect(0f, 0f, 100f, 100f, 10f)
        ctx.clipRoundRect(50f, 50f, 100f, 100f, 0f)
        ctx.fillRoundRect(0f, 0f, 10f, 10f, 0f, 1)
        assertEquals(50f, list.floats[RectLayout.CLIP_X])
        assertEquals(50f, list.floats[RectLayout.CLIP_W])
    }

    @Test
    fun listGrowsPastInitialCapacity() {
        val list = DrawList(2)
        val ctx = DrawContext(list)
        ctx.begin(1f)
        repeat(500) { ctx.fillRoundRect(it.toFloat(), 0f, 5f, 5f, 1f, 1) }
        assertEquals(500, list.count)
        assertEquals(500, list.rectCount)
        assertEquals(499f, list.floats[499 * RectLayout.FLOATS + RectLayout.X])
        ctx.begin(1f)
        assertEquals(0, list.count)
    }

    @Test
    fun glassRequestsBackdropAndReducedTransparencyRemovesIt() {
        val list = DrawList(4)
        val ctx = DrawContext(list)
        ctx.begin(2f)
        ctx.material(GraphineTheme.Frost.window, 0f, 0f, 100f, 100f)
        assertEquals(24f, list.floats[RectLayout.BACKDROP_BLUR], absoluteTolerance = 0.001f)
        assertEquals(24f, list.maxBackdropBlurPx, absoluteTolerance = 0.001f)

        Graphine.updateConfiguration { it.copy(reduceTransparency = true) }
        ctx.begin(2f)
        ctx.material(GraphineTheme.Frost.window, 0f, 0f, 100f, 100f)
        assertEquals(0f, list.floats[RectLayout.BACKDROP_BLUR])
        assertEquals(0f, list.maxBackdropBlurPx)
        assertTrue(list.ints[RectLayout.FILL_A] ushr 24 == 0xFF)
    }

    @Test
    fun emptyRectsAreSkipped() {
        val list = DrawList(4)
        val ctx = DrawContext(list)
        ctx.begin(1f)
        ctx.fillRoundRect(0f, 0f, 0f, 10f, 0f, 1)
        assertEquals(0, list.count)
    }

    @Test
    fun svgImageKeepsPathTransformAlphaAndClip() {
        val list = DrawList(2)
        val ctx = DrawContext(list)
        ctx.begin(2f)
        ctx.translate(3f, 4f)
        ctx.multiplyAlpha(0.5f)
        ctx.clipRoundRect(1f, 2f, 20f, 10f, 4f)
        ctx.image("tidal/ui/search", 2f, 3f, 8f, 6f, 0x80A0B0C0.toInt())

        assertEquals(1, list.imageCount)
        assertEquals(2, list.kindAt(0))
        assertEquals("tidal/ui/search", list.imagePath(list.ints[ImageLayout.PATH]))
        assertEquals(10f, list.floats[ImageLayout.X])
        assertEquals(14f, list.floats[ImageLayout.Y])
        assertEquals(16f, list.floats[ImageLayout.W])
        assertEquals(12f, list.floats[ImageLayout.H])
        assertEquals(0.5f, list.floats[ImageLayout.ALPHA])
        assertEquals(8f, list.floats[ImageLayout.CLIP_X])
        assertEquals(12f, list.floats[ImageLayout.CLIP_Y])
        assertEquals(40f, list.floats[ImageLayout.CLIP_W])
        assertEquals(20f, list.floats[ImageLayout.CLIP_H])
        assertEquals(0x80A0B0C0.toInt(), list.ints[ImageLayout.COLOR])

        var visitedPath: String? = null
        list.accept(object : DrawListVisitor {
            override fun rect(floats: FloatArray, f: Int, ints: IntArray, i: Int) = Unit
            override fun glyph(floats: FloatArray, f: Int, ints: IntArray, i: Int) = Unit
            override fun image(
                floats: FloatArray,
                f: Int,
                ints: IntArray,
                i: Int,
                assetPath: String,
            ) {
                visitedPath = assetPath
            }
        })
        assertEquals("tidal/ui/search", visitedPath)
    }
}
