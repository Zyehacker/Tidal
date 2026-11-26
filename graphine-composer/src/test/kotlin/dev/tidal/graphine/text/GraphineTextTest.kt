package dev.tidal.graphine.text

import dev.tidal.graphine.draw.DrawContext
import dev.tidal.graphine.draw.DrawList
import dev.tidal.graphine.installTestGlyphs
import dev.tidal.graphine.resetGraphine
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GraphineTextTest {
    @BeforeTest
    fun setUp() = installTestGlyphs()

    @AfterTest
    fun tearDown() = resetGraphine()

    @Test
    fun measuresWithAdvance() {
        assertEquals(20f, GraphineText.measure("abcd", 10f), absoluteTolerance = 0.001f)
        assertEquals(12f, GraphineText.lineHeight(10f), absoluteTolerance = 0.001f)
    }

    @Test
    fun ellipsizeFitsAndKeepsShortText() {
        assertEquals("abcd", GraphineText.ellipsize("abcd", 10f, 20f))
        val e = GraphineText.ellipsize("abcdefgh", 10f, 20f)
        assertTrue(e.endsWith("\u2026"))
        assertTrue(GraphineText.measure(e, 10f) <= 20.001f)
    }

    @Test
    fun wrapsOnWordsAndTruncatesLastLine() {
        val lines = GraphineText.wrap("aaa bbb ccc ddd", 10f, 20f, 10)
        assertEquals(listOf("aaa", "bbb", "ccc", "ddd"), lines.map { it.trim() })
        val limited = GraphineText.wrap("aaa bbb ccc ddd", 10f, 20f, 2)
        assertEquals(2, limited.size)
        assertTrue(limited.last().endsWith("\u2026"))
        assertTrue(GraphineText.measure(limited.last(), 10f) <= 20.001f)
    }

    @Test
    fun longWordIsBrokenByCodePoint() {
        val lines = GraphineText.wrap("abcdefghij", 10f, 20f, 10)
        assertTrue(lines.size >= 3)
        for (l in lines) assertTrue(GraphineText.measure(l, 10f) <= 20.001f)
    }

    @Test
    fun drawEmitsOneGlyphPerVisibleCharacter() {
        val list = DrawList(4)
        val ctx = DrawContext(list)
        ctx.begin(1f)
        GraphineText.draw(ctx, "ab c", 0f, 0f, 10f, 0xFFFFFFFF.toInt())
        assertEquals(3, list.glyphCount)
    }
}
