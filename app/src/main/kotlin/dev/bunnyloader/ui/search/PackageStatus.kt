package dev.bunnyloader.ui.search

import dev.bunnyloader.localization.tr

internal enum class PackageStatus(private val sourceLabel: String) {
    ALL("FilterAll"), ENABLED("FilterEnabled"), DISABLED("FilterDisabled");
    val label: String get() = tr(sourceLabel)
}
