package dev.tidal.graphine.theme

/**
 * Colours are packed ARGB Ints (straight alpha). Note: Kotlin hex literals with alpha >= 0x80
 * are Longs, so write them as `0xFF2B52FB.toInt()` or use [argb].
 */
object Colors {
    fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    fun alphaOf(c: Int): Int = (c ushr 24) and 0xFF
    fun redOf(c: Int): Int = (c ushr 16) and 0xFF
    fun greenOf(c: Int): Int = (c ushr 8) and 0xFF
    fun blueOf(c: Int): Int = c and 0xFF

    /** Keeps RGB, replaces alpha with a 0..1 fraction. */
    fun withAlpha(c: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        return (a shl 24) or (c and 0x00FFFFFF)
    }

    /** Multiplies the existing alpha by [factor] (0..1). */
    fun mulAlpha(c: Int, factor: Float): Int = withAlpha(c, alphaOf(c) / 255f * factor)

    fun white(alpha: Float): Int = withAlpha(0x00FFFFFF, alpha)
    fun black(alpha: Float): Int = withAlpha(0x00000000, alpha)

    /**
     * Channel-wise straight-alpha lerp. When fading to/from transparent, keep the RGB of the
     * visible colour on the transparent side (use [withAlpha]) to avoid dark fringes.
     */
    fun lerp(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        if (k <= 0f) return a
        if (k >= 1f) return b
        val aa = alphaOf(a) + (alphaOf(b) - alphaOf(a)) * k
        val rr = redOf(a) + (redOf(b) - redOf(a)) * k
        val gg = greenOf(a) + (greenOf(b) - greenOf(a)) * k
        val bb = blueOf(a) + (blueOf(b) - blueOf(a)) * k
        return argb((aa + 0.5f).toInt(), (rr + 0.5f).toInt(), (gg + 0.5f).toInt(), (bb + 0.5f).toInt())
    }
}
