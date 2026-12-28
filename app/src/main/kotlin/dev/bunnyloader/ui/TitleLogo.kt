package dev.bunnyloader.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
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

// same numbers as the PC menu (Main.DrawMenu, 1.4.6.2), one step per 1/60 s
internal class LogoSway {
    var rotation by mutableFloatStateOf(0f)
        private set
    var scale by mutableFloatStateOf(MIN_SCALE)
        private set
    private var turnSpeed = 1f
    private var turnDirection = -1f
    private var growSpeed = 1f
    private var growDirection = 1f
    private var pending = 0L

    fun advance(nanos: Long) {
        pending += nanos.coerceIn(0L, MAX_CATCH_UP)
        while (pending >= STEP) {
            pending -= STEP
            step()
        }
    }

    fun step() {
        rotation += turnSpeed * 4e-6f
        if (rotation > MAX_TURN) turnDirection = -1f else if (rotation < -MAX_TURN) turnDirection = 1f
        turnSpeed = (turnSpeed + turnDirection).coerceIn(-20f, 20f)
        scale += growSpeed * 9e-6f
        if (scale > MAX_SCALE) growDirection = -1f else if (scale < MIN_SCALE) growDirection = 1f
        growSpeed = (growSpeed + growDirection).coerceIn(-50f, 50f)
    }

    companion object {
        const val MAX_TURN = 0.08f
        const val MIN_SCALE = 1f
        const val MAX_SCALE = 1.35f
        const val STEP = 1_000_000_000L / 60
        private const val MAX_CATCH_UP = STEP * 6
    }
}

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
