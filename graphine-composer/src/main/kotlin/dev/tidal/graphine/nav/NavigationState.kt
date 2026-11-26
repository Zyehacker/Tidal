package dev.tidal.graphine.nav

data class GraphineRoute(
    val id: String,
    val title: String,
)

/** In-window page history. Plain Kotlin: no UI framework state. [version] bumps on every change. */
class GraphineNavigationState(initial: GraphineRoute) {
    private val history = ArrayList<GraphineRoute>().apply { add(initial) }
    private var position = 0

    var version: Int = 0
        private set

    /** Direction of the most recent move, used to pick the page transition direction. */
    var lastMoveForward: Boolean = true
        private set

    val current: GraphineRoute get() = history[position]
    val canGoBack: Boolean get() = position > 0
    val canGoForward: Boolean get() = position < history.size - 1

    fun navigate(route: GraphineRoute) {
        if (current.id == route.id) return
        while (history.size - 1 > position) history.removeAt(history.size - 1)
        history.add(route)
        position = history.size - 1
        lastMoveForward = true
        version++
    }

    fun back(): Boolean {
        if (!canGoBack) return false
        position -= 1
        lastMoveForward = false
        version++
        return true
    }

    fun forward(): Boolean {
        if (!canGoForward) return false
        position += 1
        lastMoveForward = true
        version++
        return true
    }

    /** Replaces the current entry without adding history or changing direction. */
    fun replace(route: GraphineRoute) {
        history[position] = route
        version++
    }

    fun clearForwardHistory() {
        while (history.size - 1 > position) history.removeAt(history.size - 1)
        version++
    }
}
