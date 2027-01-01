package dev.bunnyloader.ui.pixel

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bunnyloader.ui.text.TerrariaTags
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.PixelFont
import dev.bunnyloader.ui.theme.Ts

@Composable
fun PixelText(
    text: String,
    size: Int = Ts.Body,
    color: Color = Color.White,
    modifier: Modifier = Modifier,
    outline: Color = Bl.Ink,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    align: TextAlign? = null,
    minLines: Int = 1,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        remember(text) { TerrariaTags.annotated(text) }, color = color,
        modifier = modifier.drawBehind {
            val measured = layout ?: return@drawBehind
            for ((dx, dy) in OUTLINE_OFFSETS) {
                drawText(measured, color = outline, topLeft = Offset(dx.dp.toPx(), dy.dp.toPx()))
            }
        },
        fontFamily = PixelFont, fontSize = size.sp,
        maxLines = maxLines, minLines = minLines, overflow = overflow, textAlign = align,
        onTextLayout = { layout = it },
    )
}

private val OUTLINE_OFFSETS = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
