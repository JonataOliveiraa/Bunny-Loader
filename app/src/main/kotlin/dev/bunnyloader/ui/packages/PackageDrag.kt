package dev.bunnyloader.ui.packages


internal data class PackageDrag(
    val uid: String, val from: Int, val height: Int,
    val top: Float, val to: Int, val uids: List<String>,
    val enabledUids: Set<String>, val allowedIndices: Set<Int>,
    val highest: Float = top, val lowest: Float = top,
)
