package dev.bunnyloader.ui.modpage

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateValue
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelImage
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val LOADING_DELAY_MS = 250L
private const val LOADING_FRAME_MS = 125

@Composable
internal fun PageLoading() {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADING_DELAY_MS)
        visible = true
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (visible) {
            LoadingSprite(32.dp)
            PixelText(tr("LoadingModPage"), size = Ts.Small, color = Bl.TextDim,
                modifier = Modifier.padding(start = 10.dp))
        }
    }
}

@Composable
private fun LoadingSprite(size: Dp) {
    val strip = pixelImage(R.drawable.spr_loading)
    val frames = (strip.height / strip.width).coerceAtLeast(1)
    val frame by rememberInfiniteTransition(label = "loading").animateValue(
        0, frames, Int.VectorConverter,
        infiniteRepeatable(tween(frames * LOADING_FRAME_MS, easing = LinearEasing)), label = "frame",
    )
    Canvas(Modifier.size(size)) {
        val side = strip.width
        drawImage(
            strip,
            srcOffset = IntOffset(0, frame.coerceIn(0, frames - 1) * side),
            srcSize = IntSize(side, side),
            dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()),
            filterQuality = FilterQuality.None,
        )
    }
}
