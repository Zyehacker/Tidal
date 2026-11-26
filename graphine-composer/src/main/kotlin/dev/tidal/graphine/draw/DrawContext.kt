package dev.tidal.graphine.draw

import dev.tidal.graphine.core.BlurQuality
import dev.tidal.graphine.core.Graphine
import dev.tidal.graphine.theme.Colors
import dev.tidal.graphine.theme.GraphineMaterial
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Mutable paint for one RECT. Reused by [DrawContext] so drawing allocates nothing per frame. */
class RectPaint {
    @JvmField var radiusTl = 0f
    @JvmField var radiusTr = 0f
    @JvmField var radiusBr = 0f
    @JvmField var radiusBl = 0f
    @JvmField var fillA = 0
    @JvmField var fillB = 0
    @JvmField var gradX = 0f
    @JvmField var gradY = 1f
    @JvmField var border = 0
    @JvmField var borderWidth = 0f
    @JvmField var shadowColor = 0
    @JvmField var shadowBlur = 0f
    @JvmField var shadowDx = 0f
    @JvmField var shadowDy = 0f
    @JvmField var rim = 0f
    @JvmField var backdropBlur = 0f
    @JvmField var saturation = 1f

    fun radius(r: Float) {
        radiusTl = r
        radiusTr = r
        radiusBr = r
        radiusBl = r
    }

    fun reset() {
        radius(0f)
        fillA = 0
        fillB = 0
        gradX = 0f
        gradY = 1f
        border = 0
        borderWidth = 0f
        shadowColor = 0
        shadowBlur = 0f
        shadowDx = 0f
        shadowDy = 0f
        rim = 0f
        backdropBlur = 0f
        saturation = 1f
    }
}

private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * Transform, alpha and rounded-clip stack that turns widget-space (dp) drawing into final
 * screen-pixel [DrawList] records. screen = local * scale + translation. Clips are evaluated in the
 * shader (rounded), never with GL scissor.
 *
 * Nested clips intersect their bounds; the radius of the innermost clip is kept, which is exact for
 * the common case (a scroll viewport inside a rounded window).
 */
class DrawContext(val list: DrawList) {
    val paint = RectPaint()

    var scale = 1f
        private set
    private var tx = 0f
    private var ty = 0f
    private var alpha = 1f
    private var hasClip = false
    private var clipX = 0f
    private var clipY = 0f
    private var clipW = 0f
    private var clipH = 0f
    private var clipR = 0f

    /** Pixel snapping of rect edges keeps 1 px borders crisp. Turn off while a layer is animating. */
    var snapPixels = true

    private var depth = 0
    private val sScale = FloatArray(MAX_DEPTH)
    private val sTx = FloatArray(MAX_DEPTH)
    private val sTy = FloatArray(MAX_DEPTH)
    private val sAlpha = FloatArray(MAX_DEPTH)
    private val sClip = FloatArray(MAX_DEPTH * 5)
    private val sHasClip = BooleanArray(MAX_DEPTH)
    private val sSnap = BooleanArray(MAX_DEPTH)

    fun begin(density: Float) {
        list.clear()
        depth = 0
        scale = density
        tx = 0f
        ty = 0f
        alpha = 1f
        hasClip = false
        snapPixels = true
    }

    fun push() {
        check(depth < MAX_DEPTH) { "DrawContext stack overflow" }
        sScale[depth] = scale
        sTx[depth] = tx
        sTy[depth] = ty
        sAlpha[depth] = alpha
        sHasClip[depth] = hasClip
        sClip[depth * 5] = clipX
        sClip[depth * 5 + 1] = clipY
        sClip[depth * 5 + 2] = clipW
        sClip[depth * 5 + 3] = clipH
        sClip[depth * 5 + 4] = clipR
        sSnap[depth] = snapPixels
        depth++
    }

    fun pop() {
        check(depth > 0) { "DrawContext stack underflow" }
        depth--
        scale = sScale[depth]
        tx = sTx[depth]
        ty = sTy[depth]
        alpha = sAlpha[depth]
        hasClip = sHasClip[depth]
        clipX = sClip[depth * 5]
        clipY = sClip[depth * 5 + 1]
        clipW = sClip[depth * 5 + 2]
        clipH = sClip[depth * 5 + 3]
        clipR = sClip[depth * 5 + 4]
        snapPixels = sSnap[depth]
    }

    /** Moves the origin by (dx, dy) in the current local units. */
    fun translate(dx: Float, dy: Float) {
        tx += dx * scale
        ty += dy * scale
    }

    /** Uniform scale about a pivot given in current local coordinates. */
    fun scaleAbout(px: Float, py: Float, k: Float) {
        tx += px * (1f - k) * scale
        ty += py * (1f - k) * scale
        scale *= k
    }

    fun multiplyAlpha(a: Float) {
        alpha *= a.coerceIn(0f, 1f)
    }

    /** Rounded clip in current local units, intersected with any existing clip. */
    fun clipRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float) {
        val nx = x * scale + tx
        val ny = y * scale + ty
        val nw = w * scale
        val nh = h * scale
        val nr = radius * scale
        if (!hasClip) {
            hasClip = true
            clipX = nx
            clipY = ny
            clipW = max(nw, 0.001f)
            clipH = max(nh, 0.001f)
            clipR = nr
            return
        }
        val x0 = max(clipX, nx)
        val y0 = max(clipY, ny)
        val x1 = min(clipX + clipW, nx + nw)
        val y1 = min(clipY + clipH, ny + nh)
        clipX = x0
        clipY = y0
        clipW = max(x1 - x0, 0.001f)
        clipH = max(y1 - y0, 0.001f)
        clipR = nr
    }

    /** Draws a rectangle using [paint] (all lengths in current local units). */
    fun rect(x: Float, y: Float, w: Float, h: Float) {
        var sx = x * scale + tx
        var sy = y * scale + ty
        var sw = w * scale
        var sh = h * scale
        if (snapPixels) {
            val x0 = sx.roundToInt().toFloat()
            val y0 = sy.roundToInt().toFloat()
            val x1 = (sx + sw).roundToInt().toFloat()
            val y1 = (sy + sh).roundToInt().toFloat()
            sx = x0
            sy = y0
            sw = x1 - x0
            sh = y1 - y0
        }
        if (sw <= 0f || sh <= 0f) return
        val p = paint
        val fb = list.reserveRect()
        val ib = list.lastIntBase
        val f = list.floats
        f[fb + RectLayout.X] = sx
        f[fb + RectLayout.Y] = sy
        f[fb + RectLayout.W] = sw
        f[fb + RectLayout.H] = sh
        f[fb + RectLayout.R_TL] = p.radiusTl * scale
        f[fb + RectLayout.R_TR] = p.radiusTr * scale
        f[fb + RectLayout.R_BR] = p.radiusBr * scale
        f[fb + RectLayout.R_BL] = p.radiusBl * scale
        f[fb + RectLayout.BORDER_W] = p.borderWidth * scale
        f[fb + RectLayout.SHADOW_BLUR] = p.shadowBlur * scale
        f[fb + RectLayout.RIM] = p.rim
        f[fb + RectLayout.ALPHA] = alpha
        f[fb + RectLayout.SHADOW_DX] = p.shadowDx * scale
        f[fb + RectLayout.SHADOW_DY] = p.shadowDy * scale
        val blurPx = p.backdropBlur * scale
        f[fb + RectLayout.BACKDROP_BLUR] = blurPx
        f[fb + RectLayout.SATURATION] = p.saturation
        f[fb + RectLayout.GRAD_X] = p.gradX
        f[fb + RectLayout.GRAD_Y] = p.gradY
        f[fb + RectLayout.CLIP_RADIUS] = clipR
        f[fb + 19] = 0f
        if (hasClip) {
            f[fb + RectLayout.CLIP_X] = clipX
            f[fb + RectLayout.CLIP_Y] = clipY
            f[fb + RectLayout.CLIP_W] = clipW
            f[fb + RectLayout.CLIP_H] = clipH
        } else {
            f[fb + RectLayout.CLIP_X] = 0f
            f[fb + RectLayout.CLIP_Y] = 0f
            f[fb + RectLayout.CLIP_W] = 0f
            f[fb + RectLayout.CLIP_H] = 0f
        }
        val iv = list.ints
        iv[ib + RectLayout.FILL_A] = p.fillA
        iv[ib + RectLayout.FILL_B] = p.fillB
        iv[ib + RectLayout.BORDER] = p.border
        iv[ib + RectLayout.SHADOW] = p.shadowColor
        if (blurPx > list.maxBackdropBlurPx) list.maxBackdropBlurPx = blurPx
    }

    /** Solid rounded rectangle. */
    fun fillRoundRect(x: Float, y: Float, w: Float, h: Float, radius: Float, color: Int) {
        paint.reset()
        paint.radius(radius)
        paint.fillA = color
        paint.fillB = color
        rect(x, y, w, h)
    }

    /** Draws a theme material. Honors reduced transparency and blur quality. */
    fun material(m: GraphineMaterial, x: Float, y: Float, w: Float, h: Float) {
        materialMix(m, m, 0f, x, y, w, h)
    }

    /** Draws the blend of two materials without allocating (hover, press and selection transitions). */
    fun materialMix(a: GraphineMaterial, b: GraphineMaterial, t: Float, x: Float, y: Float, w: Float, h: Float) {
        val k = t.coerceIn(0f, 1f)
        val cfg = Graphine.configuration()
        val p = paint
        p.reset()
        p.radius(lerpF(a.radius, b.radius, k))
        val blur = lerpF(a.blurPx, b.blurPx, k)
        val borderColor = Colors.lerp(a.border, b.border, k)
        if (cfg.reduceTransparency && blur > 0f) {
            val fill = Colors.lerp(a.fallbackFill, b.fallbackFill, k)
            p.fillA = fill
            p.fillB = fill
            p.backdropBlur = 0f
            p.border = Colors.mulAlpha(borderColor, 0.55f)
        } else {
            p.fillA = Colors.lerp(a.fillTop, b.fillTop, k)
            p.fillB = Colors.lerp(a.fillBottom, b.fillBottom, k)
            val quality = when (cfg.blurQuality) {
                BlurQuality.Performance -> 0.65f
                BlurQuality.Balanced -> 1f
                BlurQuality.Quality -> 1.25f
            }
            p.backdropBlur = blur * quality
            p.border = borderColor
        }
        p.gradX = 0f
        p.gradY = 1f
        p.borderWidth = lerpF(a.borderWidth, b.borderWidth, k)
        p.rim = lerpF(a.rim, b.rim, k)
        p.saturation = lerpF(a.saturation, b.saturation, k)
        p.shadowBlur = lerpF(a.shadowBlur, b.shadowBlur, k)
        p.shadowDy = lerpF(a.shadowDy, b.shadowDy, k)
        p.shadowColor = Colors.lerp(a.shadowColor, b.shadowColor, k)
        rect(x, y, w, h)
    }

    /** Emits one atlas quad (text glyph or icon). Position and size are in current local units. */
    fun glyph(
        x: Float, y: Float, w: Float, h: Float,
        u0: Float, v0: Float, u1: Float, v1: Float,
        color: Int, atlas: Int, mode: Int,
        pxRange: Float, cellW: Float, cellH: Float,
    ) {
        val fb = list.reserveGlyph()
        val ib = list.lastIntBase
        val f = list.floats
        f[fb + GlyphLayout.X] = x * scale + tx
        f[fb + GlyphLayout.Y] = y * scale + ty
        f[fb + GlyphLayout.W] = w * scale
        f[fb + GlyphLayout.H] = h * scale
        f[fb + GlyphLayout.U0] = u0
        f[fb + GlyphLayout.V0] = v0
        f[fb + GlyphLayout.U1] = u1
        f[fb + GlyphLayout.V1] = v1
        f[fb + GlyphLayout.PX_RANGE] = pxRange
        f[fb + GlyphLayout.ALPHA] = alpha
        f[fb + GlyphLayout.CLIP_RADIUS] = clipR
        f[fb + GlyphLayout.CELL_W] = cellW
        f[fb + GlyphLayout.CELL_H] = cellH
        f[fb + 13] = 0f
        f[fb + 14] = 0f
        f[fb + 15] = 0f
        if (hasClip) {
            f[fb + GlyphLayout.CLIP_X] = clipX
            f[fb + GlyphLayout.CLIP_Y] = clipY
            f[fb + GlyphLayout.CLIP_W] = clipW
            f[fb + GlyphLayout.CLIP_H] = clipH
        } else {
            f[fb + GlyphLayout.CLIP_X] = 0f
            f[fb + GlyphLayout.CLIP_Y] = 0f
            f[fb + GlyphLayout.CLIP_W] = 0f
            f[fb + GlyphLayout.CLIP_H] = 0f
        }
        val iv = list.ints
        iv[ib + GlyphLayout.COLOR] = color
        iv[ib + GlyphLayout.ATLAS] = atlas
        iv[ib + GlyphLayout.MODE] = mode
        iv[ib + 3] = 0
    }

    /** Draws a cached SVG asset. Position and size are in current local units. */
    fun image(assetPath: String, x: Float, y: Float, w: Float, h: Float, color: Int = -1) {
        val screenWidth = w * scale
        val screenHeight = h * scale
        if (screenWidth <= 0f || screenHeight <= 0f) return

        val fb = list.reserveImage(assetPath)
        val ib = list.lastIntBase
        val f = list.floats
        f[fb + ImageLayout.X] = x * scale + tx
        f[fb + ImageLayout.Y] = y * scale + ty
        f[fb + ImageLayout.W] = screenWidth
        f[fb + ImageLayout.H] = screenHeight
        f[fb + ImageLayout.ALPHA] = alpha
        if (hasClip) {
            f[fb + ImageLayout.CLIP_X] = clipX
            f[fb + ImageLayout.CLIP_Y] = clipY
            f[fb + ImageLayout.CLIP_W] = clipW
            f[fb + ImageLayout.CLIP_H] = clipH
        } else {
            f[fb + ImageLayout.CLIP_X] = 0f
            f[fb + ImageLayout.CLIP_Y] = 0f
            f[fb + ImageLayout.CLIP_W] = 0f
            f[fb + ImageLayout.CLIP_H] = 0f
        }
        list.ints[ib + ImageLayout.COLOR] = color
    }

    private companion object {
        const val MAX_DEPTH = 48
    }
}
