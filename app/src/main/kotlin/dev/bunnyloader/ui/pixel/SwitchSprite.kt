package dev.bunnyloader.ui.pixel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R

@Composable
fun SwitchSprite(on: Boolean, onToggle: () -> Unit) {
    val sheet = pixelImage(R.drawable.ic_switch)
    Box(Modifier.pixelClickable(onToggle).padding(4.dp)) {
        SpriteFrame(R.drawable.ic_switch, sheet.width, sheet.height / 2, if (on) 1 else 0, 52.dp)
    }
}

@Composable
private fun SpriteFrame(res: Int, frameW: Int, frameH: Int, index: Int, size: Dp,
                modifier: Modifier = Modifier) {
    val sheet = pixelImage(res)
    val cols = (sheet.width / frameW).coerceAtLeast(1)
    val col = index % cols
    val row = index / cols
    Canvas(modifier.size(size, size * frameH / frameW)) {
        drawImage(
            image = sheet,
            srcOffset = IntOffset(col * frameW, row * frameH),
            srcSize = IntSize(frameW, frameH),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(this.size.width.toInt(), this.size.height.toInt()),
            filterQuality = FilterQuality.None,
        )
    }
}
