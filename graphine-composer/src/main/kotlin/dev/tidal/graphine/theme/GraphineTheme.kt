package dev.tidal.graphine.theme

/** Text, accent and status colours. */
data class GraphineColors(
    val accent: Int,
    val accentContent: Int,
    val text: Int,
    val textMuted: Int,
    val textDisabled: Int,
    val success: Int,
    val warning: Int,
    val danger: Int,
    val scrim: Int,
)

/**
 * One glass look. Maps onto the Glisse parameters: [blurPx] (12), [rim] (1). Bend and dispersion
 * are 0 in that look and are intentionally not implemented. Corners are always plain rounded
 * rectangles; there is no pill or chamfer support by design.
 *
 * [fallbackFill] is the opaque colour used when reduced transparency is on or no backdrop exists.
 */
data class GraphineMaterial(
    val radius: Float,
    val fillTop: Int,
    val fillBottom: Int,
    val border: Int,
    val borderWidth: Float,
    val rim: Float,
    val blurPx: Float,
    val saturation: Float,
    val shadowBlur: Float,
    val shadowDy: Float,
    val shadowColor: Int,
    val fallbackFill: Int,
)

data class GraphineShapes(
    val windowRadius: Float = 14f,
    val panelRadius: Float = 10f,
    val controlRadius: Float = 7f,
    val smallRadius: Float = 4f,
)

data class GraphineSpacing(
    val xxs: Float = 2f,
    val xs: Float = 4f,
    val sm: Float = 7f,
    val md: Float = 10f,
    val lg: Float = 14f,
    val xl: Float = 18f,
)

/** Sizes in dp. */
data class GraphineTypography(
    val title: Float = 18f,
    val heading: Float = 14f,
    val body: Float = 12f,
    val caption: Float = 10f,
)

class GraphineTheme(
    val name: String,
    val dark: Boolean,
    val colors: GraphineColors,
    val window: GraphineMaterial,
    val panel: GraphineMaterial,
    val raised: GraphineMaterial,
    val control: GraphineMaterial,
    val controlHover: GraphineMaterial,
    val controlPressed: GraphineMaterial,
    val selected: GraphineMaterial,
    val flat: GraphineMaterial,
    val flatHover: GraphineMaterial,
    val shapes: GraphineShapes = GraphineShapes(),
    val spacing: GraphineSpacing = GraphineSpacing(),
    val typography: GraphineTypography = GraphineTypography(),
) {
    companion object {
        private val AccentBlue: Int = 0xFF2B52FB.toInt()
        const val GLISSE_BLUR_PX: Float = 12f
        const val GLISSE_RIM_PX: Float = 1f
        const val GLISSE_BEND: Float = 0f
        const val GLISSE_DISPERSION: Float = 0f
        const val GLISSE_PILLS_ENABLED: Boolean = false

        /** Bright frosted glass: translucent white panels over a blurred, colourful backdrop. */
        val Frost: GraphineTheme = buildFrost(AccentBlue)

        /** Dark obsidian glass for the dark theme option. */
        val Obsidian: GraphineTheme = buildObsidian(AccentBlue)

        fun frost(accent: Int): GraphineTheme = buildFrost(accent)
        fun obsidian(accent: Int): GraphineTheme = buildObsidian(accent)

        private fun m(
            radius: Float, top: Int, bottom: Int, border: Int, borderW: Float, rim: Float, blur: Float,
            sat: Float, shadowBlur: Float, shadowDy: Float, shadowColor: Int, fallback: Int,
        ): GraphineMaterial = GraphineMaterial(
            radius, top, bottom, border, borderW, rim, blur, sat, shadowBlur, shadowDy, shadowColor, fallback,
        )

        private fun buildFrost(accent: Int): GraphineTheme {
            val shapes = GraphineShapes(windowRadius = 20f, panelRadius = 14f, controlRadius = 12f, smallRadius = 10f)
            val shadow = Colors.argb(77, 10, 20, 51)
            val soft = Colors.argb(36, 0, 0, 0)
            val fb = Colors.argb(255, 62, 70, 92)
            val fbHi = Colors.argb(255, 78, 87, 112)
            val clear = Colors.white(0f)
            return GraphineTheme(
                name = "Frost",
                dark = false,
                colors = GraphineColors(
                    accent = accent,
                    accentContent = Colors.white(1f),
                    text = Colors.white(0.97f),
                    textMuted = Colors.white(0.68f),
                    textDisabled = Colors.white(0.38f),
                    success = Colors.argb(255, 72, 185, 135),
                    warning = Colors.argb(255, 224, 168, 79),
                    danger = Colors.argb(255, 227, 107, 114),
                    scrim = Colors.black(0.28f),
                ),
                window = m(shapes.windowRadius, Colors.white(0.22f), Colors.white(0.13f), Colors.white(0.38f), 1f, 1f, 12f, 1.1f, 28f, 10f, shadow, fb),
                panel = m(shapes.panelRadius, Colors.white(0.16f), Colors.white(0.10f), Colors.white(0.26f), 1f, 0.8f, 12f, 1.05f, 0f, 0f, shadow, fb),
                raised = m(shapes.panelRadius, Colors.white(0.20f), Colors.white(0.12f), Colors.white(0.26f), 1f, 0.8f, 12f, 1.05f, 0f, 0f, shadow, fbHi),
                control = m(shapes.controlRadius, Colors.white(0.24f), Colors.white(0.14f), Colors.white(0.34f), 1f, 1f, 12f, 1.05f, 10f, 3f, soft, fbHi),
                controlHover = m(shapes.controlRadius, Colors.white(0.32f), Colors.white(0.20f), Colors.white(0.46f), 1f, 1f, 12f, 1.05f, 12f, 4f, soft, fbHi),
                controlPressed = m(shapes.controlRadius, Colors.white(0.16f), Colors.white(0.10f), Colors.white(0.30f), 1f, 0.6f, 12f, 1.05f, 0f, 0f, soft, fb),
                selected = m(shapes.controlRadius, Colors.white(0.28f), Colors.white(0.18f), Colors.white(0.34f), 1f, 1f, 8f, 1.05f, 0f, 0f, soft, fbHi),
                flat = m(shapes.controlRadius, clear, clear, clear, 0f, 0f, 0f, 1f, 0f, 0f, soft, clear),
                flatHover = m(shapes.controlRadius, Colors.white(0.12f), Colors.white(0.12f), clear, 0f, 0f, 0f, 1f, 0f, 0f, soft, fb),
            )
        }

        private fun buildObsidian(accent: Int): GraphineTheme {
            val shapes = GraphineShapes(windowRadius = 20f, panelRadius = 14f, controlRadius = 12f, smallRadius = 10f)
            val shadow = Colors.black(0.45f)
            val soft = Colors.black(0.30f)
            val base = Colors.argb(255, 27, 29, 34)
            val raised = Colors.argb(255, 34, 36, 42)
            val clear = Colors.white(0f)
            val tint = Colors.argb(217, 27, 29, 34)
            val tintHi = Colors.argb(230, 34, 36, 42)
            return GraphineTheme(
                name = "Obsidian",
                dark = true,
                colors = GraphineColors(
                    accent = accent,
                    accentContent = Colors.white(1f),
                    text = Colors.argb(255, 242, 243, 245),
                    textMuted = Colors.argb(255, 165, 169, 178),
                    textDisabled = Colors.argb(255, 104, 108, 118),
                    success = Colors.argb(255, 72, 185, 135),
                    warning = Colors.argb(255, 224, 168, 79),
                    danger = Colors.argb(255, 227, 107, 114),
                    scrim = Colors.black(0.45f),
                ),
                window = m(shapes.windowRadius, tint, Colors.argb(200, 24, 26, 31), Colors.white(0.12f), 1f, 0.5f, 12f, 1.05f, 28f, 10f, shadow, base),
                panel = m(shapes.panelRadius, tint, tint, Colors.white(0.08f), 1f, 0.3f, 12f, 1.0f, 0f, 0f, shadow, base),
                raised = m(shapes.panelRadius, tintHi, tintHi, Colors.white(0.09f), 1f, 0.3f, 12f, 1.0f, 0f, 0f, shadow, raised),
                control = m(shapes.controlRadius, tintHi, tintHi, Colors.white(0.12f), 1f, 0.4f, 12f, 1.0f, 8f, 2f, soft, raised),
                controlHover = m(shapes.controlRadius, Colors.argb(240, 44, 47, 54), Colors.argb(240, 44, 47, 54), Colors.white(0.18f), 1f, 0.5f, 12f, 1.0f, 10f, 3f, soft, raised),
                controlPressed = m(shapes.controlRadius, Colors.argb(240, 30, 32, 38), Colors.argb(240, 30, 32, 38), Colors.white(0.10f), 1f, 0.2f, 12f, 1.0f, 0f, 0f, soft, base),
                selected = m(shapes.controlRadius, Colors.withAlpha(accent, 0.20f), Colors.withAlpha(accent, 0.14f), Colors.white(0.10f), 1f, 0.4f, 8f, 1.0f, 0f, 0f, soft, raised),
                flat = m(shapes.controlRadius, Colors.withAlpha(raised, 0f), Colors.withAlpha(raised, 0f), clear, 0f, 0f, 0f, 1f, 0f, 0f, soft, clear),
                flatHover = m(shapes.controlRadius, Colors.withAlpha(raised, 0.82f), Colors.withAlpha(raised, 0.82f), clear, 0f, 0f, 0f, 1f, 0f, 0f, soft, raised),
            )
        }
    }
}
