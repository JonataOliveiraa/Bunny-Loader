package dev.bunnyloader.media

import androidx.compose.ui.graphics.ImageBitmap

class IconAnimation(
    val frames: List<ImageBitmap>, val delaysMs: IntArray,
    val source: String? = null, // GIF too long to keep in frames; play it from here
)
