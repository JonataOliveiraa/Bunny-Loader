package dev.bunnyloader.ui.pixel

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource

private val resourceImages = HashMap<Int, ImageBitmap>()

@Composable
fun pixelImage(res: Int): ImageBitmap {
    val resources = LocalContext.current.resources
    return resourceImages.getOrPut(res) { ImageBitmap.imageResource(resources, res) }
}
