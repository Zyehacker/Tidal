package dev.tidal.graphine.core

/** Runtime presentation policy. Tidal persists the user's preferences; this is only the live copy. */
data class GraphineConfiguration(
    val uiScale: Float = 1f,
    val reduceMotion: Boolean = false,
    val reduceTransparency: Boolean = false,
    val motionDurationScale: Float = 1f,
    val pageTransitionsEnabled: Boolean = true,
    val windowAnimationsEnabled: Boolean = true,
    val windowAnimationDurationMillis: Int = 220,
    val blurQuality: BlurQuality = BlurQuality.Balanced,
) {
    init {
        require(uiScale in 0.75f..1.35f) { "uiScale must be between 0.75 and 1.35" }
        require(motionDurationScale in 0f..2f) { "motionDurationScale must be between 0 and 2" }
        require(windowAnimationDurationMillis in 80..500) { "window animation duration must be between 80 and 500ms" }
    }
}

enum class BlurQuality { Performance, Balanced, Quality }
