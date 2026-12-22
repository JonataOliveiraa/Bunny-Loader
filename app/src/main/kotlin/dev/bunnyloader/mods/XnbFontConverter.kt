package dev.bunnyloader.mods

import android.graphics.Bitmap
import java.io.File
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal object XnbFontConverter {
    private const val FIELDS = "code,page,bx,by,bw,bh,cx,cy,cw,ch,leftBearing,width,rightBearing"
    private const val PAGE = 2048
    private const val PADDING = 2

    private val TARGETS = listOf("Mouse_Text", "Item_Stack", "Death_Text", "Combat_Text", "Combat_Crit")

    class Glyph(val code: Int, val page: Int, val bounds: IntArray, val cropping: IntArray, val kerning: FloatArray)

    class Font(val spacing: Float, val lineSpacing: Int, val pages: List<XnbTexture>, val glyphs: List<Glyph>)

    fun convertFolder(folder: File): Pair<Int, List<String>> {
        var converted = 0
        val failures = mutableListOf<String>()
        val files = folder.listFiles().orEmpty().filter { it.isFile && it.extension.equals("xnb", ignoreCase = true) }
        for (file in files) {
            val name = TARGETS.firstOrNull { canonical(it) == canonical(file.nameWithoutExtension) }
            if (name == null) {
                failures += "${file.name}: not a game font"
                continue
            }
            runCatching { write(read(file.readBytes()), folder, name) }
                .onSuccess { converted++; file.delete() }
                .onFailure { failures += "${file.name}: ${it.message}" }
        }
        return converted to failures
    }

    private fun canonical(name: String) = name.lowercase().filter { it != '_' && it != ' ' && it != '-' }

    private fun write(font: Font, folder: File, name: String) {
        val packed = pack(font)
        val pages = packed.pageHeights.mapIndexed { index, height ->
            val file = "$name.$index.png"
            File(folder, file).outputStream().use { out ->
                drawPage(font, packed, index, height).compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            file
        }
        val glyphs = font.glyphs.mapIndexed { i, g ->
            val spot = packed.spots[i]
            JsonArray(
                listOf(g.code, spot[0], spot[1], spot[2], g.bounds[2], g.bounds[3]).map(::JsonPrimitive) +
                    g.cropping.map(::JsonPrimitive) +
                    g.kerning.map { JsonPrimitive(Math.round(it * 1000) / 1000.0) },
            )
        }
        val meta = buildJsonObject {
            put("format", "blfont/1")
            put("scale", 1)
            put("lineSpacing", font.lineSpacing)
            put("spacing", font.spacing)
            put("pages", JsonArray(pages.map(::JsonPrimitive)))
            put("fields", FIELDS)
            put("glyphs", JsonArray(glyphs))
        }
        File(folder, "$name.json").writeText(meta.toString())
    }

    private class Packed(val spots: Array<IntArray>, val pageHeights: List<Int>)

    private fun pack(font: Font): Packed {
        val spots = Array(font.glyphs.size) { IntArray(3) }
        val heights = mutableListOf<Int>()
        var x = PADDING
        var y = PADDING
        var shelf = 0
        var used = 0
        val order = font.glyphs.indices.filter { font.glyphs[it].bounds[2] > 0 && font.glyphs[it].bounds[3] > 0 }
            .sortedWith(compareBy({ -font.glyphs[it].bounds[3] }, { -font.glyphs[it].bounds[2] }))
        for (i in order) {
            val w = font.glyphs[i].bounds[2]
            val h = font.glyphs[i].bounds[3]
            require(w + 2 * PADDING <= PAGE && h + 2 * PADDING <= PAGE) { "glyph ${w}x$h is too big" }
            if (x + w + PADDING > PAGE) {
                x = PADDING
                y += shelf + PADDING
                shelf = 0
            }
            if (y + h + PADDING > PAGE) {
                heights += used
                x = PADDING
                y = PADDING
                shelf = 0
            }
            spots[i][0] = heights.size
            spots[i][1] = x
            spots[i][2] = y
            x += w + PADDING
            shelf = maxOf(shelf, h)
            used = y + shelf + PADDING
        }
        heights += maxOf(used, 1)
        return Packed(spots, heights)
    }

    private fun drawPage(font: Font, packed: Packed, index: Int, height: Int): Bitmap {
        val pixels = IntArray(PAGE * height) { 0x00FFFFFF }
        for ((i, g) in font.glyphs.withIndex()) {
            val spot = packed.spots[i]
            if (spot[0] != index || g.bounds[2] <= 0 || g.bounds[3] <= 0) continue
            val source = font.pages[g.page]
            for (row in 0 until g.bounds[3]) for (col in 0 until g.bounds[2]) {
                val color = source.argb(g.bounds[0] + col, g.bounds[1] + row)
                if (color ushr 24 == 0) continue
                pixels[(spot[2] + row) * PAGE + spot[1] + col] = color
            }
        }
        val bitmap = Bitmap.createBitmap(PAGE, height, Bitmap.Config.ARGB_8888)
        bitmap.isPremultiplied = false
        bitmap.setPixels(pixels, 0, PAGE, 0, 0, PAGE, height)
        return bitmap
    }

    fun read(data: ByteArray): Font {
        require(data.size > 10 && data[0] == 'X'.code.toByte() && data[1] == 'N'.code.toByte() && data[2] == 'B'.code.toByte()) {
            "not an XNB file"
        }
        val r = XnbReader(XnbDecompressor.body(data), "truncated XNB", "bad XNB length")
        val readers = List(r.var7()) { r.text().also { r.i32() } }
        require(readers.firstOrNull()?.contains("DynamicSpriteFontReader") == true) { "not a ReLogic DynamicSpriteFont" }
        r.var7()
        r.var7()
        val spacing = r.f32()
        val lineSpacing = r.i32()
        r.char()
        val pages = mutableListOf<XnbTexture>()
        val glyphs = mutableListOf<Glyph>()
        val seen = HashSet<Int>()
        repeat(r.count()) { index ->
            r.var7()
            val texture = XnbTexture.read(r)
            pages += texture

            r.var7()
            val bounds = List(r.count()) { IntArray(4) { r.i32() } }
            r.var7()
            val cropping = List(r.count()) { IntArray(4) { r.i32() } }
            r.var7()
            val chars = List(r.count()) { r.char() }
            r.var7()
            val kerning = List(r.count()) { FloatArray(3) { r.f32() } }
            for (i in chars.indices) {
                val code = chars[i]
                if (i >= bounds.size || i >= cropping.size || i >= kerning.size) break
                if (code <= 0 || code >= 0xFFFF || !seen.add(code)) continue
                val (x, y, w, h) = bounds[i].toList()
                if (x < 0 || y < 0 || w < 0 || h < 0 || x + w > texture.width || y + h > texture.height) continue
                glyphs += Glyph(code, index, bounds[i], cropping[i], kerning[i])
            }
        }
        require(pages.isNotEmpty() && glyphs.isNotEmpty()) { "font without glyphs" }
        return Font(spacing, lineSpacing, pages, glyphs)
    }
}
