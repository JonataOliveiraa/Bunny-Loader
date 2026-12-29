package dev.bunnyloader.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.ui.pixel.LocalTabVisible
import dev.bunnyloader.ui.pixel.pixelImage

@Composable
internal fun TitleLogo(sway: LogoSway, modifier: Modifier = Modifier) {
    val visible = LocalTabVisible.current
    LaunchedEffect(sway, visible) {
        if (!visible) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos { now ->
            sway.advance(now - last)
            last = now
        }
    }
    Image(
        bitmap = pixelImage(R.drawable.img_title),
        contentDescription = "Bunny Loader",
        filterQuality = FilterQuality.None,
        contentScale = ContentScale.Fit,
        modifier = modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp).aspectRatio(373f / 82f)
            .graphicsLayer {
                // laid out at the largest size, so it never leaves the screen
                val size = sway.scale / LogoSway.MAX_SCALE
                scaleX = size
                scaleY = size
                rotationZ = Math.toDegrees(sway.rotation.toDouble()).toFloat()
                compositingStrategy = CompositingStrategy.Offscreen
            },
    )
}
