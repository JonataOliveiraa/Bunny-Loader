package dev.bunnyloader.ui.modpage

import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.markdown.MdBlock

internal sealed class Page(private val sourceTitle: String) {
    val title: String get() = if (this is Custom) sourceTitle else tr(sourceTitle)
    class Description(val blocks: List<MdBlock>) : Page("Description")
    class Changelog(val blocks: List<MdBlock>) : Page("Changelog")
    class License(val blocks: List<MdBlock>) : Page("License")
    class Credits : Page("Credits")
    class Custom(title: String, val blocks: List<MdBlock>) : Page(title)
}
