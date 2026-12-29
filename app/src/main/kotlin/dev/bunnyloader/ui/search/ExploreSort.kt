package dev.bunnyloader.ui.search

import dev.bunnyloader.localization.tr

internal enum class ExploreSort(private val sourceLabel: String) {
    POPULAR("SortMostDownloaded"), NEWEST("SortNewest"), NAME("SortAZ"), LIGHTEST("SortSmallest"), HEAVIEST("SortLargest");
    val label: String get() = tr(sourceLabel)
}
