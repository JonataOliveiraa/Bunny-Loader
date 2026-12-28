package dev.bunnyloader.ui.packages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import dev.bunnyloader.ui.theme.Bl
import kotlin.math.abs
import kotlin.random.Random

internal const val DUST_MS = 720L

@Composable
internal fun rememberDust(seed: String): () -> Float {
    var progress by remember(seed) { mutableStateOf(0f) }
    LaunchedEffect(seed) {
        val start = withFrameMillis { it }
        while (progress < 1f) {
            withFrameMillis { frame ->
                progress = ((frame - start) / DUST_MS.toFloat()).coerceIn(0f, 1f)
            }
        }
    }
    return { progress }
}

/** Cuts the card open from the middle, so the scenery shows instead of a flat color. */
internal fun Modifier.erasedBy(progress: () -> Float) =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        drawRect(Color.Black, alpha = progress() * 0.92f, blendMode = BlendMode.DstOut)
        val half = size.width / 2f * progress()
        drawRect(Color.Black, Offset(size.width / 2f - half, 0f), Size(half * 2f, size.height), blendMode = BlendMode.Clear)
    }

@Composable
internal fun BoxScope.DustOverlay(seed: String, dust: () -> Float) {
    val particles = remember(seed) {
        val random = Random(seed.hashCode())
        val colors = listOf(Bl.TextFaint, Bl.TextDim, Bl.PressedText, Bl.TitleFill)
        List(140) {
            listOf(random.nextFloat(), random.nextFloat(), random.nextFloat(), random.nextFloat())
                .let { it to colors[random.nextInt(colors.size)] }
        }
    }
    Canvas(Modifier.matchParentSize()) {
        val progress = dust()
        for ((values, color) in particles) {
            val x = values[0] * size.width
            val y = values[1] * size.height
            val startAt = abs(x - size.width / 2f) / (size.width / 2f)
            if (progress > startAt) {
                val dt = (progress - startAt) * 1.6f
                val dir = if (x >= size.width / 2f) 1f else -1f
                val px = x + dir * (20f + values[2] * 70f) * dt
                val py = y + (-24f + values[3] * 30f) * dt + 44f * dt * dt
                drawRect(color, Offset(px, py), Size(5f, 5f))
            }
        }
    }
}
