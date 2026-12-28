package dev.bunnyloader.ui.pixel

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

internal val ArtPixel = 2.dp

internal fun steppedOutline(size: Size, unit: Float, corner: PixelCorner): Path {
    val w = size.width
    val h = size.height
    val path = Path()
    val steps = corner.steps
    if (steps.isEmpty() || w < unit * steps[0] * 2 + unit || h < unit * steps.size * 2 + unit) {
        path.addRect(Rect(0f, 0f, w, h))
        return path
    }
    val n = steps.size
    val corner0 = buildList {
        add(Offset(0f, n * unit))
        for (k in n - 1 downTo 0) {
            add(Offset(steps[k] * unit, (k + 1) * unit))
            add(Offset(steps[k] * unit, k * unit))
        }
    }
    path.moveTo(corner0[0].x, corner0[0].y)
    corner0.forEach { path.lineTo(it.x, it.y) }
    corner0.asReversed().forEach { path.lineTo(w - it.x, it.y) }
    corner0.forEach { path.lineTo(w - it.x, h - it.y) }
    corner0.asReversed().forEach { path.lineTo(it.x, h - it.y) }
    path.close()
    return path
}

class PixelShape(private val corner: PixelCorner) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        if (corner == PixelCorner.NONE) Outline.Rectangle(Rect(0f, 0f, size.width, size.height))
        else Outline.Generic(steppedOutline(size, with(density) { ArtPixel.toPx() }, corner))
}
