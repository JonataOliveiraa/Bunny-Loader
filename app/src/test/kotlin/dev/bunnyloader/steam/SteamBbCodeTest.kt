package dev.bunnyloader.steam

import dev.bunnyloader.ui.markdown.Markdown
import dev.bunnyloader.ui.markdown.MdBlock
import dev.bunnyloader.ui.markdown.MdInline
import dev.bunnyloader.ui.markdown.MdInlineParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SteamBbCodeTest {
    private fun blocks(bb: String) = Markdown.parse(SteamBbCode.toMarkdown(bb))
    private fun paragraph(bb: String) = (blocks(bb).single() as MdBlock.Paragraph).text
    private fun plain(nodes: List<MdInline>): String = nodes.joinToString("") {
        when (it) {
            is MdInline.Text -> it.text
            is MdInline.Bold -> plain(it.children)
            is MdInline.Italic -> plain(it.children)
            is MdInline.Strike -> plain(it.children)
            is MdInline.Mark -> plain(it.children)
            is MdInline.Link -> plain(it.children)
            else -> "?"
        }
    }

    @Test fun emptyDescriptionHasNoBlocks() {
        assertEquals(emptyList<MdBlock>(), blocks(""))
        assertEquals(emptyList<MdBlock>(), blocks(" \r\n "))
        assertEquals(emptyList<MdBlock>(), blocks("[img]https://i.imgur.com/a.png[/img]\r\n[b][/b]"))
    }

    @Test fun headingBoldAndLineBreaks() {
        val found = blocks("[h1][b]Summary[/b][/h1]\r\nfirst [b]bold [/b]\r\nsecond")
        assertEquals(MdBlock.Heading(1, "Summary"), found[0])
        val text = (found[1] as MdBlock.Paragraph).text
        assertEquals("first bold\nsecond", plain(MdInlineParser.parse(text)).replace(" \n", "\n"))
        assertTrue(MdInlineParser.parse(text).any { it is MdInline.Bold })
    }

    @Test fun plainTextKeepsItsMarks() {
        val raw = "a * b_c_d [c/ff0000:x] ==hi== 1 < 2 \\ `k` ~~z~~ wow!"
        val nodes = MdInlineParser.parse(paragraph(raw))
        assertEquals(raw, plain(nodes))
        assertTrue(nodes.all { it is MdInline.Text })
        assertEquals("# not a title", plain(MdInlineParser.parse(paragraph("# not a title"))))
    }

    @Test fun links() {
        val named = MdInlineParser.parse(paragraph("[url=https://a.com/x_(1)]the [b]page[/b][/url]")).single() as MdInline.Link
        assertEquals("https://a.com/x_%281%29", named.url)
        assertEquals("the page", plain(named.children))
        val bare = MdInlineParser.parse(paragraph("https://a.com/?id=1_2_3")).single() as MdInline.Link
        assertEquals("https://a.com/?id=1_2_3", bare.url)
        assertTrue(MdInlineParser.parse(paragraph("[url=javascript:x]click[/url]")).none { it is MdInline.Link })
    }

    @Test fun listsTablesCodeAndUnclosedTags() {
        val list = blocks("before\n[list]\n[*]one\n[*][b]two[/b]\n[/list]\nafter")
        assertEquals(2, (list[1] as MdBlock.ListBlock).items.size)
        assertEquals("after", (list[2] as MdBlock.Paragraph).text)
        val table = blocks("[table][tr][th]A[/th][th]B[/th][/tr][tr][td]1[/td][td]2|3[/td][/tr][/table]").single() as MdBlock.Table
        assertEquals(listOf("A", "B"), table.header)
        assertEquals(listOf(listOf("1", "2|3")), table.rows)
        assertEquals(MdBlock.Code("", "[b]x[/b]"), blocks("[code][b]x[/b][/code]").single())
        assertEquals("[b]x[/b]", plain(MdInlineParser.parse(paragraph("[noparse][b]x[/b][/noparse]"))))
        assertEquals("open", plain(MdInlineParser.parse(paragraph("[b]open"))))
        assertEquals("loose", plain(MdInlineParser.parse(paragraph("loose[/b]"))))
    }
}
