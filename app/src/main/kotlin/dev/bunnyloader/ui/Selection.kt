package dev.bunnyloader.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import dev.bunnyloader.ui.theme.Bl

@Composable
fun SelectCheckbox(checked: Boolean) {
    Box(
        Modifier.padding(end = 10.dp).size(28.dp)
            .pixelPanel(fill = if (checked) Bl.TitleFill else Bl.FrameFill, raised = checked),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Canvas(Modifier.size(18.dp)) {
                val points = listOf(
                    Offset(size.width * 0.12f, size.height * 0.52f),
                    Offset(size.width * 0.38f, size.height * 0.78f),
                    Offset(size.width * 0.88f, size.height * 0.22f),
                )
                for (i in 0 until points.lastIndex) drawLine(
                    Bl.PressedText, points[i], points[i + 1], strokeWidth = 4f, cap = StrokeCap.Square)
            }
        }
    }
}

fun Modifier.selectedBorder(): Modifier = drawWithContent {
    drawContent()
    drawPressBorder(PixelCorner.LARGE)
}
