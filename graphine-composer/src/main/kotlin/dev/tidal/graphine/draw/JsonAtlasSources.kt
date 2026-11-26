package dev.tidal.graphine.draw

import com.google.gson.JsonParser
import java.io.InputStream
import java.util.LinkedHashMap

object JsonAtlasSources {
    fun loadFont(input: InputStream): GlyphSource {
        val root = JsonParser.parseReader(input.bufferedReader()).asJsonObject
        val atlas = root.getAsJsonObject("atlas")
        val metrics = root.getAsJsonObject("metrics")
        val atlasWidth = atlas.get("width").asFloat
        val atlasHeight = atlas.get("height").asFloat
        val pxRange = atlas.get("distanceRange").asFloat
        val topOrigin = atlas.get("yOrigin")?.asString == "top"
        val lineHeight = metrics.get("lineHeight").asFloat
        val metricSign = if (topOrigin) -1f else 1f
        val ascender = metrics.get("ascender").asFloat * metricSign
        val descender = metrics.get("descender").asFloat * metricSign
        val glyphs = LinkedHashMap<Int, Glyph>()
        for (entry in root.getAsJsonArray("glyphs")) {
            val json = entry.asJsonObject
            val codePoint = json.get("unicode").asInt
            val advance = json.get("advance").asFloat
            val plane = json.get("planeBounds")
            val bounds = json.get("atlasBounds")
            if (plane == null || bounds == null) {
                glyphs[codePoint] = Glyph(advance, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
                continue
            }
            val planeJson = plane.asJsonObject
            val atlasJson = bounds.asJsonObject
            val planeLeft = planeJson.get("left").asFloat
            val planeSign = if (topOrigin) 1f else -1f
            val planeTop = planeJson.get("top").asFloat * planeSign
            val planeRight = planeJson.get("right").asFloat
            val planeBottom = planeJson.get("bottom").asFloat * planeSign
            val left = atlasJson.get("left").asFloat
            val top = atlasJson.get("top").asFloat
            val right = atlasJson.get("right").asFloat
            val bottom = atlasJson.get("bottom").asFloat
            val u0 = left / atlasWidth
            val u1 = right / atlasWidth
            val v0 = if (topOrigin) top / atlasHeight else 1f - top / atlasHeight
            val v1 = if (topOrigin) bottom / atlasHeight else 1f - bottom / atlasHeight
            val cellW = right - left
            val cellH = if (topOrigin) bottom - top else top - bottom
            glyphs[codePoint] = Glyph(advance, planeLeft, planeTop, planeRight, planeBottom,
                u0, v0, u1, v1, cellW, cellH)
        }
        val kerningPairs = LinkedHashMap<Long, Float>()
        root.get("kerning")?.takeIf { it.isJsonArray }?.asJsonArray?.forEach { entry ->
            val pair = entry.asJsonObject
            val left = pair.get("unicode1").asInt
            val right = pair.get("unicode2").asInt
            val key = (left.toLong() shl 32) or (right.toLong() and 0xFFFF_FFFFL)
            kerningPairs[key] = pair.get("advance").asFloat
        }
        return object : GlyphSource {
            override val pxRange: Float = pxRange
            override val lineHeight: Float = lineHeight
            override val ascender: Float = ascender
            override val descender: Float = descender
            override fun glyph(codePoint: Int): Glyph? = glyphs[codePoint]
            override fun kerning(left: Int, right: Int): Float {
                val key = (left.toLong() shl 32) or (right.toLong() and 0xFFFF_FFFFL)
                return kerningPairs[key] ?: 0f
            }
        }
    }

    fun loadIcons(input: InputStream): IconSource {
        val root = JsonParser.parseReader(input.bufferedReader()).asJsonObject
        val atlasWidth = root.get("width").asFloat
        val atlasHeight = root.get("height").asFloat
        val pxRange = root.get("pxRange").asFloat
        val icons = LinkedHashMap<String, IconGlyph>()
        for ((id, value) in root.getAsJsonObject("icons").entrySet()) {
            val json = value.asJsonObject
            val x = json.get("x").asFloat
            val y = json.get("y").asFloat
            val w = json.get("w").asFloat
            val h = json.get("h").asFloat
            val mode = if (json.get("mode").asString == "bitmap") IconGlyph.MODE_BITMAP
            else IconGlyph.MODE_MSDF
            icons[id] = IconGlyph(x / atlasWidth, y / atlasHeight,
                (x + w) / atlasWidth, (y + h) / atlasHeight, w, h, mode)
        }
        return object : IconSource {
            override val pxRange: Float = pxRange
            override fun icon(id: String): IconGlyph? = icons[id]
        }
    }
}
