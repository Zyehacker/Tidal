package dev.tidal.graphine.ui

import dev.tidal.graphine.core.Graphine
import dev.tidal.graphine.installTestGlyphs
import dev.tidal.graphine.nav.GraphineNavigationState
import dev.tidal.graphine.nav.GraphineRoute
import dev.tidal.graphine.resetGraphine
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WidgetsTest {
    private val frame = 16_666_667L

    @BeforeTest
    fun setUp() = installTestGlyphs()

    @AfterTest
    fun tearDown() = resetGraphine()

    private fun runFrames(root: UiRoot, count: Int, start: Long = 0L): Long {
        var now = start
        repeat(count) {
            root.frame(now)
            now += frame
        }
        return now
    }

    @Test
    fun buttonClickFiresOnReleaseOverTheSameNode() {
        var clicks = 0
        val button = GraphineButton("Hi", onClickListener = { clicks++ })
        val window = GraphineWindowFrame()
        button.boxAlignX = Align.Center
        button.boxAlignY = Align.Center
        window.add(button)
        val root = UiRoot(window)
        root.setViewport(1000, 700, 1f)
        root.setVisible(true)
        runFrames(root, 3)
        assertTrue(root.pointerDown(500f, 350f, 0))
        assertTrue(root.pointerUp(500f, 350f, 0))
        assertEquals(1, clicks)

        // press on button, release elsewhere: no click
        root.pointerDown(500f, 350f, 0)
        root.pointerUp(130f, 130f, 0)
        assertEquals(1, clicks)
    }

    @Test
    fun disabledButtonDoesNotClick() {
        var clicks = 0
        val button = GraphineButton("Hi", onClickListener = { clicks++ })
        button.enabled = false
        val window = GraphineWindowFrame()
        button.boxAlignX = Align.Center
        button.boxAlignY = Align.Center
        window.add(button)
        val root = UiRoot(window)
        root.setViewport(1000, 700, 1f)
        root.setVisible(true)
        runFrames(root, 3)
        root.pointerDown(500f, 350f, 0)
        root.pointerUp(500f, 350f, 0)
        assertEquals(0, clicks)
    }

    @Test
    fun hiddenRootIgnoresInputAndDrawsNothing() {
        val window = GraphineWindowFrame()
        val root = UiRoot(window)
        root.setViewport(1000, 700, 1f)
        val list = root.frame(0L)
        assertEquals(0, list.count)
        assertFalse(root.pointerDown(500f, 350f, 0))
    }

    @Test
    fun windowOpenAndCloseSettle() {
        val window = GraphineWindowFrame()
        val root = UiRoot(window)
        root.setViewport(1000, 700, 1f)
        root.setVisible(true)
        var now = runFrames(root, 60)
        assertTrue(root.list.count > 0)
        root.setVisible(false)
        now = runFrames(root, 90, now)
        assertTrue(root.isHidden)
    }

    @Test
    fun windowShrinksToFitSmallViewport() {
        val window = GraphineWindowFrame()
        val root = UiRoot(window)
        root.setViewport(500, 300, 1f)
        root.setVisible(true)
        runFrames(root, 2)
        assertTrue(window.width <= 476f)
        assertTrue(window.height <= 276f)
    }

    @Test
    fun switchTogglesAndNotifies() {
        var state = false
        val sw = GraphineSwitch(false) { state = it }
        sw.measure(Constraints.loose(100f, 100f))
        sw.onClick()
        assertTrue(sw.checked)
        assertTrue(state)
        sw.onClick()
        assertFalse(sw.checked)
    }

    @Test
    fun textFieldEditsByUnicodeCodePointAndNotifies() {
        val changes = ArrayList<String>()
        val field = GraphineTextField("a", maxLength = 2, onChange = changes::add)
        field.onFocusChanged(true)
        assertTrue(field.onCharTyped(0x1F642))
        assertEquals("a\uD83D\uDE42", field.text)
        assertTrue(field.onCharTyped('b'.code))

        assertTrue(field.onKeyDown(263, 0))
        assertTrue(field.onKeyDown(259, 0))
        assertEquals("\uD83D\uDE42", field.text)
        assertTrue(field.onKeyDown(261, 0))
        assertEquals("", field.text)
        assertEquals(listOf("a\uD83D\uDE42", "\uD83D\uDE42", ""), changes)
    }

    @Test
    fun textFieldPlacesCaretAtPointerPosition() {
        val field = GraphineTextField("abcd")
        field.measure(Constraints.loose(300f, 100f))
        field.onFocusChanged(true)
        field.onDrag(15.5f, 10f)
        assertTrue(field.onCharTyped('X'.code))
        assertEquals("aXbcd", field.text)
    }

    @Test
    fun sliderMapsDragPositionToValueWithStep() {
        var last = -1f
        val slider = GraphineSlider(0f, 100f, 0f, 10f) { last = it }
        slider.widthSpec = 114f
        slider.measure(Constraints.loose(500f, 500f))
        slider.onPressChanged(true)
        slider.onDrag(7f + 50f, 10f) // t = 50/100 = 0.5 -> 50
        assertEquals(50f, last, absoluteTolerance = 0.001f)
        slider.onDrag(7f + 53f, 10f) // 53 -> snaps to 50
        assertEquals(50f, slider.value, absoluteTolerance = 0.001f)
        slider.onDrag(500f, 10f)
        assertEquals(100f, slider.value, absoluteTolerance = 0.001f)
        slider.onPressChanged(false)
    }

    @Test
    fun scrollColumnClampsAndMovesContent() {
        val column = GraphineColumn()
        column.widthSpec = SIZE_FILL
        repeat(10) { column.add(TestBoxFixed(100f, 50f)) }
        val scroll = GraphineScrollColumn(column)
        scroll.heightSpec = 200f
        scroll.widthSpec = 100f
        scroll.measure(Constraints.loose(300f, 600f))
        scroll.layout()
        assertEquals(500f, column.height, absoluteTolerance = 0.01f)
        // detached nodes snap springs, so offsets are immediate here
        assertTrue(scroll.onScroll(0f, -1f)) // one wheel notch down
        assertEquals(-44f, scroll.contentOffsetY(), absoluteTolerance = 0.01f)
        repeat(50) { scroll.onScroll(0f, -1f) }
        assertEquals(-300f, scroll.contentOffsetY(), absoluteTolerance = 0.01f) // 500 content - 200 viewport
        repeat(60) { scroll.onScroll(0f, 1f) }
        assertEquals(0f, scroll.contentOffsetY(), absoluteTolerance = 0.01f)
    }

    @Test
    fun scrollColumnWithShortContentDoesNotConsumeWheel() {
        val column = GraphineColumn()
        column.add(TestBoxFixed(100f, 20f))
        val scroll = GraphineScrollColumn(column)
        scroll.heightSpec = 200f
        scroll.measure(Constraints.loose(300f, 600f))
        assertFalse(scroll.onScroll(0f, -1f))
    }

    @Test
    fun pageHostTransitionsThenDropsOutgoingPage() {
        val nav = GraphineNavigationState(GraphineRoute("a", "A"))
        val host = GraphinePageHost(nav) { route -> TestBoxFixed(10f, 10f).also { it.widthSpec = SIZE_FILL; it.heightSpec = SIZE_FILL; it.tag = route.id } }
        host.widthSpec = SIZE_FILL
        host.heightSpec = SIZE_FILL
        val window = GraphineWindowFrame()
        window.add(host)
        host.widthSpec = SIZE_FILL
        val root = UiRoot(window)
        root.setViewport(1000, 700, 1f)
        root.setVisible(true)
        var now = runFrames(root, 5)
        assertEquals(1, host.childCount())

        nav.navigate(GraphineRoute("b", "B"))
        now = runFrames(root, 1, now)
        assertEquals(2, host.childCount(), "outgoing page stays during the transition")

        now = runFrames(root, 90, now)
        assertEquals(1, host.childCount())
        assertEquals("b", (host.childAt(0) as TestBoxFixed).tag)
    }

    @Test
    fun pageHostSwitchesInstantlyWhenTransitionsAreOff() {
        Graphine.updateConfiguration { it.copy(pageTransitionsEnabled = false) }
        val nav = GraphineNavigationState(GraphineRoute("a", "A"))
        val host = GraphinePageHost(nav) { TestBoxFixed(10f, 10f) }
        val root = UiRoot(host)
        root.setViewport(1000, 700, 1f)
        root.setVisible(true)
        runFrames(root, 2)
        nav.navigate(GraphineRoute("b", "B"))
        runFrames(root, 1, 100L)
        assertEquals(1, host.childCount())
    }
}

/** Fixed-size leaf with a tag for identifying pages. */
class TestBoxFixed(private val w: Float, private val h: Float) : GraphineNode() {
    var tag: String = ""

    override fun measure(c: Constraints) {
        width = resolveWidth(c, w)
        height = resolveHeight(c, h)
    }

    override fun draw(ctx: dev.tidal.graphine.draw.DrawContext) {}
}
