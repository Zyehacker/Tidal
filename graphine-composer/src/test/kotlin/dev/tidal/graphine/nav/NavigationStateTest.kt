package dev.tidal.graphine.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NavigationStateTest {
    private fun r(id: String) = GraphineRoute(id, id)

    @Test
    fun backForwardAndTruncation() {
        val nav = GraphineNavigationState(r("home"))
        nav.navigate(r("a"))
        nav.navigate(r("b"))
        assertTrue(nav.canGoBack)
        assertFalse(nav.canGoForward)
        assertTrue(nav.back())
        assertEquals("a", nav.current.id)
        assertFalse(nav.lastMoveForward)
        assertTrue(nav.canGoForward)
        nav.navigate(r("c"))
        assertFalse(nav.canGoForward)
        assertTrue(nav.lastMoveForward)
        assertEquals("c", nav.current.id)
    }

    @Test
    fun navigatingToCurrentRouteDoesNothing() {
        val nav = GraphineNavigationState(r("home"))
        val v = nav.version
        nav.navigate(r("home"))
        assertEquals(v, nav.version)
        assertFalse(nav.back())
    }
}
