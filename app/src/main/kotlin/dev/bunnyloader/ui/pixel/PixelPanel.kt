package dev.bunnyloader.ui.pixel

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.mix

fun Modifier.pixelPanel(
    fill: Color = Bl.Panel,
    raised: Boolean = true,
    outline: Color = Bl.Outline,
    light: Color = fill.mix(Color.White, 0.14f),
    dark: Color = fill.mix(Bl.Night, 0.45f),
    gradient: Boolean = false,
    corner: PixelCorner = PixelCorner.SMALL,
): Modifier = drawWithCache {
    val b = ArtPixel.toPx()
    val shape = if (corner == PixelCorner.NONE) null else steppedOutline(size, b, corner)
    val stroke = Stroke(b * 2)
    onDrawBehind {
        val w = size.width
        val h = size.height
        val body: DrawScope.() -> Unit = {
            if (shape == null) drawRect(outline)
            val inner = Size(w - 2 * b, h - 2 * b)
            if (gradient) {
                drawRect(
                    Brush.verticalGradient(
                        listOf(fill.mix(light, 0.22f), fill, fill.mix(Bl.Night, 0.18f)),
                        startY = b, endY = h - b,
                    ),
                    Offset(b, b), inner,
                )
            } else {
                drawRect(fill, Offset(b, b), inner)
            }
            val top = if (raised) light else dark
            val bottom = if (raised) dark else light
            drawRect(top, Offset(b, b), Size(w - 2 * b, b))
            drawRect(top, Offset(b, b), Size(b, h - 2 * b))
            drawRect(bottom, Offset(b, h - 2 * b), Size(w - 2 * b, b))
            drawRect(bottom, Offset(w - 2 * b, b), Size(b, h - 2 * b))
            if (shape != null) drawPath(shape, outline, style = stroke)
        }
        if (shape == null) body() else clipPath(shape) { body() }
    }
}

fun Modifier.framePanel(
    border: Color = Bl.FrameBorder,
    fill: Color = Bl.FrameFill,
): Modifier = drawBehind {
    val b = 2.dp.toPx()
    drawRect(border)
    drawRect(fill, Offset(b, b), Size(size.width - 2 * b, size.height - 2 * b))
}
