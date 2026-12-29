package dev.bunnyloader.ui.markdown

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun MdList(block: MdBlock.ListBlock, ctx: MdContext) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        block.items.forEachIndexed { n, item ->
            Row {
                Box(Modifier.width(if (block.ordered) 30.dp else 20.dp).padding(top = 2.dp)) {
                    when {
                        item.checked != null -> CheckBox(item.checked, ctx.style.accent)
                        block.ordered -> PixelText("${block.start + n}.", size = Ts.Body, color = ctx.style.accent)
                        else -> Canvas(Modifier.padding(top = 6.dp, start = 4.dp).size(6.dp)) {
                            drawRect(Bl.Ink)
                            val b = 1.dp.toPx()
                            drawRect(ctx.style.accent, Offset(b, b), Size(size.width - 2 * b, size.height - 2 * b))
                        }
                    }
                }
                MarkdownView(item.children, ctx, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CheckBox(on: Boolean, accent: Color) {
    Canvas(Modifier.padding(top = 1.dp).size(14.dp)) {
        val b = 2.dp.toPx()
        drawRect(Bl.FrameBorder)
        drawRect(Bl.FrameFill, Offset(b, b), Size(size.width - 2 * b, size.height - 2 * b))
        if (on) drawRect(accent, Offset(2 * b, 2 * b), Size(size.width - 4 * b, size.height - 4 * b))
    }
}
