package dev.bunnyloader.ui.markdown

import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color

sealed interface MdInline {
    data class Text(val text: String) : MdInline
    data class Bold(val children: List<MdInline>) : MdInline
    data class Italic(val children: List<MdInline>) : MdInline
    data class Strike(val children: List<MdInline>) : MdInline
    data class Mark(val children: List<MdInline>) : MdInline
    data class Code(val text: String) : MdInline
    data class Link(val url: String, val children: List<MdInline>) : MdInline
    data class Tint(val color: Color, val children: List<MdInline>) : MdInline
    data class Gradient(val stops: List<Long>, val children: List<MdInline>) : MdInline
    data class Picture(val key: String, val alt: String, val attrs: ImageAttrs = ImageAttrs()) : MdInline {
        val slot: String get() = if (attrs.width == null && attrs.height == null) key
            else "$key#${attrs.width?.value}x${attrs.height?.value}"
    }
}
