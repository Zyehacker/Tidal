package dev.tidal.graphine.draw

import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertEquals

class JsonAtlasSourcesTest {
    @Test
    fun convertsTopOriginAtlasBoundsToTextureCoordinates() {
        val source = JsonAtlasSources.loadFont(fontJson("top", -0.8f, 0.2f, -0.7f, 0.1f))
        val glyph = source.glyph('A'.code)!!

        assertEquals(0.8f, source.ascender)
        assertEquals(-0.2f, source.descender)
        assertEquals(-0.7f, glyph.planeTop)
        assertEquals(0.1f, glyph.planeBottom)
        assertEquals(0.1f, glyph.v0)
        assertEquals(0.2f, glyph.v1)
        assertEquals(20f, glyph.cellH)
    }

    @Test
    fun convertsBottomOriginFontBoundsToTextureCoordinates() {
        val source = JsonAtlasSources.loadFont(fontJson("bottom", 0.8f, -0.2f, 0.7f, -0.1f))
        val glyph = source.glyph('A'.code)!!

        assertEquals(0.8f, source.ascender)
        assertEquals(-0.2f, source.descender)
        assertEquals(-0.7f, glyph.planeTop)
        assertEquals(0.1f, glyph.planeBottom)
        assertEquals(0.1f, glyph.v0, 0.00001f)
        assertEquals(0.2f, glyph.v1, 0.00001f)
        assertEquals(20f, glyph.cellH)
    }


    @Test
    fun loadsKerningPairsFromMsdfAtlasMetadata() {
        val json = fontJson("top", 0.8f, -0.2f, -0.7f, 0.1f)
            .bufferedReader().use { it.readText() }
            .replace("\"glyphs\": [{", "\"kerning\": [{\"unicode1\":65,\"unicode2\":86,\"advance\":-0.08}],\"glyphs\": [{")
        val source = JsonAtlasSources.loadFont(ByteArrayInputStream(json.toByteArray()))

        assertEquals(-0.08f, source.kerning('A'.code, 'V'.code))
        assertEquals(0f, source.kerning('A'.code, 'W'.code))
    }

    private fun fontJson(
        yOrigin: String,
        ascender: Float,
        descender: Float,
        planeTop: Float,
        planeBottom: Float,
    ): ByteArrayInputStream {
        val atlasTop = if (yOrigin == "top") 20 else 180
        val atlasBottom = if (yOrigin == "top") 40 else 160
        val json = """
            {
              "atlas": {
                "distanceRange": 6,
                "width": 100,
                "height": 200,
                "yOrigin": "$yOrigin"
              },
              "metrics": {
                "lineHeight": 1.2,
                "ascender": $ascender,
                "descender": $descender
              },
              "glyphs": [{
                "unicode": 65,
                "advance": 0.6,
                "planeBounds": {
                  "left": 0,
                  "top": $planeTop,
                  "right": 0.5,
                  "bottom": $planeBottom
                },
                "atlasBounds": {
                  "left": 10,
                  "top": $atlasTop,
                  "right": 30,
                  "bottom": $atlasBottom
                }
              }]
            }
        """.trimIndent()
        return ByteArrayInputStream(json.toByteArray())
    }
}
