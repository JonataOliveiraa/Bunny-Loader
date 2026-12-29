package dev.bunnyloader.media

class GifImage(
    val width: Int, val height: Int, val frames: List<IntArray>, val delaysMs: IntArray,
    val cut: Boolean = false, // hit a size limit before the last frame
)
