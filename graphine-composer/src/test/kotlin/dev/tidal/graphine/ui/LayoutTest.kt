package dev.tidal.graphine.ui

import dev.tidal.graphine.TestBox
import kotlin.test.Test
import kotlin.test.assertEquals

class LayoutTest {
    private fun tight(w: Float, h: Float) = Constraints.tight(w, h)

    @Test
    fun rowSharesLeftoverSpaceByWeight() {
        val row = GraphineRow()
        row.gap = 10f
        val fixed = TestBox(50f, 20f)
        val a = TestBox(0f, 10f)
        a.weight = 1f
        val b = TestBox(0f, 10f)
        b.weight = 3f
        row.add(fixed)
        row.add(a)
        row.add(b)
        row.measure(tight(300f, 40f))
        row.layout()
        // 300 - 50 - 2 gaps(20) = 230 shared 1:3
        assertEquals(57.5f, a.width, absoluteTolerance = 0.01f)
        assertEquals(172.5f, b.width, absoluteTolerance = 0.01f)
        assertEquals(0f, fixed.x)
        assertEquals(60f, a.x, absoluteTolerance = 0.01f)
    }

    @Test
    fun fillChildInRowTakesRemainingWidth() {
        val row = GraphineRow()
        val left = TestBox(40f, 10f)
        val fill = TestBox(0f, 10f)
        fill.widthSpec = SIZE_FILL
        row.add(left)
        row.add(fill)
        row.measure(tight(200f, 30f))
        assertEquals(160f, fill.width, absoluteTolerance = 0.01f)
    }

    @Test
    fun columnWrapsContentAndCentersCrossAxis() {
        val col = GraphineColumn()
        col.gap = 4f
        col.padding(5f)
        col.crossAlign = CrossAlign.Center
        val a = TestBox(20f, 10f)
        val b = TestBox(40f, 10f)
        col.add(a)
        col.add(b)
        col.measure(Constraints.loose(500f, 500f))
        col.layout()
        assertEquals(50f, col.width, absoluteTolerance = 0.01f)
        assertEquals(34f, col.height, absoluteTolerance = 0.01f)
        assertEquals(15f, a.x, absoluteTolerance = 0.01f)
        assertEquals(5f, b.x, absoluteTolerance = 0.01f)
        assertEquals(19f, b.y, absoluteTolerance = 0.01f)
    }

    @Test
    fun stretchMakesChildrenFillCrossAxis() {
        val col = GraphineColumn()
        col.widthSpec = 120f
        col.crossAlign = CrossAlign.Stretch
        val a = TestBox(20f, 10f)
        col.add(a)
        col.measure(Constraints.loose(500f, 500f))
        assertEquals(120f, a.width, absoluteTolerance = 0.01f)
    }

    @Test
    fun spaceBetweenPushesEndsApart() {
        val row = GraphineRow()
        row.mainAlign = MainAlign.SpaceBetween
        val a = TestBox(20f, 10f)
        val b = TestBox(20f, 10f)
        row.add(a)
        row.add(b)
        row.measure(tight(100f, 10f))
        row.layout()
        assertEquals(0f, a.x)
        assertEquals(80f, b.x, absoluteTolerance = 0.01f)
    }

    @Test
    fun boxAlignsChildren() {
        val box = GraphineBox()
        val c = TestBox(20f, 10f)
        c.boxAlignX = Align.End
        c.boxAlignY = Align.Center
        box.add(c)
        box.measure(tight(100f, 50f))
        box.layout()
        assertEquals(80f, c.x, absoluteTolerance = 0.01f)
        assertEquals(20f, c.y, absoluteTolerance = 0.01f)
    }

    @Test
    fun hiddenChildrenTakeNoSpace() {
        val row = GraphineRow()
        row.gap = 10f
        val a = TestBox(20f, 10f)
        val b = TestBox(20f, 10f)
        b.visible = false
        row.add(a)
        row.add(b)
        row.measure(Constraints.loose(500f, 500f))
        assertEquals(20f, row.width, absoluteTolerance = 0.01f)
    }
}
