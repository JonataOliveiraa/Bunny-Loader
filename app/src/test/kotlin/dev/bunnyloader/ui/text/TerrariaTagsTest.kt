package dev.bunnyloader.ui.text

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class TerrariaTagsTest {
    @Test fun calamityNameKeepsTextAndColors() {
        val name = "[c/801313:Calamity] [c/FF3877:Health], [c/B99EFF:Mana] & [c/E8D2B5:Minimap]"
        val parsed = TerrariaTags.annotated(name)
        assertEquals("Calamity Health, Mana & Minimap", parsed.text)
        assertEquals(4, parsed.spanStyles.size)
        assertEquals(Color(0xFF801313), parsed.spanStyles[0].item.color)
        assertEquals(Color(0xFFE8D2B5), parsed.spanStyles[3].item.color)
    }

    @Test fun nestedAndNewline() {
        val parsed = TerrariaTags.annotated("[c/FF0000:a[c/00FF00:b]c][n]d")
        assertEquals("abc\nd", parsed.text)
        assertEquals(2, parsed.spanStyles.size)
    }

    @Test fun gradientTwoThreeFourStops() {
        val two = TerrariaTags.annotated("[g/FF0000/0000FF:abc]")
        assertEquals("abc", two.text)
        assertEquals(Color(0xFFFF0000), two.spanStyles[0].item.color)
        assertEquals(Color(0xFF7F007F), two.spanStyles[1].item.color)
        assertEquals(Color(0xFF0000FF), two.spanStyles[2].item.color)
        val four = TerrariaTags.annotated("[g/FF0000/FFFF00/00FF00/0000FF:abcd]")
        assertEquals(Color(0xFFFFFF00), four.spanStyles[1].item.color)
        assertEquals(Color(0xFF00FF00), four.spanStyles[2].item.color)
        assertEquals("xy", TerrariaTags.plain("[g/FF0000/00FF00/0000FF:xy]"))
    }

    @Test fun gradientManyStops() {
        val stops = (0..15).joinToString("/") { "%02X%02X%02X".format(it * 17, it * 17, it * 17) }
        val many = TerrariaTags.annotated("[g/$stops:abcdefghijklmnop]")
        assertEquals(16, many.spanStyles.size)
        assertEquals(Color(0xFF000000), many.spanStyles[0].item.color)
        assertEquals(Color(0xFF777777), many.spanStyles[7].item.color)
        assertEquals(Color(0xFFFFFFFF), many.spanStyles[15].item.color)
        val tag64 = "[g/" + List(64) { "FF0000" }.joinToString("/") + ":x]"
        val tag65 = "[g/" + List(65) { "FF0000" }.joinToString("/") + ":x]"
        assertEquals("x", TerrariaTags.plain(tag64))
        assertEquals(tag65, TerrariaTags.plain(tag65))
    }

    @Test fun gradientNestedColorWins() {
        val parsed = TerrariaTags.annotated("[g/FF0000/0000FF:a[c/00FF00:b]c]")
        assertEquals("abc", parsed.text)
        assertEquals(Color(0xFF00FF00), parsed.spanStyles[1].item.color)
    }

    @Test fun authorLineAndSpriteTags() {
        val author = TerrariaTags.annotated("por [c/327DFF:OmegaJX (OJX)]")
        assertEquals("por OmegaJX (OJX)", author.text)
        assertEquals(Color(0xFF327DFF), author.spanStyles[0].item.color)
        assertEquals("O", TerrariaTags.plain("[c/327DFF:OmegaJX]").take(1))
        assertEquals("dano", TerrariaTags.plain("[i:123]dano[b/s1:4]"))
    }

    @Test fun invalidTagsStayLiteral() {
        for (bad in listOf("[c/XYZ:oi]", "[c/FF0000:sem fechar", "[c/FF00:curto]", "[]", "[c/:vazio]",
            "[g/FF0000:uma cor so]", "[g/FF0000/XYZ:oi]", "[g/FF0000/0000FF:sem fechar")) {
            assertEquals(bad, TerrariaTags.plain(bad))
        }
        assertEquals("texto puro", TerrariaTags.plain("texto puro"))
    }
}
