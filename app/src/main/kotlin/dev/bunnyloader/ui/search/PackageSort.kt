package dev.bunnyloader.ui.search

import dev.bunnyloader.localization.tr

internal enum class PackageSort(private val sourceLabel: String) {
    LOAD("SortLoadOrder"), SIZE_ASC("SortSmallestSize"), SIZE_DESC("SortLargestSize"), NAME("SortAZ");
    val label: String get() = tr(sourceLabel)
}
