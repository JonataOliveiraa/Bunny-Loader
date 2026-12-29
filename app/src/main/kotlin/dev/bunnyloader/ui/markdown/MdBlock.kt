package dev.bunnyloader.ui.markdown

import androidx.compose.foundation.Image
import androidx.compose.ui.text.style.TextAlign

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Code(val lang: String, val text: String) : MdBlock
    data class Quote(val children: List<MdBlock>) : MdBlock
    data class Callout(val kind: String, val title: String, val children: List<MdBlock>) : MdBlock
    data class ListBlock(val ordered: Boolean, val start: Int, val items: List<ListItem>) : MdBlock
    data class Image(val alt: String, val src: String, val attrs: ImageAttrs = ImageAttrs()) : MdBlock
    data class Table(val header: List<String>, val aligns: List<TextAlign>, val rows: List<List<String>>) : MdBlock
    data class Container(val kind: String, val title: String, val children: List<MdBlock>) : MdBlock
    data object Rule : MdBlock
}
