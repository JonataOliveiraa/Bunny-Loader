package dev.bunnyloader.ui.pixel

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import dev.bunnyloader.ui.theme.Bl
import kotlinx.coroutines.launch

internal class PressBorder(private val corner: PixelCorner) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressBorderNode(interactionSource, corner)
    override fun equals(other: Any?) = other is PressBorder && other.corner == corner
    override fun hashCode() = corner.hashCode()

    companion object {
        private val byCorner = PixelCorner.entries.associateWith(::PressBorder)
        fun of(corner: PixelCorner) = byCorner.getValue(corner)
    }
}

private class PressBorderNode(
    private val source: InteractionSource,
    private val corner: PixelCorner,
) : Modifier.Node(), DrawModifierNode {
    private var presses = 0

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { interaction ->
                val before = presses
                when (interaction) {
                    is PressInteraction.Press -> presses++
                    is PressInteraction.Release, is PressInteraction.Cancel -> presses = (presses - 1).coerceAtLeast(0)
                }
                if ((before > 0) != (presses > 0)) invalidateDraw()
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (presses > 0) drawPressBorder(corner)
    }
}

fun DrawScope.drawPressBorder(corner: PixelCorner = PixelCorner.NONE) {
    val b = ArtPixel.toPx()
    if (corner == PixelCorner.NONE) {
        drawRect(Bl.PressedBorder, Offset(b / 2, b / 2), Size(size.width - b, size.height - b),
            style = Stroke(b))
        return
    }
    val shape = steppedOutline(size, b, corner)
    clipPath(shape) { drawPath(shape, Bl.PressedBorder, style = Stroke(b * 2)) }
}

fun Modifier.selectedBorder(): Modifier = drawWithContent {
    drawContent()
    drawPressBorder(PixelCorner.LARGE)
}
