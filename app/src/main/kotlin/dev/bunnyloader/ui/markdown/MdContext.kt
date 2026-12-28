package dev.bunnyloader.ui.markdown

import androidx.compose.ui.graphics.ImageBitmap
import dev.bunnyloader.media.IconAnimation

class MdContext(
    val style: MdStyle,
    val image: (String) -> IconAnimation?,
    val sprite: (Char, Int) -> ImageBitmap?,
    val openUrl: (String) -> Unit,
)
