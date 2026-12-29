package dev.bunnyloader.ui.markdown

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.bunnyloader.ui.pixel.framePanel
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix

@Composable
internal fun MdTable(block: MdBlock.Table, ctx: MdContext) {
    val cols = block.header.size.coerceAtLeast(1)
    Column(Modifier.fillMaxWidth().framePanel(border = Bl.FrameBorder, fill = ctx.style.panel.mix(Bl.Night, 0.3f))
        .padding(2.dp)) {
        val rows = listOf(block.header) + block.rows
        rows.forEachIndexed { r, row ->
            Row(
                Modifier.fillMaxWidth().then(
                    if (r == 0) Modifier.pixelPanel(fill = ctx.style.accent.mix(Bl.Panel, 0.75f), outline = Color.Transparent)
                    else if (r % 2 == 0) Modifier.framePanel(border = Color.Transparent, fill = Color(0x14FFFFFF))
                    else Modifier
                ),
            ) {
                for (c in 0 until cols) {
                    val align = block.aligns.getOrElse(c) { TextAlign.Start }
                    Box(Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 5.dp),
                        contentAlignment = when (align) {
                            TextAlign.Center -> Alignment.TopCenter
                            TextAlign.End -> Alignment.TopEnd
                            else -> Alignment.TopStart
                        }) {
                        MdText(row.getOrElse(c) { "" }, ctx, size = Ts.Small,
                            color = if (r == 0) ctx.style.heading else ctx.style.text)
                    }
                }
            }
        }
    }
}
