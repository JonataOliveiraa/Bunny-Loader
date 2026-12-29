package dev.bunnyloader.ui.pixel

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.Dp

@Composable
fun PixelIcon(res: Int, size: Dp, modifier: Modifier = Modifier, alpha: Float = 1f) {
    Image(
        bitmap = pixelImage(res),
        contentDescription = null,
        filterQuality = FilterQuality.None,
        alpha = alpha,
        modifier = modifier.size(size),
    )
}
